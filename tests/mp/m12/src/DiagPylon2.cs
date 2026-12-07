using System.Collections.Generic;
using MpKit;
using Terraria;
using Terraria.ModLoader;
using Terraria.ObjectData;

namespace CsMpM12;

public sealed class DiagPylonRealFlow : MpTest
{
    public override string Group => "diag";

    static int X => Arena.SpawnX + 52;

    static int Cells(int type)
    {
        int n = 0;
        for (int x = X - 3; x <= X + 3; x++)
            for (int y = Arena.Ground - 6; y < Arena.Ground; y++)
                if (Main.tile[x, y].HasTile && Main.tile[x, y].TileType == type) n++;
        return n;
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("place like a player", () =>
        {
            Expect(ModContent.TryFind("ExampleMod", "ExamplePylonTileAdvanced", out ModTile t), "no pylon");
            Share("t", t.Type);
            Arena.ClearAbove(X - 5, 11, 8);
            int y = Arena.Ground - 1;
            Expect(TileObject.CanPlace(X, y, t.Type, 0, 1, out TileObject obj, false, default), "cannot place");
            TileObject.Place(obj);
            TileObjectData.CallPostPlacementPlayerHook(X, y, t.Type, 0, 1, obj.alternate, obj);
            NetMessage.SendObjectPlacement(-1, X, y, obj.type, obj.style, obj.alternate, obj.random, 1);
            Log($"host cells {Cells(t.Type)} entities {SampleAdvancedPylon.Entities()}");
        });
        yield return Pause(3);
        yield return Client("after the placement message", () => Log($"client cells {Cells(SharedInt("t"))} entities {SampleAdvancedPylon.Entities()}"));
        yield return Host("square over the whole pylon", () => NetMessage.SendTileSquare(-1, X - 3, Arena.Ground - 6, 7, 7));
        yield return Pause(3);
        yield return Client("after the square", () => Log($"client cells {Cells(SharedInt("t"))} entities {SampleAdvancedPylon.Entities()}"));
        yield return Host("clear", () => Arena.ClearAbove(X - 5, 11, 8)).Cleanup();
    }
}
