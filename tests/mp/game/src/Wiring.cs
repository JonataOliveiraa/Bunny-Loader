using System.Collections.Generic;
using MpKit;
using Terraria;
using Terraria.ID;

namespace CsMpGame;

public sealed class WiringFromClient : MpTest
{
    public override string Group => "m2";

    static int X => Arena.SpawnX + 66;

    static int LampFrame()
    {
        for (int y = Build.G - 4; y < Build.G; y++)
            if (Main.tile[X, y].HasTile && Main.tile[X, y].TileType == TileID.Lamps) return Main.tile[X, y].TileFrameX;
        return -1;
    }

    static bool DoorOpen() => Build.Find(X + 7, 4, Sample.Tile("ExampleDoorOpen"), 5) != null;

    public override IEnumerable<Step> Steps()
    {
        yield return Host("build a circuit", () =>
        {
            Build.Clear(X - 2, 14);
            Expect(Build.PlaceObject(X, Build.G - 1, TileID.Lamps, 0, false), "the lamp cannot be placed");
            WorldGen.PlaceWall(X + 4, Build.G - 1, WallID.Wood, true);
            WorldGen.PlaceTile(X + 4, Build.G - 1, TileID.Switches, true, true);
            WorldGen.PlaceTile(X + 8, Build.G - 4, TileID.WoodBlock, true, true);
            bool door = false;
            foreach (int y in new[] { Build.G - 2, Build.G - 1, Build.G - 3 })
                if (!door) door = Build.PlaceAsPlayer(X + 8, y, Sample.Item("ExampleDoor")) && Build.Find(X + 7, 3, Sample.Tile("ExampleDoorClosed"), 5) != null;
            Expect(door, "the mod door cannot be placed");
            for (int x = X; x <= X + 8; x++)
            {
                Tile t = Main.tile[x, Build.G - 1];
                t.RedWire = true;
            }

            Arena.ResetLocalPlayer();
            Arena.Teleport(Arena.SpawnX);
            NetMessage.SendTileSquare(-1, X - 2, Build.G - 5, 14, 6);
            Share("lamp", LampFrame());
            Expect(LampFrame() >= 0, "no lamp");
        });
        yield return Settle(Side.Client, "the client gets the circuit", () => LampFrame() == SharedInt("lamp") && Main.tile[X + 4, Build.G - 1].TileType == TileID.Switches, 6);
        yield return Client("flip the switch", () =>
        {
            Arena.Teleport(X + 3);
            NetMessage.SendData(MessageID.HitSwitch, number: X + 4, number2: Build.G - 1);
        });
        yield return Settle(Side.Host, "wait", () => LampFrame() != SharedInt("lamp") && DoorOpen(), 6);
        yield return Host("host", () =>
        {
            Check("the switch from the client toggles the lamp on the host", LampFrame() != SharedInt("lamp"), $"frame {SharedInt("lamp")} -> {LampFrame()}");
            Check("the wire opens the mod door on the host", DoorOpen());
        });
        yield return Settle(Side.Client, "wait on the client", () => LampFrame() != SharedInt("lamp") && DoorOpen(), 6);
        yield return Client("client", () =>
        {
            Check("the client sees the lamp toggle", LampFrame() != SharedInt("lamp"), $"frame {SharedInt("lamp")} -> {LampFrame()}");
            Check("the client sees the mod door open", DoorOpen());
            Arena.Teleport(Arena.SpawnX + 12);
        });
        yield return Host("clear", () =>
        {
            for (int x = X - 2; x <= X + 10; x++)
            {
                Tile t = Main.tile[x, Build.G - 1];
                t.RedWire = false;
            }

            Build.Clear(X - 2, 14);
        }).Cleanup();
    }
}
