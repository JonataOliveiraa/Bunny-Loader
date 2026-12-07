namespace Microsoft.Xna.Framework;

public partial struct Point
{
    public Point(int x, int y)
    {
        X = x;
        Y = y;
    }

    public static Point Zero => default;

    public static Point operator +(Point a, Point b) => new(a.X + b.X, a.Y + b.Y);

    public static Point operator -(Point a, Point b) => new(a.X - b.X, a.Y - b.Y);

    public static Point operator *(Point a, Point b) => new(a.X * b.X, a.Y * b.Y);

    public static Point operator /(Point a, Point b) => new(a.X / b.X, a.Y / b.Y);

    public override readonly string ToString() => $"{{X:{X} Y:{Y}}}";
}
