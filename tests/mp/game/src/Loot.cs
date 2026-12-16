using System;
using System.Collections;
using System.Collections.Generic;
using System.Linq;
using System.Reflection;
using Microsoft.Xna.Framework;
using MpKit;
using Terraria;
using Terraria.ID;
using Terraria.ModLoader;

namespace CsMpGame;

public abstract class BossBagTest : MpTest
{
    public override string Group => "m6";

    protected abstract int BossType();

    protected abstract int BagType();

    static int WorldBags(int bag) => Enumerable.Range(0, Main.maxItems).Count(i => Main.item[i].active && Main.item[i].type == bag);

    static int HeldBags(Player p, int bag) => p.inventory.Take(50).Count(i => i.type == bag);

    static void GoToBag(int bag, int fallback)
    {
        int i = Arena.FindItem(w => w.type == bag);
        Arena.Teleport(i >= 0 ? (int)Main.item[i].Center.X / 16 : fallback);
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("expert world and a boss", () =>
        {
            Arena.ClearNpcs();
            Arena.ClearItems();
            Arena.ResetLocalPlayer();
            Share("mode", Main.GameMode);
            Main.GameMode = GameModeID.Expert;
            NetMessage.SendData(MessageID.WorldData);
            int n = NPC.NewNPC(Main.LocalPlayer.GetSource_FromThis(), (Arena.SpawnX + 40) * 16, (Arena.Ground - 8) * 16, BossType());
            NetMessage.SendData(MessageID.SyncNPC, number: n);
            Share("n", n);
            Share("boss", BossType());
            Share("bag", BagType());
        });
        yield return Settle(Side.Client, "the client sees the boss", () => Main.expertMode && Main.npc[SharedInt("n")].active && Main.npc[SharedInt("n")].type == SharedInt("boss"), 8);
        yield return Host("hurt it", () =>
        {
            NPC boss = Main.npc[SharedInt("n")];
            boss.life = boss.lifeMax / 2;
            boss.netUpdate = true;
            Share("life", boss.life);
        });
        yield return Settle(Side.Client, "life", () => Main.npc[SharedInt("n")].life == SharedInt("life"), 6);
        yield return Client("client", () =>
        {
            Check("the client runs in expert mode too", Main.expertMode);
            Check("the client sees the boss life set by the host", Main.npc[SharedInt("n")].life == SharedInt("life"), $"life {Main.npc[SharedInt("n")].life} host {SharedInt("life")}");
            Arena.ResetLocalPlayer();
        });
        yield return Host("both players hit it, then it dies", () =>
        {
            NPC boss = Main.npc[SharedInt("n")];
            Expect(boss.active && boss.type == SharedInt("boss"), "the boss is gone");
            for (int p = 0; p < Main.maxPlayers; p++) boss.playerInteraction[p] = Main.player[p].active;
            Share("bx", (int)boss.Center.X / 16);
            boss.dontTakeDamage = false;
            boss.life = 0;
            boss.checkDead();
        });
        yield return Settle(Side.Client, "the client's bag", () => WorldBags(SharedInt("bag")) > 0, 8);
        yield return Client("client gets a bag", () =>
        {
            Check("the client gets a treasure bag", WorldBags(SharedInt("bag")) > 0, $"bags {WorldBags(SharedInt("bag"))}");
            GoToBag(SharedInt("bag"), SharedInt("bx"));
        });
        yield return Settle(Side.Client, "the client picks it up", () => HeldBags(Me, SharedInt("bag")) > 0, 8);
        yield return Client("client holds it", () => Check("the client picks up its own bag", HeldBags(Me, SharedInt("bag")) > 0));
        yield return Host("host bag", () =>
        {
            Check("the host still has a bag of its own", WorldBags(SharedInt("bag")) + HeldBags(Me, SharedInt("bag")) > 0, $"world {WorldBags(SharedInt("bag"))} held {HeldBags(Me, SharedInt("bag"))}");
            GoToBag(SharedInt("bag"), SharedInt("bx"));
        });
        yield return Settle(Side.Host, "the host picks it up", () => HeldBags(Me, SharedInt("bag")) > 0, 8);
        yield return Host("host holds it", () => Check("the host picks up its own bag", HeldBags(Me, SharedInt("bag")) > 0));
        yield return Client("client back", () =>
        {
            Arena.ResetLocalPlayer();
            Arena.Teleport(Arena.SpawnX + 12);
        }).Cleanup();
        yield return Host("classic again", () =>
        {
            Main.GameMode = HasShared("mode") ? SharedInt("mode") : GameModeID.Normal;
            NetMessage.SendData(MessageID.WorldData);
            Arena.ClearNpcs();
            Arena.ClearItems();
            Arena.ResetLocalPlayer();
            Arena.Teleport(Arena.SpawnX);
        }).Cleanup();
        yield return Settle(Side.Client, "the client is back to classic", () => !Main.expertMode, 6).Cleanup();
    }
}

public sealed class BossBagVanilla : BossBagTest
{
    protected override int BossType() => NPCID.KingSlime;

    protected override int BagType() => ItemID.KingSlimeBossBag;
}

public sealed class BossBagMod : BossBagTest
{
    protected override int BossType() => Sample.Npc("MinionBossBody");

    protected override int BagType() => Sample.Item("MinionBossBag");
}

public sealed class TravelShopVanilla : MpTest
{
    public override string Group => "m3";

    static string Shop() => string.Join(",", Enumerable.Range(0, Main.travelShop.Length).Select(i => Main.travelShop[i]));

    public override IEnumerable<Step> Steps()
    {
        yield return Host("roll the shop", () =>
        {
            InventoryStorage.SetupTravelShop();
            Main.travelShop[0] = Sample.Item("ExampleItem");
            Main.travelShop[1] = ModContent.ItemType<DataItem>();
            NetMessage.SendData(MessageID.TravelMerchantItems);
            Share("shop", Shop());
        });
        yield return Settle(Side.Client, "wait", () => Shop() == Shared("shop"), 6);
        yield return Client("client", () =>
        {
            Check("the client gets the traveling merchant's shop", Shop() == Shared("shop"), $"client {Shop()} host {Shared("shop")}");
            Check("mod items keep their type in the shop message", Main.travelShop[0] == Sample.Item("ExampleItem") && Main.travelShop[1] == ModContent.ItemType<DataItem>(), $"{Main.travelShop[0]},{Main.travelShop[1]}");
        });
    }
}

public sealed class TravelShopMod : MpTest
{
    public override string Group => "m7";

    static Type? Merchant() => AppDomain.CurrentDomain.GetAssemblies().Select(a => a.GetType("ExampleMod.Content.NPCs.ExampleTravelingMerchant", false)).FirstOrDefault(t => t != null);

    static IList? Items() => Merchant()?.GetField("shopItems", BindingFlags.Public | BindingFlags.Static)?.GetValue(null) as IList;

    static string Describe()
    {
        IList? items = Items();
        if (items == null) return "(no list)";
        return string.Join(",", items.Cast<object>().Select(o => o is Item i ? $"{i.type}x{i.stack}" : "?"));
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("roll the mod merchant's shop", () =>
        {
            Type? merchant = Merchant();
            Expect(merchant != null, "ExampleTravelingMerchant not found");
            object? shop = merchant!.GetField("Shop", BindingFlags.Public | BindingFlags.Static)?.GetValue(null);
            Expect(shop != null, "no Shop");
            var fresh = shop!.GetType().GetMethod("GenerateNewInventoryList")!.Invoke(shop, null) as IEnumerable;
            IList items = Items()!;
            items.Clear();
            foreach (object o in fresh!) items.Add(o);
            Expect(items.Count > 0, "the shop rolled nothing");
            NetMessage.SendData(MessageID.WorldData);
            Share("shop", Describe());
        });
        yield return Settle(Side.Client, "wait", () => Describe() == Shared("shop"), 8);
        yield return Client("client", () => Check("a mod NPC's shop sent by ModSystem.NetSend reaches the client", Describe() == Shared("shop"), $"client {Describe()} host {Shared("shop")}"));
    }
}

public sealed class SentryLimitClient : MpTest
{
    public override string Group => "m5";

    const int Type = ProjectileID.SpiderHiver;

    static int Mine(int owner) => Enumerable.Range(0, Main.maxProjectiles).Count(i => Main.projectile[i].active && Main.projectile[i].type == Type && Main.projectile[i].owner == owner);

    public override IEnumerable<Step> Steps()
    {
        yield return Host("clear", () => Arena.ClearProjectiles());
        yield return Client("place two sentries", () =>
        {
            Share("owner", Main.myPlayer);
            for (int k = 0; k < 2; k++)
            {
                Vector2 at = new((Arena.SpawnX + 14 + k * 3) * 16f, (Arena.Ground - 2) * 16f);
                Projectile.NewProjectile(Me.GetSource_FromThis(), at, Vector2.Zero, Type, 10, 0f, Main.myPlayer);
                Me.UpdateMaxTurrets();
            }

            Share("local", Mine(Main.myPlayer));
            Share("max", Me.maxTurrets);
        });
        yield return Settle(Side.Host, "wait", () => Mine(SharedInt("owner")) == Math.Min(2, SharedInt("max")), 6);
        yield return Host("host", () =>
        {
            int seen = Mine(SharedInt("owner"));
            Check("the host sees the client's sentries capped by its turret limit", seen == Math.Min(2, SharedInt("max")), $"host sees {seen}, client has {SharedInt("local")}, limit {SharedInt("max")}");
            int i = Arena.FindProjectile(p => p.type == Type);
            Check("a sentry from the client is a sentry on the host", i >= 0 && Main.projectile[i].sentry);
        });
        yield return Host("clear", () => Arena.ClearProjectiles()).Cleanup();
    }
}

public sealed class DustStaysLocal : MpTest
{
    public override string Group => "m8";

    static int Type => ModContent.TryFind("ExampleMod", "Sparkle", out ModDust d) ? d.Type : -1;

    static int Count() => Enumerable.Range(0, Main.maxDust).Count(i => Main.dust[i].active && Main.dust[i].type == Type);

    public override IEnumerable<Step> Steps()
    {
        yield return Client("before", () => Share("before", Count()));
        yield return Host("make dust", () =>
        {
            Expect(Type > 0, "no Sparkle dust");
            Vector2 at = new((Arena.SpawnX + 12) * 16f, (Arena.Ground - 3) * 16f);
            for (int k = 0; k < 30; k++) Dust.NewDust(at, 16, 16, Type);
            Share("host", Count());
        });
        yield return ClientTicks(30);
        yield return Client("client", () =>
        {
            Check("the host made the mod dust", SharedInt("host") > 0, $"host {SharedInt("host")}");
            Check("mod dust made by the host stays on the host", Count() <= SharedInt("before"), $"client {SharedInt("before")} -> {Count()}");
        });
    }
}
