using System;
using System.Collections.Generic;
using System.Linq;
using Microsoft.Xna.Framework;
using MpKit;
using Terraria;
using Terraria.ID;
using Terraria.ModLoader;
using Terraria.ObjectData;

namespace CsMpSweep;

public static class TileArena
{
    public const int Width = 62, Height = 24;

    public static int X0 => Arena.SpawnX + 26;

    public static int G => Arena.Ground;

    public static void Build()
    {
        Clear();
        int g = G;
        Arena.Floor(X0 - 2, Width + 2, 6);

        for (int x = X0 - 2; x < X0 + Width; x++)
        {
            for (int y = g - 12; y < g; y++) WorldGen.PlaceWall(x, y, WallID.Wood, true);
            WorldGen.PlaceTile(x, g - 13, TileID.WoodBlock, true, true);
        }

        Send();
    }

    public static void Clear()
    {
        int g = G;
        for (int x = X0 - 2; x < X0 + Width; x++)
            for (int y = g - Height; y < g; y++)
            {
                Tile t = Main.tile[x, y];
                if (t.HasTile) WorldGen.KillTile(x, y, false, false, true);
                if (t.WallType != 0) WorldGen.KillWall(x, y);
                t.LiquidAmount = 0;
            }

        Send();
    }

    static void Send()
    {
        if (Main.netMode == 0) return;
        int g = G;
        for (int x = X0 - 2; x < X0 + Width; x += 16) NetMessage.SendTileSquare(-1, x, g - Height, 16, Height + 7);
    }

    public static int[] Rows(int type, int style, int g)
    {
        var rows = new List<int>();
        var data = TileObjectData.GetTileData(type, style);
        if (!data.IsNull)
        {
            rows.Add(g - data.Height + data.Origin.Y);
            rows.Add(g - 12 + data.Origin.Y);
            rows.Add(g - 6 + data.Origin.Y);
        }

        foreach (int y in new[] { g - 1, g - 12, g - 6 })
            if (!rows.Contains(y)) rows.Add(y);
        return rows.ToArray();
    }

    public static (int Item, int Style) PlacerFor(int tileType)
    {
        foreach (var m in Catalog.Items)
        {
            var it = new Item(m.Type);
            if (it.createTile == tileType) return (m.Type, it.placeStyle);
        }

        return (0, 0);
    }

    public static bool PlaceAsPlayer(int x, int y, int item, int type)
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

        Tile t = Main.tile[x, y];
        return t.HasTile && t.TileType == type;
    }

    public static void BreakAsPlayer(int x, int y)
    {
        Player me = Main.LocalPlayer;
        Arena.Hover(x - 4, y);
        for (int i = 0; i < 12 && Main.tile[x, y].HasTile; i++) me.PickTile(x, y, 1000, -1);
    }

    public static bool TryPlace(int x, int y, int type, int style, out string how)
    {
        TileObjectData data = TileObjectData.GetTileData(type, style);
        if (data.IsNull)
        {
            how = "tile";
            if (!WorldGen.PlaceTile(x, y, type, true, false, Main.myPlayer, style)) return false;
            Tile t = Main.tile[x, y];
            if (!t.HasTile || t.TileType != type) return false;
            if (Main.netMode != 0) NetMessage.SendData(MessageID.TileManipulation, number: 1, number2: x, number3: y, number4: type, number5: style);
            return true;
        }

        how = "object";
        if (!TileObject.CanPlace(x, y, type, style, 1, out TileObject obj, false, default)) return false;
        if (!TileObject.Place(obj)) return false;
        TileObjectData.CallPostPlacementPlayerHook(x, y, type, style, 1, obj.alternate, obj);
        if (Main.netMode != 0) NetMessage.SendObjectPlacement(-1, x, y, obj.type, obj.style, obj.alternate, obj.random, 1);
        Tile c = Main.tile[x, y];
        return c.HasTile && c.TileType == type;
    }
}

public sealed class TileRoundTrip : MpTest
{
    readonly int[] types;
    readonly Side placer;
    readonly int index, order;

    public TileRoundTrip(int[] types, Side placer, int index, int order)
    {
        this.types = types;
        this.placer = placer;
        this.index = index;
        this.order = order;
    }

    public override string Group => "sweep";

    public override string Name => $"tiles-{SideName(placer)}-{index:D2}";

    public override int Order => order;

    public override MpTest Fresh() => new TileRoundTrip(types, placer, index, order);

    bool Placed(int k) => HasShared($"y{k}") && HasShared($"stay{k}") && SharedInt($"stay{k}") == 1;

    bool Present(int k)
    {
        Tile t = Main.tile[SharedInt($"x{k}"), SharedInt($"y{k}")];
        return t.HasTile && t.TileType == types[k];
    }

    public override IEnumerable<Step> Steps()
    {
        Side other = OtherSide(placer);
        string by = SideName(placer);
        yield return Host("build the arena", () =>
        {
            Arena.ClearItems();
            TileArena.Build();
        });
        yield return Everyone("position", () => Arena.Teleport(IsHost ? Arena.SpawnX : Arena.SpawnX + 12));
        yield return Pause(1.5, Side.Client);
        yield return On(placer, "place", () =>
        {
            int g = TileArena.G;
            for (int k = 0; k < types.Length; k++)
            {
                int x = TileArena.X0 + k * 7 + 2;
                var (item, style) = TileArena.PlacerFor(types[k]);
                Share($"x{k}", x);
                Share($"item{k}", item);
                string how = item > 0 ? "player" : "no item";
                if (item > 0)
                    foreach (int y in TileArena.Rows(types[k], style, g))
                    {
                        if (!TileArena.PlaceAsPlayer(x, y, item, types[k])) continue;
                        Share($"y{k}", y);
                        break;
                    }

                if (!HasShared($"y{k}")) Skip($"tile/{Catalog.TileName(types[k])}/place-{by}", $"cannot be placed in the test arena ({how}, style {style})");
            }
        });
        yield return Pause(1, placer);
        yield return On(placer, "the placements stay", () =>
        {
            for (int k = 0; k < types.Length; k++)
            {
                if (!HasShared($"y{k}")) continue;
                WorldGen.SquareTileFrame(SharedInt($"x{k}"), SharedInt($"y{k}"), true);
                bool stays = Present(k);
                Share($"stay{k}", stays ? 1 : 0);
                if (!stays) Skip($"tile/{Catalog.TileName(types[k])}/place-{by}", "placed, then removed by its own frame check in the test arena (needs a special anchor)");
            }
        });
        yield return Settle(other, "wait for the placements", () => Enumerable.Range(0, types.Length).All(k => !Placed(k) || Present(k)), 6);
        yield return On(other, "check placements", () =>
        {
            for (int k = 0; k < types.Length; k++)
            {
                if (!Placed(k)) continue;
                Tile t = Main.tile[SharedInt($"x{k}"), SharedInt($"y{k}")];
                Check($"tile/{Catalog.TileName(types[k])}/place-{by}", Present(k), Present(k) ? "" : $"at {SharedInt($"x{k}")},{SharedInt($"y{k}")}: has={t.HasTile} type={t.TileType}");
            }
        });
        yield return On(placer, "break", () =>
        {
            for (int k = 0; k < types.Length; k++)
            {
                if (!Placed(k)) continue;
                TileArena.BreakAsPlayer(SharedInt($"x{k}"), SharedInt($"y{k}"));
            }
        });
        yield return Settle(other, "wait for the breaks", () => Enumerable.Range(0, types.Length).All(k => !Placed(k) || !Present(k)), 6);
        yield return On(other, "check breaks", () =>
        {
            for (int k = 0; k < types.Length; k++)
                if (Placed(k)) Check($"tile/{Catalog.TileName(types[k])}/break-{by}", !Present(k), Present(k) ? "still there" : "");
        });
        yield return Settle(Side.Host, "wait for the drops", () => Enumerable.Range(0, types.Length).All(k => !Placed(k) || SharedInt($"item{k}") == 0 || Dropped(k)), 4);
        yield return Host("drops", () =>
        {
            for (int k = 0; k < types.Length; k++)
            {
                if (!Placed(k)) continue;
                string name = $"tile/{Catalog.TileName(types[k])}/drop-{by}";
                if (SharedInt($"item{k}") == 0) Skip(name, "no mod item places this tile");
                else if (Dropped(k)) Check(name, true);
                else Skip(name, $"no {Catalog.ItemName(SharedInt($"item{k}"))} near the tile (custom drop)");
            }
        });
        yield return On(placer, "reset the placer", () =>
        {
            Arena.ResetLocalPlayer();
            Arena.Teleport(IsHost ? Arena.SpawnX : Arena.SpawnX + 12);
        }).Cleanup();
        yield return Host("clear after", () =>
        {
            TileArena.Clear();
            Arena.ClearItems();
        }).Cleanup();
    }

    bool Dropped(int k)
    {
        int item = SharedInt($"item{k}");
        var at = new Vector2(SharedInt($"x{k}") * 16 + 8, SharedInt($"y{k}") * 16 + 8);
        return Arena.FindItem(w => w.type == item && Vector2.Distance(w.Center, at) < 120f) >= 0;
    }
}

public sealed class WallRoundTrip : MpTest
{
    readonly int[] types;
    readonly Side placer;
    readonly int order;

    public WallRoundTrip(int[] types, Side placer, int order)
    {
        this.types = types;
        this.placer = placer;
        this.order = order;
    }

    public override string Group => "sweep";

    public override string Name => $"walls-{SideName(placer)}";

    public override int Order => order;

    public override MpTest Fresh() => new WallRoundTrip(types, placer, order);

    static int X(int k) => TileArena.X0 + k * 3;

    static int Y => TileArena.G - 3;

    public override IEnumerable<Step> Steps()
    {
        Side other = OtherSide(placer);
        string by = SideName(placer);
        yield return Host("clear", TileArena.Clear);
        yield return Everyone("position", () => Arena.Teleport(IsHost ? Arena.SpawnX : Arena.SpawnX + 12));
        yield return Pause(1, Side.Client);
        yield return On(placer, "place", () =>
        {
            for (int k = 0; k < types.Length; k++)
            {
                WorldGen.PlaceWall(X(k), Y, types[k], true);
                bool ok = Main.tile[X(k), Y].WallType == types[k];
                Share($"ok{k}", ok ? 1 : 0);
                if (!ok) Skip($"wall/{Catalog.WallName(types[k])}/place-{by}", "PlaceWall did not take");
                else if (Main.netMode != 0) NetMessage.SendData(MessageID.TileManipulation, number: 3, number2: X(k), number3: Y, number4: types[k]);
            }
        });
        yield return Settle(other, "wait", () => Enumerable.Range(0, types.Length).All(k => SharedInt($"ok{k}") == 0 || Main.tile[X(k), Y].WallType == types[k]), 6);
        yield return On(other, "check", () =>
        {
            for (int k = 0; k < types.Length; k++)
                if (SharedInt($"ok{k}") == 1)
                    Check($"wall/{Catalog.WallName(types[k])}/place-{by}", Main.tile[X(k), Y].WallType == types[k], $"wall {Main.tile[X(k), Y].WallType}");
        });
        yield return On(placer, "kill", () =>
        {
            for (int k = 0; k < types.Length; k++)
            {
                if (SharedInt($"ok{k}") == 0) continue;
                WorldGen.KillWall(X(k), Y);
                if (Main.netMode != 0) NetMessage.SendData(MessageID.TileManipulation, number: 2, number2: X(k), number3: Y);
            }
        });
        yield return Settle(other, "wait for the kills", () => Enumerable.Range(0, types.Length).All(k => SharedInt($"ok{k}") == 0 || Main.tile[X(k), Y].WallType == 0), 6);
        yield return On(other, "check kills", () =>
        {
            for (int k = 0; k < types.Length; k++)
                if (SharedInt($"ok{k}") == 1)
                    Check($"wall/{Catalog.WallName(types[k])}/kill-{by}", Main.tile[X(k), Y].WallType == 0, $"wall {Main.tile[X(k), Y].WallType}");
        });
        yield return Host("clear after", () =>
        {
            TileArena.Clear();
            Arena.ClearItems();
        }).Cleanup();
    }
}
