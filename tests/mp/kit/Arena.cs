using System;
using Microsoft.Xna.Framework;
using Terraria;
using Terraria.ID;

namespace MpKit;

public static class Arena
{
    public static int SpawnX => Main.spawnTileX;

    static readonly int[] natural =
    {
        TileID.Dirt, TileID.Grass, TileID.Stone, TileID.Sand, TileID.Mud, TileID.JungleGrass, TileID.ClayBlock,
        TileID.SnowBlock, TileID.IceBlock, TileID.CorruptGrass, TileID.CrimsonGrass, TileID.HallowedGrass,
        TileID.Ebonstone, TileID.Crimstone, TileID.Pearlstone, TileID.Silt, TileID.Slush, TileID.Ash
    };

    public static int GroundAt(int x)
    {
        TileData tiles = Main.tile;
        int first = -1;
        for (int y = Math.Max(10, Main.spawnTileY - 40); y < Main.maxTilesY - 10; y++)
        {
            Tile t = tiles[x, y];
            if (!t.HasTile || !Main.tileSolid[t.TileType] || Main.tileSolidTop[t.TileType]) continue;
            if (Array.IndexOf(natural, (int)t.TileType) >= 0) return y;
            if (first < 0) first = y;
        }

        return first >= 0 ? first : Main.spawnTileY;
    }

    static int ground = -1;

    public static int Ground
    {
        get
        {
            if (ground < 0 || Main.gameMenu) ground = GroundAt(SpawnX);
            return ground;
        }
    }

    public static Vector2 Standing(int tileX) => new(tileX * 16f + 8f - 10f, (GroundAt(tileX) - 3) * 16f);

    public static void Teleport(int tileX)
    {
        Player me = Main.LocalPlayer;
        me.position = Standing(tileX);
        me.velocity = Vector2.Zero;
        me.fallStart = (int)(me.position.Y / 16f);
        me.fallStart2 = me.fallStart;
        if (Main.netMode != 0) NetMessage.SendData(MessageID.PlayerControls, number: Main.myPlayer);
    }

    public static void Hover(int tileX, int tileY)
    {
        Player me = Main.LocalPlayer;
        me.position = new Vector2(tileX * 16f, (tileY - 1) * 16f);
        me.velocity = Vector2.Zero;
        me.fallStart = tileY;
        me.fallStart2 = tileY;
        if (Main.netMode != 0) NetMessage.SendData(MessageID.PlayerControls, number: Main.myPlayer);
    }

    public static void ClearAbove(int x0, int width, int height = 30, bool walls = true)
    {
        TileData tiles = Main.tile;
        int top = Ground - height;
        for (int x = x0; x < x0 + width; x++)
        {
            int ground = Math.Max(GroundAt(x), Ground);
            for (int y = Math.Max(5, top); y < ground; y++)
            {
                Tile t = tiles[x, y];
                if (t.HasTile) WorldGen.KillTile(x, y, noItem: true);
                if (walls && t.WallType != 0) WorldGen.KillWall(x, y);
                t.LiquidAmount = 0;
            }
        }

        if (Main.netMode != 0) NetMessage.SendTileSquare(-1, x0, top, width, height + 2);
    }

    public static void Floor(int x0, int width, int depth = 4)
    {
        TileData tiles = Main.tile;
        int g = Ground;
        for (int x = x0; x < x0 + width; x++)
        {
            for (int y = g; y < g + depth; y++)
            {
                Tile t = tiles[x, y];
                if (t.WallType != 0) WorldGen.KillWall(x, y);
                if (t.HasTile && (t.TileType == TileID.Dirt || t.TileType == TileID.Grass)) continue;
                if (t.HasTile) WorldGen.KillTile(x, y, false, false, true);
                WorldGen.PlaceTile(x, y, TileID.Dirt, true, true);
            }

            if (tiles[x, g].HasTile && tiles[x, g].TileType == TileID.Dirt) WorldGen.PlaceTile(x, g, TileID.Grass, true, true);
        }

        if (Main.netMode != 0) NetMessage.SendTileSquare(-1, x0, g, width, depth);
    }

    public static void ResetLocalPlayer()
    {
        Player me = Main.LocalPlayer;
        for (int i = 0; i < me.inventory.Length; i++) me.inventory[i].TurnToAir();
        for (int i = 0; i < me.armor.Length; i++) me.armor[i].TurnToAir();
        for (int i = 0; i < me.dye.Length; i++) me.dye[i].TurnToAir();
        for (int i = 0; i < me.miscEquips.Length; i++) me.miscEquips[i].TurnToAir();
        for (int i = 0; i < me.miscDyes.Length; i++) me.miscDyes[i].TurnToAir();
        me.trashItem.TurnToAir();
        for (int i = 0; i < me.buffType.Length; i++)
        {
            me.buffType[i] = 0;
            me.buffTime[i] = 0;
        }

        me.selectedItemState.Select(0);
        me.statLife = me.statLifeMax2;
        me.statMana = me.statManaMax2;
    }

    public static int EmptySlot(Player p)
    {
        for (int i = 0; i < 50; i++)
            if (p.inventory[i].IsAir) return i;
        return -1;
    }

    public static int CountItems(int type, Vector2 near, float radius = 400f)
    {
        int count = 0;
        for (int i = 0; i < Main.maxItems; i++)
        {
            WorldItem it = Main.item[i];
            if (it.active && it.type == type && Vector2.Distance(it.Center, near) < radius) count++;
        }

        return count;
    }

    public static int FindItem(Func<WorldItem, bool> match)
    {
        for (int i = 0; i < Main.maxItems; i++)
            if (Main.item[i].active && match(Main.item[i])) return i;
        return -1;
    }

    public static int FindNpc(Func<NPC, bool> match)
    {
        for (int i = 0; i < Main.maxNPCs; i++)
            if (Main.npc[i].active && match(Main.npc[i])) return i;
        return -1;
    }

    public static int FindProjectile(Func<Projectile, bool> match)
    {
        for (int i = 0; i < Main.maxProjectiles; i++)
            if (Main.projectile[i].active && match(Main.projectile[i])) return i;
        return -1;
    }

    public static void ClearItems()
    {
        for (int i = 0; i < Main.maxItems; i++)
        {
            WorldItem it = Main.item[i];
            if (!it.active) continue;
            it.TurnToAir();
            if (Main.netMode != 0) NetMessage.SendData(MessageID.SyncItem, number: i);
        }
    }

    public static void ClearNpcs(bool keepTown = true)
    {
        for (int i = 0; i < Main.maxNPCs; i++)
        {
            NPC n = Main.npc[i];
            if (!n.active || (keepTown && n.townNPC)) continue;
            n.active = false;
            n.life = 0;
            if (Main.netMode != 0) NetMessage.SendData(MessageID.SyncNPC, number: i);
        }
    }

    public static void ClearProjectiles()
    {
        for (int i = 0; i < Main.maxProjectiles; i++)
        {
            Projectile p = Main.projectile[i];
            if (!p.active) continue;
            p.Kill();
        }
    }
}
