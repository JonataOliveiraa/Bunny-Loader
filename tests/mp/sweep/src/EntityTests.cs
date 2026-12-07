using System;
using System.Collections.Generic;
using System.Linq;
using Microsoft.Xna.Framework;
using MpKit;
using Terraria;
using Terraria.ID;

namespace CsMpSweep;

public sealed class ProjectileSpawn : MpTest
{
    readonly int[] types;
    readonly Side from;
    readonly int index, order;

    public ProjectileSpawn(int[] types, Side from, int index, int order)
    {
        this.types = types;
        this.from = from;
        this.index = index;
        this.order = order;
    }

    public override string Group => "sweep";

    public override string Name => $"projectiles-{SideName(from)}-{index:D2}";

    public override int Order => order;

    public override MpTest Fresh() => new ProjectileSpawn(types, from, index, order);

    public override IEnumerable<Step> Steps()
    {
        Side other = OtherSide(from);
        yield return Everyone("position and reset", () =>
        {
            Arena.Teleport(IsHost ? Arena.SpawnX : Arena.SpawnX + 12);
            Seen.Reset();
        });
        yield return On(from, "spawn", () =>
        {
            for (int k = 0; k < types.Length; k++)
            {
                var pos = new Vector2((Arena.SpawnX + 30 + (k % 6) * 5) * 16f, (Arena.Ground - 6 - (k / 6) * 4) * 16f);
                int p = Projectile.NewProjectile(Me.GetSource_FromThis(), pos, Vector2.Zero, types[k], 0, 0f, Main.myPlayer, 0f, 0f, 0f, (Action<Projectile>?)null);
                Share($"p{k}", p);
                bool serverOnly = IsClient && (Main.projectile[p].hostile || ProjectileID.Sets.FallingBlockTileItem[types[k]] != null);
                Share($"so{k}", serverOnly ? 1 : 0);
            }
        });
        yield return Settle(other, "wait", () => types.All(Seen.Projectile), 5);
        yield return On(other, "check", () =>
        {
            for (int k = 0; k < types.Length; k++)
            {
                int t = types[k];
                string name = $"projectile/{Catalog.ProjectileName(t)}/from-{SideName(from)}";
                if (!Seen.Projectile(t) && SharedInt($"so{k}") == 1) Skip(name, "hostile or falling-block projectiles only come from the server");
                else Check(name, Seen.Projectile(t), Seen.Projectile(t) ? "" : "never created on this side");
            }
        });
        yield return On(from, "kill own", () =>
        {
            for (int i = 0; i < Main.maxProjectiles; i++)
            {
                Projectile p = Main.projectile[i];
                if (p.active && p.owner == Main.myPlayer) p.Kill();
            }
        }).Cleanup();
        yield return HostTicks(20).Cleanup();
    }
}

public sealed class NpcRoundTrip : MpTest
{
    readonly int[] types;
    readonly int index, order;

    public NpcRoundTrip(int[] types, int index, int order)
    {
        this.types = types;
        this.index = index;
        this.order = order;
    }

    public override string Group => "sweep";

    public override string Name => $"npcs-{index:D2}";

    public override int Order => order;

    public override MpTest Fresh() => new NpcRoundTrip(types, index, order);

    bool Alive(int k)
    {
        NPC n = Main.npc[SharedInt($"n{k}")];
        return n.active && n.type == types[k];
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("clear", () =>
        {
            Arena.ClearNpcs();
            Arena.ClearItems();
        });
        yield return Everyone("position", () => Arena.Teleport(IsHost ? Arena.SpawnX : Arena.SpawnX + 12));
        yield return Host("spawn", () =>
        {
            for (int k = 0; k < types.Length; k++)
            {
                int x = Arena.SpawnX + 40 + k * 10;
                int n = NPC.NewNPC(Me.GetSource_FromThis(), x * 16 + 8, (Arena.GroundAt(x) - 1) * 16, types[k]);
                Share($"n{k}", n);
                Share($"l{k}", Main.npc[n].life);
                Check($"npc/{Catalog.NpcName(types[k])}/spawn-on-host", n < Main.maxNPCs && Main.npc[n].type == types[k], $"index {n}");
            }
        });
        yield return Settle(Side.Client, "wait for the npcs", () => Enumerable.Range(0, types.Length).All(Alive), 6);
        yield return Host("still alive on the host", () =>
        {
            for (int k = 0; k < types.Length; k++) Share($"ha{k}", Alive(k) ? 1 : 0);
        });
        yield return Client("seen and strike", () =>
        {
            for (int k = 0; k < types.Length; k++)
            {
                bool alive = Alive(k);
                NPC n = Main.npc[SharedInt($"n{k}")];
                string seen = $"npc/{Catalog.NpcName(types[k])}/seen-by-client";
                if (SharedInt($"ha{k}") == 0)
                {
                    Skip(seen, "it despawned on the host as well (needs a parent or conditions)");
                    Share($"struck{k}", 0);
                    continue;
                }

                Check(seen, alive, alive ? "" : $"slot {SharedInt($"n{k}")}: active={n.active} type={n.type}");
                Share($"struck{k}", alive && !n.dontTakeDamage ? 1 : 0);
                if (alive && !n.dontTakeDamage) n.StrikeNPC(7, 0f, 1);
            }
        });
        yield return Settle(Side.Host, "wait for the hits", () => Enumerable.Range(0, types.Length).All(k => SharedInt($"struck{k}") == 0 || Hit(k)), 6);
        yield return Host("hits", () =>
        {
            for (int k = 0; k < types.Length; k++)
            {
                string name = $"npc/{Catalog.NpcName(types[k])}/hit-from-client";
                if (SharedInt($"struck{k}") == 0)
                {
                    Skip(name, "the client did not strike it (not seen or immune)");
                    continue;
                }

                NPC n = Main.npc[SharedInt($"n{k}")];
                Check(name, Hit(k), $"life {n.life} of {SharedInt($"l{k}")}, active={n.active}");
            }
        });
        yield return Client("watch the loot", () =>
        {
            LootWatch.Seen.Clear();
            LootWatch.On = true;
        });
        yield return Host("kill", () =>
        {
            var before = new List<int>();
            for (int i = 0; i < Main.maxItems; i++)
                if (Main.item[i].active) before.Add(i);
            Share("before", string.Join(",", before));
            for (int k = 0; k < types.Length; k++)
            {
                NPC n = Main.npc[SharedInt($"n{k}")];
                Share($"was{k}", Alive(k) ? 1 : 0);
                if (n.active && n.type == types[k]) n.StrikeNPC(n.lifeMax * 50 + 999999, 0f, 1);
            }
        });
        yield return Settle(Side.Host, "wait for the deaths", () => Enumerable.Range(0, types.Length).All(k => !Alive(k)), 8);
        yield return HostTicks(30);
        yield return Host("deaths and loot on the host", () =>
        {
            for (int k = 0; k < types.Length; k++)
            {
                string name = $"npc/{Catalog.NpcName(types[k])}/dies-on-host";
                if (SharedInt($"was{k}") == 0) Skip(name, "it was gone before the kill");
                else Check(name, !Alive(k), Alive(k) ? $"life {Main.npc[SharedInt($"n{k}")].life}" : "");
            }

            var before = new HashSet<string>(Shared("before").Split(',', StringSplitOptions.RemoveEmptyEntries));
            var loot = new List<string>();
            int instanced = 0;
            for (int i = 0; i < Main.maxItems; i++)
            {
                WorldItem it = Main.item[i];
                if (!it.active || before.Contains(i.ToString())) continue;
                if (it.instanced) instanced++;
                else loot.Add($"{i}:{it.type}");
            }

            Share("loot", string.Join(",", loot));
            Share("instanced", instanced);
        });
        yield return Settle(Side.Client, "wait for death and loot", () =>
            Enumerable.Range(0, types.Length).All(k => !Alive(k)) && MissingLoot().Count == 0, 6);
        yield return Client("death and loot", () =>
        {
            for (int k = 0; k < types.Length; k++)
            {
                if (SharedInt($"was{k}") == 0) continue;
                string name = Catalog.NpcName(types[k]);
                Check($"npc/{name}/death-seen", !Alive(k), Alive(k) ? $"still alive with {Main.npc[SharedInt($"n{k}")].life} life" : "");
            }

            int total = Shared("loot").Split(',', StringSplitOptions.RemoveEmptyEntries).Length;
            var missing = MissingLoot();
            if (total == 0) Skip($"npcs-{index:D2}/loot-synced", "no loot on the host");
            else Check($"npcs-{index:D2}/loot-synced", missing.Count == 0, $"{total - missing.Count}/{total} host items seen; missing {string.Join(",", missing.Take(8))}; {SharedInt("instanced")} instanced on the host");
        });
        yield return Client("stop watching", () => LootWatch.On = false).Cleanup();
        yield return Host("clear after", () =>
        {
            Arena.ClearNpcs();
            Arena.ClearItems();
        }).Cleanup();
    }

    bool Hit(int k)
    {
        NPC n = Main.npc[SharedInt($"n{k}")];
        return !n.active || n.type != types[k] || n.life < SharedInt($"l{k}");
    }

    List<string> MissingLoot()
    {
        var missing = new List<string>();
        if (!HasShared("loot")) return missing;
        foreach (string entry in Shared("loot").Split(',', StringSplitOptions.RemoveEmptyEntries))
        {
            var parts = entry.Split(':');
            int i = int.Parse(parts[0]), type = int.Parse(parts[1]);
            if ((!Main.item[i].active || Main.item[i].type != type) && !LootWatch.Seen.Contains(entry)) missing.Add(entry);
        }

        return missing;
    }
}

public sealed class LootWatch : Terraria.ModLoader.ModSystem
{
    public static bool On;

    public static readonly HashSet<string> Seen = new();

    public override void PostUpdateEverything()
    {
        if (!On) return;
        for (int i = 0; i < Main.maxItems; i++)
            if (Main.item[i].active) Seen.Add($"{i}:{Main.item[i].type}");
    }
}
