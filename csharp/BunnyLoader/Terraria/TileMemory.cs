using System;
using System.Runtime.CompilerServices;
using System.Runtime.InteropServices;
using BunnyLoader;
using BunnyLoader.Interop;

namespace Terraria;

internal static unsafe class TileMemory
{
    internal static readonly nint* World;

    internal static readonly int Width;

    internal static readonly int Height;

    internal static readonly int* MaxX;

    internal static readonly int* MaxY;

    internal static readonly int Size;

    internal static readonly nint* Lookup;

    internal static readonly nint* Type;

    internal static readonly nint* SHeader;

    internal static readonly nint* FrameX;

    internal static readonly nint* FrameY;

    internal static readonly nint* Wall;

    internal static readonly nint* Liquid;

    internal static readonly nint* BHeader;

    internal static readonly nint* BHeader2;

    internal static readonly nint* BHeader3;

    internal static readonly nint* SearchUID;

    static TileMemory()
    {
        World = (nint*)Unsafe.AsPointer(ref Main.tile_);
        Width = FieldOffset("_width");
        Height = FieldOffset("_height");
        MaxX = (int*)Unsafe.AsPointer(ref Main.maxTilesX);
        MaxY = (int*)Unsafe.AsPointer(ref Main.maxTilesY);

        try
        {
            Size = FieldOffset("bufferSize");
            Lookup = Slot(ref TileData.TileLookup);
            Type = Slot(ref TileData.TileType);
            SHeader = Slot(ref TileData.TileSHeader);
            FrameX = Slot(ref TileData.TileFrameX);
            FrameY = Slot(ref TileData.TileFrameY);
            Wall = Slot(ref TileData.TileWall);
            Liquid = Slot(ref TileData.TileLiquid);
            BHeader = Slot(ref TileData.TileBHeader);
            BHeader2 = Slot(ref TileData.TileBHeader2);
            BHeader3 = Slot(ref TileData.TileBHeader3);
            SearchUID = Slot(ref TileData.TileSeachUID);
        }
        catch (Exception e)
        {
            Log.Warn($"tiles: TileData statics not found ({e.Message}); tile reads go through the game");
            nint* empty = (nint*)NativeMemory.AllocZeroed(16);
            Lookup = Type = SHeader = FrameX = FrameY = Wall = Liquid = BHeader = BHeader2 = BHeader3 = SearchUID = empty;
        }
    }

    static int FieldOffset(string name)
    {
        int slot = -1;
        return GameInterop.Offset(ref slot, TileData.Class, name);
    }

    static nint* Slot(ref nint field) => (nint*)Unsafe.AsPointer(ref field);

    [MethodImpl(MethodImplOptions.AggressiveInlining)]
    internal static bool Inside(int offset)
    {
        nint world = *World;
        return world != 0 && (uint)offset < (uint)*(int*)(world + Size);
    }

    [MethodImpl(MethodImplOptions.AggressiveInlining)]
    internal static long Entry(int offset)
    {
        uint* lookup = (uint*)*Lookup;
        return lookup != null && Inside(offset) ? lookup[offset] : -1;
    }

    [MethodImpl(MethodImplOptions.AggressiveInlining)]
    internal static void* At(nint* slot, int offset) => *slot != 0 && Inside(offset) ? (void*)*slot : null;

    [MethodImpl(MethodImplOptions.AggressiveInlining)]
    internal static bool InWorld(int x, int y, int fluff) => x >= fluff && y >= fluff && x < *MaxX - fluff && y < *MaxY - fluff;
}

internal sealed class TileRing
{
    [ThreadStatic]
    static TileRing? current;

    readonly Tile[] slots = new Tile[32];

    int next;

    [MethodImpl(MethodImplOptions.AggressiveInlining)]
    internal static ref Tile Next()
    {
        TileRing ring = current ??= new TileRing();
        return ref ring.slots[++ring.next & 31];
    }
}
