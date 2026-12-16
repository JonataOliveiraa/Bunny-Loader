namespace Terraria.DataStructures;

public readonly partial struct EntitySource_ShakeTree
{
    public EntitySource_ShakeTree(int x, int y) : this(New(x, y).Pointer)
    {
    }
}
