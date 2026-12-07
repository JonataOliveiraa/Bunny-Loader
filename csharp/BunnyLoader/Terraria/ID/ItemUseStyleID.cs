using ReLogic.Reflection;

namespace Terraria.ID;

public readonly partial struct ItemUseStyleID
{
    public const int Count = PlaySound + 1;

    public static readonly IdDictionary Search = ConstantSearch.Build(typeof(ItemUseStyleID), typeof(int));
}
