using System;
using System.Collections.Generic;
using System.Linq;
using System.Text;
using Microsoft.Xna.Framework;
using Terraria;
using Terraria.ModLoader;

namespace CsNetTrace;

public sealed class CsNetTraceMod : Mod
{
    const double WindowSeconds = 5;

    static readonly int[] inCount = new int[256], outCount = new int[256];
    static readonly long[] inBytes = new long[256];
    static readonly int[] totalIn = new int[256], totalOut = new int[256];
    static readonly long[] totalInBytes = new long[256];
    static DateTime windowStart = DateTime.UtcNow;
    static readonly object gate = new();

    public override void Load()
    {
        On_MessageBuffer.ProcessData += (orig, self, data, length, out messageType) =>
        {
            orig(self, data, length, out messageType);
            int id = messageType & 0xFF;
            lock (gate)
            {
                inCount[id]++;
                inBytes[id] += length;
                totalIn[id]++;
                totalInBytes[id] += length;
            }
        };
        On_NetMessage.SendData += (orig, msgType, remoteClient, ignoreClient, text, number, number2, number3, number4, number5, number6, number7) =>
        {
            lock (gate)
            {
                outCount[msgType & 0xFF]++;
                totalOut[msgType & 0xFF]++;
            }

            orig(msgType, remoteClient, ignoreClient, text, number, number2, number3, number4, number5, number6, number7);
        };
        On_Main.DoUpdate += (orig, self, time) =>
        {
            orig(self, time);
            if (Main.gameMenu || Main.netMode == 0 || (DateTime.UtcNow - windowStart).TotalSeconds < WindowSeconds) return;
            Flush();
        };
    }

    static string Top(int[] counts, long[]? bytes, int n)
    {
        var sb = new StringBuilder();
        foreach (int id in Enumerable.Range(0, 256).Where(i => counts[i] > 0).OrderByDescending(i => counts[i]).Take(n))
        {
            sb.Append(id).Append('x').Append(counts[id]);
            if (bytes != null) sb.Append('(').Append(bytes[id] / 1024.0 > 1 ? $"{bytes[id] / 1024.0:0.0}K" : $"{bytes[id]}B").Append(')');
            sb.Append(' ');
        }

        return sb.ToString().Trim();
    }

    static void Flush()
    {
        lock (gate)
        {
            double secs = (DateTime.UtcNow - windowStart).TotalSeconds;
            long bytes = inBytes.Sum();
            ModContent.GetInstance<CsNetTraceMod>().Logger.Info($"csnettrace {secs:0}s net={Main.netMode} in {inCount.Sum()} msgs {bytes / 1024.0 / secs:0.0} KB/s [{Top(inCount, inBytes, 8)}] out {outCount.Sum()} msgs [{Top(outCount, null, 8)}]");
            Array.Clear(inCount);
            Array.Clear(outCount);
            Array.Clear(inBytes);
            windowStart = DateTime.UtcNow;
        }
    }

    public override void Unload()
    {
        lock (gate)
            ModContent.GetInstance<CsNetTraceMod>().Logger.Info($"csnettrace total in {totalIn.Sum()} msgs {totalInBytes.Sum() / 1024} KB [{Top(totalIn, totalInBytes, 12)}] out {totalOut.Sum()} msgs [{Top(totalOut, null, 12)}]");
    }
}
