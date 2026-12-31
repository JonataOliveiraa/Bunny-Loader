using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using Microsoft.Xna.Framework;
using Terraria;
using Terraria.ModLoader;

namespace CsBoost;

public sealed class CsBoostMod : Mod
{
    const int Settle = 150, SideSettle = 60;

    static Mod mod = null!;
    static int block = 420, rounds = 2, sceneIndex = -1, round, frame, wait = 240, pass, fail;
    static bool ended, wide, verify, force;
    static HashSet<string>? only;
    static long lastDraw, updateTicks;
    static Series now = new(), off = new(), on = new();

    public override void Load()
    {
        mod = this;
        string path = Path.Combine(Folder, "scenes.txt");
        if (File.Exists(path))
        {
            string[] words = File.ReadAllText(path).Split((char[]?)null, StringSplitOptions.RemoveEmptyEntries);
            only = new HashSet<string>();
            foreach (string w in words)
                if (w.StartsWith("block=")) block = int.Parse(w[6..]);
                else if (w.StartsWith("rounds=")) rounds = int.Parse(w[7..]);
                else if (w == "wide") wide = true;
                else if (w == "force") force = true;
                else if (w == "verify") verify = true;
                else if (w.StartsWith("every=")) ScanCheck.Every = int.Parse(w[6..]);
                else only.Add(w);
            if (only.Count == 0) only = null;
        }
        On_NPC.SpawnNPC += orig => { };
        On_NPC_Spawner.SpawnNPC += (orig, self) => { };
        if (verify) On_Projectile.Damage_PVE += ScanCheck.Damage;
        On_Player.Update += Update;
        On_Main.DoUpdate += DoUpdate;
        On_Main.DoDraw += DoDraw;
    }

    public static void Log(string text) => mod.Logger.Info(text);

    static double Ms(long ticks) => ticks * 1000.0 / Stopwatch.Frequency;

    static void DoUpdate(On_Main.orig_DoUpdate orig, Main self, GameTime time)
    {
        long t = Stopwatch.GetTimestamp();
        orig(self, time);
        updateTicks += Stopwatch.GetTimestamp() - t;
        if (frame >= Settle) now.Updates++;
    }

    static void DoDraw(On_Main.orig_DoDraw orig, Main self, GameTime time)
    {
        long t = Stopwatch.GetTimestamp();
        orig(self, time);
        long end = Stopwatch.GetTimestamp();
        bool measuring = !Main.gameMenu && !ended && sceneIndex >= 0 && frame >= Settle;
        if (measuring && lastDraw != 0)
        {
            now.Add(Ms(t - lastDraw), Ms(end - t), Ms(updateTicks));
        }
        lastDraw = t;
        updateTicks = 0;
        if (Main.gameMenu || ended) return;
        if (sceneIndex >= 0) frame++;
        if (frame == Settle) Begin();
        if (frame >= Settle + block) Next();
    }

    static void Update(On_Player.orig_Update orig, Player self, int i)
    {
        if (!Main.gameMenu && i == Main.myPlayer)
        {
            self.creativeGodMode = true;
            self.statLife = self.statLifeMax2;
            self.breath = self.breathMax;
        }
        orig(self, i);
        if (Main.gameMenu || i != Main.myPlayer || ended) return;
        if (sceneIndex < 0)
        {
            if (--wait > 0) return;
            mod.Logger.Info($"csboost screen {Main.screenWidth}x{Main.screenHeight} world {Main.maxTilesX}x{Main.maxTilesY} light {Lighting.Mode} toScreen={Main.drawToScreen} range={Main.offScreenRange} zoom={Main.GameZoomTarget}");
            Start(self);
            return;
        }
        if (wide) Zoom();
        Scenes.All[sceneIndex].Keep(self, frame);
    }

    static void Zoom()
    {
        XNAWorldCameraSettings camera = XNAUnityRunner._instance.WorldCameraSettings;
        camera.ZoomScale = camera.MaxPixelScale;
    }

    static void Start(Player p)
    {
        do sceneIndex++;
        while (sceneIndex < Scenes.All.Length && only != null && !only.Contains(Scenes.All[sceneIndex].Name));
        round = 0;
        frame = 0;
        if (sceneIndex >= Scenes.All.Length)
        {
            ended = true;
            mod.Logger.Info($"csboost END pass={pass} fail={fail}");
            return;
        }
        Boost.Set(Boosted);
        Scenes.All[sceneIndex].Setup(p);
        mod.Logger.Info($"csboost SCENE {Scenes.All[sceneIndex].Name} view={Main.screenWidth}x{Main.screenHeight}");
    }

    // off, on, on, off: heating weighs the same on both sides
    static bool Boosted => force || (round & 3) is 1 or 2;

    static void Begin() => now = new Series { Seen = -Boost.Seen, Skipped = -Boost.Skipped };

    static void Next()
    {
        Scene scene = Scenes.All[sceneIndex];
        now.Seen += Boost.Seen;
        now.Skipped += Boost.Skipped;
        mod.Logger.Info($"csboost ROW {scene.Name} round={round} boost={(Boosted ? 1 : 0)} view={Main.screenWidth}x{Main.screenHeight} {now.Text}");
        (Boosted ? on : off).Merge(now);
        frame = Settle - SideSettle;
        if (++round < rounds)
        {
            Boost.Set(Boosted);
            return;
        }
        Boost.Set(false);
        if (off.Count > 0) mod.Logger.Info($"csboost OFF {scene.Name} {off.Text}");
        if (on.Count > 0)
        {
            mod.Logger.Info($"csboost ON {scene.Name} {on.Text}");
            if (off.Count > 0) mod.Logger.Info(FormattableString.Invariant(
                $"csboost GAIN {scene.Name} fps {1000 / off.Frame:0.0} -> {1000 / on.Frame:0.0} ({100 * (off.Frame / on.Frame - 1):+0.0;-0.0}%) worst1 {off.Worst:0.0} -> {on.Worst:0.0} ms"));
        }
        if (verify)
        {
            bool same = ScanCheck.Changed == 0 && ScanCheck.Skipped > 0;
            mod.Logger.Info($"csboost CHECK {scene.Name} scan {(same ? "PASS" : "FAIL")} skipped={ScanCheck.Skipped} changed={ScanCheck.Changed} types={ScanCheck.Types.Count} changedTypes={string.Join(',', ScanCheck.ChangedTypes)}");
            if (same) pass++;
            else fail++;
            ScanCheck.Skipped = ScanCheck.Changed = 0;
            if (HitCheck.Hits > 0)
            {
                bool equal = HitCheck.Different == 0;
                mod.Logger.Info($"csboost CHECK {scene.Name} hits {(equal ? "PASS" : "FAIL")} hits={HitCheck.Hits} different={HitCheck.Different} types={HitCheck.Types.Count} unstable={HitCheck.Unstable} differentTypes={string.Join(',', HitCheck.DifferentTypes)}");
                if (equal) pass++;
                else fail++;
                HitCheck.Hits = HitCheck.Different = 0;
            }
        }
        off = new Series();
        on = new Series();
        scene.Cleanup();
        Start(Main.LocalPlayer);
    }
}
