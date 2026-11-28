using System.Collections.Generic;
using MpKit;
using Terraria;
using Terraria.ID;

namespace CsMpM12;

public sealed class DiagArenaCycle : MpTest
{
    public override string Group => "diag";

    const int Width = 62, Height = 24;

    static int X0 => Arena.SpawnX + 26;

    static int G => Arena.GroundAt(X0);

    static void Send(int g)
    {
        for (int x = X0 - 2; x < X0 + Width; x += 16) NetMessage.SendTileSquare(-1, x, g - Height, 16, Height + 1);
    }

    static void Clear()
    {
        int g = G;
        for (int x = X0 - 2; x < X0 + Width; x++)
            for (int y = g - Height; y < g; y++)
            {
                Tile t = Main.tile[x, y];
                if (t.HasTile) WorldGen.KillTile(x, y, false, false, true);
                if (t.WallType != 0) WorldGen.KillWall(x, y);
                t.LiquidAmount = 0;
            }

        Send(g);
    }

    static void Build()
    {
        Clear();
        int g = G;
        for (int x = X0 - 2; x < X0 + Width; x++)
        {
            for (int y = g - 12; y < g; y++) WorldGen.PlaceWall(x, y, WallID.Wood, true);
            WorldGen.PlaceTile(x, g - 13, TileID.WoodBlock, true, true);
        }

        Send(g);
    }

    static int Walls()
    {
        int n = 0, g = G;
        for (int x = X0 - 2; x < X0 + Width; x++)
            for (int y = g - 12; y < g; y++)
                if (Main.tile[x, y].WallType != 0) n++;
        return n;
    }

    public static int ArenaWalls() => Walls();

    public static void BuildArena() => Build();

    public static void ClearArena() => Clear();

    public static int GroundY => G;

    public static int Left => X0;

    public override IEnumerable<Step> Steps()
    {
        for (int round = 0; round < 3; round++)
        {
            int r = round;
            yield return Host($"build {r}", () =>
            {
                Build();
                Share("hw", Walls());
                Share("g", G);
            });
            yield return Pause(2);
            yield return Client($"check {r}", () => Check($"round {r}: arena walls reach the client", Walls() == SharedInt("hw"), $"client {Walls()} host {SharedInt("hw")} ground host {SharedInt("g")} client {G}"));
            yield return Host($"clear {r}", Clear);
            yield return Pause(1);
        }
    }
}
