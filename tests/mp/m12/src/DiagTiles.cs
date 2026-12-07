using System;
using System.Collections.Generic;
using MpKit;
using Terraria;
using Terraria.ID;
using Terraria.ModLoader;
using Terraria.ObjectData;

namespace CsMpM12;

public sealed class DiagPlaceWatch : ModSystem
{
    public static bool On;

    public override void Load()
    {
        On_WorldGen.PlaceTile += (orig, i, j, type, mute, forced, plr, style) =>
        {
            bool r = orig(i, j, type, mute, forced, plr, style);
            if (On && type >= 600) Mod.Logger.Info($"csmp diag PlaceTile {i},{j} type={type} style={style} plr={plr} forced={forced} -> {r} now={Main.tile[i, j].HasTile}:{Main.tile[i, j].TileType} net={Main.netMode}");
            return r;
        };
    }
}

public sealed class DiagStubbornTiles : MpTest
{
    public override string Group => "diag";

    static readonly string[] names = { "ExampleChair", "ExampleTable", "ExampleBed", "ExampleWorkbench", "ExampleStatue", "ExampleToilet", "ExampleClock", "ExampleSapling", "ExampleDoorClosed", "ExampleHerb", "ExampleGemsparkBlockOff", "ExampleVine", "TileObjectDataShowcase", "Example3x2RubbleFake", "MinionBossTrophy" };

    static string Floor(int x, int g)
    {
        var cells = new List<string>();
        for (int y = g - 1; y <= g + 1; y++)
        {
            Tile t = Main.tile[x, y];
            cells.Add($"{y}:{(t.HasTile ? t.TileType.ToString() : "-")}/{t.WallType}");
        }

        return string.Join(" ", cells);
    }

    static int X(int k) => Arena.SpawnX + 24 + k * 6;

    static int TileOf(string name) => ModContent.TryFind("ExampleMod", name, out ModTile t) ? t.Type : -1;

    static int ItemFor(int tile)
    {
        foreach (Mod m in ModLoader.Mods)
            foreach (ModItem i in m.GetContent<ModItem>())
                if (new Item(i.Type).createTile == tile) return i.Type;
        return 0;
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Everyone("watch", () =>
        {
            DiagPlaceWatch.On = true;
            DiagHooksSystem.On = true;
        });
        yield return Host("arena", () =>
        {
            int g = Arena.Ground;
            Arena.ClearAbove(Arena.SpawnX + 20, names.Length * 6 + 8, 20);
            Arena.Floor(Arena.SpawnX + 20, names.Length * 6 + 8);
            for (int x = Arena.SpawnX + 20; x < Arena.SpawnX + 24 + names.Length * 6; x++)
            {
                for (int y = g - 12; y < g; y++) WorldGen.PlaceWall(x, y, WallID.Wood, true);
                WorldGen.PlaceTile(x, g - 13, TileID.WoodBlock, true, true);
            }

            NetMessage.SendTileSquare(-1, Arena.SpawnX + 20, g - 14, names.Length * 6 + 8, 15);
        });
        yield return Pause(2);
        yield return Host("host places each as a player", () =>
        {
            int g = Arena.Ground;
            Player me = Me;
            for (int k = 0; k < names.Length; k++)
            {
                int tile = TileOf(names[k]), item = ItemFor(tile);
                if (tile < 0 || item == 0)
                {
                    Log($"{names[k]}: tile {tile} item {item}");
                    continue;
                }

                var data = TileObjectData.GetTileData(tile, 0);
                var rows = new List<int>();
                if (!data.IsNull) rows.AddRange(new[] { g - data.Height + data.Origin.Y, g - 12 + data.Origin.Y, g - 6 + data.Origin.Y });
                rows.AddRange(new[] { g - 1, g - 12, g - 6 });
                Log($"{names[k]}: tile {tile} size {(data.IsNull ? "1x1" : $"{data.Width}x{data.Height} origin {data.Origin.X},{data.Origin.Y}")} rows {string.Join(",", rows)}");
                foreach (int y in rows)
                {
                    Arena.Hover(X(k) - 4, y);
                    me.inventory[0].SetDefaults(item, default);
                    me.inventory[0].stack = me.inventory[0].maxStack;
                    me.selectedItemState.Select(0);
                    Player.tileTargetX = X(k);
                    Player.tileTargetY = y;
                    me.itemAnimation = Math.Max(2, me.inventory[0].useAnimation);
                    me.itemTime = 0;
                    me.controlUseItem = true;
                    me.PlaceThing_Tiles(true);
                    me.itemAnimation = 0;
                    me.controlUseItem = false;
                    if (Main.tile[X(k), y].HasTile && Main.tile[X(k), y].TileType == tile)
                    {
                        Log($"{names[k]}: placed by the host at {X(k)},{y} g={g} floor {Floor(X(k), g)}");
                        Share($"y{k}", y);
                        break;
                    }
                }
            }

            Arena.ResetLocalPlayer();
            Arena.Teleport(Arena.SpawnX);
        });
        yield return Pause(3);
        yield return Client("what the client got", () =>
        {
            for (int k = 0; k < names.Length; k++)
            {
                if (!HasShared($"y{k}")) continue;
                Tile t = Main.tile[X(k), SharedInt($"y{k}")];
                Log($"{names[k]}: client has {t.HasTile}:{t.TileType} at {X(k)},{SharedInt($"y{k}")} g={Arena.Ground} floor {Floor(X(k), Arena.Ground)}");
            }
        });
        yield return Everyone("stop", () =>
        {
            DiagPlaceWatch.On = false;
            DiagHooksSystem.On = false;
        }).Cleanup();
        yield return Host("clear", () => Arena.ClearAbove(Arena.SpawnX + 20, names.Length * 6 + 8, 20)).Cleanup();
    }
}

public sealed class DiagAnchors : MpTest
{
    public override string Group => "diag";

    static readonly (string Mod, string Name, int Vanilla, int Item)[] cases =
    {
        ("ExampleMod", "ExampleChandelier", -1, 0),
        ("ExampleMod", "ExampleWideBannerTile", -1, 0),
        ("ExampleMod", "ExampleAnimatedTile", -1, 0),
        ("ExampleMod", "ExampleCutTile", -1, 0),
        ("ExampleMod", "Example3x2RubbleFake", -1, 0),
        ("ExampleMod", "ExampleDoorClosed", -1, 0),
        ("", "Chandelier", TileID.Chandeliers, ItemID.CopperChandelier),
        ("", "Banner", TileID.Banners, ItemID.RedBanner),
        ("", "ClosedDoor", TileID.ClosedDoor, ItemID.WoodenDoor),
    };

    static int ItemFor(int tile)
    {
        foreach (Mod m in ModLoader.Mods)
            foreach (ModItem i in m.GetContent<ModItem>())
                if (new Item(i.Type).createTile == tile) return i.Type;
        return 0;
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("place in open air", () =>
        {
            int g = Arena.Ground, x0 = Arena.SpawnX + 30;
            Arena.ClearAbove(x0 - 4, cases.Length * 8 + 8, 24);
            Arena.Floor(x0 - 4, cases.Length * 8 + 8);
            for (int k = 0; k < cases.Length; k++)
            {
                var c = cases[k];
                int tile = c.Vanilla >= 0 ? c.Vanilla : ModContent.TryFind(c.Mod, c.Name, out ModTile t) ? t.Type : -1;
                int item = c.Item > 0 ? c.Item : ItemFor(tile);
                int x = x0 + k * 8, y = g - 8;
                if (tile < 0 || item == 0)
                {
                    Log($"{c.Name}: tile {tile} item {item}");
                    continue;
                }

                bool can = TileObject.CanPlace(x, y, tile, new Item(item).placeStyle, 1, out _, true, default);
                Player me = Me;
                Arena.Hover(x - 4, y);
                me.inventory[0].SetDefaults(item, default);
                me.inventory[0].stack = me.inventory[0].maxStack;
                me.selectedItemState.Select(0);
                Player.tileTargetX = x;
                Player.tileTargetY = y;
                me.itemAnimation = Math.Max(2, me.inventory[0].useAnimation);
                me.itemTime = 0;
                me.controlUseItem = true;
                me.PlaceThing_Tiles(true);
                me.itemAnimation = 0;
                me.controlUseItem = false;
                bool placed = Main.tile[x, y].HasTile && Main.tile[x, y].TileType == tile;
                WorldGen.SquareTileFrame(x, y, true);
                bool stays = Main.tile[x, y].HasTile && Main.tile[x, y].TileType == tile;
                Log($"{c.Name}: canPlace(open air)={can} placedByPlayer={placed} afterFrame={stays}");
            }

            Arena.ResetLocalPlayer();
            Arena.Teleport(Arena.SpawnX);
            Arena.ClearAbove(x0 - 4, cases.Length * 8 + 8, 24);
        });
    }
}

public sealed class DiagStay : MpTest
{
    public override string Group => "diag";

    static readonly string[] names = { "ExampleChandelier", "ExampleWideBannerTile", "ExampleAnimatedTile", "ExampleCutTile", "ExampleDoorClosed", "Example3x2RubbleFake", "ExampleChair" };

    static int ItemFor(int tile)
    {
        foreach (Mod m in ModLoader.Mods)
            foreach (ModItem i in m.GetContent<ModItem>())
                if (new Item(i.Type).createTile == tile) return i.Type;
        return 0;
    }

    static int StyleOf(Tile tile, TileObjectData data)
    {
        int x = tile.TileFrameX / Math.Max(1, data.CoordinateFullWidth), y = tile.TileFrameY / Math.Max(1, data.CoordinateFullHeight);
        return (data.StyleHorizontal ? y / Math.Max(1, data.StyleLineSkip) * Math.Max(1, data.StyleWrapLimit) + x : x / Math.Max(1, data.StyleLineSkip) * Math.Max(1, data.StyleWrapLimit) + y) / Math.Max(1, data.StyleMultiplier);
    }

    static string Replica(int i, int j, int type)
    {
        Tile cell = Main.tile[i, j];
        var data = TileObjectData.GetTileData(cell.TileType, StyleOf(cell, TileObjectData.GetTileData(type, 0, 0)), 0);
        var any = TileObjectData.GetTileData(type, 0, 0);
        if (data.IsNull) data = any;
        int style = StyleOf(cell, any);
        int partFrameX = cell.TileFrameX % data.CoordinateFullWidth, partFrameY = cell.TileFrameY % data.CoordinateFullHeight;
        int partX = partFrameX / (data.CoordinateWidth + data.CoordinatePadding), partY = 0, remaining = partFrameY;
        var heights = data.CoordinateHeights;
        while (partY + 1 < data.Height && remaining - heights[partY] - data.CoordinatePadding >= 0)
        {
            remaining -= heights[partY] + data.CoordinatePadding;
            partY++;
        }

        int left = i - partX, top = j - partY;
        bool whole = true;
        for (int x = left; x < left + data.Width; x++)
            for (int y = top; y < top + data.Height; y++)
                if (!Main.tile[x, y].HasTile || Main.tile[x, y].TileType != type) whole = false;
        bool breakable = TileID.Sets.BreakableWhenPlacing[type];
        TileID.Sets.BreakableWhenPlacing[type] = true;
        bool can0 = TileObject.CanPlace(left + data.Origin.X, top + data.Origin.Y, type, style, 0, out _, true, default);
        bool can1 = TileObject.CanPlace(left + data.Origin.X, top + data.Origin.Y, type, style, 1, out _, true, default);
        bool canm = TileObject.CanPlace(left + data.Origin.X, top + data.Origin.Y, type, style, -1, out _, true, default);
        TileID.Sets.BreakableWhenPlacing[type] = breakable;
        return $"frame={cell.TileFrameX},{cell.TileFrameY} style={style} part={partX},{partY} topLeft={left},{top} size={data.Width}x{data.Height} origin={data.Origin.X},{data.Origin.Y} whole={whole} canPlace dir0={can0} dir1={can1} dir-1={canm}";
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Everyone("place and frame", () =>
        {
            int g = Arena.Ground, x0 = Arena.SpawnX + (IsHost ? 30 : 110);
            int width = names.Length * 9 + 6;
            Arena.ClearAbove(x0 - 4, width, 24);
            Arena.Floor(x0 - 4, width);
            for (int x = x0 - 4; x < x0 - 4 + width; x++)
            {
                for (int y = g - 12; y < g; y++) WorldGen.PlaceWall(x, y, WallID.Wood, true);
                WorldGen.PlaceTile(x, g - 13, TileID.WoodBlock, true, true);
            }

            if (Main.netMode != 0) NetMessage.SendTileSquare(-1, x0 - 4, g - 14, width, 16);
            for (int k = 0; k < names.Length; k++)
            {
                if (!ModContent.TryFind("ExampleMod", names[k], out ModTile mt)) continue;
                int tile = mt.Type, item = ItemFor(tile), x = x0 + k * 9;
                var data = TileObjectData.GetTileData(tile, 0, 0);
                bool hangs = !data.IsNull && (int)data.AnchorTop.type != 0;
                int y = data.IsNull ? g - 1 : hangs ? g - 12 + data.Origin.Y : g - data.Height + data.Origin.Y;
                bool placed;
                if (item > 0)
                {
                    Player me = Me;
                    Arena.Hover(x - 4, y);
                    me.inventory[0].SetDefaults(item, default);
                    me.inventory[0].stack = me.inventory[0].maxStack;
                    me.selectedItemState.Select(0);
                    Player.tileTargetX = x;
                    Player.tileTargetY = y;
                    me.itemAnimation = Math.Max(2, me.inventory[0].useAnimation);
                    me.itemTime = 0;
                    me.controlUseItem = true;
                    me.PlaceThing_Tiles(true);
                    me.itemAnimation = 0;
                    me.controlUseItem = false;
                }
                else if (TileObject.CanPlace(x, y, tile, 0, 1, out TileObject obj, false, default))
                {
                    TileObject.Place(obj);
                }

                placed = Main.tile[x, y].HasTile && Main.tile[x, y].TileType == tile;
                string before = placed ? Replica(x, y, tile) : "";
                WorldGen.SquareTileFrame(x, y, true);
                bool stays = Main.tile[x, y].HasTile && Main.tile[x, y].TileType == tile;
                Log($"{SideName(IsHost ? Side.Host : Side.Client)} {names[k]} at {x},{y} hangs={hangs} item={item} placed={placed} afterFrame={stays} {before}");
            }

            Arena.ResetLocalPlayer();
            Arena.Teleport(IsHost ? Arena.SpawnX : Arena.SpawnX + 12);
        });
        yield return Pause(1);
        yield return Everyone("clear", () =>
        {
            int x0 = Arena.SpawnX + (IsHost ? 30 : 110);
            Arena.ClearAbove(x0 - 4, names.Length * 9 + 6, 24);
        }).Cleanup();
    }
}
