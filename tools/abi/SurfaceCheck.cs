namespace AbiCheck;

sealed class SurfaceReport
{
    public int TypesChecked { get; set; }

    public int MembersChecked { get; set; }

    public List<Finding> MissingTypes { get; } = [];

    public List<Finding> MissingMembers { get; } = [];

    public List<Finding> Unverified { get; } = [];

    public int Failures => MissingTypes.Count + MissingMembers.Count;
}

static class SurfaceCheck
{
    public static SurfaceReport Run(Surface old, Surface current)
    {
        var report = new SurfaceReport();

        foreach (TypeEntry type in old.Types.Where(t => t.Visible))
        {
            report.TypesChecked++;

            List<Member> members = old.MembersOf(type).Values.Where(m => m.Visible && !m.IsLiteral).ToList();
            TypeEntry? target = current.FindType(type.Name);

            if (target == null)
            {
                string? assembly = current.ForwardedTo(type.Name);

                if (assembly != null) report.Unverified.Add(new Finding(type.Name, $"{type.Name} is forwarded to {assembly} ({members.Count} members not checked)", []));
                else report.MissingTypes.Add(new Finding(type.Name, $"{type.Access} {type.Name} ({members.Count} members)", []));

                continue;
            }

            if (!target.Visible)
            {
                report.MissingTypes.Add(new Finding(type.Name, $"{type.Access} {type.Name} ({members.Count} members)", [$"{target.Access} {target.Name}"]));
                continue;
            }

            foreach (Member member in members)
            {
                report.MembersChecked++;

                Lookup found = current.Find(target, member.Key, inherit: !member.IsConstructor);

                if (found.Member is { Visible: true } match && match.IsStatic == member.IsStatic) continue;

                var finding = new Finding(type.Name, member.Describe(type.Name), Finding.HintsFor(current, target, member.Name));

                if (found.Member == null && found.ExternalBase != null && member.IsOverride) report.Unverified.Add(finding with { Text = $"{finding.Text}  (override; may resolve in {found.ExternalBase})" });
                else report.MissingMembers.Add(finding);
            }
        }

        return report;
    }

    public static void Print(TextWriter output, SurfaceReport report, Surface old, Surface current, bool hints)
    {
        output.WriteLine($"old: {old.Image}");
        output.WriteLine($"new: {current.Image}");
        output.WriteLine($"checked {report.TypesChecked} public types and {report.MembersChecked} public or protected members");

        if (old.Image.Version != current.Image.Version) output.WriteLine($"assembly version changed: {old.Image.Version} -> {current.Image.Version}");

        output.WriteLine();
        output.WriteLine($"missing types: {report.MissingTypes.Count}");
        Finding.Print(output, report.MissingTypes, hints, "  ");

        output.WriteLine($"missing members: {report.MissingMembers.Count}");
        Finding.Print(output, report.MissingMembers, hints, "  ");

        if (report.Unverified.Count == 0) return;

        output.WriteLine($"not checked: {report.Unverified.Count}");
        Finding.Print(output, report.Unverified, hints, "  ");
    }
}
