using System;
using Microsoft.Xna.Framework;
using Terraria;
using Terraria.ID;
using Terraria.ModLoader;

namespace CsBoost;

public static class Scenes
{
    static Vector2 anchor;

    public static readonly Scene[] All =
    {
        new("surface", p => At(p, Main.spawnTileX, Main.spawnTileY - 3), Hold, Nothing),
        new("cavern", p => { At(p, Main.maxTilesX / 2 + 300, (int)Main.rockLayer + 150); LightCave(); }, Hold, Nothing),
        new("torches", p => { At(p, Main.maxTilesX / 2 - 300, (int)Main.rockLayer + 120); Torches(); }, Hold, Nothing),
        new("ocean", p => At(p, 130, OceanTop(130) + 12), Hold, Nothing),
        new("underworld", p => At(p, Main.maxTilesX / 2, Main.maxTilesY - 130), Hold, Nothing),
        new("dust", p => At(p, Main.spawnTileX, Main.spawnTileY - 3), (p, f) => { Hold(p, f); Dusts(p, 5500); }, ClearDust),
        new("battle", p => At(p, Main.spawnTileX, Main.spawnTileY - 3), (p, f) => { Hold(p, f); Battle(p); }, ClearBattle),
        new("horde", p => At(p, Main.spawnTileX, Main.spawnTileY - 3), (p, f) => { Hold(p, f); Horde(p); }, ClearBattle),
        new("homing", p => At(p, Main.spawnTileX, Main.spawnTileY - 3), (p, f) => { Hold(p, f); Horde(p, 150, 300, Homing); }, ClearBattle),
        new("alltypes", p => { At(p, Main.spawnTileX, Main.spawnTileY - 3); nextType = 1; }, (p, f) => { Hold(p, f); AllTypes(p); }, ClearBattle),
        new("bosses", p => { At(p, Main.spawnTileX, Main.spawnTileY - 3); bossTurn = -1; }, (p, f) => { Hold(p, f); Main.dayTime = false; Bosses(p, f); }, ClearBattle),
        new("storm", p => At(p, Main.spawnTileX, Main.spawnTileY - 3), (p, f) => { Hold(p, f); Horde(p, 120, 250); Dusts(p, 4000); Rain(true); }, () => { ClearBattle(); ClearDust(); Rain(false); }),
        new("items", p => { At(p, Main.spawnTileX, Main.spawnTileY - 3); Items(p); }, Hold, ClearItems),
        new("run", p => { At(p, Main.spawnTileX - 225, Main.spawnTileY - 3); height = 0; }, Run, Nothing),
        new("cavernrun", p => { At(p, Main.maxTilesX / 2 - 700, (int)Main.rockLayer + 150); LightCave(520); height = -1; }, Run, Nothing),
        new("rain", p => { At(p, Main.spawnTileX, Main.spawnTileY - 3); Rain(true); }, (p, f) => { Hold(p, f); Rain(true); }, () => Rain(false)),
    };

    static void Nothing() { }

    static void At(Player p, int x, int y)
    {
        anchor = new Vector2(x * 16f, y * 16f);
        p.position = anchor;
        p.velocity = Vector2.Zero;
        Main.dayTime = true;
        Main.time = 27000;
    }

    static void Hold(Player p, int frame)
    {
        p.position = anchor;
        p.velocity = Vector2.Zero;
        p.fallStart = (int)(anchor.Y / 16f);
        Main.dayTime = true;
        Main.time = 27000;
    }

    static void Run(Player p, int frame)
    {
        int step = frame % 1200;
        float x = step < 600 ? step : 1200 - step;
        Hold(p, frame);
        p.position = anchor + new Vector2(x * 12f, 0);
        if (height < 0) return;
        float ground = Ground((int)(p.position.X / 16f)) * 16f - 48f;
        height = height == 0 ? ground : MathHelper.Lerp(height, ground, 0.1f);
        p.position.Y = height;
        p.fallStart = (int)(height / 16f);
    }

    // height followed by the run; below zero the scene keeps a straight line
    static float height;

    static int Ground(int x)
    {
        for (int y = 60; y < Main.worldSurface + 50; y++)
            if (Main.tile[x, y].HasTile && Main.tileSolid[Main.tile[x, y].TileType]) return y;
        return Main.spawnTileY;
    }

    static int OceanTop(int x)
    {
        for (int y = 60; y < Main.worldSurface + 50; y++)
            if (Main.tile[x, y].LiquidAmount > 200) return y;
        return (int)Main.worldSurface - 60;
    }

    static void LightCave(int reach = 66)
    {
        int cx = (int)(anchor.X / 16f), cy = (int)(anchor.Y / 16f);
        for (int x = cx - 66; x <= cx + reach; x += 6)
            for (int y = cy - 34; y <= cy + 34; y += 6)
                if (!Main.tile[x, y].HasTile)
                {
                    Tile t = Main.tile[x, y];
                    if (t.WallType == 0) t.WallType = WallID.Stone;
                    WorldGen.PlaceTile(x, y, TileID.Torches, true, false, -1, 0);
                }
    }

    static void Torches()
    {
        int cx = (int)(anchor.X / 16f), cy = (int)(anchor.Y / 16f);
        for (int x = cx - 70; x <= cx + 70; x++)
            for (int y = cy - 40; y <= cy + 40; y++)
            {
                bool floor = (y - cy) % 8 == 0;
                Tile t = Main.tile[x, y];
                t.LiquidAmount = 0;
                t.HasTile = floor;
                t.TileType = TileID.WoodBlock;
                t.WallType = WallID.Stone;
            }
        WorldGen.RangeFrame(cx - 70, cy - 40, cx + 70, cy + 40);
        for (int x = cx - 68; x <= cx + 68; x += 4)
            for (int y = cy - 33; y <= cy + 39; y += 8)
                WorldGen.PlaceTile(x, y, TileID.Torches, true, true, -1, (x + y & 0xff) % 8);
    }

    static void Dusts(Player p, int wanted)
    {
        int alive = 0;
        var dust = Main.dust;
        for (int i = 0; i < 6000; i++)
            if (dust[i].active) alive++;
        for (int k = alive; k < wanted; k++)
        {
            int i = Dust.NewDust(p.Center - new Vector2(600, 330), 1200, 660, k % 3 == 0 ? DustID.Torch : k % 3 == 1 ? DustID.Smoke : DustID.GemDiamond, 0f, 0f);
            if (i >= 6000) break;
            dust[i].noGravity = true;
        }
    }

    static void ClearDust()
    {
        var dust = Main.dust;
        for (int i = 0; i < 6000; i++) dust[i].active = false;
    }

    static readonly int[] Shots = { ProjectileID.WoodenArrowFriendly, ProjectileID.Bullet, ProjectileID.Fireball, ProjectileID.MagicMissile };

    static void Battle(Player p)
    {
        int foes = 0, shots = 0;
        var npcs = Main.npc;
        for (int i = 0; i < 200; i++)
            if (npcs[i].active && npcs[i].type == NPCID.Zombie) { foes++; npcs[i].life = npcs[i].lifeMax; npcs[i].timeLeft = 600; }
        for (int k = foes; k < 60; k++)
            NPC.NewNPC(p.GetSource_FromThis(), (int)p.Center.X + (k - 30) * 18, (int)p.Center.Y - 60, NPCID.Zombie);
        var projectiles = Main.projectile;
        for (int i = 0; i < 1000; i++)
            if (projectiles[i].active) shots++;
        for (int k = shots; k < 200; k++)
            Projectile.NewProjectile(p.GetSource_FromThis(), p.Center + new Vector2((k * 37 % 1100) - 550, -(k * 53 % 300)),
                new Vector2(k % 7 - 3, k % 5 - 2), Shots[k & 1], 1, 0f, p.whoAmI);
    }

    static void ClearBattle()
    {
        var npcs = Main.npc;
        for (int i = 0; i < 200; i++)
            if (npcs[i].active && !npcs[i].friendly) npcs[i].active = false;
        var projectiles = Main.projectile;
        for (int i = 0; i < 1000; i++) projectiles[i].active = false;
        ClearDust();
    }

    static readonly int[] Homing = { ProjectileID.ChlorophyteBullet, ProjectileID.Bee, ProjectileID.SpectreWrath, ProjectileID.ChlorophyteArrow };

    static readonly int[] Foes = { NPCID.Zombie, NPCID.DemonEye, NPCID.BlueSlime, NPCID.Skeleton };

    static void Horde(Player p, int npcCount = 190, int shotCount = 500, int[]? kinds = null)
    {
        int foes = 0, shots = 0;
        var npcs = Main.npc;
        for (int i = 0; i < 200; i++)
            if (npcs[i].active) { foes++; npcs[i].timeLeft = 600; if (!npcs[i].friendly) npcs[i].life = npcs[i].lifeMax; }
        for (int k = foes; k < npcCount; k++)
            NPC.NewNPC(p.GetSource_FromThis(), (int)p.Center.X + (k * 61 % 1300) - 650, (int)p.Center.Y - 40 - k * 29 % 250, Foes[k & 3]);
        var projectiles = Main.projectile;
        for (int i = 0; i < 1000; i++)
            if (projectiles[i].active) shots++;
        for (int k = shots; k < shotCount; k++)
            Projectile.NewProjectile(p.GetSource_FromThis(), p.Center + new Vector2((k * 37 % 1300) - 650, -(k * 53 % 300)),
                new Vector2(k % 7 - 3, k % 5 - 2), (kinds ?? Shots)[k & 3], 1, 0f, p.whoAmI);
    }

    static int nextType = 1;

    // every projectile of the game over and around a crowd; only Damage runs, no AI
    static void AllTypes(Player p)
    {
        Horde(p, 80, 0);
        for (int k = 0; k < 3; k++)
        {
            if (nextType >= ProjectileID.Count) nextType = 1;
            int type = nextType++;
            for (int n = 0; n < 4; n++)
            {
                int at = n;
                HitCheck.Run(() => Shoot(p, type, at, p.Center + new Vector2(at * 330 - 500 + type % 50, at % 2 * 60 - 90)), type, type * 4 + n + 1);
            }
        }
    }

    static void Shoot(Player p, int type, int n, Vector2 position)
    {
        var shot = Main.projectile[990 + n];
        shot.SetDefaults(type);
        shot.active = true;
        shot.whoAmI = 990 + n;
        shot.owner = p.whoAmI;
        shot.damage = 20;
        shot.friendly = true;
        shot.velocity = new Vector2(n * 4 - 6, 5f);
        shot.position = position;
        shot.ai[0] = (type + n) % 3;
        shot.localAI[0] = type * 7 % 60;
        shot.Damage();
        shot.active = false;
    }

    static readonly int[] BossTypes =
    {
        NPCID.KingSlime, NPCID.EyeofCthulhu, NPCID.EaterofWorldsHead, NPCID.BrainofCthulhu, NPCID.QueenBee, NPCID.SkeletronHead,
        NPCID.Deerclops, NPCID.QueenSlimeBoss, NPCID.Retinazer, NPCID.Spazmatism, NPCID.TheDestroyer, NPCID.SkeletronPrime,
        NPCID.Plantera, NPCID.Golem, NPCID.DukeFishron, NPCID.HallowBoss, NPCID.CultistBoss, NPCID.MoonLordCore,
    };

    const int BossFrames = 110;
    static int lastBoss, bossHits, bossTurn;

    // each boss with its own AI: shots flying at it, and every projectile type tried on its parts
    static void Bosses(Player p, int frame)
    {
        int turn = frame / BossFrames;
        if (turn != bossTurn)
        {
            ClearBattle();
            bossTurn = turn;
            if (turn >= BossTypes.Length) return;
            bossHits = HitCheck.Hits;
            lastBoss = NPC.NewNPC(p.GetSource_FromThis(), (int)p.Center.X + 60, (int)p.Center.Y - 220, BossTypes[turn]);
            return;
        }
        if (turn >= BossTypes.Length) return;
        var npcs = Main.npc;
        int parts = 0, at = -1;
        for (int i = 0; i < 200; i++)
            if (npcs[i].active && !npcs[i].friendly && frame % ++parts == 0) at = i;
        if (frame % BossFrames == BossFrames - 1)
            CsBoostMod.Log($"csboost BOSS {BossTypes[turn]} active={npcs[lastBoss].active && npcs[lastBoss].type == BossTypes[turn]} parts={parts} hits={HitCheck.Hits - bossHits} life={npcs[lastBoss].life}/{npcs[lastBoss].lifeMax}");
        if (at < 0) return;
        Vector2 target = npcs[at].Center;
        for (int k = 0; k < 2; k++)
        {
            Vector2 from = target + new Vector2(k * 500 - 250, -120);
            Projectile.NewProjectile(p.GetSource_FromThis(), from, Vector2.Normalize(target - from) * 12f, Shots[frame + k & 3], 20, 0f, p.whoAmI);
        }
        if (nextType >= ProjectileID.Count) nextType = 1;
        int type = nextType++;
        HitCheck.Run(() => Shoot(p, type, 0, target - new Vector2(8, 8)), type, frame + 1);
    }

    static void Items(Player p)
    {
        for (int k = 0; k < 400; k++)
            Item.NewItem(p.GetSource_FromThis(), p.Center + new Vector2((k * 41 % 1400) - 700, -60 - k % 9 * 20), ItemID.CopperShortsword + k % 40);
    }

    static void ClearItems()
    {
        var items = Main.item;
        for (int i = 0; i < 400; i++) items[i].TurnToAir();
    }

    static void Rain(bool on)
    {
        Main.raining = on;
        Main.maxRaining = Main.cloudAlpha = on ? 1f : 0f;
        Main.rainTime = on ? 60000 : 0;
    }
}
