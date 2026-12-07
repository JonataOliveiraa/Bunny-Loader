using System.Collections.Generic;
using System.Reflection;
using Microsoft.Xna.Framework;
using MpKit;
using Terraria;
using Terraria.DataStructures;
using Terraria.GameContent;
using Terraria.ModLoader;
using Terraria.ObjectData;

namespace CsMpGame;

public sealed class PylonTeleportClient : MpTest
{
    public override string Group => "m2";

    static int A => Arena.SpawnX + 46;

    static int B => Arena.SpawnX + 76;

    static int Near => Sample.Tile("ExamplePylonTile");

    static int Far => Sample.Tile("ExamplePylonTileAdvanced");

    static bool Place(int x, int type)
    {
        int y = Arena.Ground - 1;
        if (!TileObject.CanPlace(x, y, type, 0, 1, out TileObject obj, false, default)) return false;
        TileObject.Place(obj);
        TileObjectData.CallPostPlacementPlayerHook(x, y, type, 0, 1, obj.alternate, obj);
        NetMessage.SendObjectPlacement(-1, x, y, obj.type, obj.style, obj.alternate, obj.random, 1);
        NetMessage.SendTileSquare(-1, x - 3, y - 5, 7, 7);
        return true;
    }

    static Point? TopLeft(int x, int type) => Build.Find(x - 3, 7, type, 6);

    static bool? Active()
    {
        Point? at = TopLeft(B, Far);
        if (at == null) return null;
        for (int x = at.Value.X; x < at.Value.X + 3; x++)
            for (int y = at.Value.Y; y < at.Value.Y + 4; y++)
            {
                if (!TileEntity.TryGet(x, y, out ModTileEntity te) || te.GetType().Name != "AdvancedPylonTileEntity") continue;
                return (bool)te.GetType().GetField("isActive", BindingFlags.Public | BindingFlags.Instance)!.GetValue(te)!;
            }

        return null;
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("two mod pylons", () =>
        {
            Arena.ClearNpcs();
            Arena.ClearAbove(A - 5, B - A + 11, 10);
            Arena.Floor(A - 5, B - A + 11);
            Expect(Place(A, Near), "ExamplePylonTile cannot be placed");
            Expect(Place(B, Far), "ExamplePylonTileAdvanced cannot be placed");
            Point far = TopLeft(B, Far)!.Value;
            Share("bx", far.X);
            Share("by", far.Y);
        });
        yield return Settle(Side.Client, "the client gets both", () => TopLeft(A, Near) != null && TopLeft(B, Far) != null, 8);
        yield return Client("stand by the near pylon", () => Arena.Teleport(A - 2));
        yield return ClientTicks(40, "settle");
        yield return HostWait("the far pylon is on", () => Active() == true, 15, () => $"isActive={Active()}");
        yield return Client("ask to teleport", () =>
        {
            Share("from", (int)Me.Center.X / 16);
            var info = new TeleportPylonInfo
            {
                PositionInTiles = new Point16(SharedInt("bx"), SharedInt("by")),
                TypeOfPylon = ((ModPylon)TileLoader.GetTile(Far)!).PylonType
            };
            Main.PylonSystem.RequestTeleportation(info, Me);
        });
        yield return Settle(Side.Client, "wait", () => System.Math.Abs(Me.Center.X / 16f - SharedInt("bx")) < 8f, 8);
        yield return Client("client", () => Check("the server teleports the client between mod pylons", System.Math.Abs(Me.Center.X / 16f - SharedInt("bx")) < 8f, $"client at {(int)Me.Center.X / 16}, pylon at {SharedInt("bx")}, started at {SharedInt("from")}"));
        yield return Client("back", () => Arena.Teleport(Arena.SpawnX + 12)).Cleanup();
        yield return Host("clear", () => Arena.ClearAbove(A - 5, B - A + 11, 10)).Cleanup();
    }
}
