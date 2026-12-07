using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Reflection;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using MpKit;
using Terraria;
using Terraria.Chat;
using Terraria.GameContent.Events;
using Terraria.ID;
using Terraria.Localization;
using Terraria.ModLoader;

namespace CsMpGame;

public sealed class WorldValueSystem : ModSystem
{
    public static int Value;

    public override void NetSend(BinaryWriter writer) => writer.Write(Value);

    public override void NetReceive(BinaryReader reader) => Value = reader.ReadInt32();
}

public sealed class ChatWatch : ModSystem
{
    public static readonly List<string> Seen = new();

    public override void Load()
    {
        On_Main.NewText_string_byte_byte_byte_bool += (orig, text, r, g, b, only) =>
        {
            lock (Seen) Seen.Add(text ?? "");
            orig(text, r, g, b, only);
        };
        On_Main.NewText_string_Color_bool += (orig, text, color, only) =>
        {
            lock (Seen) Seen.Add(text ?? "");
            orig(text, color, only);
        };
        Terraria.GameContent.UI.Chat.On_MobileChatMonitor.NewTextInternal += (orig, self, text, r, g, b, force) =>
        {
            lock (Seen) Seen.Add(text ?? "");
            orig(self, text, r, g, b, force);
        };
        On_ChatHelper.DisplayMessage += (orig, text, color, author, only) =>
        {
            lock (Seen) Seen.Add(text.ToString() ?? "");
            orig(text, color, author, only);
        };
    }

    public static bool Has(string part)
    {
        lock (Seen) return Seen.Exists(s => s.Contains(part));
    }
}

public sealed class ModSystemNetSend : MpTest
{
    public override string Group => "m7";

    public override IEnumerable<Step> Steps()
    {
        yield return Host("set and send the world data", () =>
        {
            WorldValueSystem.Value = 5150;
            NetMessage.SendData(MessageID.WorldData);
        });
        yield return Settle(Side.Client, "wait", () => WorldValueSystem.Value == 5150, 6);
        yield return Client("client", () => Check("ModSystem.NetSend reaches the client with the world data", WorldValueSystem.Value == 5150, $"value {WorldValueSystem.Value}"));
    }
}

public sealed class DownedFlags : MpTest
{
    public override string Group => "m7";

    static FieldInfo? Downed() => ModLoader.GetMod("ExampleMod").Code.GetType("ExampleMod.Common.Systems.DownedBossSystem")?.GetField("downedMinionBoss", BindingFlags.Public | BindingFlags.Static);

    public override IEnumerable<Step> Steps()
    {
        yield return Host("set the flags", () =>
        {
            Expect(Downed() != null, "no DownedBossSystem.downedMinionBoss");
            Downed()!.SetValue(null, true);
            NPC.downedBoss1 = true;
            NetMessage.SendData(MessageID.WorldData);
        });
        yield return Settle(Side.Client, "wait", () => NPC.downedBoss1 && (bool)Downed()!.GetValue(null)!, 6);
        yield return Client("client", () =>
        {
            Check("a vanilla downed flag reaches the client", NPC.downedBoss1);
            Check("ExampleMod's downed flag reaches the client", (bool)Downed()!.GetValue(null)!);
        });
        yield return Host("reset", () =>
        {
            Downed()?.SetValue(null, false);
            NPC.downedBoss1 = false;
            NetMessage.SendData(MessageID.WorldData);
        }).Cleanup();
    }
}

public sealed class ChatBroadcast : MpTest
{
    public override string Group => "m7";

    public override IEnumerable<Step> Steps()
    {
        yield return Host("broadcast", () => ChatHelper.BroadcastChatMessage(NetworkText.FromLiteral("csmp broadcast 1729"), Color.White));
        yield return Settle(Side.Client, "wait", () => ChatWatch.Has("csmp broadcast 1729"), 6);
        yield return Client("client", () => Check("a broadcast from the host shows on the client", ChatWatch.Has("csmp broadcast 1729")));
        yield return Client("client says something", () => ChatHelper.SendChatMessageFromClient(ChatMessage.New("csmp hello from the client")));
        yield return Settle(Side.Host, "wait for the client", () => ChatWatch.Has("csmp hello from the client"), 6);
        yield return Host("host", () => Check("a chat line from the client shows on the host", ChatWatch.Has("csmp hello from the client")));
    }
}

public sealed class WorldCommandFromClient : MpTest
{
    public override string Group => "m7";

    public override IEnumerable<Step> Steps()
    {
        yield return Host("freeze the clock at a known time", () =>
        {
            Sample.Env("time", false);
            Main.dayTime = true;
            Main.time = 10000;
            NetMessage.SendData(MessageID.WorldData);
        });
        yield return Pause(1, Side.Client);
        yield return Client("type /addTime", () => ChatHelper.SendChatMessageFromClient(ChatMessage.New("/addTime 20000")));
        yield return Settle(Side.Host, "wait", () => Main.time >= 29000, 6);
        yield return Host("host", () =>
        {
            Check("a World command typed on the client runs on the host", Main.time >= 29000 && Main.time < 32000, $"time {Main.time:0}");
            Share("t", (int)Main.time);
        });
        yield return Settle(Side.Client, "wait on the client", () => Math.Abs(Main.time - SharedInt("t")) < 600, 6);
        yield return Client("client", () => Check("the new time reaches the client", Math.Abs(Main.time - SharedInt("t")) < 600, $"client {Main.time:0} host {SharedInt("t")}"));
        yield return Host("clock back", () => Sample.Env("time", true)).Cleanup();
    }
}

public sealed class RainWatch : ModSystem
{
    public static bool On;

    static bool raining;

    static float max;

    public override void Load()
    {
        On_Main.StopRain += (orig, instant) =>
        {
            if (On) Mod.Logger.Info($"csmp rain StopRain instant={instant} net={Main.netMode} raining={Main.raining} max={Main.maxRaining:0.00}");
            orig(instant);
        };
    }

    public override void PostUpdateEverything()
    {
        if (!On) return;
        if (Main.raining == raining && Math.Abs(Main.maxRaining - max) < 0.001f) return;
        Mod.Logger.Info($"csmp rain change net={Main.netMode} raining={raining}->{Main.raining} max={max:0.00}->{Main.maxRaining:0.00} rainTime={Main.rainTime} cloudAlpha={Main.cloudAlpha:0.00}");
        raining = Main.raining;
        max = Main.maxRaining;
    }
}

public sealed class RainAndNight : MpTest
{
    public override string Group => "m9";

    public override IEnumerable<Step> Steps()
    {
        yield return Everyone("watch", () => RainWatch.On = true);
        yield return Host("rain at night", () =>
        {
            Sample.Env("time", false);
            Sample.Env("weather", false);
            LanternNight.NextNightIsLanternNight = false;
            LanternNight.GenuineLanterns = false;
            LanternNight.ManualLanterns = false;
            Main.dayTime = false;
            Main.time = 3000;
            Main.StartRain();
            NetMessage.SendData(MessageID.WorldData);
            Share("rain", $"raining={Main.raining} rainTime={Main.rainTime} maxRaining={Main.maxRaining:0.00} lanterns={LanternNight.LanternsUp}");
        });
        yield return Settle(Side.Client, "wait", () => Main.raining && !Main.dayTime, 6);
        yield return Host("host still rains", () => Check("the host keeps its rain", Main.raining, $"raining={Main.raining} maxRaining={Main.maxRaining:0.00} lanterns={LanternNight.LanternsUp}"));
        yield return Client("client", () =>
        {
            Check("rain from the host reaches the client", Main.raining, $"client raining={Main.raining} rainTime={Main.rainTime} maxRaining={Main.maxRaining:0.00}; host {Shared("rain")}");
            Check("night from the host reaches the client", !Main.dayTime);
        });
        yield return Host("back to a dry noon", () =>
        {
            Main.StopRain(true);
            Main.dayTime = true;
            Main.time = 27000;
            NetMessage.SendData(MessageID.WorldData);
            Sample.Env("time", true);
            Sample.Env("weather", true);
        }).Cleanup();
        yield return Settle(Side.Client, "dry again", () => !Main.raining && Main.dayTime, 6).Cleanup();
        yield return Everyone("unwatch", () => RainWatch.On = false).Cleanup();
    }
}

public sealed class CombatTextOnHit : MpTest
{
    public override string Group => "m8";

    static int Texts() => Enumerable.Range(0, Main.maxCombatText).Count(i => Main.combatText[i].active);

    public override IEnumerable<Step> Steps()
    {
        yield return Host("target", () =>
        {
            Arena.ClearNpcs();
            Share("n", Targets.Spawn(Arena.SpawnX + 20));
        });
        yield return ClientWait("the client sees it", () => Targets.Alive(SharedInt("n"), Targets.Type), 6);
        yield return Client("count", () => Share("before", Texts()));
        yield return Host("hit", () => Main.npc[SharedInt("n")].StrikeNPC(5, 0f, 1));
        yield return Settle(Side.Client, "wait", () => Texts() > SharedInt("before"), 4);
        yield return Client("client", () => Check("a hit on the host shows its damage number on the client", Texts() > SharedInt("before"), $"texts {SharedInt("before")} -> {Texts()}"));
        yield return Host("clear", () => Arena.ClearNpcs()).Cleanup();
    }
}
