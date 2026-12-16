using System.Collections.Generic;
using MpKit;
using Terraria;
using Terraria.ID;

namespace CsMpGame;

public sealed class HousingClient : MpTest
{
    public override string Group => "m6";

    static int X => Arena.SpawnX + 120;

    static int G => Arena.Ground;

    static int Person => Sample.Npc("ExamplePerson");

    static bool Inside(NPC npc) => !npc.homeless && npc.homeTileX >= X && npc.homeTileX <= X + 11 && npc.homeTileY >= G - 8 && npc.homeTileY <= G;

    static void House()
    {
        int g = G, block = Sample.Tile("ExampleBlock"), wall = Sample.Wall("ExampleWall");
        Arena.ClearAbove(X - 3, 18, 14);
        Arena.Floor(X - 3, 18);
        for (int x = X; x <= X + 11; x++)
            WorldGen.PlaceTile(x, g - 7, x == X + 5 ? Sample.Tile("ExamplePlatform") : block, true, true);
        for (int y = g - 7; y < g; y++)
        {
            WorldGen.PlaceTile(X, y, block, true, true);
            WorldGen.PlaceTile(X + 11, y, block, true, true);
        }

        for (int x = X + 1; x <= X + 10; x++)
            for (int y = g - 6; y < g; y++)
                WorldGen.PlaceWall(x, y, wall, true);
        Build.PlaceObject(X + 3, g - 1, TileID.Tables, 0, false);
        Build.PlaceObject(X + 7, g - 1, Sample.Tile("ExampleChair"), 0, false);
        WorldGen.PlaceTile(X + 9, g - 4, Sample.Tile("ExampleTorch"), true, false, -1, 0);
        NetMessage.SendTileSquare(-1, X - 3, g - 9, 18, 10);
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("a house and a homeless town NPC", () =>
        {
            House();
            bool room = WorldGen.StartRoomCheck(X + 5, G - 2, default);
            int tiles = WorldGen.numRoomTiles;
            bool needs = room && WorldGen.RoomNeeds();
            Share("room", $"room={room} tiles={tiles} needs={needs}");
            int n = NPC.NewNPC(Me.GetSource_FromThis(), (X + 5) * 16, (G - 2) * 16, Person);
            Main.npc[n].homeless = true;
            Main.npc[n].homeTileX = -1;
            Main.npc[n].homeTileY = -1;
            NetMessage.SendData(MessageID.SyncNPC, number: n);
            Share("n", n);
        });
        yield return Settle(Side.Client, "the client sees the NPC", () => Main.npc[SharedInt("n")].active && Main.npc[SharedInt("n")].type == Person, 6);
        yield return Client("pick the house", () => WorldGen.moveRoom(X + 5, G - 2, SharedInt("n")));
        yield return Settle(Side.Host, "wait", () => Inside(Main.npc[SharedInt("n")]), 6);
        yield return Host("host", () =>
        {
            NPC npc = Main.npc[SharedInt("n")];
            Check("the server moves the mod town NPC into the house the client picked", Inside(npc), $"homeless={npc.homeless} home={npc.homeTileX},{npc.homeTileY}; {Shared("room")}");
        });
        yield return Settle(Side.Client, "wait on the client", () => Inside(Main.npc[SharedInt("n")]), 6);
        yield return Client("client", () =>
        {
            NPC npc = Main.npc[SharedInt("n")];
            Check("the client sees the new home", Inside(npc), $"homeless={npc.homeless} home={npc.homeTileX},{npc.homeTileY}");
            WorldGen.kickOut(SharedInt("n"));
        });
        yield return Settle(Side.Host, "wait for the eviction", () => Main.npc[SharedInt("n")].homeless, 6);
        yield return Host("evicted", () => Check("the client can evict it", Main.npc[SharedInt("n")].homeless));
        yield return Host("clear", () =>
        {
            if (HasShared("n") && Main.npc[SharedInt("n")].type == Person)
            {
                Main.npc[SharedInt("n")].active = false;
                NetMessage.SendData(MessageID.SyncNPC, number: SharedInt("n"));
            }

            Arena.ClearAbove(X - 3, 18, 14);
        }).Cleanup();
    }
}
