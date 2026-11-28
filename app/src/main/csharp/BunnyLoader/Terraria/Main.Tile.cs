namespace Terraria;

public readonly unsafe partial struct Main
{
    public static ref TileData tile => ref *(TileData*)TileMemory.World;
}
