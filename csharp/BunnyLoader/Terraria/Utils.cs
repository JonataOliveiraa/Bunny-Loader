using System;
using Microsoft.Xna.Framework;

namespace Terraria;

public static partial class Utils
{
    public static void Swap<T>(ref T t1, ref T t2) => (t1, t2) = (t2, t1);

    public static T Clamp<T>(T value, T min, T max) where T : IComparable<T>
    {
        if (value.CompareTo(max) > 0) return max;
        if (value.CompareTo(min) < 0) return min;
        return value;
    }

    public static Rectangle CornerRectangle(Point start, Point end) => new(Math.Min(start.X, end.X), Math.Min(start.Y, end.Y), Math.Abs(start.X - end.X), Math.Abs(start.Y - end.Y));
}
