using System;

namespace Microsoft.Xna.Framework;

public partial struct Vector2
{
    public Vector2(float x, float y)
    {
        X = x;
        Y = y;
    }

    public Vector2(float value) : this(value, value) { }

    public static Vector2 operator +(Vector2 a, Vector2 b) => new(a.X + b.X, a.Y + b.Y);

    public static Vector2 operator -(Vector2 a, Vector2 b) => new(a.X - b.X, a.Y - b.Y);

    public static Vector2 operator *(Vector2 a, float s) => new(a.X * s, a.Y * s);

    public static Vector2 operator *(float s, Vector2 a) => new(a.X * s, a.Y * s);

    public static Vector2 operator /(Vector2 a, float s) => new(a.X / s, a.Y / s);

    public static Vector2 operator *(Vector2 a, Vector2 b) => new(a.X * b.X, a.Y * b.Y);

    public static Vector2 operator /(Vector2 a, Vector2 b) => new(a.X / b.X, a.Y / b.Y);

    public static Vector2 operator -(Vector2 a) => new(-a.X, -a.Y);

    public readonly float LengthValue => MathF.Sqrt(X * X + Y * Y);

    public static Vector2 Zero => default;

    public static Vector2 One => new(1f, 1f);

    public static Vector2 UnitX => new(1f, 0f);

    public static Vector2 UnitY => new(0f, 1f);

    public override readonly string ToString() => $"{{X:{X} Y:{Y}}}";
}
