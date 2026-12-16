using System;
using System.ComponentModel;
using Microsoft.Xna.Framework.Design;

namespace Microsoft.Xna.Framework.Graphics;

[TypeConverter(typeof(ColorConverter))]
public partial struct Color
{
    public Color(int r, int g, int b) : this(r, g, b, 255) { }

    public Color(int r, int g, int b, int a)
    {
        R = (byte)Math.Clamp(r, 0, 255);
        G = (byte)Math.Clamp(g, 0, 255);
        B = (byte)Math.Clamp(b, 0, 255);
        A = (byte)Math.Clamp(a, 0, 255);
    }

    public Color(float r, float g, float b) : this(r, g, b, 1f) { }

    public Color(float r, float g, float b, float a)
        : this((int)(r * 255f + 0.5f), (int)(g * 255f + 0.5f), (int)(b * 255f + 0.5f), (int)(a * 255f + 0.5f)) { }

    public Color(Vector3 color) : this(color.X, color.Y, color.Z, 1f) { }

    public Color(Vector4 color) : this(color.X, color.Y, color.Z, color.W) { }

    public static Color FromNonPremultiplied(Vector4 vector) =>
        new(vector.X * vector.W, vector.Y * vector.W, vector.Z * vector.W, vector.W);

    public static Color FromNonPremultiplied(int r, int g, int b, int a) =>
        new(r * a / 255, g * a / 255, b * a / 255, a);

    public static Color operator *(Color value, float scale) =>
        new((int)(value.R * scale), (int)(value.G * scale), (int)(value.B * scale), (int)(value.A * scale));

    public static Color operator *(float scale, Color value) => value * scale;

    public uint PackedValue
    {
        readonly get => R | ((uint)G << 8) | ((uint)B << 16) | ((uint)A << 24);
        set
        {
            R = (byte)value;
            G = (byte)(value >> 8);
            B = (byte)(value >> 16);
            A = (byte)(value >> 24);
        }
    }

    public static Color Multiply(Color value, float scale) => value * scale;

    public static Color Lerp(Color value1, Color value2, float amount)
    {
        amount = Math.Clamp(amount, 0f, 1f);
        return new(
            (int)(value1.R + (value2.R - value1.R) * amount),
            (int)(value1.G + (value2.G - value1.G) * amount),
            (int)(value1.B + (value2.B - value1.B) * amount),
            (int)(value1.A + (value2.A - value1.A) * amount));
    }

    public override readonly string ToString() => $"{{R:{R} G:{G} B:{B} A:{A}}}";
}
