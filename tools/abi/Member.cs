namespace AbiCheck;

enum MemberKind
{
    Method,
    Field,
}

sealed class Member
{
    public required MemberKind Kind { get; init; }

    public required string Name { get; init; }

    public required string Header { get; init; }

    public required string Type { get; init; }

    public required string Parameters { get; init; }

    public required bool IsStatic { get; init; }

    public required string Access { get; init; }

    public bool IsLiteral { get; init; }

    public bool IsOverride { get; init; }

    public bool Visible => Access is "public" or "protected" or "protected internal";

    public bool IsConstructor => Name is ".ctor" or ".cctor";

    public string Key => Kind == MemberKind.Method ? Header + Type + " " + Name + Parameters : Type + " " + Name;

    public string Describe(string owner)
    {
        string access = Visible ? "" : Access + " ";
        string header = Kind == MemberKind.Field && IsStatic ? "static " : Header;
        return access + header + Type + " " + owner + "::" + Name + Parameters;
    }
}
