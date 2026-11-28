using System;
using System.Collections.Generic;
using System.Linq;
using Microsoft.Xna.Framework;
using MpKit;
using Terraria;
using Terraria.ID;
using Terraria.ModLoader;

namespace CsMpGame;

public sealed class TypeLimits : MpTest
{
    public override string Group => "m3";

    static int[] Counts() => new[] { ItemLoader.ItemCount, ProjectileLoader.ProjectileCount, NPCLoader.NPCCount, TileLoader.TileCount, WallLoader.WallCount, BuffLoader.BuffCount, PrefixLoader.PrefixCount };

    static readonly string[] Names = { "items", "projectiles", "npcs", "tiles", "walls", "buffs", "prefixes" };

    static readonly int[] Limits = { 32767, 32767, 32767, 65535, 65535, 65535, 255 };

    public override IEnumerable<Step> Steps()
    {
        yield return Host("host counts", () =>
        {
            int[] c = Counts();
            for (int k = 0; k < c.Length; k++)
            {
                Share($"c{k}", c[k]);
                Check($"{Names[k]} fit the network field", c[k] <= Limits[k], $"{c[k]} of {Limits[k]}");
            }
        });
        yield return Client("same counts on the client", () =>
        {
            int[] c = Counts();
            for (int k = 0; k < c.Length; k++) Check($"{Names[k]} count matches the host", c[k] == SharedInt($"c{k}"), $"client {c[k]} host {SharedInt($"c{k}")}");
        });
    }
}

public sealed class BuffPotionClient : MpTest
{
    public override string Group => "m3";

    public override IEnumerable<Step> Steps()
    {
        yield return Client("drink", () =>
        {
            Arena.ResetLocalPlayer();
            int potion = Sample.Item("ExampleBuffPotion");
            Me.inventory[0].SetDefaults(potion, default);
            Me.inventory[0].stack = 3;
            Share("buff", Me.inventory[0].buffType);
            Me.QuickBuff();
            Check("the potion was used", Me.inventory[0].stack == 2, $"stack {Me.inventory[0].stack}");
            Check("the buff is on the client", Me.HasBuff(Me.inventory[0].buffType > 0 ? Me.inventory[0].buffType : SharedInt("buff")));
        });
        yield return Settle(Side.Host, "wait", () => Other.HasBuff(SharedInt("buff")) && Other.inventory[0].stack == 2, 6);
        yield return Host("host", () =>
        {
            Check("host sees the buff", Other.HasBuff(SharedInt("buff")), $"buff {SharedInt("buff")}");
            Check("host sees the stack go down", Other.inventory[0].stack == 2, $"stack {Other.inventory[0].stack}");
        });
        yield return Client("reset", Arena.ResetLocalPlayer).Cleanup();
    }
}

public sealed class HealingPotionClient : MpTest
{
    public override string Group => "m3";

    public override IEnumerable<Step> Steps()
    {
        yield return Client("hurt and drink", () =>
        {
            Arena.ResetLocalPlayer();
            Sample.Env("god", false);
            Me.creativeGodMode = false;
            Me.statLife = 40;
            NetMessage.SendData(MessageID.PlayerLifeMana, number: Main.myPlayer);
            Me.inventory[0].SetDefaults(Sample.Item("ExampleHealingPotion"), default);
            Me.inventory[0].stack = 2;
            Me.potionDelay = 0;
            Me.QuickHeal();
            Share("life", Me.statLife);
            Check("the potion heals on the client", Me.statLife > 40, $"life {Me.statLife}");
        });
        yield return Settle(Side.Host, "wait", () => Other.statLife == SharedInt("life"), 6);
        yield return Host("host", () => Check("host sees the healed life", Other.statLife == SharedInt("life"), $"host {Other.statLife} client {SharedInt("life")}"));
        yield return Client("god again", () =>
        {
            Sample.Env("god", true);
            Arena.ResetLocalPlayer();
        }).Cleanup();
    }
}

public sealed class ReforgeClient : MpTest
{
    public override string Group => "m3";

    public override IEnumerable<Step> Steps()
    {
        yield return Client("reforge", () =>
        {
            Arena.ResetLocalPlayer();
            Me.inventory[0].SetDefaults(Sample.Item("ExampleSword"), default);
            int prefix = 0;
            for (int i = 0; i < 40 && prefix == 0; i++)
            {
                Me.inventory[0].ResetPrefix();
                Me.inventory[0].Prefix(-2);
                prefix = Me.inventory[0].prefix;
            }

            Expect(prefix != 0, "no prefix after 40 rolls");
            Share("p", prefix);
        });
        yield return Settle(Side.Host, "wait", () => Other.inventory[0].prefix == SharedInt("p"), 6);
        yield return Host("host", () => Check("host sees the reforged prefix", Other.inventory[0].prefix == SharedInt("p"), $"host {Other.inventory[0].prefix} client {SharedInt("p")}"));
        yield return Client("reset", Arena.ResetLocalPlayer).Cleanup();
    }
}

public sealed class CoinsPickup : MpTest
{
    public override string Group => "m3";

    static long Coins(Player p)
    {
        long sum = 0;
        for (int i = 0; i < 58; i++)
        {
            Item it = p.inventory[i];
            if (it.type == ItemID.CopperCoin) sum += it.stack;
            else if (it.type == ItemID.SilverCoin) sum += it.stack * 100L;
            else if (it.type == ItemID.GoldCoin) sum += it.stack * 10000L;
            else if (it.type == ItemID.PlatinumCoin) sum += it.stack * 1000000L;
        }

        return sum;
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Client("reset", () =>
        {
            Arena.ResetLocalPlayer();
            Arena.Teleport(Arena.SpawnX + 12);
        });
        yield return Host("drop coins on the client", () =>
        {
            Arena.Teleport(Arena.SpawnX - 10);
            Vector2 c = Other.Center;
            Item.NewItem((int)c.X - 8, (int)c.Y - 8, 16, 16, ItemID.PlatinumCoin, 2, false, 0);
            Item.NewItem((int)c.X - 8, (int)c.Y - 8, 16, 16, ItemID.GoldCoin, 50, false, 0);
            Item.NewItem((int)c.X - 8, (int)c.Y - 8, 16, 16, ItemID.SilverCoin, 3, false, 0);
        });
        yield return Settle(Side.Client, "pick up", () => Coins(Me) >= 2500300, 8);
        yield return Client("client coins", () =>
        {
            Share("coins", Coins(Me));
            Check("the client picks up the coins", Coins(Me) == 2500300, $"coins {Coins(Me)}");
        });
        yield return Settle(Side.Host, "wait", () => Coins(Other) == long.Parse(Shared("coins")), 6);
        yield return Host("host", () => Check("host sees the client's coins", Coins(Other) == long.Parse(Shared("coins")), $"host sees {Coins(Other)}"));
        yield return Client("reset after", Arena.ResetLocalPlayer).Cleanup();
        yield return Host("clear", Arena.ClearItems).Cleanup();
    }
}

public sealed class StackAndHostPickup : MpTest
{
    public override string Group => "m3";

    public override IEnumerable<Step> Steps()
    {
        yield return Host("reset host", () =>
        {
            Arena.ClearItems();
            Arena.ResetLocalPlayer();
            Arena.Teleport(Arena.SpawnX - 20);
        });
        yield return Client("drop a stack", () =>
        {
            Arena.Teleport(Arena.SpawnX + 12);
            int x = (Arena.SpawnX + 4) * 16;
            int i = Item.NewItem(x, (Arena.Ground - 3) * 16, 16, 16, Sample.Item("ExampleItem"), 99, false, 0);
            NetMessage.SendData(MessageID.SyncItem, number: i, number2: 1f);
            var data = new Item(ModContent.ItemType<DataItem>());
            int j = Item.NewItem(x + 32, (Arena.Ground - 3) * 16, 16, 16, data.type, 1, false, 0);
            if (Main.item[j].inner.ModItem is DataItem d) d.Value = 777;
            NetMessage.SendData(MessageID.SyncItem, number: j, number2: 1f);
            Arena.Teleport(Arena.SpawnX + 150);
        });
        yield return Settle(Side.Host, "wait", () => Arena.FindItem(w => w.type == Sample.Item("ExampleItem") && w.stack == 99) >= 0 && Arena.FindItem(w => w.type == ModContent.ItemType<DataItem>()) >= 0, 6);
        yield return Host("host sees the drops", () =>
        {
            Check("a stack of 99 dropped by the client", Arena.FindItem(w => w.type == Sample.Item("ExampleItem") && w.stack == 99) >= 0);
            int j = Arena.FindItem(w => w.type == ModContent.ItemType<DataItem>());
            Check("a mod item with data dropped by the client", j >= 0 && Main.item[j].inner.ModItem is DataItem d && d.Value == 777, j >= 0 && Main.item[j].inner.ModItem is DataItem d2 ? $"value {d2.Value}" : "missing");
            Arena.Teleport(Arena.SpawnX + 4);
        });
        yield return Settle(Side.Host, "the host picks them up", () => Me.inventory.Take(50).Any(i => i.type == ModContent.ItemType<DataItem>()) && Me.inventory.Take(50).Sum(i => i.type == Sample.Item("ExampleItem") ? i.stack : 0) == 99, 20);
        yield return Host("host inventory", () =>
        {
            Check("the host picked up all 99", Me.inventory.Take(50).Sum(i => i.type == Sample.Item("ExampleItem") ? i.stack : 0) == 99);
            Item data = Me.inventory.Take(50).FirstOrDefault(i => i.type == ModContent.ItemType<DataItem>());
            Check("the host keeps the mod data", data.ModItem is DataItem d && d.Value == 777, data.ModItem is DataItem d2 ? $"value {d2.Value}" : "missing");
        });
        yield return Settle(Side.Client, "wait for the host inventory", () => Other.inventory.Take(50).Sum(i => i.type == Sample.Item("ExampleItem") ? i.stack : 0) == 99, 6);
        yield return Client("client sees the host inventory", () =>
        {
            Check("client sees the host's 99", Other.inventory.Take(50).Sum(i => i.type == Sample.Item("ExampleItem") ? i.stack : 0) == 99);
            Item data = Other.inventory.Take(50).FirstOrDefault(i => i.type == ModContent.ItemType<DataItem>());
            Check("client sees the host's mod data", data.ModItem is DataItem d && d.Value == 777, data.ModItem is DataItem d2 ? $"value {d2.Value}" : "missing");
        });
        yield return Host("reset after", () =>
        {
            Arena.ResetLocalPlayer();
            Arena.ClearItems();
            Arena.Teleport(Arena.SpawnX);
        }).Cleanup();
        yield return Client("client back", () => Arena.Teleport(Arena.SpawnX + 12)).Cleanup();
    }
}
