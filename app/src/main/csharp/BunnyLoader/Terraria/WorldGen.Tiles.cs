using Microsoft.Xna.Framework;

namespace Terraria;

public readonly partial struct WorldGen
{
    public static bool InWorld(int x, int y, int fluff = 0) => TileMemory.InWorld(x, y, fluff);

    public static bool InWorld(Point p, int fluff = 0) => TileMemory.InWorld(p.X, p.Y, fluff);
}
