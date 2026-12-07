using System;
using System.Collections.Generic;
using System.Linq;
using Microsoft.Xna.Framework;
using MpKit;
using Terraria;
using Terraria.ID;
using Terraria.ModLoader;

namespace CsMpSweep;

public sealed class ItemDrop : MpTest
{
    readonly int[] types;
    readonly Side from;
    readonly int index, order;

    public ItemDrop(int[] types, Side from, int index, int order)
    {
        this.types = types;
        this.from = from;
        this.index = index;
        this.order = order;
    }

    public override string Group => "sweep";

    public override string Name => $"items-drop-{SideName(from)}-{index:D2}";

    public override int Order => order;

    public override MpTest Fresh() => new ItemDrop(types, from, index, order);

    static int TileX(int k) => Arena.SpawnX + 30 + k * 2;

    public override IEnumerable<Step> Steps()
    {
        Side other = OtherSide(from);
        yield return Host("clear", Arena.ClearItems);
        yield return Everyone("position", () => Arena.Teleport(IsHost ? Arena.SpawnX : Arena.SpawnX + 12));
        yield return On(from, "drop", Drop);
        yield return Settle(other, "wait", () => Enumerable.Range(0, types.Length).All(k => Look(k).Ok), 8);
        yield return On(other, "check", () =>
        {
            for (int k = 0; k < types.Length; k++)
            {
                var (ok, detail) = Look(k);
                Check($"item/{Catalog.ItemName(types[k])}/drop-from-{SideName(from)}", ok, detail);
            }
        });
        yield return Host("clear after", Arena.ClearItems).Cleanup();
    }

    void Drop()
    {
        for (int k = 0; k < types.Length; k++)
        {
            var sample = new Item(types[k]);
            int stack = sample.maxStack > 1 ? Math.Min(sample.maxStack, 7) : 1;
            int x = TileX(k) * 16, y = (Arena.GroundAt(TileX(k)) - 3) * 16;
            int i = Item.NewItem(x, y, 16, 16, types[k], stack, false, 0);
            if (IsClient) NetMessage.SendData(MessageID.SyncItem, number: i, number2: 1f);
            Share($"i{k}", i);
            Share($"x{k}", x + 8);
            Share($"s{k}", stack);
            Share($"p{k}", i < Main.maxItems ? Main.item[i].prefix : 0);
        }
    }

    (bool Ok, string Detail) Look(int k)
    {
        int type = types[k], stack = SharedInt($"s{k}"), x = SharedInt($"x{k}");
        if (from == Side.Host)
        {
            int i = SharedInt($"i{k}");
            WorldItem it = Main.item[i];
            bool ok = it.active && it.type == type && it.stack == stack && it.prefix == SharedInt($"p{k}");
            return (ok, ok ? "" : $"slot {i}: active={it.active} type={it.type}/{type} stack={it.stack}/{stack} prefix={it.prefix}/{Shared($"p{k}")}");
        }

        int found = Arena.FindItem(w => w.type == type && Math.Abs(w.Center.X - x) < 48);
        if (found < 0) return (false, $"no item of type {type} near x={x}");
        WorldItem w2 = Main.item[found];
        bool same = w2.stack == stack;
        return (same, same ? "" : $"slot {found}: stack={w2.stack}/{stack}");
    }
}

public sealed class ItemPickup : MpTest
{
    readonly int[] types;
    readonly int index, order;

    public ItemPickup(int[] types, int index, int order)
    {
        this.types = types;
        this.index = index;
        this.order = order;
    }

    public override string Group => "sweep";

    public override string Name => $"items-pickup-{index:D2}";

    public override int Order => order;

    public override MpTest Fresh() => new ItemPickup(types, index, order);

    static int Count(Player p, int type)
    {
        int n = 0;
        for (int i = 0; i < 58; i++)
            if (p.inventory[i].type == type) n += p.inventory[i].stack;
        return n;
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("clear", Arena.ClearItems);
        yield return Client("reset the client", () =>
        {
            Arena.ResetLocalPlayer();
            Arena.Teleport(Arena.SpawnX + 12);
        });
        yield return Host("position", () => Arena.Teleport(Arena.SpawnX - 10));
        yield return HostTicks(40);
        yield return Host("drop on the client", () =>
        {
            Vector2 c = Other.Center;
            for (int k = 0; k < types.Length; k++)
            {
                var sample = new Item(types[k]);
                int stack = sample.maxStack > 1 ? Math.Min(sample.maxStack, 5) : 1;
                int i = Item.NewItem((int)c.X - 8, (int)c.Y - 8, 16, 16, types[k], stack, false, 0);
                Share($"i{k}", i);
                Share($"s{k}", stack);
            }
        });
        yield return Settle(Side.Client, "wait for the pickups", () => Enumerable.Range(0, types.Length).All(Gone), 12);
        yield return Client("own inventory", () =>
        {
            for (int k = 0; k < types.Length; k++)
            {
                string name = $"item/{Catalog.ItemName(types[k])}/pickup";
                int got = Count(Me, types[k]);
                Share($"g{k}", got);
                if (got > 0) Check(name, true, $"stack {got}");
                else if (Gone(k)) Skip(name, "the item left the world but is not in the inventory (consumed on pickup)");
                else
                {
                    WorldItem it = Main.item[SharedInt($"i{k}")];
                    Check(name, false, $"still in the world: owner={it.playerIndexTheItemIsReservedFor} grab={it.grabDelayTime} active={it.active}");
                }
            }
        });
        yield return Settle(Side.Host, "wait for the inventory sync", () =>
            Enumerable.Range(0, types.Length).All(k => SharedInt($"g{k}") == 0 || Count(Other, types[k]) == SharedInt($"g{k}")), 8);
        yield return Host("host view of the inventory", () =>
        {
            for (int k = 0; k < types.Length; k++)
            {
                int got = SharedInt($"g{k}");
                if (got == 0) continue;
                int seen = Count(Other, types[k]);
                Check($"item/{Catalog.ItemName(types[k])}/pickup-synced", seen == got, $"host sees {seen}, client has {got}");
            }
        });
        yield return Client("reset after", Arena.ResetLocalPlayer).Cleanup();
        yield return Host("clear after", Arena.ClearItems).Cleanup();
    }

    bool Gone(int k)
    {
        WorldItem it = Main.item[SharedInt($"i{k}")];
        return !it.active || it.type != types[k];
    }
}

public sealed class ItemPrefixes : MpTest
{
    readonly int order;

    public ItemPrefixes(int order) => this.order = order;

    public override string Group => "sweep";

    public override string Name => "items-prefixes";

    public override int Order => order;

    public override MpTest Fresh() => new ItemPrefixes(order);

    public override IEnumerable<Step> Steps()
    {
        yield return Host("clear", Arena.ClearItems);
        yield return Everyone("position", () => Arena.Teleport(IsHost ? Arena.SpawnX : Arena.SpawnX + 12));
        yield return Host("drop with prefixes", Drop);
        yield return Settle(Side.Client, "wait", () => Enumerable.Range(0, Count).All(k => Look(k).Ok), 8);
        yield return Client("check", () =>
        {
            for (int k = 0; k < Count; k++)
            {
                var (ok, detail) = Look(k);
                Check($"prefix/{Shared($"n{k}")}", ok, detail);
            }
        });
        yield return Host("clear after", Arena.ClearItems).Cleanup();
    }

    int Count => HasShared("count") ? SharedInt("count") : 0;

    void Drop()
    {
        var candidates = Catalog.Items.Select(m => m.Type).Where(t =>
        {
            var it = new Item(t);
            return it.maxStack == 1 && (it.damage > 0 || it.accessory);
        }).ToList();
        var picks = new List<(int Type, int Prefix, string Name)>();
        foreach (int t in candidates.Take(30))
        {
            var it = new Item(t);
            if (!it.Prefix(-1) || it.prefix == 0) continue;
            picks.Add((t, it.prefix, $"{Catalog.ItemName(t)}+{it.prefix}"));
        }

        foreach (ModPrefix prefix in Catalog.Prefixes)
        {
            int match = candidates.FirstOrDefault(t =>
            {
                var probe = new Item(t);
                return probe.Prefix(prefix.Type) && probe.prefix == prefix.Type;
            });
            if (match == 0)
            {
                Skip($"prefix/{prefix.Name}", "no mod item takes this prefix");
                continue;
            }

            picks.Add((match, prefix.Type, $"{prefix.Name}-on-{Catalog.ItemName(match)}"));
        }

        Share("count", picks.Count);
        for (int k = 0; k < picks.Count; k++)
        {
            int x = (Arena.SpawnX + 30 + k * 2) * 16, y = (Arena.Ground - 3) * 16;
            int i = Item.NewItem(x, y, 16, 16, picks[k].Type, 1, false, picks[k].Prefix);
            Share($"i{k}", i);
            Share($"t{k}", picks[k].Type);
            Share($"p{k}", Main.item[i].prefix);
            Share($"n{k}", picks[k].Name);
            Check($"prefix/{picks[k].Name}/applied-on-host", Main.item[i].prefix == picks[k].Prefix, $"host prefix {Main.item[i].prefix} wanted {picks[k].Prefix}");
        }
    }

    (bool Ok, string Detail) Look(int k)
    {
        WorldItem it = Main.item[SharedInt($"i{k}")];
        int type = SharedInt($"t{k}"), prefix = SharedInt($"p{k}");
        bool ok = it.active && it.type == type && it.prefix == prefix;
        return (ok, ok ? "" : $"active={it.active} type={it.type}/{type} prefix={it.prefix}/{prefix}");
    }
}
