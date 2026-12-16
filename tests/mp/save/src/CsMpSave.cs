using System;
using System.Collections.Generic;
using System.IO;
using MpKit;
using Terraria;
using Terraria.ID;
using Terraria.ModLoader;
using Terraria.ModLoader.IO;

namespace CsMpSave;

public sealed class CsMpSaveMod : MpTestMod
{
    public static DateTime? LeaveAt;

    public override void Load()
    {
        base.Load();
        On_Main.DoUpdate += (orig, self, time) =>
        {
            orig(self, time);
            if (LeaveAt is { } at && DateTime.UtcNow >= at && !Main.gameMenu)
            {
                LeaveAt = null;
                Logger.Info("csmp client saves and leaves");
                WorldGen.SaveAndQuit();
            }
        };
    }
}

public sealed class SaveItem : ModItem
{
    public int Value;

    public override void SetDefaults()
    {
        Item.width = 16;
        Item.height = 16;
        Item.maxStack = 1;
    }

    public override void SaveData(TagCompound tag) => tag["value"] = Value;

    public override void LoadData(TagCompound tag) => Value = tag.ContainsKey("value") ? tag.GetInt("value") : 0;

    public override void NetSend(BinaryWriter writer) => writer.Write(Value);

    public override void NetReceive(BinaryReader reader) => Value = reader.ReadInt32();
}

public sealed class SaveSystem : ModSystem
{
    public static int Value;

    public override void ClearWorld() => Value = 0;

    public override void SaveWorldData(TagCompound tag) => tag["value"] = Value;

    public override void LoadWorldData(TagCompound tag) => Value = tag.ContainsKey("value") ? tag.GetInt("value") : 0;

    public override void NetSend(BinaryWriter writer) => writer.Write(Value);

    public override void NetReceive(BinaryReader reader) => Value = reader.ReadInt32();
}

public sealed class SavePlayer : ModPlayer
{
    public int Value;

    public override void SaveData(TagCompound tag) => tag["value"] = Value;

    public override void LoadData(TagCompound tag) => Value = tag.ContainsKey("value") ? tag.GetInt("value") : 0;
}

static class Spot
{
    public static int TileX => Arena.SpawnX + 70;

    public static int ChestX => Arena.SpawnX + 74;

    public static int Block => ModContent.TryFind("ExampleMod", "ExampleBlock", out ModTile t) ? t.Type : TileID.Stone;

    public static int Chest() => Terraria.Chest.FindChest(ChestX, Arena.Ground - 2);
}

public sealed class Write : MpTest
{
    public override string Group => "m10";

    public override IEnumerable<Step> Steps()
    {
        yield return Host("world data", () =>
        {
            SaveSystem.Value = 8080;
            Arena.ClearAbove(Spot.TileX - 2, 12, 6);
            WorldGen.PlaceTile(Spot.TileX, Arena.Ground - 1, Spot.Block, true, true);
            int c = WorldGen.PlaceChest(Spot.ChestX, Arena.Ground - 1, TileID.Containers, false, 0);
            Expect(c >= 0, "the chest could not be placed");
            var item = new Item(ModContent.ItemType<SaveItem>());
            ((SaveItem)item.ModItem!).Value = 31337;
            Main.chest[c].SetItem(0, item);
            NetMessage.SendTileSquare(-1, Spot.TileX - 2, Arena.Ground - 4, 12, 5);
            NetMessage.SendData(MessageID.WorldData);
            Check("the host chest holds the data item", Main.chest[c].GetItem(0).ModItem is SaveItem s && s.Value == 31337);
        });
        yield return Client("player data", () =>
        {
            Arena.ResetLocalPlayer();
            Me.GetModPlayer<SavePlayer>().Value = 6060;
            var item = new Item(ModContent.ItemType<SaveItem>());
            ((SaveItem)item.ModItem!).Value = 999;
            Me.inventory[5] = item;
            Me.inventory[6].SetDefaults(ItemID.DirtBlock, default);
            Me.inventory[6].stack = 42;
            Check("the client holds the data item", Me.inventory[5].ModItem is SaveItem s && s.Value == 999);
            CsMpSaveMod.LeaveAt = DateTime.UtcNow.AddSeconds(2);
        });
        yield return HostWait("the client saves and leaves", () => Arena.FindNpc(_ => false) < 0 && !OtherActive(), 40);
        yield return HostWait("the client comes back", OtherActive, 120);
        yield return Pause(3);
    }

    static bool OtherActive()
    {
        for (int i = 0; i < 255; i++)
            if (i != Main.myPlayer && Main.player[i].active) return true;
        return false;
    }
}

public sealed class Read : MpTest
{
    public override string Group => "m10";

    public override IEnumerable<Step> Steps()
    {
        yield return Host("world after the reopen", () =>
        {
            Check("ModSystem world data survives the session", SaveSystem.Value == 8080, $"value {SaveSystem.Value}");
            Tile t = Main.tile[Spot.TileX, Arena.Ground - 1];
            Check("the mod tile survives", t.HasTile && t.TileType == Spot.Block, $"type {t.TileType}");
            int c = Spot.Chest();
            Check("the chest survives", c >= 0);
            if (c >= 0)
            {
                Item item = Main.chest[c].GetItem(0);
                Check("the chest's mod item keeps its data", item.ModItem is SaveItem s && s.Value == 31337, item.ModItem is SaveItem s2 ? $"value {s2.Value}" : $"type {item.type}");
            }
        });
        yield return Client("player after the reopen", () =>
        {
            Check("ModPlayer data survives", Me.GetModPlayer<SavePlayer>().Value == 6060, $"value {Me.GetModPlayer<SavePlayer>().Value}");
            Check("the inventory mod item keeps its data", Me.inventory[5].ModItem is SaveItem s && s.Value == 999, Me.inventory[5].ModItem is SaveItem s2 ? $"value {s2.Value}" : $"type {Me.inventory[5].type}");
            Check("a plain stack survives", Me.inventory[6].type == ItemID.DirtBlock && Me.inventory[6].stack == 42, $"type {Me.inventory[6].type} stack {Me.inventory[6].stack}");
        });
        yield return Client("the host sees it too", () => Share("inv5", Me.inventory[5].ModItem is SaveItem s ? s.Value : -1));
        yield return Settle(Side.Host, "host view", () => Other.inventory[5].ModItem is SaveItem s && s.Value == SharedInt("inv5"), 6);
        yield return Host("host view of the client", () => Check("the host sees the client's saved mod item data", Other.inventory[5].ModItem is SaveItem s && s.Value == 999, Other.inventory[5].ModItem is SaveItem s2 ? $"value {s2.Value}" : $"type {Other.inventory[5].type}"));
    }
}
