using System.Collections.Generic;
using System.Linq;
using MpKit;
using Terraria;
using Terraria.ID;

namespace CsMpSweep;

public sealed class PlayerBuffs : MpTest
{
    readonly int[] types;
    readonly Side applier;
    readonly int order;

    public PlayerBuffs(int[] types, Side applier, int order)
    {
        this.types = types;
        this.applier = applier;
        this.order = order;
    }

    public override string Group => "sweep";

    public override string Name => $"buffs-player-{SideName(applier)}";

    public override int Order => order;

    public override MpTest Fresh() => new PlayerBuffs(types, applier, order);

    static bool Has(Player p, int type)
    {
        for (int i = 0; i < p.buffType.Length; i++)
            if (p.buffType[i] == type && p.buffTime[i] > 0) return true;
        return false;
    }

    static void ClearOwn()
    {
        Player me = Main.LocalPlayer;
        for (int i = 0; i < me.buffType.Length; i++)
        {
            me.buffType[i] = 0;
            me.buffTime[i] = 0;
        }

        if (me.mount.Active) me.mount.Dismount(me);
        for (int i = 0; i < Main.maxProjectiles; i++)
            if (Main.projectile[i].active && Main.projectile[i].owner == Main.myPlayer) Main.projectile[i].Kill();
    }

    public override IEnumerable<Step> Steps()
    {
        Side other = OtherSide(applier);
        string by = SideName(applier);
        int half = (types.Length + 1) / 2;
        foreach (var part in new[] { types.Take(half).ToArray(), types.Skip(half).ToArray() })
        {
            if (part.Length == 0) continue;
            yield return On(applier, "clear", ClearOwn);
            yield return On(applier, "apply", () =>
            {
                foreach (int t in part) Me.AddBuff(t, 3600);
            });
            yield return Pause(0.6, applier);
            yield return On(applier, "what stayed", () =>
            {
                foreach (int t in part) Share($"has{t}", Has(Me, t) ? 1 : 0);
            });
            yield return Settle(other, "wait", () => part.All(t => SharedInt($"has{t}") == 0 || Has(Other, t)), 6);
            yield return On(other, "check", () =>
            {
                foreach (int t in part)
                {
                    string name = $"buff/{Catalog.BuffName(t)}/on-{by}-seen-by-{SideName(other)}";
                    if (SharedInt($"has{t}") == 0) Skip(name, "the buff removed itself on the applier");
                    else Check(name, Has(Other, t), Has(Other, t) ? "" : "not in the other player's buff list");
                }
            });
        }

        yield return On(applier, "clear after", ClearOwn).Cleanup();
    }
}

public sealed class NpcBuffs : MpTest
{
    readonly int[] types;
    readonly int order;

    public NpcBuffs(int[] types, int order)
    {
        this.types = types;
        this.order = order;
    }

    public override string Group => "sweep";

    public override string Name => "buffs-npc";

    public override int Order => order;

    public override MpTest Fresh() => new NpcBuffs(types, order);

    static bool Has(NPC n, int type)
    {
        for (int i = 0; i < n.buffType.Length; i++)
            if (n.buffType[i] == type && n.buffTime[i] > 0) return true;
        return false;
    }

    public override IEnumerable<Step> Steps()
    {
        int chunk = 10;
        yield return Host("clear", () => Arena.ClearNpcs());
        yield return Everyone("position", () => Arena.Teleport(IsHost ? Arena.SpawnX : Arena.SpawnX + 12));
        for (int start = 0; start < types.Length; start += chunk)
        {
            var part = types.Skip(start).Take(chunk).ToArray();
            yield return Host("spawn a target", () =>
            {
                int x = Arena.SpawnX + 30;
                int n = NPC.NewNPC(Me.GetSource_FromThis(), x * 16, (Arena.GroundAt(x) - 1) * 16, NPCID.Zombie);
                NetMessage.SendData(MessageID.SyncNPC, number: n);
                Share("n", n);
            });
            yield return ClientWait("the client sees the target", () => Main.npc[SharedInt("n")].active && Main.npc[SharedInt("n")].type == NPCID.Zombie, 6);
            yield return Host("apply", () =>
            {
                NPC npc = Main.npc[SharedInt("n")];
                foreach (int t in part)
                {
                    bool immune = npc.buffImmune[t];
                    Share($"im{t}", immune ? 1 : 0);
                    if (!immune) npc.AddBuff(t, 3600, false);
                    Share($"has{t}", Has(npc, t) ? 1 : 0);
                }
            });
            yield return Settle(Side.Client, "wait", () => part.All(t => SharedInt($"has{t}") == 0 || Has(Main.npc[SharedInt("n")], t)), 6);
            yield return Client("check", () =>
            {
                NPC npc = Main.npc[SharedInt("n")];
                foreach (int t in part)
                {
                    string name = $"buff/{Catalog.BuffName(t)}/on-npc-seen-by-client";
                    if (SharedInt($"im{t}") == 1) Skip(name, "the zombie is immune");
                    else if (SharedInt($"has{t}") == 0) Skip(name, "AddBuff did not keep it on the host");
                    else Check(name, Has(npc, t), Has(npc, t) ? "" : "not in the npc's buff list on the client");
                }
            });
            yield return Host("remove the target", () => Arena.ClearNpcs());
        }

        yield return Host("clear after", () => Arena.ClearNpcs()).Cleanup();
    }
}

public sealed class Mounts : MpTest
{
    readonly int[] types;
    readonly Side rider;
    readonly int order;

    public Mounts(int[] types, Side rider, int order)
    {
        this.types = types;
        this.rider = rider;
        this.order = order;
    }

    public override string Group => "sweep";

    public override string Name => $"mounts-{SideName(rider)}";

    public override int Order => order;

    public override MpTest Fresh() => new Mounts(types, rider, order);

    public override IEnumerable<Step> Steps()
    {
        Side other = OtherSide(rider);
        string by = SideName(rider);
        foreach (int t in types)
        {
            string mname = Catalog.Mounts.FirstOrDefault(m => m.Type == t)?.Name ?? $"mount{t}";
            yield return On(rider, "mount", () =>
            {
                if (Me.mount.Active) Me.mount.Dismount(Me);
                Me.mount.SetMount(t, Me);
                Share("on", Me.mount.Active && Me.mount.Type == t ? 1 : 0);
            });
            yield return Settle(other, "wait mounted", () => SharedInt("on") == 0 || (Other.mount.Active && Other.mount.Type == t), 6);
            yield return On(other, "check mounted", () =>
            {
                string n = $"mount/{mname}/ride-{by}";
                if (SharedInt("on") == 0) Skip(n, "SetMount did not take on the rider");
                else Check(n, Other.mount.Active && Other.mount.Type == t, $"other sees active={Other.mount.Active} type={Other.mount.Type}");
            });
            yield return On(rider, "dismount", () => Me.mount.Dismount(Me));
            yield return Settle(other, "wait dismounted", () => !Other.mount.Active, 6);
            yield return On(other, "check dismounted", () => Check($"mount/{mname}/dismount-{by}", !Other.mount.Active, $"other sees active={Other.mount.Active}"));
        }

        yield return On(rider, "dismount after", () =>
        {
            if (Me.mount.Active) Me.mount.Dismount(Me);
        }).Cleanup();
    }
}
