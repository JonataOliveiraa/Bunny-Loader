using System;
using System.Collections.Generic;
using Microsoft.Xna.Framework;
using MpKit;
using Terraria;
using Terraria.DataStructures;
using Terraria.ID;
using Terraria.ModLoader;

namespace CsMpGame;

public sealed class ArmorVisualsClient : MpTest
{
    public override string Group => "m4";

    public override IEnumerable<Step> Steps()
    {
        yield return Client("dress up", () =>
        {
            Arena.ResetLocalPlayer();
            Me.armor[0].SetDefaults(Sample.Item("ExampleHelmet"), default);
            Me.armor[1].SetDefaults(Sample.Item("ExampleBreastplate"), default);
            Me.armor[2].SetDefaults(Sample.Item("ExampleLeggings"), default);
            Me.armor[3].SetDefaults(Sample.Item("ExampleWings"), default);
            Me.dye[1].SetDefaults(Sample.Item("ExampleDye"), default);
            for (int k = 0; k < 4; k++) Share($"a{k}", Me.armor[k].type);
            Share("dye", Me.dye[1].type);
        });
        yield return ClientTicks(30);
        yield return Client("own visuals", () =>
        {
            Share("head", Me.head);
            Share("body", Me.body);
            Share("legs", Me.legs);
            Share("wings", Me.wings);
            Check("wearing the helmet changes the head slot", Me.head > 0, $"head {Me.head}");
        });
        yield return Settle(Side.Host, "wait", () => Other.armor[3].type == SharedInt("a3") && Other.wings == SharedInt("wings"), 6);
        yield return Host("host", () =>
        {
            for (int k = 0; k < 4; k++) Check($"armor slot {k}", Other.armor[k].type == SharedInt($"a{k}"), $"host {Other.armor[k].type} client {SharedInt($"a{k}")}");
            Check("dye slot", Other.dye[1].type == SharedInt("dye"), $"host {Other.dye[1].type}");
            Check("head visual", Other.head == SharedInt("head"), $"host {Other.head} client {SharedInt("head")}");
            Check("body visual", Other.body == SharedInt("body"), $"host {Other.body} client {SharedInt("body")}");
            Check("legs visual", Other.legs == SharedInt("legs"), $"host {Other.legs} client {SharedInt("legs")}");
            Check("wings visual", Other.wings == SharedInt("wings"), $"host {Other.wings} client {SharedInt("wings")}");
        });
        yield return Client("undress", Arena.ResetLocalPlayer).Cleanup();
    }
}

public sealed class HairClient : MpTest
{
    public override string Group => "m4";

    public override IEnumerable<Step> Steps()
    {
        yield return Client("mod hair", () =>
        {
            Expect(ModContent.TryFind("ExampleMod", "ExampleHair", out ModHair hair), "no ExampleHair");
            Share("old", Me.hair);
            Me.hair = hair.Type;
            Share("hair", hair.Type);
            NetMessage.SendData(MessageID.SyncPlayer, number: Main.myPlayer);
        });
        yield return Settle(Side.Host, "wait", () => Other.hair == SharedInt("hair"), 6);
        yield return Host("host", () => Check("host sees the mod hair", Other.hair == SharedInt("hair"), $"host {Other.hair} client {SharedInt("hair")}"));
        yield return Client("back", () =>
        {
            Me.hair = SharedInt("old");
            NetMessage.SendData(MessageID.SyncPlayer, number: Main.myPlayer);
        }).Cleanup();
    }
}

public sealed class DeathAndRespawnClient : MpTest
{
    public override string Group => "m4";

    static int Graves(Vector2 at)
    {
        int n = 0;
        for (int i = 0; i < Main.maxProjectiles; i++)
            if (Main.projectile[i].active && ProjectileID.Sets.IsAGravestone[Main.projectile[i].type]) n++;
        for (int x = (int)(at.X / 16) - 30; x < (int)(at.X / 16) + 30; x++)
            for (int y = (int)(at.Y / 16) - 30; y < (int)(at.Y / 16) + 10; y++)
                if (Main.tile[x, y].HasTile && Main.tile[x, y].TileType == TileID.Tombstones) n++;
        return n;
    }

    static int CoinItems() => Arena.FindItem(w => w.IsACoin) >= 0 ? 1 : 0;

    public override IEnumerable<Step> Steps()
    {
        yield return Host("clear", Arena.ClearItems);
        yield return Client("die", () =>
        {
            Arena.ResetLocalPlayer();
            Me.inventory[50].SetDefaults(ItemID.GoldCoin, default);
            Me.inventory[50].stack = 20;
            Sample.Env("god", false);
            Me.creativeGodMode = false;
            Share("x", (int)Me.Center.X);
            Share("y", (int)Me.Center.Y);
            Me.KillMe(PlayerDeathReason.ByCustomReason("csmp test death"), 9999, 0);
            Check("the client is dead", Me.dead);
        });
        yield return HostWait("host sees the death", () => Other.dead, 6);
        yield return Pause(1.5);
        yield return Everyone("no tombstone, no coins", () =>
        {
            var at = new Vector2(SharedInt("x"), SharedInt("y"));
            Check($"no tombstone on the {(IsHost ? "host" : "client")}", Graves(at) == 0, $"graves {Graves(at)}");
            Check($"no coins dropped on the {(IsHost ? "host" : "client")}", CoinItems() == 0);
        });
        yield return Client("respawn", () => Me.respawnTimer = 2);
        yield return ClientWait("the client respawns", () => !Me.dead && Me.active, 15);
        yield return HostWait("host sees the respawn", () => !Other.dead, 10);
        yield return Host("host", () => Check("respawned player is alive on the host", !Other.dead && Other.statLife > 0, $"life {Other.statLife}"));
        yield return Client("god again", () =>
        {
            Sample.Env("god", true);
            Arena.ResetLocalPlayer();
            Arena.Teleport(Arena.SpawnX + 12);
        }).Cleanup();
    }
}

public sealed class TeleportClient : MpTest
{
    public override string Group => "m4";

    public override IEnumerable<Step> Steps()
    {
        yield return Client("teleport", () =>
        {
            var to = Arena.Standing(Arena.SpawnX + 60);
            Me.Teleport(to, 1);
            NetMessage.SendData(MessageID.TeleportEntity, number: 0, number2: Main.myPlayer, number3: to.X, number4: to.Y, number5: 1);
            Share("x", to.X);
        });
        yield return Settle(Side.Host, "wait", () => Math.Abs(Other.position.X - SharedFloat("x")) < 48, 6);
        yield return Host("host", () => Check("host sees the teleport", Math.Abs(Other.position.X - SharedFloat("x")) < 48, $"host x {Other.position.X} target {Shared("x")}"));
        yield return Client("back", () => Arena.Teleport(Arena.SpawnX + 12)).Cleanup();
    }
}

public sealed class PvpAndTeamClient : MpTest
{
    public override string Group => "m4";

    public override IEnumerable<Step> Steps()
    {
        yield return Client("pvp on, team red", () =>
        {
            Me.hostile = true;
            Me.team = 1;
            NetMessage.SendData(MessageID.TogglePVP, number: Main.myPlayer);
            NetMessage.SendData(MessageID.TeamChange, number: Main.myPlayer);
        });
        yield return Settle(Side.Host, "wait", () => Other.hostile && Other.team == 1, 6);
        yield return Host("host", () =>
        {
            Check("host sees pvp on", Other.hostile);
            Check("host sees the team", Other.team == 1, $"team {Other.team}");
        });
        yield return Client("pvp off", () =>
        {
            Me.hostile = false;
            Me.team = 0;
            NetMessage.SendData(MessageID.TogglePVP, number: Main.myPlayer);
            NetMessage.SendData(MessageID.TeamChange, number: Main.myPlayer);
        }).Cleanup();
    }
}
