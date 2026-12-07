namespace Terraria.DataStructures;

public readonly partial struct EntitySource_TileBreak
{
    public EntitySource_TileBreak(int tileCoordsX, int tileCoordsY, string? context = null) : this(New(tileCoordsX, tileCoordsY).Pointer) { }
}
