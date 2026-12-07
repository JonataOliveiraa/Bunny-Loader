using System.Collections.Generic;
using MpKit;
using Terraria;
using Terraria.ID;
using Terraria.ModLoader;

namespace CsMpM12;

public sealed class DiagWallSquare : MpTest
{
    public override string Group => "diag";

    static int X => Arena.SpawnX + 30;

    static int Walls(int x0, int w, int y0, int h)
    {
        int n = 0;
        for (int x = x0; x < x0 + w; x++)
            for (int y = y0; y < y0 + h; y++)
                if (Main.tile[x, y].WallType != 0) n++;
        return n;
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("walls three ways", () =>
        {
            int g = Arena.Ground;
            for (int x = X; x < X + 4; x++)
                for (int y = g - 6; y < g - 2; y++) WorldGen.PlaceWall(x, y, WallID.Wood, true);
            NetMessage.SendTileSquare(-1, X, g - 6, 4, 4);
            for (int x = X + 6; x < X + 10; x++)
                for (int y = g - 6; y < g - 2; y++)
                {
                    WorldGen.PlaceWall(x, y, WallID.Wood, true);
                    NetMessage.SendData(MessageID.TileManipulation, number: 3, number2: x, number3: y, number4: WallID.Wood);
                }

            for (int x = X + 12; x < X + 16; x++)
                for (int y = g - 6; y < g - 2; y++) WorldGen.PlaceWall(x, y, WallID.Wood, true);
            WorldGen.PlaceTile(X + 13, g - 7, TileID.WoodBlock, true, true);
            NetMessage.SendTileSquare(-1, X + 12, g - 7, 4, 5);
            int mod = ModContent.TryFind("ExampleMod", "ExampleWall", out ModWall w) ? w.Type : 0;
            Share("mod", mod);
            if (mod > 0)
            {
                for (int x = X + 18; x < X + 22; x++)
                    for (int y = g - 6; y < g - 2; y++) WorldGen.PlaceWall(x, y, mod, true);
                NetMessage.SendTileSquare(-1, X + 18, g - 6, 4, 4);
            }

            Log($"host walls: square {Walls(X, 4, g - 6, 4)} msg17 {Walls(X + 6, 4, g - 6, 4)} square+tile {Walls(X + 12, 4, g - 6, 4)} mod square {Walls(X + 18, 4, g - 6, 4)}");
        });
        yield return Pause(3);
        yield return Client("client walls", () =>
        {
            int g = Arena.Ground;
            Check("walls sent in a tile square", Walls(X, 4, g - 6, 4) == 16, $"{Walls(X, 4, g - 6, 4)} of 16");
            Check("walls sent one by one (msg 17)", Walls(X + 6, 4, g - 6, 4) == 16, $"{Walls(X + 6, 4, g - 6, 4)} of 16");
            Check("walls in a square that also has a tile", Walls(X + 12, 4, g - 6, 4) == 16, $"{Walls(X + 12, 4, g - 6, 4)} of 16");
            if (SharedInt("mod") > 0) Check("mod walls in a tile square", Walls(X + 18, 4, g - 6, 4) == 16, $"{Walls(X + 18, 4, g - 6, 4)} of 16");
        });
        yield return Host("clear", () => Arena.ClearAbove(X - 1, 24, 10)).Cleanup();
    }
}
