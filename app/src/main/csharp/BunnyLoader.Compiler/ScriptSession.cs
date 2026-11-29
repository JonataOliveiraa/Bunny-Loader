using System;
using System.Collections.Generic;
using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Threading;
using Microsoft.CodeAnalysis;
using Microsoft.CodeAnalysis.CSharp;
using Microsoft.CodeAnalysis.CSharp.Syntax;

namespace BunnyLoader.Compiler;

public sealed class ScriptSubmission
{
    public byte[]? Assembly { get; init; }
    public string AssemblyName { get; init; } = "";
    public string EntryType { get; init; } = "";
    public string EntryMethod { get; init; } = "";
    public bool HasResult { get; init; }
    public long Milliseconds { get; init; }
    public List<string> Errors { get; } = new();
}

public sealed class ScriptSession
{
    const int MaxErrors = 10;
    const int MaxSuggestions = 40;
    const string SourcePath = "console";

    static readonly CSharpParseOptions ParseOptions = new(LanguageVersion.Latest, kind: SourceCodeKind.Script);

    static readonly string[] Keywords = SyntaxFacts.GetKeywordKinds()
        .Concat(SyntaxFacts.GetContextualKeywordKinds())
        .Select(SyntaxFacts.GetText)
        .Where(word => word.Length > 0 && char.IsLetter(word[0]))
        .Distinct()
        .ToArray();

    static int assemblies;

    readonly List<MetadataReference> references;
    readonly CSharpCompilationOptions options;
    readonly Type globalsType;
    CSharpCompilation? previous;

    public ScriptSession(IEnumerable<string> referencePaths, IEnumerable<string> usings, Type globalsType)
    {
        references = referencePaths.Where(File.Exists)
            .Select(path => (MetadataReference)MetadataReference.CreateFromFile(path))
            .ToList();
        options = new CSharpCompilationOptions(
            OutputKind.DynamicallyLinkedLibrary,
            usings: usings,
            optimizationLevel: OptimizationLevel.Debug,
            allowUnsafe: true,
            concurrentBuild: false,
            nullableContextOptions: NullableContextOptions.Disable);
        this.globalsType = globalsType;
    }

    public ScriptSubmission Compile(string code)
    {
        var watch = Stopwatch.StartNew();
        string name = "BunnyConsole" + Interlocked.Increment(ref assemblies);
        CSharpCompilation compilation = Create(name, code);

        using var dll = new MemoryStream();
        var emitted = compilation.Emit(dll);
        if (!emitted.Success)
        {
            var failed = new ScriptSubmission { Milliseconds = watch.ElapsedMilliseconds };
            foreach (Diagnostic d in emitted.Diagnostics.Where(d => d.Severity == DiagnosticSeverity.Error).Take(MaxErrors))
                failed.Errors.Add(Format(d));
            return failed;
        }

        IMethodSymbol? entry = compilation.GetEntryPoint(CancellationToken.None);
        Volatile.Write(ref previous, compilation);
        return new ScriptSubmission
        {
            Assembly = entry == null ? null : dll.ToArray(),
            AssemblyName = name,
            EntryType = entry == null ? "" : FullMetadataName(entry.ContainingType),
            EntryMethod = entry?.MetadataName ?? "",
            HasResult = HasResult(compilation),
            Milliseconds = watch.ElapsedMilliseconds,
        };
    }

    public IReadOnlyList<string> Complete(string code, int cursor)
    {
        cursor = Math.Clamp(cursor, 0, code.Length);
        int start = cursor;
        while (start > 0 && IsIdentifierPart(code[start - 1])) start--;

        if (start < cursor && char.IsDigit(code[start])) return Array.Empty<string>();
        string prefix = code[start..cursor];
        bool member = start > 0 && code[start - 1] == '.';
        if (!member && prefix.Length == 0) return Array.Empty<string>();

        CSharpCompilation compilation = Create("BunnyConsoleComplete", code);
        SyntaxTree tree = compilation.SyntaxTrees[0];
        SyntaxNode root = tree.GetRoot();
        if (InLiteralOrComment(root, cursor - 1)) return Array.Empty<string>();
        SemanticModel model = compilation.GetSemanticModel(tree);

        IEnumerable<ISymbol> symbols;
        if (member)
        {
            ExpressionSyntax? left = LeftOfDot(root.FindToken(start - 1));
            if (left == null) return Array.Empty<string>();
            symbols = MembersOf(model, left, start);
        }
        else
        {
            symbols = model.LookupSymbols(start);
        }

        var found = new Dictionary<string, char>(StringComparer.Ordinal);
        foreach (ISymbol symbol in symbols)
        {
            string name = symbol.Name;
            if (!symbol.CanBeReferencedByName || found.ContainsKey(name)) continue;
            if (!name.StartsWith(prefix, StringComparison.OrdinalIgnoreCase) || Hidden(symbol)) continue;
            found[name] = Kind(symbol);
        }

        if (!member)
        {
            foreach (string word in Keywords)
            {
                if (word.StartsWith(prefix, StringComparison.Ordinal)) found.TryAdd(word, 'k');
            }
        }

        return found
            .OrderBy(pair => pair.Key.StartsWith(prefix, StringComparison.Ordinal) ? 0 : 1)
            .ThenBy(pair => pair.Key.Length)
            .ThenBy(pair => pair.Key, StringComparer.OrdinalIgnoreCase)
            .Take(MaxSuggestions)
            .Select(pair => pair.Value + pair.Key)
            .ToList();
    }

    CSharpCompilation Create(string name, string code)
    {
        SyntaxTree tree = CSharpSyntaxTree.ParseText(code, ParseOptions, SourcePath);
        if (tree.GetRoot() is CompilationUnitSyntax { Usings.Count: > 0, Members.Count: 0 })
            tree = CSharpSyntaxTree.ParseText(code + "\n;", ParseOptions, SourcePath);

        return CSharpCompilation.CreateScriptCompilation(
            name,
            tree,
            references,
            options,
            Volatile.Read(ref previous),
            typeof(object),
            globalsType);
    }

    static bool HasResult(CSharpCompilation compilation)
    {
        SyntaxTree tree = compilation.SyntaxTrees[0];
        if (tree.GetRoot() is not CompilationUnitSyntax { Members: [.., GlobalStatementSyntax last] }) return false;
        if (last.Statement is not ExpressionStatementSyntax { SemicolonToken.IsMissing: true } statement) return false;

        ITypeSymbol? type = compilation.GetSemanticModel(tree).GetTypeInfo(statement.Expression).Type;
        return type != null && type.SpecialType != SpecialType.System_Void;
    }

    static IEnumerable<ISymbol> MembersOf(SemanticModel model, ExpressionSyntax left, int position)
    {
        SymbolInfo info = model.GetSymbolInfo(left);
        ISymbol? symbol = info.Symbol ?? info.CandidateSymbols.FirstOrDefault();
        if (symbol is INamespaceSymbol space) return model.LookupNamespacesAndTypes(position, space);
        if (symbol is INamedTypeSymbol type) return model.LookupStaticMembers(position, type);

        ITypeSymbol? instance = model.GetTypeInfo(left).Type;
        if (instance == null || instance.TypeKind == TypeKind.Error) return Array.Empty<ISymbol>();
        return model.LookupSymbols(position, instance, includeReducedExtensionMethods: true).Where(s => !s.IsStatic);
    }

    static ExpressionSyntax? LeftOfDot(SyntaxToken dot) => dot.Parent switch
    {
        MemberAccessExpressionSyntax access => access.Expression,
        QualifiedNameSyntax name => name.Left,
        MemberBindingExpressionSyntax binding => binding.FirstAncestorOrSelf<ConditionalAccessExpressionSyntax>()?.Expression,
        _ => null,
    };

    static bool InLiteralOrComment(SyntaxNode root, int position)
    {
        if (position < 0) return false;
        SyntaxTrivia trivia = root.FindTrivia(position);
        if (trivia.IsKind(SyntaxKind.SingleLineCommentTrivia) || trivia.IsKind(SyntaxKind.MultiLineCommentTrivia)) return true;

        SyntaxToken token = root.FindToken(position);
        if (!token.Span.Contains(position)) return false;
        return token.Kind() is SyntaxKind.StringLiteralToken or SyntaxKind.CharacterLiteralToken
            or SyntaxKind.InterpolatedStringTextToken or SyntaxKind.SingleLineRawStringLiteralToken
            or SyntaxKind.MultiLineRawStringLiteralToken or SyntaxKind.NumericLiteralToken;
    }

    static bool Hidden(ISymbol symbol)
    {
        if (symbol.IsImplicitlyDeclared || symbol.Name.StartsWith("__", StringComparison.Ordinal)) return true;
        foreach (AttributeData attribute in symbol.GetAttributes())
        {
            if (attribute.AttributeClass?.Name != nameof(EditorBrowsableAttribute)) continue;
            if (attribute.ConstructorArguments is [{ Value: int state }] && state == (int)EditorBrowsableState.Never) return true;
        }
        return false;
    }

    static char Kind(ISymbol symbol) => symbol switch
    {
        IMethodSymbol => 'm',
        IPropertySymbol => 'p',
        IFieldSymbol => 'f',
        IEventSymbol => 'e',
        ILocalSymbol or IParameterSymbol or IRangeVariableSymbol => 'l',
        INamespaceSymbol => 'n',
        ITypeSymbol => 't',
        _ => 'o',
    };

    static bool IsIdentifierPart(char c) => char.IsLetterOrDigit(c) || c == '_';

    static string FullMetadataName(INamedTypeSymbol type) =>
        type.ContainingNamespace is { IsGlobalNamespace: false } space
            ? space.ToDisplayString() + "." + type.MetadataName
            : type.MetadataName;

    static string Format(Diagnostic d)
    {
        FileLinePositionSpan span = d.Location.GetMappedLineSpan();
        string where = d.Location.IsInSource && span.Path == SourcePath
            ? $"({span.StartLinePosition.Line + 1},{span.StartLinePosition.Character + 1}): "
            : "";
        return $"{where}{d.Id}: {d.GetMessage(System.Globalization.CultureInfo.InvariantCulture)}";
    }
}
