using System.Collections.Generic;
using MpKit;
using Terraria;
using Terraria.ID;
using Terraria.ModLoader;
using Terraria.ObjectData;

namespace CsMpM12;

public sealed class DiagObjects : MpTest
{
    public override string Group => "diag";

    static readonly (string Mod, string Name, int Vanilla, int Dx)[] cases =
    {
        ("ExampleMod", "ExampleChair", 0, 20),
        ("", "", TileID.TeleportationPylon, 28),
        ("ExampleMod", "ExamplePylonTile", 0, 36),
        ("ExampleMod", "ExamplePylonTileAdvanced", 0, 44),
    };

    static int Type(int k) => cases[k].Vanilla > 0 ? cases[k].Vanilla : ModContent.TryFind(cases[k].Mod, cases[k].Name, out ModTile t) ? t.Type : -1;

    static int X(int k) => Arena.SpawnX + cases[k].Dx;

    static int Cells(int k)
    {
        int n = 0;
        for (int x = X(k) - 3; x <= X(k) + 3; x++)
            for (int y = Arena.Ground - 6; y < Arena.Ground; y++)
                if (Main.tile[x, y].HasTile && Main.tile[x, y].TileType == Type(k)) n++;
        return n;
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Everyone("watch", () => DiagHooksSystem.On = true);
        yield return Host("clear", () => Arena.ClearAbove(Arena.SpawnX + 16, 34, 8));
        yield return Pause(1);
        yield return Client("can the client place them", () =>
        {
            for (int k = 0; k < cases.Length; k++)
                Log($"client CanPlace {cases[k].Name}{cases[k].Vanilla}: {TileObject.CanPlace(X(k), Arena.Ground - 1, Type(k), 0, 1, out _, true, default)} pylons={new BunnyLoader.Interop.GameList(Main.PylonSystem.Pylons).Count}");
        });
        yield return Host("place like a player", () =>
        {
            for (int k = 0; k < cases.Length; k++)
            {
                int y = Arena.Ground - 1;
                bool can = TileObject.CanPlace(X(k), y, Type(k), 0, 1, out TileObject obj, false, default);
                if (!can)
                {
                    Log($"host cannot place {cases[k].Name}{cases[k].Vanilla}");
                    continue;
                }

                TileObject.Place(obj);
                TileObjectData.CallPostPlacementPlayerHook(X(k), y, Type(k), 0, 1, obj.alternate, obj);
                NetMessage.SendObjectPlacement(-1, X(k), y, obj.type, obj.style, obj.alternate, obj.random, 1);
                Log($"host placed {cases[k].Name}{cases[k].Vanilla}: cells {Cells(k)} pylons={new BunnyLoader.Interop.GameList(Main.PylonSystem.Pylons).Count}");
            }
        });
        yield return Pause(3);
        yield return Client("after the placement messages", () =>
        {
            for (int k = 0; k < cases.Length; k++)
                Log($"client {cases[k].Name}{cases[k].Vanilla}: cells {Cells(k)} pylons={new BunnyLoader.Interop.GameList(Main.PylonSystem.Pylons).Count}");
        });
        yield return Host("frame the host's pylons", () =>
        {
            for (int k = 0; k < cases.Length; k++)
            {
                int before = Cells(k);
                WorldGen.TileFrame(X(k), Arena.Ground - 2, false, false);
                Log($"host {cases[k].Name}{cases[k].Vanilla}: cells {before} -> {Cells(k)} after TileFrame");
            }
        });
        yield return Everyone("stop watching", () => DiagHooksSystem.On = false).Cleanup();
        yield return Host("clear after", () => Arena.ClearAbove(Arena.SpawnX + 16, 34, 8)).Cleanup();
    }
}
