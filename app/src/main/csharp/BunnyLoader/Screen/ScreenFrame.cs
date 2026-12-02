using System;
using System.Buffers.Binary;
using System.Collections.Generic;
using System.Text;

namespace BunnyLoader;

internal sealed class ScreenDraw
{
    public int Shader;
    public ScreenEffects.Layer Layer;
    public int Dest;
    public int Source;
    public float[] Box = { 0, 0, 1, 1 };
    public float[] Center = { 0.5f, 0.5f };
    public float Radius;
    public float Intensity = 1;
    public float Progress;
    public float Age;
    public float[] Color = { 1, 1, 1, 1 };
    public readonly List<(string Name, int Components, float[] Values)> Uniforms = new();
    public readonly List<(string Name, int Texture)> Textures = new();
}

internal sealed unsafe class ScreenFrame
{
    const int CacheLimit = 256;

    readonly Dictionary<(string Name, float Scale), ScreenGraphics.Target> targets = new();
    readonly Dictionary<(string Name, float Scale), ScreenGraphics.Target> knownTargets = new();
    readonly Dictionary<(Type Owner, string Name), string> persistentNames = new();
    readonly List<ScreenDraw> drawPool = new();
    readonly List<float[]>[] floatPools = { new(), new(), new(), new(), new() };
    readonly int[] floatsUsed = new int[5];
    int drawsUsed;
    byte[] buffer = new byte[4096];
    int length;

    public readonly List<ScreenDraw> Draws = new();

    public bool History;

    public void Begin()
    {
        Draws.Clear();
        targets.Clear();
        History = false;
        drawsUsed = 0;
        Array.Clear(floatsUsed);
    }

    public ScreenGraphics.Target Target(string name, float scale, bool persistent)
    {
        if (!(scale > 0 && scale <= 1)) throw new ArgumentOutOfRangeException(nameof(scale), "cmd.Target: scale must be in (0, 1]");
        var key = (name, scale);
        if (!targets.TryGetValue(key, out ScreenGraphics.Target? target))
        {
            int texture = targets.Count + 1;
            if (!knownTargets.TryGetValue(key, out target) || target.Texture != texture || target.Persistent != persistent)
            {
                if (knownTargets.Count >= CacheLimit) knownTargets.Clear();
                knownTargets[key] = target = new ScreenGraphics.Target(texture, name, scale, persistent);
            }
            targets[key] = target;
        }
        return target;
    }

    public string PersistentName(Type owner, string name)
    {
        var key = (owner, name);
        if (!persistentNames.TryGetValue(key, out string? full))
        {
            if (persistentNames.Count >= CacheLimit) persistentNames.Clear();
            persistentNames[key] = full = owner.Name + ":" + name;
        }
        return full;
    }

    public ScreenDraw RentDraw()
    {
        if (drawsUsed == drawPool.Count) drawPool.Add(new ScreenDraw());
        ScreenDraw draw = drawPool[drawsUsed++];
        draw.Uniforms.Clear();
        draw.Textures.Clear();
        return draw;
    }

    public float[] RentFloats(int count)
    {
        List<float[]> pool = floatPools[count];
        if (floatsUsed[count] == pool.Count) pool.Add(new float[count]);
        return pool[floatsUsed[count]++];
    }

    public void Submit()
    {
        length = 0;
        Write(Draws.Count);
        Write(targets.Count);
        Write(History ? 1 : 0);
        foreach (ScreenDraw d in Draws)
        {
            Write(d.Shader);
            Write((int)d.Layer);
            Write(d.Dest);
            Write(d.Source);
            for (int i = 0; i < 4; i++) Write(d.Box[i]);
            Write(d.Center[0]);
            Write(d.Center[1]);
            Write(d.Radius);
            Write(d.Intensity);
            Write(d.Progress);
            Write(d.Age);
            for (int i = 0; i < 4; i++) Write(d.Color[i]);
            Write(d.Uniforms.Count);
            Write(d.Textures.Count);
            foreach ((string name, int components, float[] values) in d.Uniforms)
            {
                WriteText(name);
                Write(components);
                Write(values.Length);
                foreach (float v in values) Write(v);
            }
            foreach ((string name, int texture) in d.Textures)
            {
                WriteText(name);
                Write(texture);
            }
        }
        foreach (ScreenGraphics.Target t in targets.Values)
        {
            Write(t.Texture);
            Write(t.Scale);
            Write(t.Persistent ? 1 : 0);
            WriteText(t.Name);
        }
        fixed (byte* p = buffer) Host.Native()->ScreenSubmit(p, length);
    }

    public static void SubmitEmpty() => Host.Native()->ScreenSubmit(null, 0);

    Span<byte> Reserve(int count)
    {
        if (length + count > buffer.Length) Array.Resize(ref buffer, Math.Max(buffer.Length * 2, length + count));
        Span<byte> span = buffer.AsSpan(length, count);
        length += count;
        return span;
    }

    void Write(int value) => BinaryPrimitives.WriteInt32LittleEndian(Reserve(4), value);

    void Write(float value) => BinaryPrimitives.WriteSingleLittleEndian(Reserve(4), value);

    void WriteText(string text)
    {
        int count = Encoding.UTF8.GetByteCount(text);
        Write(count);
        Encoding.UTF8.GetBytes(text, Reserve(count));
    }
}
