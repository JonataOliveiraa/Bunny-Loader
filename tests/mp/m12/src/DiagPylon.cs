using System.Collections.Generic;
using MpKit;
using Terraria;
using Terraria.ModLoader;
using Terraria.ObjectData;

namespace CsMpM12;

public sealed class DiagPylonStages : MpTest
{
    public override string Group => "diag";

    static int X => Arena.SpawnX + 46;

    public override IEnumerable<Step> Steps()
    {
        yield return Host("place with the game api only", () =>
        {
            Expect(ModContent.TryFind("ExampleMod", "ExamplePylonTileAdvanced", out ModTile t), "no pylon");
            Arena.ClearAbove(X - 5, 11, 8);
            int y = Arena.Ground - 1;
            Expect(TileObject.CanPlace(X, y, t.Type, 0, 1, out TileObject obj, false, default), "cannot place");
            TileObject.Place(obj);
            Log($"after TileObject.Place: {SampleAdvancedPylon.Entities()}");
            TileObjectData.CallPostPlacementPlayerHook(X, y, t.Type, 0, 1, obj.alternate, obj);
            Log($"after the hook: {SampleAdvancedPylon.Entities()}");
        });
        yield return Pause(3);
        yield return Client("stage 1", () => Log($"client after the hook: {SampleAdvancedPylon.Entities()}"));
        yield return Host("send the tiles", () => NetMessage.SendTileSquare(-1, X - 3, Arena.Ground - 6, 7, 7));
        yield return Pause(3);
        yield return Client("stage 2", () => Log($"client after the tile square: {SampleAdvancedPylon.Entities()}"));
        yield return Host("clear", () => Arena.ClearAbove(X - 5, 11, 8)).Cleanup();
    }
}
