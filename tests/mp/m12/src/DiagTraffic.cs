using System.Collections.Generic;
using System.Linq;
using MpKit;
using Terraria;
using Terraria.ModLoader;

namespace CsMpM12;

public sealed class DiagTrafficSystem : ModSystem
{
    public static bool On;

    public static readonly Dictionary<string, int> Counts = new();

    static readonly Dictionary<int, string> lastHome = new();

    static string luck = "";

    public override void Load()
    {
        On_NetMessage.SendData += (orig, msgType, remoteClient, ignoreClient, text, number, number2, number3, number4, number5, number6, number7) =>
        {
            if (On && msgType == 60 && number >= 0 && number < Main.maxNPCs)
            {
                NPC n = Main.npc[number];
                string key = $"60 npc {n.type} {n.TypeName} homeless={n.homeless} home={n.homeTileX},{n.homeTileY} old={n.oldHomeless}/{n.oldHomeTileX},{n.oldHomeTileY} args={number2},{number3},{number4}";
                Counts[$"60 npc {n.type}"] = Counts.GetValueOrDefault($"60 npc {n.type}") + 1;
                if (!lastHome.TryGetValue(number, out string? before) || before != key)
                {
                    lastHome[number] = key;
                    if (Counts[$"60 npc {n.type}"] < 6) Mod.Logger.Info($"csmp diag send {key} net={Main.netMode}");
                }
            }

            if (On && msgType == 134)
            {
                Player p = Main.player[number];
                string now = $"torch={p.torchLuck:0.000} coin={p.coinLuck:0.0} ladybug={p.ladyBugLuckTimeLeft} potion={p.luckPotion} gnome={p.HasGardenGnomeNearby} mirror={p.brokenMirrorBadLuck} equip={p.equipmentBasedLuckBonus:0.00} kite={p.kiteLuckLevel} luck={p.luck:0.000}";
                Counts["134"] = Counts.GetValueOrDefault("134") + 1;
                if (now != luck && Counts["134"] < 12) Mod.Logger.Info($"csmp diag send 134 player {number} {now} net={Main.netMode}");
                luck = now;
            }

            orig(msgType, remoteClient, ignoreClient, text, number, number2, number3, number4, number5, number6, number7);
        };
    }
}

public sealed class DiagTraffic : MpTest
{
    public override string Group => "diag";

    public override IEnumerable<Step> Steps()
    {
        yield return Everyone("watch", () =>
        {
            DiagTrafficSystem.Counts.Clear();
            DiagTrafficSystem.On = true;
        });
        yield return Pause(5);
        yield return Pause(0.2, Side.Client);
        yield return Everyone("report", () =>
        {
            DiagTrafficSystem.On = false;
            string towns = string.Join("; ", Enumerable.Range(0, Main.maxNPCs).Where(i => Main.npc[i].active && Main.npc[i].townNPC).Select(i => $"{i}:{Main.npc[i].TypeName} homeless={Main.npc[i].homeless}"));
            Log($"{SideName(IsHost ? Side.Host : Side.Client)} sent in 5 s: {string.Join(", ", DiagTrafficSystem.Counts.Select(kv => $"{kv.Key}={kv.Value}"))}; town NPCs: {towns}");
        });
    }
}
