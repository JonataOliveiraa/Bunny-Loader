using System.Collections.Generic;
using MpKit;
using Terraria;
using Terraria.ID;

namespace CsMpM12;

public sealed class DiagWallSizes : MpTest
{
    public override string Group => "diag";

    static readonly (int W, int H)[] sizes = { (8, 8), (10, 10), (12, 12), (15, 15), (16, 16), (16, 25), (20, 20) };

    static int X(int k) => Arena.SpawnX - 120 + k * 26;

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
        yield return Host("squares of growing size", () =>
        {
            int g = Arena.Ground;
            for (int k = 0; k < sizes.Length; k++)
            {
                var (w, h) = sizes[k];
                for (int x = X(k); x < X(k) + w; x++)
                    for (int y = g - h; y < g; y++) WorldGen.PlaceWall(x, y, WallID.Wood, true);
                NetMessage.SendTileSquare(-1, X(k), g - h, w, h);
            }
        });
        yield return Pause(3);
        yield return Client("client", () =>
        {
            int g = Arena.Ground;
            for (int k = 0; k < sizes.Length; k++)
            {
                var (w, h) = sizes[k];
                Check($"square {w}x{h}", Walls(X(k), w, g - h, h) == w * h, $"{Walls(X(k), w, g - h, h)} of {w * h}");
            }
        });
        yield return Host("clear", () =>
        {
            for (int k = 0; k < sizes.Length; k++) Arena.ClearAbove(X(k) - 1, sizes[k].W + 2, 26);
        }).Cleanup();
    }
}
