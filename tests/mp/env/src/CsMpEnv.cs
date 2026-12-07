using System;
using System.IO;
using System.Reflection;
using Microsoft.Xna.Framework;
using Terraria;
using Terraria.ModLoader;

namespace CsMpEnv;

public sealed class CsMpEnvMod : Mod
{
    public static bool God = true, Time = true, Weather = true, Events = true, Spawns = false;

    static int frames;
    static bool announced, hostConfigured;
    static string[] hostConfig = Array.Empty<string>();

    public override void Load()
    {
        string path = Path.Combine(Folder, "hostcfg.txt");
        if (File.Exists(path)) hostConfig = File.ReadAllLines(path);
        On_Player.ResetEffects += ResetEffects;
        On_Player.Update += Update;
        On_Player.DropCoins += (orig, self) => God ? 0L : orig(self);
        On_NPC.SpawnNPC += orig =>
        {
            if (Spawns) orig();
        };
        On_NPC_Spawner.SpawnNPC += (orig, self) =>
        {
            if (Spawns) orig(self);
        };
        On_Main.DoUpdate += DoUpdate;
    }

    public override object? Call(params object?[] args)
    {
        if (args.Length < 2 || args[0] is not string what || args[1] is not bool on) return null;
        switch (what)
        {
            case "god": God = on; break;
            case "time": Time = on; break;
            case "weather": Weather = on; break;
            case "events": Events = on; break;
            case "spawns": Spawns = on; break;
            default: return null;
        }

        Logger.Info($"csmpenv {what}={on}");
        return true;
    }

    static void ConfigureHost()
    {
        Type? sync = typeof(Mod).Assembly.GetType("Terraria.ModLoader.Core.ServerSyncHooks");
        foreach (string raw in hostConfig)
        {
            string line = raw.Trim();
            if (line.Length == 0 || sync == null) continue;
            string[] kv = line.Split('=', 2);
            bool value = kv.Length == 2 && bool.Parse(kv[1]);
            const BindingFlags flags = BindingFlags.Static | BindingFlags.NonPublic | BindingFlags.Public;
            FieldInfo? field = sync.GetField(kv[0], flags);
            PropertyInfo? prop = sync.GetProperty(kv[0], flags);
            if (field != null) field.SetValue(null, value);
            else if (prop != null) prop.SetValue(null, value);
            else
            {
                ModContent.GetInstance<CsMpEnvMod>().Logger.Info($"csmpenv host setting {kv[0]} not found");
                continue;
            }

            ModContent.GetInstance<CsMpEnvMod>().Logger.Info($"csmpenv host setting {kv[0]}={value}");
        }
    }

    static void ResetEffects(On_Player.orig_ResetEffects orig, Player self)
    {
        orig(self);
        if (God && !Main.gameMenu && self.whoAmI == Main.myPlayer) self.creativeGodMode = true;
    }

    static void Update(On_Player.orig_Update orig, Player self, int i)
    {
        if (God && !Main.gameMenu && i == Main.myPlayer)
        {
            self.creativeGodMode = true;
            if (self.statLife < self.statLifeMax2) self.statLife = self.statLifeMax2;
            self.breath = self.breathMax;
        }

        orig(self, i);
    }

    static void DoUpdate(On_Main.orig_DoUpdate orig, Main self, GameTime gameTime)
    {
        orig(self, gameTime);
        if (Main.gameMenu)
        {
            frames = 0;
            announced = false;
            return;
        }

        try
        {
            frames++;
            if (!announced && frames > 60)
            {
                announced = true;
                ModContent.GetInstance<CsMpEnvMod>().Logger.Info($"csmpenv ready: net={Main.netMode} god={God} time={Time} weather={Weather} events={Events} spawns={Spawns}");
            }

            if (Main.netMode == 1) return;
            if (!hostConfigured && Main.netMode == 3)
            {
                hostConfigured = true;
                ConfigureHost();
            }

            if (Time && frames % 30 == 1)
            {
                Main.dayTime = true;
                Main.time = 27000.0;
            }

            if (Weather && frames % 30 == 1)
            {
                if (Main.raining) Main.StopRain(true);
                Main.raining = false;
                Main.rainTime = 0;
                Main.maxRaining = 0f;
                if (Main.slimeRain) Main.StopSlimeRain(false);
            }

            if (Events && frames % 30 == 1)
            {
                Main.bloodMoon = false;
                Main.eclipse = false;
                Main.invasionType = 0;
            }
        }
        catch (Exception e) { ModContent.GetInstance<CsMpEnvMod>().Logger.Info($"csmpenv threw {e.Message}"); }
    }
}
