using ReLogic.Reflection;

namespace Terraria.ID;

public readonly partial struct PrefixID
{
    public static readonly IdDictionary Search = ConstantSearch.Build(typeof(PrefixID), typeof(int));
}
