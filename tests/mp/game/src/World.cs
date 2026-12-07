using System;
using System.Collections.Generic;
using System.Linq;
using Microsoft.Xna.Framework;
using MpKit;
using Terraria;
using Terraria.ID;
using Terraria.ModLoader;
using Terraria.ObjectData;

namespace CsMpGame;

public static class Build
{
    public static int G => Arena.Ground;

    public static void Clear(int x0, int width, int height = 14)
    {
        Arena.ClearAbove(x0, width, height);
        Arena.Floor(x0, width);
        Arena.ClearItems();
    }

    public static bool PlaceObject(int x, int y, int type, int style, bool syncPlacement = true)
    {
        foreach (int yy in new[] { y, y - 1, y - 2 })
        {
            if (!TileObject.CanPlace(x, yy, type, style, 1, out TileObject obj, false, default)) continue;
            if (!TileObject.Place(obj)) continue;
            TileObjectData.CallPostPlacementPlayerHook(x, yy, type, style, 1, obj.alternate, obj);
            if (syncPlacement && Main.netMode != 0) NetMessage.SendObjectPlacement(-1, x, yy, obj.type, obj.style, obj.alternate, obj.random, 1);
            return true;
        }

        return false;
    }

    public static bool PlaceAsPlayer(int x, int y, int item)
    {
        Player me = Main.LocalPlayer;
        Arena.Hover(x - 4, y);
        me.inventory[0].SetDefaults(item, default);
        me.inventory[0].stack = me.inventory[0].maxStack;
        me.selectedItemState.Select(0);
        Player.tileTargetX = x;
        Player.tileTargetY = y;
        me.itemAnimation = Math.Max(2, me.inventory[0].useAnimation);
        me.itemTime = 0;
        me.controlUseItem = true;
        try { me.PlaceThing_Tiles(true); }
        finally
        {
            me.itemAnimation = 0;
            me.itemTime = 0;
            me.controlUseItem = false;
        }

        return Main.tile[x, y].HasTile;
    }

    public static Point? Find(int x0, int width, int type, int height = 14)
    {
        for (int x = x0; x < x0 + width; x++)
            for (int y = G - height; y < G; y++)
                if (Main.tile[x, y].HasTile && Main.tile[x, y].TileType == type) return new Point(x, y);
        return null;
    }

    public static int ChestNear(int x0, int width)
    {
        for (int i = 0; i < Main.maxChests; i++)
        {
            Chest c = Main.chest[i];
            if (!c.IsNull && c.x >= x0 - 1 && c.x < x0 + width && c.y >= G - 14 && c.y < G) return i;
        }

        return -1;
    }
}

public abstract class DoorTest : MpTest
{
    public override string Group => "m2";

    protected abstract (int Closed, int Open, int Item) Types();

    static int X => Arena.SpawnX + 30;

    public override IEnumerable<Step> Steps()
    {
        yield return Host("build the frame", () =>
        {
            var (closed, open, item) = Types();
            Share("closed", closed);
            Share("open", open);
            Build.Clear(X - 3, 8);
            WorldGen.PlaceTile(X, Build.G - 4, TileID.WoodBlock, true, true);
            NetMessage.SendTileSquare(-1, X - 3, Build.G - 6, 8, 7);
            bool placed = false;
            foreach (int y in new[] { Build.G - 2, Build.G - 1, Build.G - 3 })
                if (!placed) placed = Build.PlaceAsPlayer(X, y, item) && Main.tile[X, Build.G - 2].TileType == closed;
            Expect(placed, "the door cannot be placed");
            Arena.ResetLocalPlayer();
            Arena.Teleport(Arena.SpawnX);
        });
        yield return ClientWait("the client sees the closed door", () => Main.tile[X, Build.G - 2].HasTile && Main.tile[X, Build.G - 2].TileType == SharedInt("closed"), 8);
        yield return Client("open it", () =>
        {
            Arena.Teleport(X - 2);
            bool opened = WorldGen.OpenDoor(X, Build.G - 2, 1);
            Expect(opened, "OpenDoor refused on the client");
            NetMessage.SendData(MessageID.ToggleDoorState, number: 0, number2: X, number3: Build.G - 2, number4: 1);
        });
        yield return Settle(Side.Host, "wait", () => Build.Find(X - 1, 3, SharedInt("open"), 5) != null, 6);
        yield return Host("host sees it open", () => Check("door opened by the client", Build.Find(X - 1, 3, SharedInt("open"), 5) != null));
        yield return Client("close it", () =>
        {
            Point? at = Build.Find(X - 1, 3, SharedInt("open"), 5);
            Expect(at != null, "the client has no open door");
            bool closedNow = WorldGen.CloseDoor(at!.Value.X, at.Value.Y, false);
            Expect(closedNow, "CloseDoor refused on the client");
            NetMessage.SendData(MessageID.ToggleDoorState, number: 1, number2: at.Value.X, number3: at.Value.Y, number4: 1);
        });
        yield return Settle(Side.Host, "wait for the close", () => Build.Find(X - 1, 3, SharedInt("open"), 5) == null && Build.Find(X - 1, 3, SharedInt("closed"), 5) != null, 6);
        yield return Host("host sees it closed", () => Check("door closed by the client", Build.Find(X - 1, 3, SharedInt("closed"), 5) != null && Build.Find(X - 1, 3, SharedInt("open"), 5) == null));
        yield return Host("clear", () => Build.Clear(X - 3, 8)).Cleanup();
    }
}

public sealed class DoorVanilla : DoorTest
{
    protected override (int, int, int) Types() => (TileID.ClosedDoor, TileID.OpenDoor, ItemID.WoodenDoor);
}

public sealed class DoorMod : DoorTest
{
    protected override (int, int, int) Types() => (Sample.Tile("ExampleDoorClosed"), Sample.Tile("ExampleDoorOpen"), Sample.Item("ExampleDoor"));
}

public abstract class ChestTest : MpTest
{
    public override string Group => "m2";

    protected abstract int ChestTile();

    protected abstract int ChestItem();

    static int X => Arena.SpawnX + 34;

    public override IEnumerable<Step> Steps()
    {
        yield return Host("clear", () => Build.Clear(X - 3, 10));
        yield return Pause(0.5, Side.Client);
        yield return Client("place the chest", () =>
        {
            int type = ChestTile();
            Share("tile", type);
            Expect(Build.PlaceAsPlayer(X, Build.G - 1, ChestItem()), "the chest cannot be placed on the client");
        });
        yield return HostWait("the server creates the chest", () => Build.ChestNear(X - 2, 6) >= 0, 10, () => $"tile {Build.Find(X - 2, 6, SharedInt("tile"), 4)}");
        yield return Host("chest index", () =>
        {
            int c = Build.ChestNear(X - 2, 6);
            Share("c", c);
            Share("cx", Main.chest[c].x);
            Share("cy", Main.chest[c].y);
        });
        yield return Client("open it", () =>
        {
            Arena.Teleport(SharedInt("cx") - 1);
            NetMessage.SendData(MessageID.RequestChestOpen, number: SharedInt("cx"), number2: SharedInt("cy"));
        });
        yield return ClientWait("the server opens it for the client", () => Me.chest >= 0, 8, () => $"player.chest={Me.chest}");
        yield return Client("put a mod item with data", () =>
        {
            int c = Me.chest;
            Share("cc", c);
            var item = new Item(ModContent.ItemType<DataItem>());
            ((DataItem)item.ModItem!).Value = 4242;
            Main.chest[c].SetItem(0, item);
            NetMessage.SendData(MessageID.SyncChestItem, number: c, number2: 0);
            var sample = new Item(Sample.Item("ExampleItem"));
            sample.stack = 37;
            Main.chest[c].SetItem(1, sample);
            NetMessage.SendData(MessageID.SyncChestItem, number: c, number2: 1);
        });
        yield return Settle(Side.Host, "wait", () => Main.chest[SharedInt("c")].item[1].type == Sample.Item("ExampleItem"), 6);
        yield return Host("host sees the chest", () =>
        {
            Chest chest = Main.chest[SharedInt("c")];
            Item data = chest.GetItem(0);
            Check("the mod item arrives in the chest", data.type == ModContent.ItemType<DataItem>(), $"type {data.type}");
            Check("its NetSend data arrives too", data.ModItem is DataItem d && d.Value == 4242, data.ModItem is DataItem d2 ? $"value {d2.Value}" : "no ModItem");
            Check("the stack of the second item", chest.item[1].stack == 37, $"stack {chest.item[1].stack}");
            var hostItem = new Item(Sample.Item("ExampleItem"));
            hostItem.stack = 5;
            chest.SetItem(2, hostItem);
        });
        yield return Client("close", () =>
        {
            Share("who", Main.myPlayer);
            Me.chest = -1;
            NetMessage.SendData(MessageID.SyncPlayerChestIndex, number: -1);
        });
        yield return HostWait("the server sees it closed", () => Main.player[SharedInt("who")].chest == -1, 6, () => $"server player.chest={Main.player[SharedInt("who")].chest} host chest={Me.chest} using={Chest.UsingChest(SharedInt("c"))}");
        yield return Client("reopen", () => NetMessage.SendData(MessageID.RequestChestOpen, number: SharedInt("cx"), number2: SharedInt("cy")));
        yield return Settle(Side.Client, "wait for the contents", () => Me.chest >= 0 && Main.chest[Me.chest].item[2].stack == 5, 8);
        yield return Host("server side of the reopen", () => Log($"server player.chest={Main.player[SharedInt("who")].chest} using={Chest.UsingChest(SharedInt("c"))} host chest={Me.chest} slot2={Main.chest[SharedInt("c")].item[2].type}x{Main.chest[SharedInt("c")].item[2].stack}"));
        yield return Client("client sees the host's change", () =>
        {
            Expect(Me.chest >= 0, $"the chest did not open again (client chest={Me.chest}, near={Vector2.Distance(Me.Center, new Vector2(SharedInt("cx") * 16 + 16, SharedInt("cy") * 16 + 16)):0})");
            Chest chest = Main.chest[Me.chest];
            Check("an item the host put arrives on reopen", chest.item[2].type == Sample.Item("ExampleItem") && chest.item[2].stack == 5, $"type {chest.item[2].type} stack {chest.item[2].stack}");
            Item data = chest.GetItem(0);
            Check("the mod data is still there on reopen", data.ModItem is DataItem d && d.Value == 4242, data.ModItem is DataItem d2 ? $"value {d2.Value}" : "no ModItem");
            Me.chest = -1;
            NetMessage.SendData(MessageID.SyncPlayerChestIndex, number: -1);
        });
        yield return Client("reset the client", () =>
        {
            Arena.ResetLocalPlayer();
            Arena.Teleport(Arena.SpawnX + 12);
            for (int i = 0; i < Main.maxChests; i++)
            {
                Chest c = Main.chest[i];
                if (c.IsNull || c.x < X - 4 || c.x >= X + 8) continue;
                for (int s = 0; s < 40; s++) c.item[s].Clear();
                Chest.DestroyChestDirect(c.x, c.y, i);
            }
        }).Cleanup();
        yield return Host("clear", () =>
        {
            int c = HasShared("c") ? SharedInt("c") : -1;
            if (c >= 0)
                for (int s = 0; s < 40; s++) Main.chest[c].item[s].Clear();
            Build.Clear(X - 3, 10);
        }).Cleanup();
    }
}

public sealed class ChestVanilla : ChestTest
{
    protected override int ChestTile() => TileID.Containers;

    protected override int ChestItem() => ItemID.Chest;
}

public sealed class ChestMod : ChestTest
{
    protected override int ChestTile() => Sample.Tile("ExampleChest");

    protected override int ChestItem() => Sample.Item("ExampleChest");
}

public sealed class PaintAndSlope : MpTest
{
    public override string Group => "m2";

    static int X => Arena.SpawnX + 40;

    public override IEnumerable<Step> Steps()
    {
        yield return Host("clear", () => Build.Clear(X - 2, 8));
        yield return Pause(0.5, Side.Client);
        yield return Client("paint, slope and wall", () =>
        {
            Expect(WorldGen.paintTile(X, Build.G, 1, true), "paintTile refused");
            WorldGen.SlopeTile(X + 1, Build.G, 1, false, true);
            NetMessage.SendData(MessageID.TileManipulation, number: 14, number2: X + 1, number3: Build.G, number4: 1);
            WorldGen.PlaceWall(X + 2, Build.G - 2, WallID.Wood, true);
            NetMessage.SendData(MessageID.TileManipulation, number: 3, number2: X + 2, number3: Build.G - 2, number4: WallID.Wood);
            Expect(WorldGen.paintWall(X + 2, Build.G - 2, 2, true), "paintWall refused");
        });
        yield return Settle(Side.Host, "wait", () => Main.tile[X, Build.G].TileColor == 1 && Main.tile[X + 1, Build.G].slope() == 1 && Main.tile[X + 2, Build.G - 2].WallColor == 2, 6);
        yield return Host("host", () =>
        {
            Check("tile paint from the client", Main.tile[X, Build.G].TileColor == 1, $"color {Main.tile[X, Build.G].TileColor}");
            Check("slope from the client", Main.tile[X + 1, Build.G].slope() == 1, $"slope {Main.tile[X + 1, Build.G].slope()}");
            Check("wall from the client", Main.tile[X + 2, Build.G - 2].WallType == WallID.Wood, $"wall {Main.tile[X + 2, Build.G - 2].WallType}");
            Check("wall paint from the client", Main.tile[X + 2, Build.G - 2].WallColor == 2, $"color {Main.tile[X + 2, Build.G - 2].WallColor}");
        });
        yield return Host("host paints back", () =>
        {
            WorldGen.paintTile(X + 3, Build.G, 3, true);
            WorldGen.SlopeTile(X + 4, Build.G, 2, false, true);
            NetMessage.SendTileSquare(-1, X + 4, Build.G, 1, 1);
        });
        yield return Settle(Side.Client, "wait on the client", () => Main.tile[X + 3, Build.G].TileColor == 3 && Main.tile[X + 4, Build.G].slope() == 2, 6);
        yield return Client("client", () =>
        {
            Check("tile paint from the host", Main.tile[X + 3, Build.G].TileColor == 3, $"color {Main.tile[X + 3, Build.G].TileColor}");
            Check("slope from the host", Main.tile[X + 4, Build.G].slope() == 2, $"slope {Main.tile[X + 4, Build.G].slope()}");
        });
        yield return Host("undo", () =>
        {
            for (int x = X; x < X + 5; x++)
            {
                WorldGen.paintTile(x, Build.G, 0, false);
                WorldGen.SlopeTile(x, Build.G, 0, false, true);
            }

            Build.Clear(X - 2, 8);
            NetMessage.SendTileSquare(-1, X - 2, Build.G - 3, 9, 5);
        }).Cleanup();
    }
}

public sealed class TreeGrowAndChop : MpTest
{
    public override string Group => "m2";

    static int X => Arena.SpawnX + 46;

    static int TreeCells()
    {
        int n = 0;
        for (int y = Build.G - 40; y < Build.G; y++)
            for (int x = X - 3; x <= X + 3; x++)
                if (Main.tile[x, y].HasTile && Main.tile[x, y].TileType == TileID.Trees) n++;
        return n;
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("clear", () => Build.Clear(X - 4, 9, 40));
        yield return Host("grow a tree on the host", () =>
        {
            WorldGen.PlaceTile(X, Build.G - 1, TileID.Saplings, true, true);
            bool grown = false;
            for (int i = 0; i < 30 && !grown; i++) grown = WorldGen.GrowTree(X, Build.G - 1);
            Expect(grown && TreeCells() > 0, $"the tree did not grow (cells {TreeCells()})");
            Share("cells", TreeCells());
        });
        yield return Settle(Side.Client, "wait", () => TreeCells() >= SharedInt("cells"), 6);
        yield return Client("the client sees the tree", () => Check("tree grown on the host reaches the client", TreeCells() == SharedInt("cells"), $"client {TreeCells()} host {SharedInt("cells")}"));
        yield return Client("chop it", () =>
        {
            WorldGen.KillTile(X, Build.G - 1, false, false, false);
            NetMessage.SendData(MessageID.TileManipulation, number: 0, number2: X, number3: Build.G - 1);
        });
        yield return Settle(Side.Host, "wait for the chop", () => TreeCells() == 0, 6);
        yield return Host("host", () =>
        {
            Check("the tree falls on the host", TreeCells() == 0, $"cells {TreeCells()}");
            Check("wood drops", Arena.FindItem(w => w.type == ItemID.Wood) >= 0);
        });
        yield return Host("clear", () => Build.Clear(X - 4, 9, 40)).Cleanup();
    }
}

public sealed class Conversion : MpTest
{
    public override string Group => "m2";

    static int X => Arena.SpawnX + 54;

    public override IEnumerable<Step> Steps()
    {
        yield return Host("corrupt the grass", () =>
        {
            WorldGen.Convert(X, Build.G, BiomeConversionID.Corruption, 2);
            Share("type", Main.tile[X, Build.G].TileType);
            Expect(Main.tile[X, Build.G].TileType == TileID.CorruptGrass, $"tile {Main.tile[X, Build.G].TileType}");
        });
        yield return Settle(Side.Client, "wait", () => Main.tile[X, Build.G].TileType == SharedInt("type"), 6);
        yield return Client("client", () => Check("conversion on the host reaches the client", Main.tile[X, Build.G].TileType == SharedInt("type"), $"tile {Main.tile[X, Build.G].TileType}"));
        yield return Host("mod conversion", () =>
        {
            var conversion = ModLoader.GetMod("ExampleMod").GetContent<ModBiomeConversion>().FirstOrDefault();
            Expect(conversion != null, "ExampleMod has no ModBiomeConversion");
            WorldGen.Convert(X + 4, Build.G, conversion!.Type, 1);
            Share("mtype", Main.tile[X + 4, Build.G].TileType);
            Log($"mod conversion {conversion.Name} turned grass into {Main.tile[X + 4, Build.G].TileType}");
        });
        yield return Settle(Side.Client, "wait for the mod conversion", () => Main.tile[X + 4, Build.G].TileType == SharedInt("mtype"), 6);
        yield return Client("client mod conversion", () => Check("mod conversion reaches the client", Main.tile[X + 4, Build.G].TileType == SharedInt("mtype"), $"tile {Main.tile[X + 4, Build.G].TileType} host {SharedInt("mtype")}"));
        yield return Host("purify", () =>
        {
            WorldGen.Convert(X, Build.G, BiomeConversionID.Purity, 6);
            for (int x = X - 3; x < X + 8; x++)
            {
                Tile t = Main.tile[x, Build.G];
                t.TileType = TileID.Grass;
            }

            NetMessage.SendTileSquare(-1, X - 3, Build.G - 1, 11, 3);
        }).Cleanup();
    }
}

public sealed class LiquidSync : MpTest
{
    public override string Group => "m2";

    static int X => Arena.SpawnX + 62;

    public override IEnumerable<Step> Steps()
    {
        yield return Host("pour water", () =>
        {
            Build.Clear(X - 3, 8);
            for (int x = X - 1; x <= X + 1; x++) WorldGen.PlaceTile(x, Build.G - 2, TileID.Stone, true, true);
            WorldGen.KillTile(X, Build.G - 2, false, false, true);
            Main.tile[X, Build.G - 1].LiquidAmount = 255;
            Main.tile[X, Build.G - 1].LiquidType = LiquidID.Water;
            WorldGen.SquareTileFrame(X, Build.G - 1);
            NetMessage.SendTileSquare(-1, X - 2, Build.G - 3, 5, 3);
            Liquid.AddWater(X, Build.G - 1);
        });
        yield return Settle(Side.Client, "wait", () => Main.tile[X, Build.G - 1].LiquidAmount > 0, 6);
        yield return Client("client", () => Check("water from the host reaches the client", Main.tile[X, Build.G - 1].LiquidAmount > 0, $"liquid {Main.tile[X, Build.G - 1].LiquidAmount}"));
        yield return Host("clear", () => Build.Clear(X - 3, 8)).Cleanup();
    }
}
