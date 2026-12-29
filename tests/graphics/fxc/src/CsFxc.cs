using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using BunnyLoader;
using log4net;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Terraria;
using Terraria.Graphics.Shaders;
using Terraria.ModLoader;

namespace CsFxc
{
    public sealed class FxcShockwave : FxcScreenEffect
    {
        public override void SetDefaults()
        {
            Effect = CsFxcMod.Shockwave;
            PassName = "Shockwave";
            Duration = 600;
            Color = new Color(255, 210, 150);
            SecondaryColor = new Vector3(0.2f, 0.9f, 1f);
            ShaderOpacity = 0.7f;
            Intensity = 1.5f;
        }
    }

    public sealed class FxcFromSource : FxcScreenEffect
    {
        public override void SetDefaults()
        {
            Effect = CsFxcMod.FromSource;
            PassName = "Shockwave";
            Duration = 600;
            Color = new Color(255, 210, 150);
            SecondaryColor = new Vector3(0.2f, 0.9f, 1f);
            ShaderOpacity = 0.7f;
            Intensity = 1.5f;
        }
    }

    public sealed class FxcStripes : FxcScreenEffect
    {
        public override void SetDefaults()
        {
            Effect = CsFxcMod.Shockwave;
            PassName = "Stripes";
            Color = new Color(255, 80, 80);
            SecondaryColor = new Vector3(0.3f, 0.5f, 1f);
            ShaderOpacity = 0.8f;
        }
    }

    public sealed class FxcExampleDye : FxcScreenEffect
    {
        public override void SetDefaults()
        {
            Effect = CsFxcMod.ExampleDye;
            PassName = "ExampleDyePass";
        }
    }

    public sealed class FxcProbe : FxcScreenEffect
    {
    }

    public sealed class FxcModel3Loops : FxcScreenEffect
    {
        public int Count = 3;
        public bool Flip = true;

        public override void SetDefaults()
        {
            Effect = CsFxcMod.Model3;
            PassName = "Loops";
        }

        public override void SetParameters(FxcEffect effect) => effect.SetValue("uCount", Count).SetValue("uFlip", Flip).SetValue("uColor", new Vector3(0, 0, 0.3f));
    }

    public sealed class FxcLoopsFromSource : FxcScreenEffect
    {
        public override void SetDefaults()
        {
            Effect = CsFxcMod.Loops;
            PassName = "Loops";
        }

        public override void SetParameters(FxcEffect effect) => effect.SetValue("uCount", 3).SetValue("uFlip", true).SetValue("uColor", new Vector3(0, 0, 0.3f));
    }

    public sealed class FxcModel3Position : FxcScreenEffect
    {
        public override void SetDefaults()
        {
            Effect = CsFxcMod.Model3;
            PassName = "Position";
        }
    }

    public sealed class CsFxcMod : Mod
    {
        const int End = 3200;
        static int frame, pass, fail;
        static FxcShockwave? shockwave;
        static FxcFromSource? fromSource;
        static FxcLoopsFromSource? loopsSource;
        static FxcStripes? stripes;
        static FxcExampleDye? dye;
        static FxcModel3Loops? loops;
        static FxcModel3Position? position;

        internal static FxcEffect? Shockwave, ExampleDye, Model3, FromSource, Loops;
        internal static bool BuiltBefore;

        static ILog Log => ModContent.GetInstance<CsFxcMod>().Logger;

        public override void Load()
        {
            Shockwave = FxcEffect.Load(this, "Effects/BLShockwave");
            ExampleDye = FxcEffect.Load(this, "Effects/ExampleEffect");
            Model3 = FxcEffect.Load(this, "Effects/BLModel3");
            FromSource = FxcEffect.Load(this, "Effects/BLFromSource");
            BuiltBefore = FileExists("bin/fx/Effects/BLLoops.fxc.build");
            Loops = FxcEffect.Load(this, "Effects/BLLoops");
            On_Player.Update += Update;
        }

        static void Report(string name, bool ok, string detail)
        {
            if (ok) pass++;
            else fail++;
            Log.Info($"csfxc {name}: {(ok ? "ok" : "FAIL")} {detail}");
        }

        static bool Near(float a, float b) => Math.Abs(a - b) < 1e-4f;

        static void Update(On_Player.orig_Update orig, Player self, int i)
        {
            orig(self, i);
            if (Main.gameMenu || i != Main.myPlayer || frame > End) return;
            frame++;
            try { Step(self); }
            catch (Exception e) { Report($"frame {frame}", false, e.ToString()); }
            if (frame == End) Log.Info($"csfxc END pass={pass} fail={fail}");
        }

        static string SourceError(Func<FxcEffect> load)
        {
            try { load(); }
            catch (InvalidDataException e) { return e.Message; }
            return "";
        }

        static void CheckIncludes()
        {
            Mod mod = ModContent.GetInstance<CsFxcMod>();
            FxcEffect fx = Loops!;
            const string Body = "float4 P() : COLOR0 { return 1; }\ntechnique T { pass P0 { PixelShader = compile ps_2_0 P(); } }";
            Report("a .fx with an #include compiles", string.Join(",", fx.Passes) == string.Join(",", Model3!.Passes), string.Join(",", fx.Passes));

            string folder = Path.GetDirectoryName(fx.Path!)!, header = Path.Combine(folder, "Shared", "BLLoops.fxh");
            byte[] original = File.ReadAllBytes(header);
            Report("the .fx was compiled before the game", CsFxcMod.BuiltBefore, "");
            int version = fx.Version;
            try
            {
                System.Threading.Thread.Sleep(1100);
                File.WriteAllText(header, "nope");
                ScreenEffects.Reload();
                Report("a broken include keeps the last good one", fx.Version == version, $"version {version} -> {fx.Version}");
            }
            finally
            {
                System.Threading.Thread.Sleep(1100);
                File.WriteAllBytes(header, original);
            }
            ScreenEffects.Reload();
            Report("a changed include reloads its .fx", fx.Version == version + 1, $"version {version} -> {fx.Version}");

            string temporary = Path.Combine(folder, "BLTemporary.fx");
            string Include(string name)
            {
                File.WriteAllText(temporary, $"#include \"{name}\"\n{Body}");
                return SourceError(() => FxcEffect.Load(mod, "Effects/BLTemporary"));
            }
            try
            {
                string outside = Include("../../secret.fxh"), absolute = Include("/proc/self/status"), missing = Include("Nope.fxh"), itself = Include("BLTemporary.fx");
                Report("an include outside the mod is refused", outside.Contains("outside the mod") && absolute.Contains("outside the mod"), absolute);
                Report("a missing include is named", missing.Contains("Effects/Nope.fxh"), missing);
                Report("a file that includes itself is refused", itself.Contains("too many includes"), itself.Split('\n')[1]);
            }
            finally { File.Delete(temporary); }
            string loose = SourceError(() => FxcEffect.FromSource($"#include \"Shared/BLLoops.fxh\"\n{Body}"));
            Report("FromSource cannot include", loose.Contains("of a mod"), loose);

            FxcEffect clip = FxcEffect.FromSource("sampler s; int n;\nfloat4 P(float2 uv : TEXCOORD0) : COLOR0\n{\n    float a = 0;\n    for (int i = 0; i < n; i++) { if (i == 1) continue; a += uv.x; }\n    if (a > 0.5) clip(-1);\n    return tex2D(s, uv);\n}\ntechnique T { pass P0 { AlphaBlendEnable = TRUE; PixelShader = compile ps_3_0 P(); } }");
            string glsl = clip.Source("P0");
            Report("continue, clip(-1) and pass states compile", glsl.Contains("discard") && glsl.Contains("break"), $"{glsl.Length} chars");
        }

        static void CheckSource()
        {
            Mod mod = ModContent.GetInstance<CsFxcMod>();
            FxcEffect fx = FromSource!, reference = Shockwave!;
            Report("a .fx lists the passes of its .fxc", string.Join(",", fx.Passes) == string.Join(",", reference.Passes), string.Join(",", fx.Passes));
            Report("a .fx lists the parameters of its .fxc", string.Join(",", fx.Parameters.Select(p => p.Name)) == string.Join(",", reference.Parameters.Select(p => p.Name)), $"{fx.Parameters.Count}");
            Report("the extension is optional", ReferenceEquals(FxcEffect.Load(mod, "Effects/BLFromSource.fx"), fx), fx.Path ?? "");
            Report("the .fxc wins when asked by name", FxcEffect.Load(mod, "Effects/BLShockwave").Path!.EndsWith(".fxc"), "");
            Report("Assets finds a .fx", mod.Assets.HasAsset<Effect>("Effects/BLFromSource") && !mod.Assets.HasAsset<Effect>("Effects/Missing"), "");
            Report("Request loads a .fx", mod.Assets.Request<Effect>("Effects/BLFromSource", ReLogic.Content.AssetRequestMode.ImmediateLoad).Value.Techniques.Count >= 1, "");

            string error = "";
            try { FxcEffect.FromSource("float4 P() : COLOR0\n{\n    return nope;\n}\ntechnique T { pass P0 { PixelShader = compile ps_2_0 P(); } }", "bad.fx"); }
            catch (InvalidDataException e) { error = e.Message; }
            Report("a bad .fx names its line", error.Contains("bad.fx:3:") && error.Contains("nope"), error);

            FxcEffect zero = FxcEffect.FromSource("float4 a; float b = 1.5;\nfloat4 P() : COLOR0 { return a * b; }\ntechnique T { pass P0 { PixelShader = compile ps_2_0 P(); } }");
            float[] v = zero.Commit("P0").Values;
            Report("defaults come from the source, zero without one", v.Count(x => x == 0) == v.Length - 1 && v.Contains(1.5f), string.Join(" ", v));

            byte[] original = File.ReadAllBytes(fx.Path!);
            int version = fx.Version;
            try
            {
                System.Threading.Thread.Sleep(1100);
                File.WriteAllText(fx.Path!, "technique {");
                ScreenEffects.Reload();
                Report("a broken .fx keeps the last good one", fx.Version == version && fx.Passes.Count == 2, $"version {version} -> {fx.Version}");
            }
            finally
            {
                System.Threading.Thread.Sleep(1100);
                File.WriteAllBytes(fx.Path!, original);
            }
            ScreenEffects.Reload();
            Report("a fixed .fx reloads", fx.Version == version + 1 && fx.Passes.Count == 2, $"version {version} -> {fx.Version}");
        }

        static void Step(Player player)
        {
            if (frame > 1920 && frame < 2380) fromSource!.Age = 220;
            if (frame > 2400 && frame < 2860) shockwave!.Age = 220;

            switch (frame)
            {
                case 30:
                {
                    Main.dayTime = true;
                    Main.time = 27000;
                    FxcEffect fx = Shockwave!;
                    Report("the effect lists its passes", string.Join(",", fx.Passes.Select(p => p.Name)) == "Shockwave,Stripes", string.Join(",", fx.Passes));
                    Report("the effect lists its parameters", fx.Has("uColor") && fx.Has("uScreenResolution") && fx.Has("uImage0") && fx.Parameters.Count == 17, $"{fx.Parameters.Count}");
                    Report("the pass names its sampler", fx.FindPass("Shockwave").Samplers.TryGetValue(0, out string? s0) && s0 == "uImage0", "");
                    string source = fx.Source("Shockwave");
                    Report("the pass converts to the screen shader format", source.Contains("void blFxcMain()") && source.Contains("#define ps_s0 uScreen") && !source.Contains("#version"), $"{source.Length} chars");
                    fx.SetValue("uScreenResolution", new Vector2(1000, 500))
                        .SetValue("uScreenPosition", new Vector2(100, 200))
                        .SetValue("uTargetPosition", new Vector2(600, 450))
                        .SetValue("uProgress", 0.5f)
                        .SetValue("uColor", new Vector3(1, 0.5f, 0.25f));
                    float[] r = fx.Commit("Shockwave").Values;
                    Report("the preshader computes the registers", r.Length == 32 && Near(r[0], 0.5f) && Near(r[1], 0.5f) && Near(r[4], 2) && Near(r[8], 0.3f) && Near(r[12], 0.5f) && Near(r[17], 0.5f),
                        string.Join(" ", r.Take(20).Select(v => v.ToString("0.###"))));
                    fx.SetValue("uTime", 5.5f);
                    float[] stripes = fx.Commit("Stripes").Values;
                    Report("a ps_3_0 pass runs its own preshader", stripes.Length == 16 && Near(stripes[0], 33), string.Join(" ", stripes.Take(8).Select(v => v.ToString("0.###"))));
                    bool threw = false;
                    try { FxcEffect.FromBytes(new byte[] { 1, 2, 3, 4, 5, 6, 7, 8 }, "garbage"); }
                    catch (InvalidDataException) { threw = true; }
                    Report("garbage is refused", threw, "");
                    byte[] truncated = { 0x01, 0x09, 0xFF, 0xFE, 0xBC, 0x03, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00 };
                    string cut = "";
                    try { FxcEffect.FromBytes(truncated, "cut"); }
                    catch (InvalidDataException e) { cut = e.Message; }
                    Report("a cut effect is refused", cut.Contains("Unexpected EOF"), cut);
                    Mod mod = ModContent.GetInstance<CsFxcMod>();
                    Report("Load returns the same effect for the same file", ReferenceEquals(FxcEffect.Load(mod, "Effects/BLShockwave"), fx), "");
                    var probe = new FxcProbe { Effect = fx };
                    string bad = "";
                    try { probe.PassName = "Nope"; }
                    catch (KeyNotFoundException e) { bad = e.Message; }
                    Report("a wrong pass name fails when it is set", bad.Contains("Shockwave"), bad);
                    probe.PassName = "Stripes";
                    Report("setting the pass resolves its shader", probe.Shader != null && ReferenceEquals(probe.Shader, fx.Shader("Stripes")), $"{probe.Shader}");
                    FxcEffect arrays = FxcEffect.Load(mod, "Effects/BLArrays");
                    arrays.SetValue("uPoints", new[] { new Vector2(1, 2), new Vector2(3, 4), new Vector2(5, 6) }).SetValue("uTint", new Vector3(7, 8, 9));
                    float[] a = arrays.Commit("Points").Values;
                    Report("float2 arrays are padded to registers", a.Length == 16 && a[0] == 1 && a[1] == 2 && a[4] == 3 && a[5] == 4 && a[8] == 5 && a[9] == 6 && a[12] == 7 && a[14] == 9,
                        string.Join(" ", a.Select(v => v.ToString("0.#"))));
                    FxcEffect model3 = Model3!;
                    model3.SetValue("uCount", 3).SetValue("uFlip", true).SetValue("uColor", new Vector3(0.1f, 0.2f, 0.3f));
                    float[] l = model3.Commit("Loops").Values;
                    Report("int and bool registers are packed after the floats", l.Length == 12 && Near(l[0], 0.3f) && l[4] == 3 && l[8] == 1,
                        string.Join(" ", l.Select(v => v.ToString("0.###"))));
                    string ls = model3.Source("Loops");
                    Report("int and bool registers read the float array", ls.Contains("#define ps_i0 ivec4(ps_uniforms_vec4[1])") && ls.Contains("#define ps_b0 (ps_uniforms_vec4[2].x != 0.0)")
                        && !ls.Contains("ps_uniforms_ivec4") && !ls.Contains("ps_uniforms_bool"), $"{ls.Length} chars");
                    model3.SetValue("uFlip", false);
                    Report("a bool set to false commits 0", model3.Commit("Loops").Values[8] == 0, "");
                    model3.SetValue("uRows", Enumerable.Range(1, 16).Select(v => (float)v).ToArray());
                    float[] g = model3.Commit("Gaps").Values;
                    string gs = model3.Source("Gaps");
                    Report("a register the shader skips is packed out", g.Length == 8 && g[0] == 1 && g[3] == 4 && g[4] == 9 && g[7] == 12 && gs.Contains("#define ps_c2 ps_uniforms_vec4[1]"),
                        string.Join(" ", g.Select(v => v.ToString("0.#"))));
                    string ps = model3.Source("Position");
                    Report("VPOS comes from the screen position", ps.Contains("vec4 ps_vPos = blFxcVpos();") && ps.Contains("uniform vec2 blFxcScreenSize;") && !ps.Contains("vposFlip"), $"{ps.Length} chars");
                    long sanity = GC.GetAllocatedBytesForCurrentThread();
                    byte[] probeBytes = new byte[4096];
                    sanity = GC.GetAllocatedBytesForCurrentThread() - sanity;
                    long before = GC.GetAllocatedBytesForCurrentThread();
                    for (int k = 0; k < 200; k++)
                        fx.SetValue("uTime", (float)k).SetValue("uTargetPosition", new Vector2(k, k)).SetValue("uColor", new Vector3(1, 1, 1));
                    long used = GC.GetAllocatedBytesForCurrentThread() - before;
                    Report("SetValue does not allocate", sanity >= 4096 && used < 1024, $"{used} bytes for 600 calls (counter saw {sanity} for {probeBytes.Length})");
                    break;
                }
                case 60:
                    Log.Info("csfxc SHOT control");
                    break;
                case 200:
                    shockwave = ScreenEffects.Spawn<FxcShockwave>(player);
                    break;
                case 300:
                {
                    Vector2 size = ScreenShaderData.UnscaledScreenSize, position = ScreenShaderData.UnscaledScreenPosition;
                    Vector2 space = ScreenUtils.Space.Size;
                    Report("the game's unscaled screen matches the effect space", Vector2.Distance(size, space) < 1 && Vector2.Distance(position, Main.screenPosition) < 1,
                        $"size {size} vs {space}, position {position} vs {Main.screenPosition}, zoom {Main.GameViewMatrix.RenderZoom}");
                    FxcEffect fx = Shockwave!;
                    int version = fx.Version;
                    System.Threading.Thread.Sleep(1100);
                    File.WriteAllBytes(fx.Path!, File.ReadAllBytes(fx.Path!));
                    int changed = ScreenEffects.Reload();
                    Report("ScreenEffects.Reload reloads a changed .fxc", changed >= 1 && fx.Version == version + 1 && fx.Passes.Count == 2, $"changed {changed}, version {version} -> {fx.Version}");
                    break;
                }
                case 420:
                    Log.Info($"csfxc SHOT shockwave progress={shockwave!.Progress:0.00}");
                    break;
                case 500:
                    Log.Info($"csfxc SHOT shockwave_late progress={shockwave!.Progress:0.00}");
                    break;
                case 560:
                    Report("the shockwave shader compiled", shockwave!.Shader?.Status == ScreenGraphics.ShaderStatus.Ready, $"{shockwave.Shader?.Status} {shockwave.Shader?.Error}");
                    shockwave.Kill();
                    shockwave = ScreenEffects.Spawn<FxcShockwave>(player.Center - new Vector2(0, 150), fx => fx.Age = 200);
                    break;
                case 700:
                    Log.Info($"csfxc SHOT shockwave_up center={shockwave!.Center} player={player.Center}");
                    break;
                case 760:
                    shockwave!.Kill();
                    stripes = ScreenEffects.Spawn<FxcStripes>();
                    break;
                case 800:
                    Log.Info("csfxc SHOT stripes");
                    break;
                case 1000:
                    Report("the ps_3_0 shader compiled", stripes!.Shader?.Status == ScreenGraphics.ShaderStatus.Ready, $"{stripes.Shader?.Status} {stripes.Shader?.Error}");
                    stripes.Kill();
                    dye = ScreenEffects.Spawn<FxcExampleDye>();
                    break;
                case 1240:
                    Log.Info("csfxc SHOT exampledye");
                    break;
                case 1300:
                    Log.Info($"csfxc SHOT exampledye_next time={Main.GlobalTimeWrappedHourly:0.00}");
                    break;
                case 1440:
                    Report("the tModLoader ExampleEffect compiled", dye!.Shader?.Status == ScreenGraphics.ShaderStatus.Ready, $"{dye.Shader?.Status} {dye.Shader?.Error}");
                    dye.Kill();
                    break;
                case 1600:
                    Log.Info("csfxc SHOT after");
                    ScreenStats stats = ScreenEffects.Stats;
                    Log.Info($"csfxc stats {stats}");
                    break;
                case 1640:
                    loops = ScreenEffects.Spawn<FxcModel3Loops>();
                    break;
                case 1700:
                    Log.Info("csfxc SHOT model3_loops");
                    break;
                case 1720:
                    loops!.Count = 6;
                    loops.Flip = false;
                    break;
                case 1780:
                    Log.Info("csfxc SHOT model3_loops_off");
                    break;
                case 1800:
                    Report("the ps_3_0 loop shader compiled", loops!.Shader?.Status == ScreenGraphics.ShaderStatus.Ready, $"{loops.Shader?.Status} {loops.Shader?.Error}");
                    loops.Kill();
                    position = ScreenEffects.Spawn<FxcModel3Position>();
                    break;
                case 1860:
                    Log.Info($"csfxc SHOT model3_vpos screen={ScreenShaderData.UnscaledScreenSize}");
                    break;
                case 1900:
                    Report("the VPOS shader compiled", position!.Shader?.Status == ScreenGraphics.ShaderStatus.Ready, $"{position.Shader?.Status} {position.Shader?.Error}");
                    position.Kill();
                    break;
                case 1910:
                    CheckSource();
                    break;
                case 1920:
                    fromSource = ScreenEffects.Spawn<FxcFromSource>(player);
                    break;
                case 2020:
                    Log.Info($"csfxc SHOT from_source progress={fromSource!.Progress:0.00}");
                    break;
                case 2380:
                    Report("the shader compiled from .fx draws", fromSource!.Shader?.Status == ScreenGraphics.ShaderStatus.Ready, $"{fromSource.Shader?.Status} {fromSource.Shader?.Error}");
                    fromSource.Kill();
                    break;
                case 2400:
                    shockwave = ScreenEffects.Spawn<FxcShockwave>(player);
                    break;
                case 2500:
                    Log.Info($"csfxc SHOT from_fxc progress={shockwave!.Progress:0.00}");
                    break;
                case 2860:
                    shockwave!.Kill();
                    CheckIncludes();
                    break;
                case 2870:
                    loopsSource = ScreenEffects.Spawn<FxcLoopsFromSource>();
                    break;
                case 2960:
                    Log.Info("csfxc SHOT loops_from_source");
                    break;
                case 3150:
                    Report("an int uniform loop from .fx draws", loopsSource!.Shader?.Status == ScreenGraphics.ShaderStatus.Ready, $"{loopsSource.Shader?.Status} {loopsSource.Shader?.Error}");
                    loopsSource.Kill();
                    break;
            }
        }
    }
}
