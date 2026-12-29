using System.Reflection.Metadata;

namespace AbiCheck;

sealed class ModReport
{
    public required string Source { get; init; }

    public string? Skipped { get; set; }

    public int TypeReferences { get; set; }

    public int MemberReferences { get; set; }

    public List<Finding> Missing { get; } = [];

    public List<Finding> Unverified { get; } = [];
}

static class ModCheck
{
    static readonly HashSet<string> ObjectMembers = new(StringComparer.Ordinal) { "ToString", "Equals", "GetHashCode", "Finalize", "MemberwiseClone", "GetType" };

    public static ModReport Run(string source, AssemblyImage? mod, Surface current)
    {
        var report = new ModReport { Source = source };

        if (mod == null)
        {
            report.Skipped = "no .NET metadata";
            return report;
        }

        MetadataReader reader = mod.Reader;
        string target = current.Image.Name;

        if (string.Equals(mod.Name, target, StringComparison.OrdinalIgnoreCase))
        {
            report.Skipped = $"is {target} itself";
            return report;
        }

        if (!reader.AssemblyReferences.Any(h => string.Equals(reader.GetString(reader.GetAssemblyReference(h).Name), target, StringComparison.OrdinalIgnoreCase)))
        {
            report.Skipped = $"does not reference {target}";
            return report;
        }

        var formatter = new SignatureFormatter();
        var seen = new HashSet<string>(StringComparer.Ordinal);

        foreach (TypeReferenceHandle handle in reader.TypeReferences)
        {
            if (!IsTarget(reader, handle, target)) continue;

            string name = TypeNames.Of(reader, handle);
            if (!seen.Add(name)) continue;

            report.TypeReferences++;

            if (current.FindType(name) is { } type)
            {
                if (!type.Visible) report.Missing.Add(new Finding(name, $"type {name}  ({type.Access})", []));
            }
            else if (current.ForwardedTo(name) is { } assembly)
            {
                report.Unverified.Add(new Finding(name, $"type {name} is forwarded to {assembly}", []));
            }
            else
            {
                report.Missing.Add(new Finding(name, $"type {name}", []));
            }
        }

        foreach (MemberReferenceHandle handle in reader.MemberReferences)
        {
            MemberReference reference = reader.GetMemberReference(handle);
            string? owner = OwnerOf(reader, reference.Parent, target);
            if (owner == null) continue;

            Member member = Describe(reader, reference, formatter);
            if (!seen.Add(owner + "::" + member.Key)) continue;

            report.MemberReferences++;

            TypeEntry? type = current.FindType(owner);
            if (type == null) continue;

            Lookup found = current.Find(type, member.Key, inherit: !member.IsConstructor);

            if (found.Member is { Visible: true }) continue;

            var finding = new Finding(owner, member.Describe(owner), Finding.HintsFor(current, type, member.Name));

            if (found.Member != null) report.Missing.Add(finding with { Text = $"{finding.Text}  ({found.Member.Access})" });
            else if (found.ExternalBase != null && ObjectMembers.Contains(member.Name)) report.Unverified.Add(finding with { Text = $"{finding.Text}  (may resolve in {found.ExternalBase})" });
            else report.Missing.Add(finding);
        }

        return report;
    }

    public static void Print(TextWriter output, ModReport report, bool hints)
    {
        if (report.Skipped != null)
        {
            output.WriteLine($"{report.Source}: skipped, {report.Skipped}");
            return;
        }

        string references = $"{report.TypeReferences} type and {report.MemberReferences} member references";
        output.WriteLine(report.Missing.Count == 0 ? $"{report.Source}: ok ({references})" : $"{report.Source}: {report.Missing.Count} missing ({references})");
        Finding.Print(output, report.Missing, hints, "  ");

        if (report.Unverified.Count == 0) return;

        output.WriteLine($"  not checked: {report.Unverified.Count}");
        Finding.Print(output, report.Unverified, hints, "    ");
    }

    static string? OwnerOf(MetadataReader reader, EntityHandle parent, string target)
    {
        if (parent.Kind == HandleKind.TypeSpecification) parent = TypeNames.GenericDefinitionOf(reader, (TypeSpecificationHandle)parent);

        if (parent.IsNil || parent.Kind != HandleKind.TypeReference) return null;

        var handle = (TypeReferenceHandle)parent;
        return IsTarget(reader, handle, target) ? TypeNames.Of(reader, handle) : null;
    }

    static bool IsTarget(MetadataReader reader, TypeReferenceHandle handle, string target)
    {
        return string.Equals(TypeNames.AssemblyOf(reader, handle), target, StringComparison.OrdinalIgnoreCase);
    }

    static Member Describe(MetadataReader reader, MemberReference reference, SignatureFormatter formatter)
    {
        string name = reader.GetString(reference.Name);

        if (reference.GetKind() == MemberReferenceKind.Field)
        {
            return new Member
            {
                Kind = MemberKind.Field,
                Name = name,
                Header = "",
                Type = reference.DecodeFieldSignature(formatter, null),
                Parameters = "",
                IsStatic = false,
                Access = "public",
            };
        }

        MethodSignature<string> signature = reference.DecodeMethodSignature(formatter, null);

        return new Member
        {
            Kind = MemberKind.Method,
            Name = name,
            Header = SignatureFormatter.Header(signature.Header),
            Type = signature.ReturnType,
            Parameters = SignatureFormatter.Parameters(signature),
            IsStatic = !signature.Header.IsInstance,
            Access = "public",
        };
    }
}
