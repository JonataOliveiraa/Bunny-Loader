using Microsoft.Xna.Framework;
using Terraria.DataStructures;

namespace Terraria;

public readonly partial struct Framing
{
    public static Tile GetTileSafely(int i, int j) => TileMemory.InWorld(i, j, 0) ? Main.tile.At(i, j) : Tile.s_Null;

    public static Tile GetTileSafely(Point pt) => GetTileSafely(pt.X, pt.Y);

    public static Tile GetTileSafely(Point16 pt) => GetTileSafely(pt.X, pt.Y);

    public static Tile GetTileSafely(Vector2 position) => GetTileSafely((int)(position.X / 16f), (int)(position.Y / 16f));
}
