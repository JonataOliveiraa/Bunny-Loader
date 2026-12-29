using System.Reflection;
using System.Reflection.Metadata;

namespace AbiCheck;

sealed class TypeEntry
{
    public required string Name { get; init; }

    public required TypeDefinitionHandle Handle { get; init; }

    public required string Access { get; init; }

    public required bool Visible { get; init; }

    public Dictionary<string, Member>? Members { get; set; }

    public Dictionary<string, List<Member>>? Named { get; set; }

    public TypeEntry? Base { get; set; }

    public string? ExternalBase { get; set; }

    public bool BaseResolved { get; set; }
}

readonly record struct Lookup(Member? Member, TypeEntry? Owner, string? ExternalBase);

sealed class Surface
{
    readonly MetadataReader reader;
    readonly SignatureFormatter formatter = new();
    readonly Dictionary<string, TypeEntry> types = new(StringComparer.Ordinal);
    readonly Dictionary<TypeDefinitionHandle, TypeEntry> byHandle = [];
    readonly Dictionary<string, string> forwarded = new(StringComparer.Ordinal);

    public AssemblyImage Image { get; }

    public IEnumerable<TypeEntry> Types => types.Values;

    public Surface(AssemblyImage image)
    {
        Image = image;
        reader = image.Reader;

        foreach (TypeDefinitionHandle handle in reader.TypeDefinitions) Add(handle);

        foreach (ExportedTypeHandle handle in reader.ExportedTypes)
        {
            ExportedType exported = reader.GetExportedType(handle);
            EntityHandle target = exported.Implementation;

            while (target.Kind == HandleKind.ExportedType) target = reader.GetExportedType((ExportedTypeHandle)target).Implementation;

            if (target.Kind == HandleKind.AssemblyReference) forwarded[TypeNames.Of(reader, handle)] = reader.GetString(reader.GetAssemblyReference((AssemblyReferenceHandle)target).Name);
        }
    }

    public TypeEntry? FindType(string name) => types.GetValueOrDefault(name);

    public string? ForwardedTo(string name) => forwarded.GetValueOrDefault(name);

    public Dictionary<string, Member> MembersOf(TypeEntry type)
    {
        if (type.Members != null) return type.Members;

        var members = new Dictionary<string, Member>(StringComparer.Ordinal);
        var named = new Dictionary<string, List<Member>>(StringComparer.Ordinal);
        TypeDefinition definition = reader.GetTypeDefinition(type.Handle);

        foreach (MethodDefinitionHandle handle in definition.GetMethods())
        {
            MethodDefinition method = reader.GetMethodDefinition(handle);
            MethodSignature<string> signature = method.DecodeSignature(formatter, null);
            MethodAttributes attributes = method.Attributes;

            Store(members, named, new Member
            {
                Kind = MemberKind.Method,
                Name = reader.GetString(method.Name),
                Header = SignatureFormatter.Header(signature.Header),
                Type = signature.ReturnType,
                Parameters = SignatureFormatter.Parameters(signature),
                IsStatic = (attributes & MethodAttributes.Static) != 0,
                Access = AccessOf((int)(attributes & MethodAttributes.MemberAccessMask)),
                IsOverride = (attributes & MethodAttributes.Virtual) != 0 && (attributes & MethodAttributes.NewSlot) == 0,
            });
        }

        foreach (FieldDefinitionHandle handle in definition.GetFields())
        {
            FieldDefinition field = reader.GetFieldDefinition(handle);
            FieldAttributes attributes = field.Attributes;

            Store(members, named, new Member
            {
                Kind = MemberKind.Field,
                Name = reader.GetString(field.Name),
                Header = "",
                Type = field.DecodeSignature(formatter, null),
                Parameters = "",
                IsStatic = (attributes & FieldAttributes.Static) != 0,
                Access = AccessOf((int)(attributes & FieldAttributes.FieldAccessMask)),
                IsLiteral = (attributes & FieldAttributes.Literal) != 0,
            });
        }

        type.Named = named;
        return type.Members = members;
    }

    public TypeEntry? BaseOf(TypeEntry type)
    {
        if (type.BaseResolved) return type.Base;

        type.BaseResolved = true;
        EntityHandle handle = reader.GetTypeDefinition(type.Handle).BaseType;

        if (handle.Kind == HandleKind.TypeSpecification)
        {
            EntityHandle generic = TypeNames.GenericDefinitionOf(reader, (TypeSpecificationHandle)handle);
            if (generic.IsNil) return null;
            handle = generic;
        }

        switch (handle.Kind)
        {
            case HandleKind.TypeDefinition:
                type.Base = byHandle.GetValueOrDefault((TypeDefinitionHandle)handle);
                break;

            case HandleKind.TypeReference:
                type.ExternalBase = TypeNames.Of(reader, (TypeReferenceHandle)handle);
                break;
        }

        return type.Base;
    }

    public Lookup Find(TypeEntry type, string key, bool inherit)
    {
        for (TypeEntry? current = type; current != null; current = BaseOf(current))
        {
            if (MembersOf(current).TryGetValue(key, out Member? member)) return new Lookup(member, current, null);
            if (!inherit) return default;
            if (BaseOf(current) == null) return new Lookup(null, null, current.ExternalBase);
        }

        return default;
    }

    public IEnumerable<(Member Member, TypeEntry Owner)> Named(TypeEntry type, string name)
    {
        for (TypeEntry? current = type; current != null; current = BaseOf(current))
        {
            MembersOf(current);

            if (current.Named!.TryGetValue(name, out List<Member>? members))
            {
                foreach (Member member in members) yield return (member, current);
            }
        }
    }

    void Add(TypeDefinitionHandle handle)
    {
        if (byHandle.ContainsKey(handle)) return;

        TypeDefinition definition = reader.GetTypeDefinition(handle);
        TypeDefinitionHandle outer = definition.GetDeclaringType();
        bool outerVisible = true;

        if (!outer.IsNil)
        {
            Add(outer);
            outerVisible = byHandle[outer].Visible;
        }

        string access = AccessOf(definition.Attributes & TypeAttributes.VisibilityMask);
        var entry = new TypeEntry
        {
            Name = TypeNames.Of(reader, handle),
            Handle = handle,
            Access = access,
            Visible = outerVisible && access is "public" or "protected" or "protected internal",
        };

        byHandle[handle] = entry;
        types.TryAdd(entry.Name, entry);
    }

    static void Store(Dictionary<string, Member> members, Dictionary<string, List<Member>> named, Member member)
    {
        if (!members.TryGetValue(member.Key, out Member? existing) || (!existing.Visible && member.Visible)) members[member.Key] = member;

        if (!named.TryGetValue(member.Name, out List<Member>? list)) named[member.Name] = list = [];
        list.Add(member);
    }

    static string AccessOf(int access) => access switch
    {
        6 => "public",
        4 => "protected",
        5 => "protected internal",
        3 => "internal",
        2 => "private protected",
        1 => "private",
        _ => "privatescope",
    };

    static string AccessOf(TypeAttributes visibility) => visibility switch
    {
        TypeAttributes.Public or TypeAttributes.NestedPublic => "public",
        TypeAttributes.NestedFamily => "protected",
        TypeAttributes.NestedFamORAssem => "protected internal",
        TypeAttributes.NotPublic or TypeAttributes.NestedAssembly => "internal",
        TypeAttributes.NestedFamANDAssem => "private protected",
        _ => "private",
    };
}
