using System;
using System.Diagnostics;
using System.IO;
using BunnyLoader;
using Terraria.ModLoader;

namespace CsFxSource
{
    public sealed class CsFxSource : Mod
    {
        int pass, fail;

        void Report(string name, bool ok, string detail)
        {
            if (ok) pass++; else fail++;
            Logger.Info($"csfxsource {name}: {(ok ? "ok" : "FAIL")} {detail}");
        }

        public override void Load()
        {
            string stamp = Path.Combine(Path.GetDirectoryName(typeof(CsFxSource).Assembly.Location)!, "fx", "Effects", "Wave.fxc.build");
            DateTime built = File.GetLastWriteTimeUtc(stamp);
            Report("the .fx was compiled before the game", File.Exists(stamp), $"{built:HH:mm:ss}");
            var watch = Stopwatch.StartNew();
            FxcEffect effect = FxcEffect.Load(this, "Effects/Wave");
            Report("it loads", effect.Passes.Count == 1, $"{watch.ElapsedMilliseconds} ms");
            Report("loading does not compile it again", File.GetLastWriteTimeUtc(stamp) == built, "");
            Logger.Info($"csfxsource END pass={pass} fail={fail}");
        }
    }
}
