using System;
using System.Runtime.CompilerServices;
using System.Threading;
using BunnyLoader;
using BunnyLoader.Interop;
using Microsoft.Xna.Framework.Graphics;

namespace ReLogic.Content;

public sealed unsafe class Asset<T> where T : struct, IGameObject
{
    readonly string? file;

    IntPtr asset;

    internal Asset(string name, string? file)
    {
        Name = name;
        this.file = file;
    }

    internal Asset(string name, IntPtr gameAsset)
    {
        Name = name;
        asset = gameAsset;
    }

    internal IntPtr GameAsset => asset;

    internal IntPtr Pointer => directTexture != IntPtr.Zero ? IntPtr.Zero : Volatile.Read(ref asset);

    IntPtr directTexture;

    internal bool IsDirect => directTexture != IntPtr.Zero;

    IntPtr Resolved()
    {
        if (directTexture != IntPtr.Zero) return directTexture;
        if (Volatile.Read(ref asset) == IntPtr.Zero && Host.Native()->IsGameThread() != 0) Wait();
        return asset;
    }

    public static bool operator ==(Asset<T>? left, Asset<T>? right)
    {
        if (ReferenceEquals(left, right)) return true;
        if (left is null || right is null) return false;
        IntPtr a = left.Resolved(), b = right.Resolved();
        if (a == IntPtr.Zero || b == IntPtr.Zero) return false;
        if (left.IsDirect == right.IsDirect) return a == b;
        return Unsafe.As<T, IntPtr>(ref Unsafe.AsRef(left.Value)) == Unsafe.As<T, IntPtr>(ref Unsafe.AsRef(right.Value));
    }

    public static bool operator !=(Asset<T>? left, Asset<T>? right) => !(left == right);

    public override bool Equals(object? obj) => obj is Asset<T> other && this == other;

    public override int GetHashCode() => Name.GetHashCode();

    static readonly System.Collections.Generic.Dictionary<IntPtr, Asset<T>> ByGameAsset = new();

    internal static Asset<T> ForGameAsset(IntPtr gameAsset, string name)
    {
        lock (ByGameAsset)
        {
            if (ByGameAsset.TryGetValue(gameAsset, out Asset<T>? known)) return known;
            var wrapped = new Asset<T>(name, gameAsset);
            ByGameAsset[gameAsset] = wrapped;
            return wrapped;
        }
    }

    public static Asset<T> FromGame(IntPtr gameAsset)
    {
        if (gameAsset == IntPtr.Zero) return null!;
        lock (ByGameAsset)
            if (ByGameAsset.TryGetValue(gameAsset, out Asset<T>? known)) return known;
        return ForGameAsset(gameAsset, NameOf(gameAsset));
    }

    public static IntPtr ToGame(Asset<T>? asset)
    {
        if (asset is null) return IntPtr.Zero;
        if (asset.IsDirect) throw new InvalidOperationException($"asset {asset.Name}: this asset is a bare texture, not a game asset");
        asset.Wait();
        return asset.GameAsset;
    }

    internal static Asset<T> ForTexture(IntPtr texture)
    {
        IntPtr gameAsset = Host.Native()->AssetOfTexture(texture);
        if (gameAsset != IntPtr.Zero)
        {
            lock (ByGameAsset)
                if (ByGameAsset.TryGetValue(gameAsset, out Asset<T>? known)) return known;
            return ForGameAsset(gameAsset, NameOf(gameAsset));
        }
        return new Asset<T>("?", IntPtr.Zero) { directTexture = texture, asset = (IntPtr)1 };
    }

    internal static Asset<T> Holding(Asset<T> template, T value, string name)
    {
        IntPtr klass = *(IntPtr*)ToGame(template);
        IntPtr gameAsset = Host.Native()->NewObject(klass);
        if (gameAsset == IntPtr.Zero) throw new OutOfMemoryException($"asset {name}: the game could not allocate an asset");
        *(IntPtr*)(gameAsset + FieldOf(klass, "Value")) = value.Pointer;
        *(int*)(gameAsset + FieldOf(klass, "<State>k__BackingField")) = (int)AssetState.Loaded;
        *(IntPtr*)(gameAsset + FieldOf(klass, "<Name>k__BackingField")) = GameString.New(name);
        Host.Native()->GcHandleNew(gameAsset, 0);
        return ForGameAsset(gameAsset, name);
    }

    static int FieldOf(IntPtr klass, string field)
    {
        byte* name = Host.Utf8(field);
        try
        {
            int offset = Host.Native()->FieldOffset(klass, name);
            return offset > 0 ? offset : throw new MissingFieldException($"Asset<{typeof(T).Name}>: the game's asset has no {field} field");
        }
        finally { Host.FreeUtf8(name); }
    }

    static string NameOf(IntPtr gameAsset)
    {
        byte* field = Host.Utf8("<Name>k__BackingField");
        int offset;
        try { offset = Host.Native()->FieldOffset(*(IntPtr*)gameAsset, field); }
        finally { Host.FreeUtf8(field); }
        return offset >= 0 ? GameString.Read(*(IntPtr*)(gameAsset + offset)) ?? "?" : "?";
    }

    public string Name { get; }

    public AssetState State => Volatile.Read(ref asset) != IntPtr.Zero || Arrived() ? AssetState.Loaded : AssetState.NotLoaded;

    bool Arrived()
    {
        if (file == null || typeof(T) != typeof(Texture2D) || Host.Native()->IsGameThread() == 0) return false;
        byte* n = Host.Utf8(Name);
        IntPtr loaded;
        try { loaded = Host.Native()->LoadedModTexture(n); }
        finally { Host.FreeUtf8(n); }
        if (loaded == IntPtr.Zero) return false;
        Volatile.Write(ref asset, loaded);
        return true;
    }

    internal Asset<T> OnRequest(AssetRequestMode mode, bool created)
    {
        if (file == null || typeof(T) != typeof(Texture2D) || mode == AssetRequestMode.DoNotLoad || Volatile.Read(ref asset) != IntPtr.Zero) return this;
        if (mode == AssetRequestMode.ImmediateLoad && Host.Native()->IsGameThread() != 0) Wait();
        else if (created || mode == AssetRequestMode.ImmediateLoad) Prefetch();
        return this;
    }

    void Prefetch()
    {
        byte* f = Host.Utf8(file!), n = Host.Utf8(Name);
        try { Host.Native()->PrefetchModTexture(f, n); }
        finally
        {
            Host.FreeUtf8(f);
            Host.FreeUtf8(n);
        }
    }

    public bool IsLoaded => State == AssetState.Loaded;

    public bool IsDisposed => false;

    static int valueOffset = -1;

    static IntPtr textureClass;

    static int textureOffset = -1;

    public T Value
    {
        get
        {
            Wait();
            IntPtr value = directTexture != IntPtr.Zero ? directTexture
                : typeof(T) == typeof(Texture2D) ? TextureValue(asset) : *(IntPtr*)(asset + ValueOffset());
            return Unsafe.As<IntPtr, T>(ref value);
        }
    }

    static IntPtr TextureValue(IntPtr gameAsset)
    {
        if (gameAsset != IntPtr.Zero)
        {
            IntPtr klass = Volatile.Read(ref textureClass);
            if (klass != IntPtr.Zero && *(IntPtr*)gameAsset == klass) return *(IntPtr*)(gameAsset + textureOffset);
        }
        IntPtr value = Host.Native()->TextureAssetValue(gameAsset);
        if (value != IntPtr.Zero && Volatile.Read(ref textureClass) == IntPtr.Zero) LearnTexture(gameAsset, value);
        return value;
    }

    static void LearnTexture(IntPtr gameAsset, IntPtr value)
    {
        IntPtr klass = *(IntPtr*)gameAsset;
        byte* name = Host.Utf8("Value");
        int offset;
        try { offset = Host.Native()->FieldOffset(klass, name); }
        finally { Host.FreeUtf8(name); }
        if (offset <= 0 || *(IntPtr*)(gameAsset + offset) != value) return;
        textureOffset = offset;
        Volatile.Write(ref textureClass, klass);
    }

    int ValueOffset()
    {
        if (valueOffset >= 0) return valueOffset;
        byte* name = Host.Utf8("Value");
        try { valueOffset = Host.Native()->FieldOffset(*(IntPtr*)asset, name); }
        finally { Host.FreeUtf8(name); }
        if (valueOffset < 0) throw new MissingFieldException($"asset {Name}: the game's Asset has no Value field");
        return valueOffset;
    }

    public void Wait()
    {
        if (Volatile.Read(ref asset) != IntPtr.Zero) return;
        NativeApi* api = Host.Native();
        if (api->IsGameThread() == 0)
            throw new InvalidOperationException($"asset {Name}: textures only load on the game thread (SetStaticDefaults, hooks, drawing), not while the mod loads");
        IntPtr loaded;
        if (typeof(T) == typeof(SpriteFont))
        {
            if (file == null) throw new InvalidOperationException($"asset {Name}: no game font with this name");
            byte* f = Host.Utf8(file);
            try { loaded = api->RequestModFont(f); }
            finally { Host.FreeUtf8(f); }
            if (loaded == IntPtr.Zero) throw new InvalidOperationException($"asset {Name}: {file} is not a font the game can load (blfont/1, after the content is ready)");
            directTexture = loaded;
            Volatile.Write(ref asset, (IntPtr)1);
            return;
        }
        if (typeof(T) == typeof(Effect))
        {
            if (file == null) throw new NotSupportedException($"asset {Name}: the game's own effects are not assets on mobile; mods request their compiled .fxc files");
            Volatile.Write(ref asset, FxcGameEffect.CreateAsset(file, Name));
            return;
        }
        if (file != null)
        {
            byte* f = Host.Utf8(file), n = Host.Utf8(Name);
            try { loaded = api->RequestModTexture(f, n); }
            finally
            {
                Host.FreeUtf8(f);
                Host.FreeUtf8(n);
            }
            if (loaded == IntPtr.Zero) throw new InvalidOperationException($"asset {Name}: {file} is not an image the game can load");
        }
        else
        {
            byte* n = Host.Utf8(Name);
            int missing = 0;
            try { loaded = api->RequestVanillaTexture(n, &missing); }
            finally { Host.FreeUtf8(n); }
            if (missing != 0) throw new InvalidOperationException($"asset {Name}: the game image does not exist on mobile");
            if (loaded == IntPtr.Zero) throw new InvalidOperationException($"asset {Name}: no game texture with this name");
        }
        Volatile.Write(ref asset, loaded);
    }

    internal static void CheckSupported()
    {
        if (typeof(T) != typeof(Texture2D) && typeof(T) != typeof(SpriteFont) && typeof(T) != typeof(Effect))
            throw new NotSupportedException($"Asset<{typeof(T).Name}>: only Texture2D, SpriteFont and Effect can be requested");
    }
}
