namespace Microsoft.Xna.Framework;

public partial struct Vector3
{
    public Vector3(float x, float y, float z)
    {
        X = x;
        Y = y;
        Z = z;
    }

    public Vector3(float value) : this(value, value, value) { }

    public Vector3(Vector2 value, float z) : this(value.X, value.Y, z) { }

    public static Vector3 Zero => default;

    public static Vector3 One => new(1f, 1f, 1f);

    public static Vector3 UnitX => new(1f, 0f, 0f);

    public static Vector3 UnitY => new(0f, 1f, 0f);

    public static Vector3 UnitZ => new(0f, 0f, 1f);

    public static Vector3 Up => new(0f, 1f, 0f);

    public static Vector3 Down => new(0f, -1f, 0f);

    public static Vector3 Right => new(1f, 0f, 0f);

    public static Vector3 Left => new(-1f, 0f, 0f);

    public static Vector3 Forward => new(0f, 0f, -1f);

    public static Vector3 Backward => new(0f, 0f, 1f);

    public static Vector3 operator +(Vector3 a, Vector3 b) => new(a.X + b.X, a.Y + b.Y, a.Z + b.Z);

    public static Vector3 operator -(Vector3 a, Vector3 b) => new(a.X - b.X, a.Y - b.Y, a.Z - b.Z);

    public static Vector3 operator -(Vector3 a) => new(-a.X, -a.Y, -a.Z);

    public static Vector3 operator *(Vector3 a, Vector3 b) => new(a.X * b.X, a.Y * b.Y, a.Z * b.Z);

    public static Vector3 operator *(Vector3 a, float s) => new(a.X * s, a.Y * s, a.Z * s);

    public static Vector3 operator *(float s, Vector3 a) => new(a.X * s, a.Y * s, a.Z * s);

    public static Vector3 operator /(Vector3 a, Vector3 b) => new(a.X / b.X, a.Y / b.Y, a.Z / b.Z);

    public static Vector3 operator /(Vector3 a, float s) => new(a.X / s, a.Y / s, a.Z / s);

    public override readonly string ToString() => $"{{X:{X} Y:{Y} Z:{Z}}}";
}
