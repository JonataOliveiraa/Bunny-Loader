using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Text;

namespace ProxyGen;

static class Program
{
    const string RT = TypeMap.RT;
    static readonly BindingFlags All = BindingFlags.Public | BindingFlags.NonPublic | BindingFlags.Instance |
                                       BindingFlags.Static | BindingFlags.DeclaredOnly;

    static Assembly gameAssembly = null!;
    static Func<string, Type?> resolveType = _ => null;

    static int Main(string[] args)
    {
        if (args.Length == 2 && args[0] == "--binary-compat") return BinaryCompat.Patch(args[1]);

        string? dummy = null, outDir = null;
        var typesFiles = new List<string>();
        for (int i = 0; i + 1 < args.Length; i += 2)
        {
            switch (args[i])
            {
                case "--dummy": dummy = args[i + 1]; break;
                case "--types": typesFiles.Add(args[i + 1]); break;
                case "--out": outDir = args[i + 1]; break;
                case "--generics": Generics.Load(args[i + 1]); break;
            }
        }
        if (dummy == null || typesFiles.Count == 0 || outDir == null)
        {
            Console.Error.WriteLine("usage: ProxyGen --dummy <DummyDll> --types <types.txt> [--types <more.txt>...] --out <dir>");
            return 2;
        }
        if (!File.Exists(Path.Combine(dummy, "Assembly-CSharp.dll")))
        {
            Console.Error.WriteLine($"ProxyGen: {dummy}/Assembly-CSharp.dll not found (run tools/dump.sh, which writes local/refs)");
            return 3;
        }

        var resolver = new NameResolver(dummy);
        using var mlc = new MetadataLoadContext(resolver, "mscorlib");
        gameAssembly = mlc.LoadFromAssemblyPath(Path.GetFullPath(Path.Combine(dummy, "Assembly-CSharp.dll")));
        Type[] types;
        try { types = gameAssembly.GetTypes(); }
        catch (ReflectionTypeLoadException e) { types = e.Types.Where(t => t != null).ToArray()!; }
        var byName = new Dictionary<string, Type>();
        foreach (Type t in types) byName[TypeMap.Key(t)] = t;
        resolveType = full => full.StartsWith("System.", StringComparison.Ordinal) && mlc.CoreAssembly?.GetType(full) is Type core
            ? core
            : byName.TryGetValue(full, out Type? game) ? game : null;

        var listed = new List<Type>();
        var missing = new List<string>();
        bool everyType = false;
        foreach (string raw in typesFiles.SelectMany(File.ReadAllLines))
        {
            string line = raw.Split('#')[0].Trim();
            if (line.Length == 0) continue;
            if (line == "*")
            {
                everyType = true;
                continue;
            }
            if (line.StartsWith('-'))
            {
                TypeMap.Excluded.Add(line[1..].Replace('/', '+'));
                continue;
            }
            if (line.StartsWith('='))
            {
                string[] parts = line[1..].Split(' ', StringSplitOptions.RemoveEmptyEntries);
                int dot = parts[0].LastIndexOf('.');
                string owner = parts[0][..dot];
                if (!ExtraEnumValues.TryGetValue(owner, out List<(string Name, string Value)>? values)) ExtraEnumValues[owner] = values = new List<(string Name, string Value)>();
                values.Add((parts[0][(dot + 1)..], parts[1]));
                continue;
            }
            if (line.StartsWith('!'))
            {
                int paren = line.IndexOf('(');
                int dot = line.LastIndexOf('.', paren < 0 ? line.Length - 1 : paren);
                string owner = line[1..dot];
                if (!HandWritten.TryGetValue(owner, out HashSet<string>? names)) HandWritten[owner] = names = new HashSet<string>();
                names.Add(line[(dot + 1)..]);
                continue;
            }
            Type? t = Lookup(byName, line);
            if (t == null)
            {
                missing.Add($"{line}: not found in Assembly-CSharp");
                continue;
            }
            if (t.IsGenericTypeDefinition)
            {
                missing.Add($"{line}: generic types are not generated yet");
                continue;
            }
            if (!listed.Contains(t)) listed.Add(t);
        }
        if (everyType)
            foreach (Type a in types.OrderBy(TypeMap.Key, StringComparer.Ordinal))
                if (EveryType(a) && !listed.Contains(a)) listed.Add(a);
        listed.RemoveAll(TypeMap.IsExcluded);
        foreach (string m in missing) Console.WriteLine($"ProxyGen: skipped type {m}");
        if (listed.Count == 0)
        {
            Console.Error.WriteLine($"ProxyGen: none of the listed types is in {dummy}/Assembly-CSharp.dll (run tools/dump.sh again)");
            return 4;
        }

        var map = new TypeMap(listed.Select(TypeMap.Key).ToHashSet(), t => t.Assembly == gameAssembly);
        foreach (Type t in listed) map.RegisterFull(t);
        var emitter = new Emitter(map);

        var plans = new Dictionary<string, TypePlan>();
        var laidOut = new HashSet<string>();
        bool grew = true;
        while (grew)
        {
            grew = false;
            foreach (var (key, (type, mode)) in map.Generated.ToList())
            {
                if (type.IsValueType && !type.IsEnum && laidOut.Add(key))
                {
                    map.Layout(type);
                    grew = true;
                }
                if (mode != GenMode.Full || plans.ContainsKey(key)) continue;
                TypePlan plan = plans[key] = BuildPlan(type, map, emitter);
                foreach (MethodModel m in plan.Methods.Concat(plan.Ctors).Concat(plan.Generics.SelectMany(g => g.Instances).Select(i => i.Closed)))
                    emitter.ResolveDelegates(m);
                grew = true;
            }
        }
        foreach (var (key, plan) in plans) Prune(map.Generated[key].Type, plan, map, emitter);

        Directory.CreateDirectory(outDir);
        foreach (string old in Directory.GetFiles(outDir, "*.g.cs")) File.Delete(old);
        var outer = map.Generated.Values.Select(v => TypeMap.Outermost(v.Type)).Distinct().ToList();
        var layoutChecks = new List<string>();
        int files = 0;
        foreach (Type top in outer.OrderBy(t => t.FullName, StringComparer.Ordinal))
        {
            var sb = new StringBuilder();
            sb.Append("// <auto-generated> ProxyGen: nao editar. </auto-generated>\n");
            sb.Append("#nullable enable\n#pragma warning disable CS0108, CS0114, CS0169, CS0414, CS0649, CS0660, CS0661, CS8981, CS1998\n");
            string ns = TypeMap.ProxyNamespace(top);
            if (ns.Length > 0) sb.Append($"namespace {ns}\n{{\n");
            var hooks = new StringBuilder();
            EmitType(sb, ns.Length > 0 ? "    " : "", top, map, plans, emitter, hooks, layoutChecks);
            sb.Append(hooks);
            if (ns.Length > 0) sb.Append("}\n");
            string file = (ns.Length > 0 ? ns + "." : "") + top.Name.Split('`')[0] + ".g.cs";
            File.WriteAllText(Path.Combine(outDir, file), sb.ToString());
            files++;
        }

        var support = new StringBuilder();
        support.Append("// <auto-generated> ProxyGen: nao editar. </auto-generated>\n#nullable enable\n");
        support.Append("namespace BunnyLoader.Generated\n{\n");
        foreach (int size in emitter.RetBufSizes)
        {
            support.Append($"    [global::System.Runtime.InteropServices.StructLayout(global::System.Runtime.InteropServices.LayoutKind.Sequential, Size = {size})]\n");
            support.Append($"    public struct RetBuf{size} {{ long _0; }}\n");
        }
        support.Append("    public static class StructLayouts\n    {\n");
        support.Append("        public static readonly (global::BunnyLoader.Interop.GameClass Class, int Size)[] All =\n        {\n");
        foreach (string c in layoutChecks) support.Append("            ").Append(c).Append(",\n");
        support.Append("        };\n    }\n}\n");
        File.WriteAllText(Path.Combine(outDir, "BunnyLoader.Generated.g.cs"), support.ToString());
        File.WriteAllText(Path.Combine(outDir, "GameDelegates.g.cs"),
            "// <auto-generated> ProxyGen: nao editar. </auto-generated>\n#nullable enable\n#pragma warning disable CS8981\nnamespace BunnyLoader.Interop.Delegates\n{\n" + emitter.Bridges + "}\n");

        File.WriteAllLines(Path.Combine(outDir, "skipped.txt"), missing.Select(m => "type " + m).Concat(emitter.Skipped));
        Console.WriteLine($"ProxyGen: {map.Generated.Count} types ({plans.Count} full) in {files} files; " +
                          $"{emitter.Methods} methods, {emitter.Hooks} hooks, {emitter.Fields} fields, {emitter.Properties} properties, {emitter.Events} events, {emitter.Overloads} delegate overloads; " +
                          $"{missing.Count} types and {emitter.Skipped.Count} members skipped (skipped.txt)");
        return 0;
    }

    static bool EveryType(Type t) =>
        !t.IsNested && !t.IsInterface && !t.IsGenericTypeDefinition && TypeMap.ValidName(t.Name) &&
        t.BaseType?.FullName != "System.MulticastDelegate";

    static Type? Lookup(Dictionary<string, Type> byName, string line)
    {
        string key = line.Replace('/', '+');
        if (byName.TryGetValue(key, out Type? t)) return t;
        for (int dot = key.LastIndexOf('.'); dot > 0; dot = key.LastIndexOf('.', dot - 1))
        {
            string nested = key[..dot] + "+" + key[(dot + 1)..].Replace('.', '+');
            if (byName.TryGetValue(nested, out t)) return t;
        }
        return null;
    }

    sealed class NameResolver : MetadataAssemblyResolver
    {
        readonly string dir;

        public NameResolver(string dir) => this.dir = dir;

        public override Assembly? Resolve(MetadataLoadContext context, AssemblyName name)
        {
            string path = Path.GetFullPath(Path.Combine(dir, name.Name + ".dll"));
            return File.Exists(path) ? context.LoadFromAssemblyPath(path) : null;
        }
    }

    sealed class FieldModel
    {
        public FieldInfo Field = null!;
        public string Name = "";
        public TypeUse Use = null!;
        public bool IsStatic, IsConst;
    }

    sealed class PropModel
    {
        public string Name = "";
        public bool IsStatic;
        public TypeUse Use = null!;
        public MethodModel? Get, Set;
        public bool HoldsReference;
    }

    sealed class TypePlan
    {
        public List<FieldModel> Fields = new();
        public List<PropModel> Props = new();
        public List<MethodModel> Methods = new();
        public List<MethodModel> Ctors = new();
        public List<(MethodModel Model, string Event)> Hooks = new();
        public List<EventModel> Events = new();
        public List<GenericModel> Generics = new();
    }

    sealed class EventModel
    {
        public string Name = "", Key = "";
        public bool IsStatic;
        public MethodModel Add = null!, Remove = null!, Invoke = null!;
        public Type Delegate = null!;
    }

    static IEnumerable<Type> SelfAndAncestors(Type t, TypeMap map)
    {
        yield return t;
        if (t.IsValueType) yield break;
        for (Type? b = t.BaseType; b != null && map.IsGame(b) && !b.IsGenericType; b = b.BaseType) yield return b;
    }

    static TypePlan BuildPlan(Type t, TypeMap map, Emitter emitter)
    {
        var plan = new TypePlan();
        bool isStatic = t.IsAbstract && t.IsSealed;
        var used = new HashSet<string>(Reserved(t));

        string Claim(string name)
        {
            string id = TypeMap.Ident(name);
            while (!used.Add(id)) id += "_";
            return id;
        }

        if (!t.IsValueType && !t.IsInterface)
        {
            foreach (EventInfo e in t.GetEvents(All | BindingFlags.DeclaredOnly))
            {
                if (!TypeMap.ValidName(e.Name) || e.EventHandlerType is not Type handler) continue;
                MethodInfo? add = e.GetAddMethod(true), remove = e.GetRemoveMethod(true);
                if (add == null || remove == null || add.IsStatic != remove.IsStatic || (isStatic && !add.IsStatic)) continue;
                MethodInfo? invoke = handler.GetMethod("Invoke");
                MethodModel? am = emitter.Model(add, t, false), rm = emitter.Model(remove, t, false);
                MethodModel? im = invoke != null ? emitter.Model(invoke, handler, true) : null;
                if (am == null || rm == null || im == null || am.Params.Count != 1 || rm.Params.Count != 1) continue;
                if (Emitter.ManagedDelegate(im) == null)
                {
                    emitter.Skip(t, e.Name, $"event: {TypeMap.DumpName(handler)} has no managed delegate mapping");
                    continue;
                }
                plan.Events.Add(new EventModel
                {
                    Name = Claim(e.Name), Key = $"{t.FullName}.{e.Name}", IsStatic = add.IsStatic,
                    Add = am, Remove = rm, Invoke = im, Delegate = handler,
                });
            }
        }

        var seenFields = new HashSet<string>();
        foreach (Type owner in SelfAndAncestors(t, map))
        {
            foreach (FieldInfo f in owner.GetFields(All))
            {
                if (!TypeMap.ValidName(f.Name) || !seenFields.Add(f.Name)) continue;
                bool own = owner == t;
                if ((f.IsStatic || f.IsLiteral) && !own) continue;
                if (t.IsValueType && !f.IsStatic && !f.IsLiteral) continue;
                if (isStatic && !f.IsStatic && !f.IsLiteral) continue;
                TypeUse? use = map.Map(f.FieldType, true);
                if (use == null || use.Abi == AbiClass.Void)
                {
                    emitter.Skip(owner, f.Name, $"field type {TypeMap.DumpName(f.FieldType)} has no C# mapping");
                    continue;
                }
                if (f.IsLiteral)
                {
                    object? v;
                    try { v = f.GetRawConstantValue(); }
                    catch { continue; }
                    if (v == null || Emitter.Literal(v) == null) continue;
                }
                plan.Fields.Add(new FieldModel
                {
                    Field = f, Name = Claim(f.Name), IsStatic = f.IsStatic, IsConst = f.IsLiteral,
                    Use = (f.FieldType.FullName == "System.String" || map.AssetOf(f.FieldType) != null) && !f.IsLiteral ? map.Map(f.FieldType, false)! : use,
                });
            }
        }

        var accessors = new HashSet<MethodInfo>();
        var seenProps = new HashSet<string>();
        foreach (Type owner in SelfAndAncestors(t, map))
        {
            foreach (PropertyInfo p in owner.GetProperties(All))
            {
                if (!TypeMap.ValidName(p.Name) || p.GetIndexParameters().Length > 0) continue;
                MethodInfo? g = p.GetGetMethod(true), s = p.GetSetMethod(true);
                bool st = (g ?? s)!.IsStatic;
                if (st && owner != t) continue;
                if (isStatic && !st) continue;
                if (!seenProps.Add(p.Name)) continue;
                if (g != null) accessors.Add(g);
                if (s != null) accessors.Add(s);
                MethodModel? gm = g != null && (!g.IsAbstract || t.IsInterface) ? emitter.Model(g, t, false) : null;
                MethodModel? sm = s != null && (!s.IsAbstract || t.IsInterface) ? emitter.Model(s, t, false) : null;
                if (gm != null && gm.Plan.Ret.ByRef) gm = null;
                if (gm == null && sm == null) continue;
                TypeUse use = gm != null ? gm.Plan.Ret.Use : sm!.Params[0].Use;
                bool reference = !p.PropertyType.IsValueType && !p.PropertyType.IsPointer && !use.IsString && !use.Converted;
                plan.Props.Add(new PropModel { Name = Claim(p.Name), IsStatic = st, Use = use, Get = gm, Set = sm, HoldsReference = reference });
            }
        }

        var groups = new Dictionary<string, string>();
        var seenSigs = new HashSet<string>();
        foreach (Type owner in SelfAndAncestors(t, map))
        {
            foreach (MethodInfo m in owner.GetMethods(All))
            {
                if (accessors.Contains(m) || m.IsSpecialName && !m.Name.StartsWith("get_") && !m.Name.StartsWith("set_")) continue;
                if (m.IsSpecialName) continue;
                if (m.IsStatic && owner != t) continue;
                if (isStatic && !m.IsStatic) continue;
                if (m.IsGenericMethodDefinition)
                {
                    bool hand = HandWritten.TryGetValue(t.FullName ?? t.Name, out HashSet<string>? names) && names.Contains(m.Name + "<>");
                    GenericModel? g = Generics.Build(m, t, emitter, map, resolveType, hand);
                    if (g == null || !seenSigs.Add(g.Key)) continue;
                    if (!groups.TryGetValue(m.Name, out string? gname))
                    {
                        gname = Claim(m.Name);
                        groups[m.Name] = gname;
                    }
                    g.Name = gname;
                    plan.Generics.Add(g);
                    continue;
                }
                MethodModel? model = emitter.Model(m, t, false);
                if (model == null) continue;
                string key = m.Name + "(" + string.Join(",", model.Params.Select(a => a.Mode + " " + a.Use.Cs)) + ")";
                if (!seenSigs.Add(key)) continue;

                string signature = m.Name + "(" + string.Join(",", m.GetParameters().Select(a => a.ParameterType.Name)) + ")";
                bool handOverload = HandWritten.TryGetValue(t.FullName ?? t.Name, out HashSet<string>? overloads) && overloads.Contains(signature);
                string group = handOverload ? m.Name + "()" : m.Name;

                if (!groups.TryGetValue(group, out string? name))
                {
                    name = Claim(handOverload ? m.Name + "_" : m.Name);
                    groups[group] = name;
                }
                model.Name = name;
                plan.Methods.Add(model);
            }
        }

        if (!isStatic && !t.IsAbstract && !t.IsInterface)
        {
            var seenCtors = new HashSet<string>();
            foreach (ConstructorInfo c in t.GetConstructors(BindingFlags.Public | BindingFlags.NonPublic | BindingFlags.Instance | BindingFlags.DeclaredOnly))
            {
                MethodModel? model = emitter.Model(c, t, false);
                if (model == null) continue;
                if (!seenCtors.Add(string.Join(",", model.Params.Select(a => a.Mode + " " + a.Use.Cs)))) continue;
                model.Name = "New";
                plan.Ctors.Add(model);
            }
        }

        var hookable = new List<MethodModel>();
        foreach (MethodInfo m in t.GetMethods(All))
        {
            if (m.IsAbstract || !TypeMap.ValidName(m.Name)) continue;
            if (m.IsSpecialName && !m.Name.StartsWith("get_") && !m.Name.StartsWith("set_")) continue;
            if (t.IsInterface) continue;
            MethodModel? model = emitter.Model(m, t, true);
            if (model != null) hookable.Add(model);
        }
        var byName = hookable.GroupBy(h => h.Method.Name).ToDictionary(g => g.Key, g => g.Count());
        var events = new HashSet<string>();
        foreach (MethodModel h in hookable)
        {
            string ev = byName[h.Method.Name] == 1 ? h.Method.Name : h.Method.Name + "_" + string.Join("_", h.Params.Select(Token));
            if (h.Params.Count == 0 && byName[h.Method.Name] > 1) ev = h.Method.Name;
            string id = TypeMap.Ident(ev);
            while (!events.Add(id)) id += "_";
            plan.Hooks.Add((h, id));
        }
        return plan;
    }

    static string? MissingIn(MethodModel m, TypeMap map)
    {
        foreach (TypeUse use in m.Params.Select(a => a.Use).Prepend(m.Plan.Ret.Use))
            if (map.Missing(use) is Type t) return TypeMap.DumpName(t);
        return null;
    }

    static void Prune(Type t, TypePlan plan, TypeMap map, Emitter emitter)
    {
        string Reason(string type) => $"type {type} is not generated";
        plan.Events.RemoveAll(e =>
        {
            string? missing = MissingIn(e.Add, map) ?? MissingIn(e.Remove, map) ?? MissingIn(e.Invoke, map);
            if (missing == null) return false;
            emitter.Skip(t, e.Name, Reason(missing));
            return true;
        });
        plan.Fields.RemoveAll(f =>
        {
            if (map.Missing(f.Use) is not Type missing) return false;
            emitter.Skip(t, f.Field.Name, Reason(TypeMap.DumpName(missing)));
            return true;
        });
        plan.Props.RemoveAll(p =>
        {
            string? missing = null;
            if (p.Get != null && MissingIn(p.Get, map) is string g) { missing = g; p.Get = null; }
            if (p.Set != null && MissingIn(p.Set, map) is string s) { missing ??= s; p.Set = null; }
            if (p.Get == null && p.Set == null)
            {
                emitter.Skip(t, p.Name, Reason(missing ?? "?"));
                return true;
            }
            p.Use = p.Get != null ? p.Get.Plan.Ret.Use : p.Set!.Params[0].Use;
            return false;
        });
        bool Drop(MethodModel m, string what)
        {
            if (MissingIn(m, map) is not string missing) return false;
            emitter.Skip(t, what, Reason(missing));
            return true;
        }
        plan.Methods.RemoveAll(m => Drop(m, m.Method.Name));
        plan.Ctors.RemoveAll(m => Drop(m, ".ctor"));
        plan.Hooks.RemoveAll(h => Drop(h.Model, "On_" + h.Event));
        plan.Generics.RemoveAll(g =>
        {
            g.Instances.RemoveAll(i => Drop(i.Closed, g.Definition.Name + "<>"));
            if (g.Instances.Count > 0) return false;
            emitter.Skip(t, g.Definition.Name + "<>", "generic method: no instance left after pruning");
            return true;
        });
    }

    static string Token(ArgPlan a)
    {
        string mod = a.Mode switch { ArgMode.Ref => "ref", ArgMode.Out => "out", ArgMode.In => "in", _ => "" };
        string s = a.Use.Sig;
        s = s.Replace("[]", "Array").Replace("[,]", "Array2D");
        int lt = s.IndexOf('<');
        if (lt >= 0) s = s[..lt];
        s = s.Split('.').Last();
        return mod + new string(s.Where(c => char.IsLetterOrDigit(c) || c == '_').ToArray());
    }

    static readonly Dictionary<string, HashSet<string>> HandWritten = new();

    static readonly Dictionary<string, List<(string Name, string Value)>> ExtraEnumValues = new();

    static IEnumerable<string> Reserved(Type t)
    {
        yield return TypeMap.Ident(t.Name);
        if (HandWritten.TryGetValue(t.FullName ?? t.Name, out HashSet<string>? hand))
            foreach (string name in hand) yield return name;
        foreach (string r in new[] { "Pointer", "IsNull", "Class", "New", "Equals", "GetHashCode", "ToString", "GetType", "From", "Is", "Finalize", "MemberwiseClone" })
            yield return r;
        foreach (Type n in t.GetNestedTypes(BindingFlags.Public | BindingFlags.NonPublic)) yield return TypeMap.Ident(n.Name);
    }

    static readonly HashSet<string> PrimitiveKeywords = new(StringComparer.Ordinal)
    {
        "bool", "byte", "sbyte", "char", "short", "ushort", "int", "uint", "long", "ulong", "float", "double", "nint", "nuint",
    };

    static void EmitValueEquality(StringBuilder sb, string ind, string self, List<(string Id, string Cs, bool Plain)> fields)
    {
        string Same(string id, string cs, bool plain) =>
            plain ? $"this.{id} == other.{id}" : $"global::System.Collections.Generic.EqualityComparer<{cs}>.Default.Equals(this.{id}, other.{id})";

        string body = fields.Count == 0 ? "true" : string.Join(" && ", fields.Select(f => Same(f.Id, f.Cs, f.Plain)));
        sb.Append(ind).Append($"public readonly bool Equals({self} other) => {body};\n");
        sb.Append(ind).Append($"public override readonly bool Equals(object? obj) => obj is {self} other && Equals(other);\n");

        string Hash(string id, string cs, bool plain) =>
            !plain || PrimitiveKeywords.Contains(cs) ? $"this.{id}.GetHashCode()" : $"((long)this.{id}).GetHashCode()";

        var hashed = fields.Where(f => !f.Cs.EndsWith('*')).ToList();
        if (hashed.Count == 0)
            sb.Append(ind).Append("public override readonly int GetHashCode() => 0;\n");
        else if (hashed.Count == 1)
            sb.Append(ind).Append($"public override readonly int GetHashCode() => {Hash(hashed[0].Id, hashed[0].Cs, hashed[0].Plain)};\n");
        else
        {
            sb.Append(ind).Append("public override readonly int GetHashCode()\n").Append(ind).Append("{\n");
            sb.Append(ind).Append($"    int hash = {Hash(hashed[0].Id, hashed[0].Cs, hashed[0].Plain)};\n");
            foreach (var f in hashed.Skip(1)) sb.Append(ind).Append($"    hash = unchecked(hash * 397) ^ {Hash(f.Id, f.Cs, f.Plain)};\n");
            sb.Append(ind).Append("    return hash;\n").Append(ind).Append("}\n");
        }

        sb.Append(ind).Append($"public static bool operator ==({self} a, {self} b) => a.Equals(b);\n");
        sb.Append(ind).Append($"public static bool operator !=({self} a, {self} b) => !a.Equals(b);\n");
    }

    static string ClassExpr(Type t) => TypeMap.ProxyName(t) + ".Class";

    internal static string NewClass(Type t)
    {
        Type top = TypeMap.Outermost(t);
        var path = new List<string>();
        for (Type? c = t; c != null && c != top; c = c.DeclaringType) path.Insert(0, c.Name);
        return $"new {RT}.GameClass(\"{top.Namespace ?? ""}\", \"{top.Name}\", \"{string.Join("/", path)}\")";
    }

    static void EmitType(StringBuilder sb, string ind, Type t, TypeMap map, Dictionary<string, TypePlan> plans,
                         Emitter emitter, StringBuilder hooks, List<string> layoutChecks)
    {
        string key = TypeMap.Key(t);
        if (!map.Generated.TryGetValue(key, out var entry)) return;
        GenMode mode = entry.Mode;
        string name = TypeMap.Ident(t.Name);
        string self = TypeMap.ProxyName(t);
        string i1 = ind + "    ";

        if (mode == GenMode.Enum)
        {
            TypeUse under = map.Map(t.GetEnumUnderlyingType(), true)!;
            sb.Append(ind).Append($"public enum {name} : {under.Cs}\n").Append(ind).Append("{\n");
            var names = new HashSet<string>();
            foreach (FieldInfo f in t.GetFields(BindingFlags.Public | BindingFlags.Static))
            {
                if (!f.IsLiteral || !TypeMap.ValidName(f.Name)) continue;
                object? v;
                try { v = f.GetRawConstantValue(); }
                catch { continue; }
                string? lit = v != null ? Emitter.Literal(Convert.ChangeType(v, Type.GetType("System." + t.GetEnumUnderlyingType().Name)!)) : null;
                string id = TypeMap.Ident(f.Name);
                if (lit == null || !names.Add(id)) continue;
                sb.Append(i1).Append($"{id} = unchecked(({under.Cs})({lit})),\n");
            }
            if (ExtraEnumValues.TryGetValue(t.FullName ?? t.Name, out List<(string Name, string Value)>? extra))
                foreach (var (extraName, extraValue) in extra)
                    if (names.Add(extraName))
                        sb.Append(i1).Append($"{extraName} = unchecked(({under.Cs})({extraValue})),\n");
            sb.Append(ind).Append("}\n");
            return;
        }

        bool isStruct = t.IsValueType;
        bool isStaticClass = t.IsAbstract && t.IsSealed && !isStruct;
        plans.TryGetValue(key, out TypePlan? plan);
        StructLayout? layout = isStruct ? map.Layout(t) : null;

        if (isStruct)
        {
            if (layout == null) return;
            sb.Append(ind).Append($"[global::System.Runtime.InteropServices.StructLayout(global::System.Runtime.InteropServices.LayoutKind.Explicit, Size = {layout.Size})]\n");
            bool valueEquality = !(HandWritten.TryGetValue(t.FullName ?? t.Name, out HashSet<string>? ownEquals) && ownEquals.Contains("Equals"));
            string equatable = valueEquality ? $" : global::System.IEquatable<{self}>" : "";
            sb.Append(ind).Append($"public unsafe partial struct {name}{equatable}\n").Append(ind).Append("{\n");
            sb.Append(i1).Append($"public static readonly {RT}.GameClass Class = {NewClass(t)};\n");
            var used = new HashSet<string>(Reserved(t));
            var compared = new List<(string Id, string Cs, bool Plain)>();
            foreach (var (f, offset, use) in layout.Fields)
            {
                if (map.Missing(use) is Type missing)
                {
                    emitter.Skip(t, f.Name, $"type {TypeMap.DumpName(missing)} is not generated");
                    continue;
                }
                string id = TypeMap.Ident(f.Name);
                if (!TypeMap.ValidName(f.Name)) id = $"__field{offset}";
                while (!used.Add(id)) id += "_";
                sb.Append(i1).Append($"[global::System.Runtime.InteropServices.FieldOffset({offset})] public {use.Cs} {id};\n");
                emitter.Fields++;
                Type ft = f.FieldType;
                compared.Add((id, use.Cs, ft.IsPrimitive || ft.IsEnum || ft.IsPointer || use.Cs.EndsWith('*')));
            }
            if (valueEquality) EmitValueEquality(sb, i1, self, compared);
            if (!t.IsGenericType) layoutChecks.Add($"({ClassExpr(t)}, {layout.Size})");
        }
        else if (isStaticClass)
        {
            sb.Append(ind).Append($"public static unsafe partial class {name}\n").Append(ind).Append("{\n");
            sb.Append(i1).Append($"public static readonly {RT}.GameClass Class = {NewClass(t)};\n");
        }
        else
        {
            sb.Append(ind).Append($"public readonly unsafe partial struct {name} : {RT}.IGameObject, global::System.IEquatable<{self}>\n");
            sb.Append(ind).Append("{\n");
            sb.Append(i1).Append($"public static readonly {RT}.GameClass Class = {NewClass(t)};\n");
            sb.Append(i1).Append("public readonly nint Pointer;\n");
            sb.Append(i1).Append($"public {name}(nint pointer) => Pointer = pointer;\n");
            sb.Append(i1).Append($"nint {RT}.IGameObject.Pointer => Pointer;\n");
            sb.Append(i1).Append("public bool IsNull => Pointer == 0;\n");
            sb.Append(i1).Append($"public bool Equals({self} other) => Pointer == other.Pointer;\n");
            sb.Append(i1).Append($"public override bool Equals(object? obj) => obj is {self} o && o.Pointer == Pointer;\n");
            sb.Append(i1).Append("public override int GetHashCode() => Pointer.GetHashCode();\n");
            sb.Append(i1).Append($"public static bool operator ==({self} a, {self} b) => a.Pointer == b.Pointer;\n");
            sb.Append(i1).Append($"public static bool operator !=({self} a, {self} b) => a.Pointer != b.Pointer;\n");
            if (!(HandWritten.TryGetValue(t.FullName ?? t.Name, out HashSet<string>? own) && own.Contains("ToString")))
                sb.Append(i1).Append($"public override string ToString() => new {RT}.GameObject(Pointer).ToString();\n");
            sb.Append(i1).Append($"public static implicit operator {RT}.GameObject({self} v) => new {RT}.GameObject(v.Pointer);\n");
            sb.Append(i1).Append($"public static {self} From({RT}.GameObject o) => new {self}(o.Pointer);\n");
            sb.Append(i1).Append($"public static bool Is({RT}.GameObject o) => {RT}.GameInterop.IsInstance(o.Pointer, Class);\n");
            for (Type? b = t.BaseType; b != null; b = b.BaseType)
            {
                if (!map.Generated.TryGetValue(TypeMap.Key(b), out var be) || be.Mode == GenMode.Enum) continue;
                string bn = TypeMap.ProxyName(b);
                sb.Append(i1).Append($"public static implicit operator {bn}({self} v) => new {bn}(v.Pointer);\n");
                sb.Append(i1).Append($"public static explicit operator {self}({bn} v) => new {self}(v.Pointer);\n");
            }
            foreach (Type it in t.GetInterfaces().OrderBy(x => x.FullName, StringComparer.Ordinal))
            {
                if (!map.Generated.TryGetValue(TypeMap.Key(it), out var ie) || ie.Mode == GenMode.Enum) continue;
                string iname = TypeMap.ProxyName(it);
                sb.Append(i1).Append($"public static implicit operator {iname}({self} v) => new {iname}(v.Pointer);\n");
                sb.Append(i1).Append($"public static explicit operator {self}({iname} v) => new {self}(v.Pointer);\n");
            }
        }

        if (plan != null) EmitMembers(sb, i1, t, plan, emitter);

        foreach (Type n in t.GetNestedTypes(BindingFlags.Public | BindingFlags.NonPublic).OrderBy(n => n.Name, StringComparer.Ordinal))
            EmitType(sb, i1, n, map, plans, emitter, hooks, layoutChecks);
        sb.Append(ind).Append("}\n");

        if (plan != null && plan.Hooks.Count > 0)
        {
            string hookClass = "On_" + string.Join("_", NestPath(t).Select(x => x.Name.Split('`')[0]));
            string hi = ind;
            hooks.Append(hi).Append($"public static unsafe partial class {hookClass}\n").Append(hi).Append("{\n");
            foreach (var (model, ev) in plan.Hooks)
                emitter.EmitHook(hooks, hi + "    ", model, ClassExpr(t), ev, $"{t.Name}.{model.Method.Name}");
            hooks.Append(hi).Append("}\n");
        }
    }

    static IEnumerable<Type> NestPath(Type t)
    {
        var list = new List<Type>();
        for (Type? c = t; c != null; c = c.IsNested ? c.DeclaringType : null) list.Insert(0, c);
        return list;
    }

    static void EmitMembers(StringBuilder sb, string ind, Type t, TypePlan plan, Emitter emitter)
    {
        string cls = ClassExpr(t);
        int n = 0;
        foreach (FieldModel f in plan.Fields)
        {
            emitter.Fields++;
            string id = f.Name;
            string fname = Emitter.Literal(f.Field.Name)!;
            if (f.IsConst)
            {
                object v = f.Field.GetRawConstantValue()!;
                string lit = Emitter.Literal(v)!;
                string cs = f.Use.Cs == $"{RT}.GameString" ? "string" : f.Use.Cs;
                sb.Append(ind).Append($"public const {cs} {id} = unchecked(({cs})({lit}));\n");
                continue;
            }
            if (f.IsStatic)
            {
                sb.Append(ind).Append($"static {RT}.StaticRef __s{n};\n");
                if (f.Field.GetCustomAttributesData().Any(a => a.AttributeType.FullName == "System.ThreadStaticAttribute"))
                {
                    string access = $"ref __s{n}, {cls}, {fname}";
                    bool raw = f.Use.IsString || f.Use.Converted;
                    string type = raw ? "nint" : f.Use.Cs;
                    string read = $"{RT}.GameInterop.ReadStatic<{type}>({access})";
                    string value = raw ? $"(nint)({f.Use.ToRaw("value")})" : "value";
                    string reference = !f.Field.FieldType.IsValueType && !f.Field.FieldType.IsPointer ? "true" : "false";
                    sb.Append(ind).Append($"public static {f.Use.Cs} {id}\n").Append(ind).Append("{\n");
                    sb.Append(ind).Append($"    get => {(raw ? f.Use.FromRaw(read) : read)};\n");
                    sb.Append(ind).Append($"    set => {RT}.GameInterop.WriteStatic<{type}>({access}, {value}, {reference});\n");
                    sb.Append(ind).Append("}\n");
                    n++;
                    continue;
                }
                string addr = $"{RT}.GameInterop.StaticAddress(ref __s{n}, {cls}, {fname})";
                if (f.Use.IsString || f.Use.Converted)
                {
                    sb.Append(ind).Append($"public static {f.Use.Cs} {id}\n").Append(ind).Append("{\n");
                    sb.Append(ind).Append($"    get => {f.Use.FromRaw($"*(nint*){addr}")};\n");
                    sb.Append(ind).Append($"    set => *(nint*){addr} = (nint)({f.Use.ToRaw("value")});\n");
                    sb.Append(ind).Append("}\n");
                }
                else
                {
                    sb.Append(ind).Append($"public static ref {f.Use.Cs} {id} => ref *({f.Use.Cs}*){addr};\n");
                }
                n++;
                continue;
            }
            sb.Append(ind).Append($"static int __f{n} = -1;\n");
            string at = $"(Pointer + {RT}.GameInterop.Offset(ref __f{n}, {cls}, {fname}))";
            if (f.Use.IsString || f.Use.Converted)
            {
                sb.Append(ind).Append($"public {f.Use.Cs} {id}\n").Append(ind).Append("{\n");
                sb.Append(ind).Append($"    get => {f.Use.FromRaw($"*(nint*){at}")};\n");
                sb.Append(ind).Append($"    set => *(nint*){at} = (nint)({f.Use.ToRaw("value")});\n");
                sb.Append(ind).Append("}\n");
            }
            else
            {
                sb.Append(ind).Append($"public ref {f.Use.Cs} {id} => ref *({f.Use.Cs}*){at};\n");
            }
            n++;
        }

        foreach (PropModel p in plan.Props)
        {
            emitter.Properties++;
            string st = p.IsStatic ? "static " : "";
            string getName = $"__get_{p.Name.TrimStart('@')}", setName = $"__set_{p.Name.TrimStart('@')}";
            if (p.Get != null) emitter.EmitMethod(sb, ind, p.Get, cls, getName, "private");
            if (p.Set != null) emitter.EmitMethod(sb, ind, p.Set, cls, setName, "private");
            string type = p.Use.Cs;
            if (p.Get != null && p.Set == null && p.HoldsReference)
            {
                sb.Append(ind).Append($"public {st}ref readonly {type} {p.Name} => ref {RT}.GameSlot<{type}>.Hold({getName}());\n");
                sb.Append(ind).Append("[global::System.ComponentModel.EditorBrowsable(global::System.ComponentModel.EditorBrowsableState.Never)]\n");
                sb.Append(ind).Append($"public {st}{type} {BinaryCompat.Prefix}get_{p.Name.TrimStart('@')}() => {getName}();\n");
                continue;
            }
            sb.Append(ind).Append($"public {st}{type} {p.Name}\n").Append(ind).Append("{\n");
            if (p.Get != null) sb.Append(ind).Append($"    get => {getName}();\n");
            if (p.Set != null) sb.Append(ind).Append($"    set => {setName}(value);\n");
            sb.Append(ind).Append("}\n");
        }

        foreach (MethodModel m in plan.Methods) emitter.EmitMethod(sb, ind, m, cls, m.Name);
        foreach (GenericModel g in plan.Generics) emitter.EmitGeneric(sb, ind, g, cls);
        foreach (EventModel e in plan.Events) emitter.EmitEvent(sb, ind, e.Name, e.Key, e.IsStatic, e.Add, e.Remove, e.Invoke, e.Delegate, cls);
        foreach (MethodModel m in plan.Ctors) emitter.EmitMethod(sb, ind, m, cls, "New");
    }
}
