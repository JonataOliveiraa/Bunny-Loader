using System;
using System.Collections.Generic;
using System.Linq;
using System.Reflection;
using BunnyLoader.Interop;
using Microsoft.Xna.Framework;
using MpKit;
using Terraria;
using Terraria.DataStructures;
using Terraria.GameContent.UI;
using Terraria.ID;
using Terraria.ModLoader;
using Terraria.ObjectData;

namespace CsMpM12;

public sealed class CsMpM12Mod : MpTestMod { }

static class Sample
{
    public static bool Loaded => ModLoader.HasMod("ExampleMod");

    public static int Tile(string name) => ModContent.TryFind("ExampleMod", name, out ModTile t) ? t.Type : 0;
}

public sealed class NetModeValues : MpTest
{
    public override string Group => "m12";

    public override IEnumerable<Step> Steps()
    {
        yield return Host("host values", () =>
        {
            Check("host netMode is 3", Main.netMode == 3, $"netMode={Main.netMode}");
            Check("host is a server by the bit test", (Main.netMode & NetmodeID.Server) != 0);
            Check("host also plays by the bit test", (Main.netMode & NetmodeID.MultiplayerClient) != 0);
            Check("host is not a dedicated server", !Main.dedServ);
            Check("host netMode == NetmodeID.Server is false (warned at compile time)", Main.netMode != NetmodeID.Server);
        });
        yield return Client("client values", () =>
        {
            Check("client netMode is 1", Main.netMode == NetmodeID.MultiplayerClient, $"netMode={Main.netMode}");
            Check("client is not a server by the bit test", (Main.netMode & NetmodeID.Server) == 0);
        });
    }
}

public abstract class EmoteTest : MpTest
{
    public override string Group => "m12";

    protected static int Count() => new GameDictionary(EmoteBubble.byID).Count;

    protected static int Newest()
    {
        int max = -1;
        foreach (var kv in new GameDictionary(EmoteBubble.byID).IntEntries()) max = Math.Max(max, kv.Key);
        return max;
    }

    protected IEnumerable<Step> Run(Side from, bool native = false)
    {
        yield return Settle(Side.Everyone, "no bubbles left", () => Count() == 0, 10);
        yield return Everyone("newest bubble", () => Share(IsHost ? "hb" : "cb", Count() == 0 ? -1 : Newest()));
        yield return On(from, "emote", () =>
        {
            if (native) EmoteBubble.MakeLocalPlayerEmote(EmoteID.EmotionLove);
            else EmoteBubble.MakePlayerEmote(Me, EmoteID.EmotionLove, true);
        });
        yield return Settle(Side.Host, "host waits", () => Count() > 0, 4);
        yield return Host("host check", () => Check($"host shows the {SideName(from)}'s emote", Count() > 0, $"bubbles {Count()}"));
        yield return Settle(Side.Client, "client waits", () => Count() > 0, 4);
        yield return Client("client check", () => Check($"client shows the {SideName(from)}'s emote", Count() > 0, $"bubbles {Count()}"));
    }
}

public sealed class EmoteFromHost : EmoteTest
{
    public override IEnumerable<Step> Steps() => Run(Side.Host);
}

public sealed class EmoteFromHostNative : EmoteTest
{
    public override IEnumerable<Step> Steps() => Run(Side.Host, true);
}

public sealed class EmoteFromClient : EmoteTest
{
    public override IEnumerable<Step> Steps() => Run(Side.Client);
}

public sealed class SampleVineGrowth : MpTest
{
    public override string Group => "m12";

    static int X => Arena.SpawnX + 34;

    static int Top => Arena.Ground - 14;

    public override IEnumerable<Step> Steps()
    {
        yield return Host("plant", () =>
        {
            Expect(Sample.Loaded, "ExampleMod is not loaded");
            int block = Sample.Tile("ExampleBlock"), vine = Sample.Tile("ExampleVine");
            Expect(block > 0 && vine > 0, $"ExampleBlock={block} ExampleVine={vine}");
            Share("vine", vine);
            for (int y = Top; y < Top + 8; y++)
            {
                WorldGen.KillTile(X, y, false, false, true);
            }

            WorldGen.PlaceTile(X, Top, block, true, true);
            Tile v = Main.tile[X, Top + 1];
            v.TileType = (ushort)vine;
            v.HasTile = true;
            WorldGen.SquareTileFrame(X, Top + 1);
            NetMessage.SendTileSquare(-1, X - 1, Top - 1, 3, 10);
        });
        yield return ClientWait("the client sees the vine start", () => Main.tile[X, Top + 1].HasTile && Main.tile[X, Top + 1].TileType == SharedInt("vine"), 6);
        yield return Host("grow on the host", () =>
        {
            GlobalTile? grower = ModLoader.GetMod("ExampleMod").GetContent<GlobalTile>().FirstOrDefault(g => g.GetType().Name.Contains("Vine"));
            Expect(grower != null, "no vine GlobalTile in ExampleMod");
            for (int i = 0; i < 600 && !(Main.tile[X, Top + 2].HasTile && Main.tile[X, Top + 2].TileType == SharedInt("vine")); i++)
                grower!.RandomUpdate(X, Top + 1, SharedInt("vine"), false);
            Check("the vine grew on the host", Main.tile[X, Top + 2].HasTile && Main.tile[X, Top + 2].TileType == SharedInt("vine"));
        });
        yield return Settle(Side.Client, "wait", () => Main.tile[X, Top + 2].HasTile, 4);
        yield return Client("client", () =>
        {
            Tile t = Main.tile[X, Top + 2];
            Check("the client sees the vine grow (ExampleVine syncs on a phone host)", t.HasTile && t.TileType == SharedInt("vine"), $"has={t.HasTile} type={t.TileType}");
        });
        yield return Host("clear", () =>
        {
            for (int y = Top; y < Top + 8; y++) WorldGen.KillTile(X, y, false, false, true);
            NetMessage.SendTileSquare(-1, X - 1, Top - 1, 3, 10);
        }).Cleanup();
    }
}

public sealed class SampleAdvancedPylon : MpTest
{
    public override string Group => "m12";

    static int X => Arena.SpawnX + 40;

    internal static string Entities()
    {
        Type? hooks = typeof(Mod).Assembly.GetType("Terraria.ModLoader.Core.TileEntityHooks");
        var byId = hooks?.GetField("ByID", BindingFlags.NonPublic | BindingFlags.Static)?.GetValue(null) as System.Collections.IDictionary;
        if (byId == null) return "unknown";
        var parts = new List<string>();
        foreach (System.Collections.DictionaryEntry e in byId)
        {
            var te = (ModTileEntity)e.Value!;
            parts.Add($"{e.Key}@{te.Position.X},{te.Position.Y}:{te.GetType().Name}");
        }

        return $"{byId.Count} [{string.Join(" ", parts)}]";
    }

    static bool? Active(out string where)
    {
        where = "";
        for (int x = X - 3; x <= X + 3; x++)
            for (int y = Arena.Ground - 6; y < Arena.Ground; y++)
            {
                if (!TileEntity.TryGet(x, y, out ModTileEntity te) || te.GetType().Name != "AdvancedPylonTileEntity") continue;
                where = $"{x},{y}";
                return (bool)te.GetType().GetField("isActive", BindingFlags.Public | BindingFlags.Instance)!.GetValue(te)!;
            }

        return null;
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("place", () =>
        {
            Expect(Sample.Loaded, "ExampleMod is not loaded");
            int type = Sample.Tile("ExamplePylonTileAdvanced");
            if (type == 0) type = Sample.Tile("AdvancedPylonTile");
            Expect(type > 0, "no advanced pylon tile in ExampleMod");
            Arena.ClearAbove(X - 5, 11, 8);
            int y = Arena.Ground - 1;
            Expect(TileObject.CanPlace(X, y, type, 0, 1, out TileObject obj, false, default), "the pylon cannot be placed");
            TileObject.Place(obj);
            TileObjectData.CallPostPlacementPlayerHook(X, y, type, 0, 1, obj.alternate, obj);
            NetMessage.SendObjectPlacement(-1, X, y, obj.type, obj.style, obj.alternate, obj.random, 1);
            NetMessage.SendTileSquare(-1, X - 3, y - 5, 7, 7);
            Expect(Active(out string at) != null, "no AdvancedPylonTileEntity after placing");
            Log($"pylon entity at {at}; host entities: {Entities()}");
        });
        yield return Settle(Side.Client, "the client gets the entity", () => Active(out _) != null, 10);
        yield return Client("entity on the client", () =>
        {
            bool has = Active(out string at) != null;
            Check("the client has the pylon's entity", has, has ? at : $"client entities: {Entities()}");
            Expect(has, "no entity on the client; the rest needs it");
        });
        for (int n = 0; n < 6; n++)
        {
            int round = n;
            yield return Pause(2.5);
            yield return Host("sample", () => Share("a", Active(out _) == true ? 1 : 0));
            yield return Settle(Side.Client, "follow", () => (Active(out _) == true ? 1 : 0) == SharedInt("a"), 1.5);
            yield return Client("compare", () =>
            {
                bool host = SharedInt("a") == 1, mine = Active(out _) == true;
                Share($"same{round}", host == mine ? 1 : 0);
                Share($"flip{round}", host ? 1 : 0);
            });
        }

        yield return Host("result", () =>
        {
            int same = 0, ons = 0;
            for (int round = 0; round < 6; round++)
            {
                same += SharedInt($"same{round}");
                ons += SharedInt($"flip{round}");
            }

            Check("the client follows the host's isActive (AdvancedPylonTileEntity syncs on a phone host)", same >= 5, $"{same}/6 samples equal, host active in {ons}/6");
        });
        yield return Host("clear", () => Arena.ClearAbove(X - 5, 11, 8)).Cleanup();
    }
}
