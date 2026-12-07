namespace Microsoft.Xna.Framework;

public partial struct Quaternion
{
    public Quaternion(float x, float y, float z, float w)
    {
        X = x;
        Y = y;
        Z = z;
        W = w;
    }

    public Quaternion(Vector3 vectorPart, float scalarPart) : this(vectorPart.X, vectorPart.Y, vectorPart.Z, scalarPart) { }

    public static Quaternion Identity => new(0f, 0f, 0f, 1f);

    public static Quaternion operator +(Quaternion a, Quaternion b) => new(a.X + b.X, a.Y + b.Y, a.Z + b.Z, a.W + b.W);

    public static Quaternion operator -(Quaternion a, Quaternion b) => new(a.X - b.X, a.Y - b.Y, a.Z - b.Z, a.W - b.W);

    public static Quaternion operator -(Quaternion a) => new(-a.X, -a.Y, -a.Z, -a.W);

    public static Quaternion operator *(Quaternion a, float s) => new(a.X * s, a.Y * s, a.Z * s, a.W * s);

    public static Quaternion operator *(Quaternion a, Quaternion b)
    {
        float crossX = (a.Y * b.Z) - (a.Z * b.Y);
        float crossY = (a.Z * b.X) - (a.X * b.Z);
        float crossZ = (a.X * b.Y) - (a.Y * b.X);
        float dot = (a.X * b.X) + (a.Y * b.Y) + (a.Z * b.Z);

        return new(
            (a.X * b.W) + (b.X * a.W) + crossX,
            (a.Y * b.W) + (b.Y * a.W) + crossY,
            (a.Z * b.W) + (b.Z * a.W) + crossZ,
            (a.W * b.W) - dot);
    }

    public static Quaternion operator /(Quaternion a, Quaternion b)
    {
        float inverse = 1f / ((b.X * b.X) + (b.Y * b.Y) + (b.Z * b.Z) + (b.W * b.W));
        return a * new Quaternion(-b.X * inverse, -b.Y * inverse, -b.Z * inverse, b.W * inverse);
    }

    public override readonly string ToString() => $"{{X:{X} Y:{Y} Z:{Z} W:{W}}}";
}
