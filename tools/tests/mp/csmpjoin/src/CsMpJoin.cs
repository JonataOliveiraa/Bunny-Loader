using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using Microsoft.Xna.Framework;
using MpKit;
using Terraria;
using Terraria.ModLoader;
using Terraria.ModLoader.IO;

namespace CsMpJoin;

public sealed class CsMpJoinMod : MpTestMod
{
    public const byte KindValue = 200;

    public static DateTime? LeaveAt;

    public override void Load()
    {
        base.Load();
        On_Main.DoUpdate += (orig, self, time) =>
        {
            orig(self, time);
            if (LeaveAt is { } at && DateTime.UtcNow >= at && !Main.gameMenu)
            {
                LeaveAt = null;
                Logger.Info("csmp client leaves the world");
                WorldGen.SaveAndQuit();
            }
        };
    }

    public override void HandleOwn(byte kind, BinaryReader reader, int whoAmI)
    {
        if (kind != KindValue) return;
        int who = reader.ReadByte();
        int value = reader.ReadInt32();
        Main.player[who].GetModPlayer<JoinPlayer>().Value = value;
        if ((Main.netMode & 2) != 0) JoinPlayer.Send(who, value, -1, whoAmI);
    }
}

public sealed class JoinPlayer : ModPlayer
{
    public int Value;

    public override void SaveData(TagCompound tag) => tag["value"] = Value;

    public override void LoadData(TagCompound tag) => Value = tag.ContainsKey("value") ? tag.GetInt("value") : 0;

    public static void Send(int who, int value, int to, int ignore)
    {
        ModPacket p = ModContent.GetInstance<CsMpJoinMod>().GetPacket(16);
        p.Write(CsMpJoinMod.KindValue);
        p.Write((byte)who);
        p.Write(value);
        p.Send(to, ignore);
    }

    public override void SyncPlayer(int toWho, int fromWho, bool newPlayer) => Send(Player.whoAmI, Value, toWho, fromWho);

    public override void CopyClientState(ModPlayer targetCopy) => ((JoinPlayer)targetCopy).Value = Value;

    public override void SendClientChanges(ModPlayer clientPlayer)
    {
        if (((JoinPlayer)clientPlayer).Value != Value) Send(Player.whoAmI, Value, -1, -1);
    }
}

static class Who
{
    public static int ByName(string name)
    {
        for (int i = 0; i < 255; i++)
            if (Main.player[i].active && Main.player[i].name == name) return i;
        return -1;
    }
}

public sealed class Names : MpTest
{
    public override string Group => "m1";

    public override IEnumerable<Step> Steps()
    {
        yield return Host("host sees the client", () => Check("client name", Other.name == "MPCliente", Other.name));
        yield return Client("client sees the host", () => Check("host name", Other.name == "BagTest", Other.name));
    }
}

public sealed class ModList : MpTest
{
    public override string Group => "m1";

    static string Mods() => string.Join(",", ModLoader.Mods.Select(m => m.Name).OrderBy(n => n));

    public override IEnumerable<Step> Steps()
    {
        yield return Host("host mods", () => Share("mods", Mods()));
        yield return Client("client mods", () => Check("same mods on both sides", Mods() == Shared("mods"), $"client [{Mods()}] host [{Shared("mods")}]"));
    }
}

public sealed class Rejoin : MpTest
{
    public override string Group => "m1";

    public override IEnumerable<Step> Steps()
    {
        yield return Client("set a value and leave", () =>
        {
            Me.GetModPlayer<JoinPlayer>().Value = 77;
            CsMpJoinMod.LeaveAt = DateTime.UtcNow.AddSeconds(2);
        });
        yield return HostWait("the host sees the value before the leave", () => Who.ByName("MPCliente") is int c && c >= 0 && Main.player[c].GetModPlayer<JoinPlayer>().Value == 77, 6,
            () => $"value {(Who.ByName("MPCliente") is int c && c >= 0 ? Main.player[c].GetModPlayer<JoinPlayer>().Value : -1)}");
        yield return HostWait("the client leaves", () => Who.ByName("MPCliente") < 0, 30);
        yield return Host("reset the host's copy", () => Check("the client slot is free after the leave", Who.ByName("MPCliente") < 0));
        yield return HostWait("the client comes back", () => Who.ByName("MPCliente") >= 0 && ReadyClients > 0, 120);
        yield return HostTicks(90);
        yield return Host("mod data after the rejoin", () =>
        {
            int c = Who.ByName("MPCliente");
            Check("the ModPlayer value saved and synced again on the rejoin", Main.player[c].GetModPlayer<JoinPlayer>().Value == 77, $"value {Main.player[c].GetModPlayer<JoinPlayer>().Value}");
        });
        yield return Client("the client runs steps after the rejoin", () => Check("client sees the host after the rejoin", Other.name == "BagTest", Other.name));
    }
}

public sealed class ClientDrop : MpTest
{
    public override string Group => "m1";

    public override IEnumerable<Step> Steps()
    {
        yield return Client("about to be dropped", () => Marker("DROP-CLIENT-NOW"));
        yield return HostWait("the host notices the drop", () => Who.ByName("MPCliente") < 0, 60);
        yield return Pause(3);
        yield return Host("the host keeps running", () =>
        {
            Check("host still in the world", !Main.gameMenu && Me.active);
            Check("no other player left", Enumerable.Range(0, 255).Count(i => Main.player[i].active) == 1, $"active players {Enumerable.Range(0, 255).Count(i => Main.player[i].active)}");
        });
    }
}

public sealed class LateJoinBoss : MpTest
{
    public override string Group => "m1";

    public override bool NeedsClient => false;

    public override IEnumerable<Step> Steps()
    {
        yield return Host("summon the boss before anyone joins", () =>
        {
            Expect(ModContent.TryFind("ExampleMod", "MinionBossBody", out ModNPC boss), "ExampleMod's MinionBossBody is missing");
            int x = Arena.SpawnX - 30;
            int n = NPC.NewNPC(Me.GetSource_FromThis(), x * 16, (Arena.Ground - 12) * 16, boss.Type);
            Share("n", n);
            Share("type", boss.Type);
            Marker("LATE-JOIN-NOW");
        });
        yield return HostWait("a client joins late", () => ReadyClients > 0, 180);
        yield return Host("boss state", () =>
        {
            NPC n = Main.npc[SharedInt("n")];
            Check("the boss is still alive on the host", n.active && n.type == SharedInt("type"), $"active={n.active} type={n.type}");
            Share("life", n.life);
            Share("minions", Enumerable.Range(0, Main.maxNPCs).Count(i => Main.npc[i].active && Main.npc[i].type != SharedInt("type") && !Main.npc[i].townNPC));
        });
        yield return ClientWait("the late client sees the boss", () => Main.npc[SharedInt("n")].active && Main.npc[SharedInt("n")].type == SharedInt("type"), 10);
        yield return Client("compare", () =>
        {
            NPC n = Main.npc[SharedInt("n")];
            Check("boss life matches", Math.Abs(n.life - SharedInt("life")) <= n.lifeMax / 20, $"client {n.life} host {SharedInt("life")}");
            int minions = Enumerable.Range(0, Main.maxNPCs).Count(i => Main.npc[i].active && Main.npc[i].type != SharedInt("type") && !Main.npc[i].townNPC);
            Check("the boss's minions are there too", minions == SharedInt("minions"), $"client {minions} host {SharedInt("minions")}");
        });
        yield return Host("kill the boss", () => Arena.ClearNpcs()).Cleanup();
    }
}
