using System;
using System.Collections.Generic;
using System.Linq;
using MpKit;
using Terraria;
using Terraria.ModLoader;

namespace CsMpSweep;

public sealed class CsMpSweepMod : MpTestMod
{
    public override void Load()
    {
        base.Load();
        Seen.Install();
    }

    public override IEnumerable<MpTest> CreateTests()
    {
        int order = 0;
        var items = Catalog.Items.Select(i => i.Type).ToArray();
        foreach (var batch in Batches(items, 30))
        {
            yield return new ItemDrop(batch.Items, Side.Host, batch.Index, order++);
            yield return new ItemDrop(batch.Items, Side.Client, batch.Index, order++);
        }

        foreach (var batch in Batches(items, 36)) yield return new ItemPickup(batch.Items, batch.Index, order++);
        yield return new ItemPrefixes(order++);
        var projectiles = Catalog.Projectiles.Select(p => p.Type).ToArray();
        foreach (var batch in Batches(projectiles, 12))
        {
            yield return new ProjectileSpawn(batch.Items, Side.Host, batch.Index, order++);
            yield return new ProjectileSpawn(batch.Items, Side.Client, batch.Index, order++);
        }

        foreach (var batch in Batches(Catalog.Npcs.Select(n => n.Type).ToArray(), 5)) yield return new NpcRoundTrip(batch.Items, batch.Index, order++);
        var tiles = Catalog.Tiles.Select(t => (int)t.Type).ToArray();
        foreach (var batch in Batches(tiles, 8))
        {
            yield return new TileRoundTrip(batch.Items, Side.Client, batch.Index, order++);
            yield return new TileRoundTrip(batch.Items, Side.Host, batch.Index, order++);
        }

        var walls = Catalog.Walls.Select(w => (int)w.Type).ToArray();
        yield return new WallRoundTrip(walls, Side.Client, order++);
        yield return new WallRoundTrip(walls, Side.Host, order++);
        var buffs = Catalog.Buffs.Select(b => b.Type).ToArray();
        yield return new PlayerBuffs(buffs, Side.Client, order++);
        yield return new PlayerBuffs(buffs, Side.Host, order++);
        yield return new NpcBuffs(buffs, order++);
        yield return new Mounts(Catalog.Mounts.Select(m => m.Type).ToArray(), Side.Client, order++);
        yield return new Mounts(Catalog.Mounts.Select(m => m.Type).ToArray(), Side.Host, order++);
    }

    static IEnumerable<(int Index, int[] Items)> Batches(int[] all, int size)
    {
        for (int i = 0; i * size < all.Length; i++) yield return (i + 1, all.Skip(i * size).Take(size).ToArray());
    }
}

public static class Catalog
{
    public static IEnumerable<Mod> Mods => ModLoader.Mods.Where(m => !m.Name.StartsWith("Cs", StringComparison.Ordinal));

    public static List<ModItem> Items => Mods.SelectMany(m => m.GetContent<ModItem>()).Where(i => i.Type > 0).ToList();

    public static List<ModProjectile> Projectiles => Mods.SelectMany(m => m.GetContent<ModProjectile>()).Where(p => p.Type > 0).ToList();

    public static List<ModNPC> Npcs => Mods.SelectMany(m => m.GetContent<ModNPC>()).Where(n => n.Type > 0).ToList();

    public static List<ModTile> Tiles => Mods.SelectMany(m => m.GetContent<ModTile>()).Where(t => t.Type > 0).ToList();

    public static List<ModWall> Walls => Mods.SelectMany(m => m.GetContent<ModWall>()).Where(w => w.Type > 0).ToList();

    public static List<ModBuff> Buffs => Mods.SelectMany(m => m.GetContent<ModBuff>()).Where(b => b.Type > 0).ToList();

    public static List<ModMount> Mounts => Mods.SelectMany(m => m.GetContent<ModMount>()).Where(m => m.Type > 0).ToList();

    public static List<ModPrefix> Prefixes => Mods.SelectMany(m => m.GetContent<ModPrefix>()).Where(p => p.Type > 0).ToList();

    public static string ItemName(int type) => ModContent.GetModItem(type)?.Name ?? $"item{type}";

    public static string ProjectileName(int type) => ProjectileLoader.GetProjectile(type)?.Name ?? $"proj{type}";

    public static string NpcName(int type) => ModContent.GetModNPC(type)?.Name ?? $"npc{type}";

    public static string TileName(int type) => ModContent.GetModTile(type)?.Name ?? $"tile{type}";

    public static string WallName(int type) => WallLoader.GetWall(type)?.Name ?? $"wall{type}";

    public static string BuffName(int type) => ModContent.GetModBuff(type)?.Name ?? $"buff{type}";
}

public static class Seen
{
    static readonly HashSet<int> projectiles = new();
    static bool installed;

    public static void Install()
    {
        if (installed) return;
        installed = true;
        On_Projectile.SetDefaults += (orig, self, type) =>
        {
            orig(self, type);
            lock (projectiles) projectiles.Add(type);
        };
    }

    public static void Reset()
    {
        lock (projectiles) projectiles.Clear();
    }

    public static bool Projectile(int type)
    {
        lock (projectiles) return projectiles.Contains(type);
    }
}
