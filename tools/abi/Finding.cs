namespace AbiCheck;

sealed record Finding(string Owner, string Text, IReadOnlyList<string> Hints)
{
    public static IReadOnlyList<string> HintsFor(Surface surface, TypeEntry? type, string name, int limit = 6)
    {
        if (type == null) return [];

        return surface.Named(type, name)
            .Select(found => found.Member.Describe(found.Owner.Name))
            .Distinct(StringComparer.Ordinal)
            .Take(limit)
            .ToList();
    }

    public static void Print(TextWriter output, IEnumerable<Finding> findings, bool hints, string indent)
    {
        foreach (Finding finding in findings.OrderBy(f => f.Owner, StringComparer.Ordinal).ThenBy(f => f.Text, StringComparer.Ordinal))
        {
            output.WriteLine(indent + finding.Text);

            if (!hints) continue;

            foreach (string hint in finding.Hints) output.WriteLine(indent + "    now: " + hint);
        }
    }
}
