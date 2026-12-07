using System;
using System.Collections.Generic;
using System.Linq;
using Microsoft.Xna.Framework;
using MpKit;
using Terraria;
using Terraria.ID;
using Terraria.GameContent;
using Terraria.ModLoader;

namespace CsMpGame;

static class Npcs
{
    public static int Count(int type) => Enumerable.Range(0, Main.maxNPCs).Count(i => Main.npc[i].active && Main.npc[i].type == type);

    public static int First(int type) => Arena.FindNpc(n => n.type == type);
}

public sealed class BossSummonedByClient : MpTest
{
    public override string Group => "m6";

    public override IEnumerable<Step> Steps()
    {
        yield return Host("clear", () =>
        {
            Arena.ClearNpcs();
            int boss = Sample.Npc("MinionBossBody");
            Share("boss", boss);
            Check("MinionBossBody is allowed to be summoned by clients", NPCID.Sets.MPAllowedEnemies[boss]);
        });
        yield return Client("ask the server for the boss", () => NetMessage.SendData(MessageID.SpawnBossUseLicenseStartEvent, number: Main.myPlayer, number2: SharedInt("boss")));
        yield return Settle(Side.Host, "wait", () => Npcs.Count(SharedInt("boss")) > 0, 8);
        yield return Host("host", () =>
        {
            Check("the server spawns the boss for the client", Npcs.Count(SharedInt("boss")) == 1, $"bosses {Npcs.Count(SharedInt("boss"))}");
            Share("n", Npcs.First(SharedInt("boss")));
        });
        yield return Settle(Side.Client, "wait on the client", () => Npcs.Count(SharedInt("boss")) == 1, 6);
        yield return Client("client", () =>
        {
            Check("the client sees the boss", Npcs.Count(SharedInt("boss")) == 1);
            int n = Npcs.First(SharedInt("boss"));
            Check("same slot on both sides", n == SharedInt("n"), $"client slot {n} host slot {SharedInt("n")}");
            if (n >= 0) Check("it is a boss on the client", Main.npc[n].boss);
        });
        yield return Host("clear", () => Arena.ClearNpcs()).Cleanup();
    }
}

public sealed class BossSummonItemByClient : MpTest
{
    public override string Group => "m6";

    public override IEnumerable<Step> Steps()
    {
        yield return Host("clear", () => Arena.ClearNpcs());
        yield return Client("use the summon item", () =>
        {
            var item = new Item(Sample.Item("MinionBossSummonItem"));
            Expect(item.ModItem != null, "no ModItem");
            Expect(item.ModItem!.CanUseItem(Me), "CanUseItem refused");
            item.ModItem.UseItem(Me);
        });
        yield return Settle(Side.Host, "wait", () => Npcs.Count(Sample.Npc("MinionBossBody")) > 0, 8);
        yield return Host("host", () => Check("the summon item works from a client", Npcs.Count(Sample.Npc("MinionBossBody")) == 1, $"bosses {Npcs.Count(Sample.Npc("MinionBossBody"))}"));
        yield return Host("clear", () => Arena.ClearNpcs()).Cleanup();
    }
}

public sealed class WormSegments : MpTest
{
    public override string Group => "m6";

    static int Segments()
    {
        int head = Sample.Npc("ExampleWormHead"), body = Sample.Npc("ExampleWormBody"), tail = Sample.Npc("ExampleWormTail");
        return Enumerable.Range(0, Main.maxNPCs).Count(i => Main.npc[i].active && (Main.npc[i].type == head || Main.npc[i].type == body || Main.npc[i].type == tail));
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("spawn a worm", () =>
        {
            Arena.ClearNpcs();
            NPC.NewNPC(Me.GetSource_FromThis(), (Arena.SpawnX + 30) * 16, (Arena.Ground - 10) * 16, Sample.Npc("ExampleWormHead"));
        });
        yield return HostTicks(30);
        yield return Host("count", () =>
        {
            Share("segments", Segments());
            Check("the head spawns its segments on the host", Segments() > 2, $"segments {Segments()}");
        });
        yield return Settle(Side.Client, "wait", () => Segments() == SharedInt("segments"), 6);
        yield return Client("client", () => Check("the client sees every segment", Segments() == SharedInt("segments"), $"client {Segments()} host {SharedInt("segments")}"));
        yield return Host("clear", () => Arena.ClearNpcs()).Cleanup();
    }
}

public sealed class BannerKillCount : MpTest
{
    public override string Group => "m6";

    static int Banner => BannerSystem.NPCtoBanner(Sample.Npc("ExampleCustomAISlimeNPC"));

    static int HeldBanners(Player p) => p.inventory.Take(58).Sum(i => i.type == Sample.Item("ExampleCustomAISlimeNPCBanner") ? i.stack : 0);

    public override IEnumerable<Step> Steps()
    {
        yield return Host("kill fifty slimes", () =>
        {
            Arena.ClearNpcs();
            Arena.ClearItems();
            int type = Sample.Npc("ExampleCustomAISlimeNPC");
            int banner = Banner;
            Expect(banner > 0, "the mod NPC has no banner");
            int before = BannerSystem.GetKillCount(banner), claimable = BannerSystem.claimableBanners[banner];
            for (int k = 0; k < 50; k++)
            {
                int n = NPC.NewNPC(Me.GetSource_FromThis(), (Arena.SpawnX + 30) * 16, (Arena.Ground - 2) * 16, type);
                Main.npc[n].StrikeNPC(99999, 0f, 1);
            }

            int after = BannerSystem.GetKillCount(banner), claimableAfter = BannerSystem.claimableBanners[banner];
            Check("the host counts fifty kills", after - before == 50, $"{before} -> {after}");
            Check("the kills make banners claimable", claimableAfter > claimable, $"{claimable} -> {claimableAfter}");
            Share("kills", after);
            Share("claimable", claimableAfter);
        });
        yield return Settle(Side.Client, "wait", () => BannerSystem.GetKillCount(Banner) == SharedInt("kills") && BannerSystem.claimableBanners[Banner] == SharedInt("claimable"), 8);
        yield return Client("client counts and claims", () =>
        {
            Check("the kill count reaches the client", BannerSystem.GetKillCount(Banner) == SharedInt("kills"), $"client {BannerSystem.GetKillCount(Banner)} host {SharedInt("kills")}");
            Check("the claimable banners reach the client", BannerSystem.claimableBanners[Banner] == SharedInt("claimable"), $"client {BannerSystem.claimableBanners[Banner]} host {SharedInt("claimable")}");
            Arena.ResetLocalPlayer();
            BannerSystem.RequestBannerClaim(Banner, 1);
        });
        yield return Settle(Side.Client, "the banner arrives", () => HeldBanners(Me) > 0 || Arena.FindItem(w => w.type == Sample.Item("ExampleCustomAISlimeNPCBanner")) >= 0, 8);
        yield return Client("claimed", () => Check("the client gets the claimed mod banner", HeldBanners(Me) > 0 || Arena.FindItem(w => w.type == Sample.Item("ExampleCustomAISlimeNPCBanner")) >= 0, $"held {HeldBanners(Me)}"));
        yield return Settle(Side.Host, "the claim reaches the host", () => BannerSystem.claimableBanners[Banner] == SharedInt("claimable") - 1, 6);
        yield return Host("host after the claim", () => Check("the host spends the claimed banner", BannerSystem.claimableBanners[Banner] == SharedInt("claimable") - 1, $"claimable {BannerSystem.claimableBanners[Banner]} was {SharedInt("claimable")}"));
        yield return Host("clear", () =>
        {
            Arena.ClearNpcs();
            Arena.ClearItems();
        }).Cleanup();
        yield return Client("reset", Arena.ResetLocalPlayer).Cleanup();
    }
}

public sealed class TownNpcNameAndTalk : MpTest
{
    public override string Group => "m6";

    public override IEnumerable<Step> Steps()
    {
        yield return Host("spawn ExamplePerson", () =>
        {
            Arena.ClearNpcs(false);
            int n = NPC.NewNPC(Me.GetSource_FromThis(), (Arena.SpawnX + 16) * 16, (Arena.Ground - 1) * 16, Sample.Npc("ExamplePerson"));
            Share("n", n);
            Share("name", Main.npc[n].GivenName ?? "");
            Check("the town NPC gets a name on the host", !string.IsNullOrEmpty(Main.npc[n].GivenName), Main.npc[n].GivenName ?? "null");
        });
        yield return Settle(Side.Client, "wait", () => Main.npc[SharedInt("n")].active && Main.npc[SharedInt("n")].GivenName == Shared("name"), 6);
        yield return Client("name and talk", () =>
        {
            NPC n = Main.npc[SharedInt("n")];
            Check("the client sees the same name", n.GivenName == Shared("name"), $"client {n.GivenName} host {Shared("name")}");
            Arena.Teleport(Arena.SpawnX + 15);
            Me.SetTalkNPC(SharedInt("n"));
            NetMessage.SendData(MessageID.SyncTalkNPC, number: Main.myPlayer);
        });
        yield return Settle(Side.Host, "wait for the talk", () => Other.talkNPC == SharedInt("n"), 6);
        yield return Host("host sees the talk", () => Check("host sees who the client talks to", Other.talkNPC == SharedInt("n"), $"talkNPC {Other.talkNPC}"));
        yield return Client("stop talking", () =>
        {
            Me.SetTalkNPC(-1);
            NetMessage.SendData(MessageID.SyncTalkNPC, number: Main.myPlayer);
            Arena.Teleport(Arena.SpawnX + 12);
        }).Cleanup();
        yield return Host("clear", () => Arena.ClearNpcs(false)).Cleanup();
    }
}

public sealed class TownNpcAttack : MpTest
{
    public override string Group => "m6";

    static int NpcShots() => Enumerable.Range(0, Main.maxProjectiles).Count(i => Main.projectile[i].active && Main.projectile[i].npcProj);

    static string ShotTypes() => string.Join(",", Enumerable.Range(0, Main.maxProjectiles).Where(i => Main.projectile[i].active && Main.projectile[i].npcProj).Select(i => Main.projectile[i].type).Distinct());

    public override IEnumerable<Step> Steps()
    {
        yield return Client("record projectiles", ProjectileLog.Start);
        yield return Host("person and a slime", () =>
        {
            Arena.ClearNpcs(false);
            Arena.ClearProjectiles();
            Sample.Env("time", false);
            int n = NPC.NewNPC(Me.GetSource_FromThis(), (Arena.SpawnX + 30) * 16, (Arena.Ground - 1) * 16, Sample.Npc("ExamplePerson"));
            Share("n", n);
            Targets.Spawn(Arena.SpawnX + 36);
        });
        yield return Settle(Side.Host, "the town NPC attacks", () => NpcShots() > 0, 20);
        yield return Host("host", () =>
        {
            Check("ExamplePerson attacks the zombie", NpcShots() > 0, $"shots {NpcShots()}");
            Share("types", ShotTypes());
        });
        yield return Settle(Side.Client, "the client sees the attack", () => Shared("types").Split(',', StringSplitOptions.RemoveEmptyEntries).Any(t => ProjectileLog.Seen(int.Parse(t))), 8);
        yield return Client("client", () => Check("the client sees the town NPC's attack", Shared("types").Split(',', StringSplitOptions.RemoveEmptyEntries).Any(t => ProjectileLog.Seen(int.Parse(t))), $"types {Shared("types")}"));
        yield return Host("clear", () =>
        {
            Sample.Env("time", true);
            Arena.ClearNpcs(false);
            Arena.ClearProjectiles();
        }).Cleanup();
    }
}

public sealed class ProjectileLog : ModSystem
{
    static readonly HashSet<int> seen = new();
    static bool on;

    public override void Load() => On_Projectile.SetDefaults += (orig, self, type) =>
    {
        orig(self, type);
        if (on)
            lock (seen) seen.Add(type);
    };

    public static void Start()
    {
        lock (seen) seen.Clear();
        on = true;
    }

    public static bool Seen(int type)
    {
        lock (seen) return seen.Contains(type);
    }
}
