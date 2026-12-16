using System;

namespace Microsoft.Xna.Framework;

public partial struct Plane
{
    public Plane(Vector3 normal, float d)
    {
        Normal = normal;
        D = d;
    }

    public Plane(float a, float b, float c, float d) : this(new Vector3(a, b, c), d) { }

    public Plane(Vector4 value) : this(new Vector3(value.X, value.Y, value.Z), value.W) { }

    public Plane(Vector3 a, Vector3 b, Vector3 c)
    {
        Vector3 ab = b - a;
        Vector3 ac = c - a;

        Vector3 cross = new(
            (ab.Y * ac.Z) - (ab.Z * ac.Y),
            (ab.Z * ac.X) - (ab.X * ac.Z),
            (ab.X * ac.Y) - (ab.Y * ac.X));

        float factor = 1f / MathF.Sqrt((cross.X * cross.X) + (cross.Y * cross.Y) + (cross.Z * cross.Z));
        Normal = cross * factor;
        D = -((Normal.X * a.X) + (Normal.Y * a.Y) + (Normal.Z * a.Z));
    }

    public override readonly string ToString() => $"{{Normal:{Normal} D:{D}}}";
}
