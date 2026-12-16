using System;
using System.Collections.Generic;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;

namespace BunnyLoader;

public sealed class ScreenDrawOptions
{
    public Vector2? Center { get; set; }

    public float? Radius { get; set; }

    public float? Margin { get; set; }

    public bool? Fullscreen { get; set; }

    public Dictionary<string, object> Uniforms { get; } = new();

    public Dictionary<string, ScreenGraphics.Target> Textures { get; } = new();

    public ScreenUtils.Mask? Mask { get; set; }

    public ScreenGraphics.Target? Source { get; set; }

    public ScreenEffects.Layer? Layer { get; set; }
}

public sealed class ScreenCommands
{
    const string MaskTextureName = "uMaskTexture";

    static readonly ScreenDrawOptions noOptions = new();
    static readonly ScreenUtils.Mask noMask = ScreenUtils.Mask.None();
    static readonly object maskKind = new(), maskA = new(), maskB = new();
    static readonly Dictionary<string, int> slots = new();
    static readonly List<(string Name, object? Value)> merged = new();

    readonly ModScreenEffect effect;
    readonly ScreenFrame frame;

    internal ScreenCommands(ModScreenEffect effect, ScreenFrame frame)
    {
        this.effect = effect;
        this.frame = frame;
    }

    public ScreenGraphics.Target Target(string name, float scale = 1, bool persistent = false) =>
        frame.Target(persistent ? frame.PersistentName(effect.GetType(), name) : name, scale, persistent);

    public void DrawShader(ScreenDrawOptions? options = null) => DrawShader(effect.Shader, options);

    public void DrawShader(ScreenGraphics.Shader? shader, ScreenDrawOptions? options = null) =>
        Push(shader, null, options ?? noOptions, null, "DrawShader");

    public void Blit(ScreenGraphics.Target source, ScreenGraphics.Target dest, ScreenGraphics.Shader? shader = null, ScreenDrawOptions? options = null)
    {
        if (dest == null || dest.Texture <= 0) throw new ArgumentException("cmd.Blit: dest must be a cmd.Target(...)");
        Push(shader ?? ScreenGraphics.Passes.Copy, dest, options ?? noOptions, source, "Blit");
    }

    void Push(ScreenGraphics.Shader? shader, ScreenGraphics.Target? dest, ScreenDrawOptions options, ScreenGraphics.Target? source, string what)
    {
        ModScreenEffect fx = effect;
        if (shader == null)
            throw new InvalidOperationException($"cmd.{what}: {fx.GetType().Name} has no shader (put a .frag next to its .cs, override Source or pass a ScreenGraphics.Shader)");

        Vector2? center = options.Center ?? fx.Center;
        float radius = options.Radius ?? fx.Radius;
        float margin = options.Margin ?? fx.CaptureMargin;
        bool fullscreen = options.Fullscreen ?? fx.Fullscreen;
        Vector2 uv = center is Vector2 c ? ScreenUtils.Space.WorldToUV(c) : new Vector2(0.5f, 0.5f);
        float r = ScreenUtils.Space.PixelsToUV(radius);
        ScreenUtils.Mask mask = options.Mask ?? fx.Mask ?? noMask;

        ScreenDraw draw = frame.RentDraw();
        float[] box = draw.Box;
        if (fullscreen || center == null) Set(box, 0, 0, 1, 1);
        else Box(box, uv, r + ScreenUtils.Space.PixelsToUV(margin));
        Span<float> limit = stackalloc float[4];
        if (mask.WriteBounds(limit))
            Set(box, MathF.Max(box[0], limit[0]), MathF.Max(box[1], limit[1]), MathF.Min(box[2], limit[2]), MathF.Min(box[3], limit[3]));

        draw.Shader = shader.Id;
        draw.Layer = options.Layer ?? fx.Layer;
        draw.Dest = dest?.Texture ?? 0;
        draw.Source = TextureOf(options.Source ?? source);
        draw.Center[0] = uv.X;
        draw.Center[1] = uv.Y;
        draw.Radius = r;
        draw.Intensity = fx.Intensity * fx.Opacity;
        draw.Progress = fx.Progress;
        draw.Age = fx.Age / 60f;
        if (fx.Color is Color color) Set(draw.Color, color.R / 255f, color.G / 255f, color.B / 255f, color.A / 255f);
        else Set(draw.Color, 1, 1, 1, 1);

        merged.Clear();
        slots.Clear();
        Merge("uMaskType", maskKind);
        Merge("uMaskA", maskA);
        Merge("uMaskB", maskB);
        foreach (KeyValuePair<string, object> pair in fx.Uniforms) Merge(pair.Key, pair.Value);
        foreach (KeyValuePair<string, object> pair in options.Uniforms) Merge(pair.Key, pair.Value);

        float[]? a = null, b = null;
        foreach ((string name, object? value) in merged)
        {
            if (ReferenceEquals(value, maskKind))
            {
                draw.Uniforms.Add((name, 1, Floats(mask.Kind)));
            }
            else if (ReferenceEquals(value, maskA) || ReferenceEquals(value, maskB))
            {
                if (a == null || b == null)
                {
                    a = frame.RentFloats(4);
                    b = frame.RentFloats(4);
                    mask.WriteUniforms(a, b);
                }
                draw.Uniforms.Add((name, 4, ReferenceEquals(value, maskA) ? a : b));
            }
            else if (Pack(value) is (int components, float[] values))
            {
                draw.Uniforms.Add((name, components, values));
            }
        }

        ScreenGraphics.Target? maskTexture = mask.TextureSource;
        bool placed = false;
        foreach (KeyValuePair<string, ScreenGraphics.Target> pair in options.Textures)
        {
            ScreenGraphics.Target target = pair.Value;
            if (maskTexture != null && pair.Key == MaskTextureName)
            {
                target = maskTexture;
                placed = true;
            }
            draw.Textures.Add((pair.Key, TextureOf(target)));
        }
        if (maskTexture != null && !placed) draw.Textures.Add((MaskTextureName, TextureOf(maskTexture)));

        frame.Draws.Add(draw);
    }

    static void Merge(string name, object? value)
    {
        if (slots.TryGetValue(name, out int at))
        {
            merged[at] = (merged[at].Name, value);
            return;
        }
        slots.Add(name, merged.Count);
        merged.Add((name, value));
    }

    (int Components, float[] Values)? Pack(object? value) => value switch
    {
        null => null,
        ScreenGraphics.UniformArray array => (array.Components, array.Values),
        float f => (1, Floats(f)),
        double d => (1, Floats((float)d)),
        int i => (1, Floats(i)),
        bool b => (1, Floats(b ? 1 : 0)),
        Vector2 v => (2, Floats(v.X, v.Y)),
        Vector3 v => (3, Floats(v.X, v.Y, v.Z)),
        Vector4 v => (4, Floats(v.X, v.Y, v.Z, v.W)),
        Color c => (4, Floats(c)),
        string hex => (4, Floats(ScreenUtils.ColorMath.FromHex(hex))),
        float[] a when a.Length is > 0 and <= 4 => (a.Length, Copy(a)),
        _ => null,
    };

    float[] Floats(float x)
    {
        float[] values = frame.RentFloats(1);
        values[0] = x;
        return values;
    }

    float[] Floats(float x, float y)
    {
        float[] values = frame.RentFloats(2);
        values[0] = x;
        values[1] = y;
        return values;
    }

    float[] Floats(float x, float y, float z)
    {
        float[] values = frame.RentFloats(3);
        values[0] = x;
        values[1] = y;
        values[2] = z;
        return values;
    }

    float[] Floats(float x, float y, float z, float w)
    {
        float[] values = frame.RentFloats(4);
        Set(values, x, y, z, w);
        return values;
    }

    float[] Floats(Color c) => Floats(c.R / 255f, c.G / 255f, c.B / 255f, c.A / 255f);

    float[] Copy(float[] source)
    {
        float[] values = frame.RentFloats(source.Length);
        source.CopyTo(values, 0);
        return values;
    }

    int TextureOf(ScreenGraphics.Target? target)
    {
        if (target == null) return 0;
        if (target == ScreenGraphics.Sources.History) frame.History = true;
        return target.Texture;
    }

    static void Set(float[] into, float x, float y, float z, float w)
    {
        into[0] = x;
        into[1] = y;
        into[2] = z;
        into[3] = w;
    }

    static void Box(float[] into, Vector2 uv, float r)
    {
        float rx = r / ScreenUtils.Space.Aspect;
        Set(into, uv.X - rx, uv.Y - r, uv.X + rx, uv.Y + r);
    }

    public static (int Components, float[] Values)? ToUniform(object? value) => value switch
    {
        null => null,
        ScreenGraphics.UniformArray array => (array.Components, array.Values),
        float f => (1, new[] { f }),
        double d => (1, new[] { (float)d }),
        int i => (1, new float[] { i }),
        bool b => (1, new float[] { b ? 1 : 0 }),
        Vector2 v => (2, new[] { v.X, v.Y }),
        Vector3 v => (3, new[] { v.X, v.Y, v.Z }),
        Vector4 v => (4, new[] { v.X, v.Y, v.Z, v.W }),
        Color c => (4, ScreenUtils.ColorMath.ToFloats(c)),
        string hex => (4, ScreenUtils.ColorMath.ToFloats(ScreenUtils.ColorMath.FromHex(hex))),
        float[] a when a.Length is > 0 and <= 4 => (a.Length, (float[])a.Clone()),
        _ => null,
    };
}
