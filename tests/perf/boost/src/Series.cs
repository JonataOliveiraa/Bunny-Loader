using System;
using System.Collections.Generic;

namespace CsBoost;

sealed class Series
{
    readonly List<double> frame = new(), draw = new(), update = new();
    public int Updates;
    public long Seen, Skipped;

    public int Count => frame.Count;

    public void Add(double frameMs, double drawMs, double updateMs)
    {
        frame.Add(frameMs);
        draw.Add(drawMs);
        update.Add(updateMs);
    }

    public void Merge(Series other)
    {
        frame.AddRange(other.frame);
        draw.AddRange(other.draw);
        update.AddRange(other.update);
        Updates += other.Updates;
        Seen += other.Seen;
        Skipped += other.Skipped;
    }

    static double Mean(List<double> v)
    {
        double s = 0;
        foreach (double x in v) s += x;
        return v.Count == 0 ? 0 : s / v.Count;
    }

    public double Frame => Mean(frame);

    public double Worst
    {
        get
        {
            var sorted = new List<double>(frame);
            sorted.Sort();
            int n = Math.Max(1, sorted.Count / 100);
            double s = 0;
            for (int i = sorted.Count - n; i < sorted.Count; i++) s += sorted[i];
            return s / n;
        }
    }

    string Slowest()
    {
        int at = 0;
        for (int i = 1; i < frame.Count; i++)
            if (frame[i] > frame[at]) at = i;
        // DoUpdate and DoDraw run before the next frame starts
        return FormattableString.Invariant($"{frame[at]:0.0}(d{(at > 0 ? draw[at - 1] : 0):0.0},u{update[at]:0.0})");
    }

    public string Text => FormattableString.Invariant(
        $"frames={Count} fps={1000 / Frame:0.0} frame={Frame:0.00} worst1={Worst:0.00} draw={Mean(draw):0.00} update={Mean(update):0.00} updates={(double)Updates / Math.Max(1, Count):0.00} skipped={100.0 * Skipped / Math.Max(1, Seen):0}% slowest={Slowest()}");
}
