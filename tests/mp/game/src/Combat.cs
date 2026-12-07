using System;
using System.Collections.Generic;
using System.Linq;
using Microsoft.Xna.Framework;
using MpKit;
using Terraria;
using Terraria.ID;
using Terraria.ModLoader;

namespace CsMpGame;

public static class Targets
{
    public const int Type = NPCID.Zombie;

    public static int Spawn(int tileX)
    {
        int n = NPC.NewNPC(Main.LocalPlayer.GetSource_FromThis(), tileX * 16 + 8, (Arena.GroundAt(tileX) - 1) * 16, Type);
        NetMessage.SendData(MessageID.SyncNPC, number: n);
        return n;
    }

    public static bool Alive(int n, int type) => Main.npc[n].active && Main.npc[n].type == type;
}

public abstract class ClientShotHitsNpc : MpTest
{
    public override string Group => "m5";

    protected abstract int Shot();

    public override IEnumerable<Step> Steps()
    {
        yield return Host("target", () =>
        {
            Arena.ClearNpcs();
            int n = Targets.Spawn(Arena.SpawnX + 20);
            Share("n", n);
            Share("life", Main.npc[n].life);
        });
        yield return ClientWait("the client sees it", () => Targets.Alive(SharedInt("n"), Targets.Type), 6);
        yield return Client("shoot", () =>
        {
            Arena.Teleport(Arena.SpawnX + 12);
            NPC npc = Main.npc[SharedInt("n")];
            Vector2 from = Me.Center, to = npc.Center;
            Vector2 v = Vector2.Normalize(to - from) * 10f;
            for (int k = 0; k < 4; k++)
                Projectile.NewProjectile(Me.GetSource_FromThis(), from + new Vector2(0, -8 + k * 4), v, Shot(), 40, 0f, Main.myPlayer, 0f, 0f, 0f, (Action<Projectile>?)null);
        });
        yield return Settle(Side.Host, "wait", () => !Targets.Alive(SharedInt("n"), Targets.Type) || Main.npc[SharedInt("n")].life < SharedInt("life"), 8);
        yield return Host("host", () => Check("the client's projectile damages the NPC on the host", !Targets.Alive(SharedInt("n"), Targets.Type) || Main.npc[SharedInt("n")].life < SharedInt("life"), $"life {Main.npc[SharedInt("n")].life} of {SharedInt("life")}"));
        yield return Host("clear", () =>
        {
            Arena.ClearNpcs();
            Arena.ClearItems();
        }).Cleanup();
    }
}

public sealed class ClientBulletHitsNpc : ClientShotHitsNpc
{
    protected override int Shot() => ProjectileID.Bullet;
}

public sealed class ClientModBulletHitsNpc : ClientShotHitsNpc
{
    protected override int Shot() => Sample.Projectile("ExampleBullet");
}

public sealed class ClientMinion : MpTest
{
    public override string Group => "m5";

    public override IEnumerable<Step> Steps()
    {
        yield return Client("summon", () =>
        {
            Me.AddBuff(Sample.Buff("ExampleSimpleMinionBuff"), 3600);
            int p = Projectile.NewProjectile(Me.GetSource_FromThis(), Me.Center + new Vector2(0, -40), Vector2.Zero, Sample.Projectile("ExampleSimpleMinion"), 25, 0f, Main.myPlayer, 0f, 0f, 0f, (Action<Projectile>?)null);
            Main.projectile[p].originalDamage = 25;
            Main.projectile[p].netUpdate = true;
            NetMessage.SendData(MessageID.SyncProjectile, number: p);
        });
        yield return Settle(Side.Host, "wait", () => Arena.FindProjectile(p => p.type == Sample.Projectile("ExampleSimpleMinion") && p.owner != Main.myPlayer) >= 0, 6);
        yield return Host("host", () =>
        {
            int p = Arena.FindProjectile(x => x.type == Sample.Projectile("ExampleSimpleMinion") && x.owner != Main.myPlayer);
            Check("host sees the client's minion", p >= 0);
            if (p >= 0) Check("the minion's originalDamage arrives", Main.projectile[p].originalDamage == 25, $"originalDamage {Main.projectile[p].originalDamage}");
            Check("host sees the minion buff", Other.HasBuff(Sample.Buff("ExampleSimpleMinionBuff")));
        });
        yield return Client("dismiss", () =>
        {
            Me.ClearBuff(Sample.Buff("ExampleSimpleMinionBuff"));
            for (int i = 0; i < Main.maxProjectiles; i++)
                if (Main.projectile[i].active && Main.projectile[i].owner == Main.myPlayer) Main.projectile[i].Kill();
        }).Cleanup();
    }
}

public sealed class ClientBuffsNpc : MpTest
{
    public override string Group => "m5";

    static bool Has(NPC n, int type)
    {
        for (int i = 0; i < n.buffType.Length; i++)
            if (n.buffType[i] == type && n.buffTime[i] > 0) return true;
        return false;
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("target", () =>
        {
            Arena.ClearNpcs();
            Share("n", Targets.Spawn(Arena.SpawnX + 24));
        });
        yield return ClientWait("the client sees it", () => Targets.Alive(SharedInt("n"), Targets.Type), 6);
        yield return Client("buff it", () =>
        {
            NPC n = Main.npc[SharedInt("n")];
            n.AddBuff(BuffID.OnFire, 600);
            n.AddBuff(Sample.Buff("ExampleGravityDebuff"), 600);
        });
        yield return Settle(Side.Host, "wait", () => Has(Main.npc[SharedInt("n")], BuffID.OnFire) && Has(Main.npc[SharedInt("n")], Sample.Buff("ExampleGravityDebuff")), 6);
        yield return Host("host", () =>
        {
            NPC n = Main.npc[SharedInt("n")];
            Check("a vanilla debuff from the client", Has(n, BuffID.OnFire));
            Check("a mod debuff from the client", Has(n, Sample.Buff("ExampleGravityDebuff")));
        });
        yield return Host("clear", () => Arena.ClearNpcs()).Cleanup();
    }
}

public sealed class ProjectileFlood : MpTest
{
    public override string Group => "m5";

    static int Count() => Enumerable.Range(0, Main.maxProjectiles).Count(i => Main.projectile[i].active);

    public override IEnumerable<Step> Steps()
    {
        yield return Host("flood", () =>
        {
            Arena.ClearProjectiles();
            for (int k = 0; k < 700; k++)
            {
                var pos = new Vector2((Arena.SpawnX - 40 + k % 80) * 16f, (Arena.Ground - 30 - k / 80 * 2) * 16f);
                Projectile.NewProjectile(Me.GetSource_FromThis(), pos, new Vector2(0f, 0.2f), ProjectileID.WoodenArrowFriendly, 0, 0f, Main.myPlayer, 0f, 0f, 0f, (Action<Projectile>?)null);
            }

            Share("host", Count());
        });
        yield return Settle(Side.Client, "wait", () => Count() >= SharedInt("host") * 8 / 10, 6);
        yield return Client("client", () => Check("most of a 700-projectile flood reaches the client", Count() >= SharedInt("host") * 8 / 10, $"client {Count()} host {SharedInt("host")}"));
        yield return Host("clear", Arena.ClearProjectiles).Cleanup();
        yield return Pause(2).Cleanup();
    }
}
