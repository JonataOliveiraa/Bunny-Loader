using System;
using System.Collections.Generic;
using System.Diagnostics;
using log4net;
using Terraria;
using Terraria.ModLoader;

namespace CsTileMem;

public sealed class CsTileMemMod : Mod
{
    internal static ILog Log => ModContent.GetInstance<CsTileMemMod>().Logger;

    internal static long Sink;

    internal static int Failures;

    public override void Load() => On_Player.Update += Update;

    static int frames, stage;

    static void Update(On_Player.orig_Update orig, Player self, int i)
    {
        orig(self, i);
        if (Main.gameMenu)
        {
            frames = stage = 0;
            return;
        }

        if (i != Main.myPlayer || ++frames < 90 || stage > Stages.All.Length) return;

        if (stage == Stages.All.Length)
        {
            stage++;
            Log.Info($"cstilemem END fail={Failures} sink={Sink & 0xFFFF}");
            return;
        }

        var (name, body) = Stages.All[stage++];
        try
        {
            body();
        }
        catch (Exception e)
        {
            Failures++;
            Log.Error($"cstilemem {name} threw {e}");
        }
    }
}

internal static class Bench
{
    internal static double Measure(Func<int, long> body)
    {
        CsTileMemMod.Sink += body(16);
        int n = 64;

        while (true)
        {
            long start = Stopwatch.GetTimestamp();
            CsTileMemMod.Sink += body(n);
            double ms = (Stopwatch.GetTimestamp() - start) * 1000.0 / Stopwatch.Frequency;
            if (ms >= 2.0 || n >= 1 << 24) break;
            n *= 2;
        }

        double best = double.MaxValue;
        for (int r = 0; r < 7; r++)
        {
            long start = Stopwatch.GetTimestamp();
            CsTileMemMod.Sink += body(n);
            best = Math.Min(best, (Stopwatch.GetTimestamp() - start) * 1e9 / Stopwatch.Frequency / n);
        }

        return best;
    }

    internal static double Ms(long start) => (Stopwatch.GetTimestamp() - start) * 1000.0 / Stopwatch.Frequency;
}

internal static class Getters
{
    static int B(bool v) => v ? 1 : 0;

    internal static readonly (string Name, Func<Tile, int> Fast, Func<Tile, int> Game)[] All =
    {
        ("type", t => t.type, t => t.type_),
        ("wall", t => t.wall, t => t.wall_),
        ("liquid", t => t.liquid, t => t.liquid_),
        ("sTileHeader", t => t.sTileHeader, t => t.sTileHeader_),
        ("bTileHeader", t => t.bTileHeader, t => t.bTileHeader_),
        ("bTileHeader2", t => t.bTileHeader2, t => t.bTileHeader2_),
        ("bTileHeader3", t => t.bTileHeader3, t => t.bTileHeader3_),
        ("frameX", t => t.frameX, t => t.frameX_),
        ("frameY", t => t.frameY, t => t.frameY_),
        ("TileSeachUID", t => t.TileSeachUID, t => t.TileSeachUID_),
        ("active", t => B(t.active()), t => B(t.active_())),
        ("nactive", t => B(t.nactive()), t => B(t.nactive_())),
        ("inActive", t => B(t.inActive()), t => B(t.inActive_())),
        ("wire", t => B(t.wire()), t => B(t.wire_())),
        ("wire2", t => B(t.wire2()), t => B(t.wire2_())),
        ("wire3", t => B(t.wire3()), t => B(t.wire3_())),
        ("wire4", t => B(t.wire4()), t => B(t.wire4_())),
        ("halfBrick", t => B(t.halfBrick()), t => B(t.halfBrick_())),
        ("actuator", t => B(t.actuator()), t => B(t.actuator_())),
        ("anyWire", t => B(t.anyWire()), t => B(t.anyWire_())),
        ("color", t => t.color(), t => t.color_()),
        ("slope", t => t.slope(), t => t.slope_()),
        ("topSlope", t => B(t.topSlope()), t => B(t.topSlope_())),
        ("bottomSlope", t => B(t.bottomSlope()), t => B(t.bottomSlope_())),
        ("leftSlope", t => B(t.leftSlope()), t => B(t.leftSlope_())),
        ("rightSlope", t => B(t.rightSlope()), t => B(t.rightSlope_())),
        ("blockType", t => t.blockType(), t => t.blockType_()),
        ("wallColor", t => t.wallColor(), t => t.wallColor_()),
        ("liquidType", t => t.liquidType(), t => t.liquidType_()),
        ("water", t => B(t.water()), t => B(t.water_())),
        ("lava", t => B(t.lava()), t => B(t.lava_())),
        ("honey", t => B(t.honey()), t => B(t.honey_())),
        ("shimmer", t => B(t.shimmer()), t => B(t.shimmer_())),
        ("anyWater", t => B(t.anyWater()), t => B(t.anyWater_())),
        ("anyLava", t => B(t.anyLava()), t => B(t.anyLava_())),
        ("anyHoney", t => B(t.anyHoney()), t => B(t.anyHoney_())),
        ("anyShimmer", t => B(t.anyShimmer()), t => B(t.anyShimmer_())),
        ("wallFrameX", t => t.wallFrameX(), t => t.wallFrameX_()),
        ("wallFrameY", t => t.wallFrameY(), t => t.wallFrameY_()),
        ("frameNumber", t => t.frameNumber(), t => t.frameNumber_()),
        ("wallFrameNumber", t => t.wallFrameNumber(), t => t.wallFrameNumber_()),
        ("invisibleBlock", t => B(t.invisibleBlock()), t => B(t.invisibleBlock_())),
        ("invisibleWall", t => B(t.invisibleWall()), t => B(t.invisibleWall_())),
        ("fullbrightBlock", t => B(t.fullbrightBlock()), t => B(t.fullbrightBlock_())),
        ("fullbrightWall", t => B(t.fullbrightWall()), t => B(t.fullbrightWall_())),
        ("TileFramed", t => B(t.TileFramed()), t => B(t.TileFramed_())),
        ("skipLiquid", t => B(t.skipLiquid()), t => B(t.skipLiquid_())),
        ("checkingLiquid", t => B(t.checkingLiquid()), t => B(t.checkingLiquid_())),
    };

    static readonly int[] mismatches = new int[All.Length];

    static int logged;

    internal static int Compare(Tile t, int x, int y)
    {
        int bad = 0;
        for (int g = 0; g < All.Length; g++)
        {
            int fast = All[g].Fast(t), game = All[g].Game(t);
            if (fast == game) continue;

            bad++;
            mismatches[g]++;
            if (logged++ < 12) CsTileMemMod.Log.Warn($"cstilemem mismatch {All[g].Name} at {x},{y} offset={t._tileOffset} fast={fast} game={game}");
        }

        return bad;
    }

    internal static string Summary()
    {
        var parts = new List<string>();
        for (int g = 0; g < All.Length; g++)
            if (mismatches[g] > 0) parts.Add($"{All[g].Name}={mismatches[g]}");

        Array.Clear(mismatches);
        return parts.Count == 0 ? "none" : string.Join(",", parts);
    }
}

internal static class Rings
{
    static readonly Tile[] shared = new Tile[32];

    static int sharedNext;

    [ThreadStatic]
    static Tile[]? slots;

    [ThreadStatic]
    static int next;

    sealed class Ring
    {
        public readonly Tile[] Slots = new Tile[32];
        public int Next;
    }

    [ThreadStatic]
    static Ring? ring;

    static int Offset(int x, int y)
    {
        var d = Main.tile;
        int w = d._width;
        return x < 0 || y < 0 || x >= w || y >= d._height ? -1 : w * y + x;
    }

    internal static ref Tile Static(int x, int y)
    {
        ref Tile t = ref shared[++sharedNext & 31];
        t._tileOffset = Offset(x, y);
        return ref t;
    }

    internal static ref Tile PerThread(int x, int y)
    {
        Tile[] r = slots ??= new Tile[32];
        ref Tile t = ref r[++next & 31];
        t._tileOffset = Offset(x, y);
        return ref t;
    }

    internal static ref Tile Holder(int x, int y)
    {
        Ring r = ring ??= new Ring();
        ref Tile t = ref r.Slots[++r.Next & 31];
        t._tileOffset = Offset(x, y);
        return ref t;
    }
}

internal static class Stages
{
    internal static readonly (string Name, Action Body)[] All =
    {
        ("natural", Natural),
        ("forced", Forced),
        ("null", NullTile),
        ("safely", Safely),
        ("timing", Timing),
        ("scan", Scan),
    };

    static (int X, int Y) PlayerTile()
    {
        var c = Main.LocalPlayer.Center;
        return ((int)(c.X / 16), (int)(c.Y / 16));
    }

    static Tile At(int x, int y) => Main.tile[x, y];

    static void Natural()
    {
        int w = Main.maxTilesX, h = Main.maxTilesY;
        int stride = Math.Max(1, (int)Math.Sqrt((double)w * h / 150000));
        int tiles = 0, bad = 0, active = 0, sloped = 0, half = 0, liquid = 0, walls = 0, painted = 0, wired = 0;

        void Check(int x, int y)
        {
            Tile t = At(x, y);
            tiles++;
            bad += Getters.Compare(t, x, y);
            if (t.active_()) active++;
            if (t.slope_() != 0) sloped++;
            if (t.halfBrick_()) half++;
            if (t.liquid_ != 0) liquid++;
            if (t.wall_ != 0) walls++;
            if (t.color_() != 0 || t.wallColor_() != 0) painted++;
            if (t.anyWire_()) wired++;
        }

        for (int y = 0; y < h; y += stride)
            for (int x = 0; x < w; x += stride)
                Check(x, y);

        var (px, py) = PlayerTile();
        for (int y = Math.Max(0, py - 60); y < Math.Min(h, py + 60); y++)
            for (int x = Math.Max(0, px - 100); x < Math.Min(w, px + 100); x++)
                Check(x, y);

        if (bad > 0) CsTileMemMod.Failures++;
        CsTileMemMod.Log.Info($"cstilemem natural world={w}x{h} stride={stride} tiles={tiles} getters={Getters.All.Length} mismatches={bad} ({Getters.Summary()}) active={active} sloped={sloped} half={half} liquid={liquid} walls={walls} painted={painted} wired={wired}");
    }

    struct Saved
    {
        public ushort Type, Wall, Search;
        public short SHeader, FrameX, FrameY;
        public byte BHeader, BHeader2, BHeader3, Liquid;
        public bool Checking, Skip, Framed;
    }

    static void Forced()
    {
        var (px, py) = PlayerTile();
        int y0 = Math.Clamp(py - 20, 1, Main.maxTilesY - 2);
        var tiles = new List<(Tile Tile, int X)>();
        for (int x = Math.Max(1, px - 32); x < Math.Min(Main.maxTilesX - 1, px + 32); x++) tiles.Add((At(x, y0), x));

        var saved = new Saved[tiles.Count];
        for (int k = 0; k < tiles.Count; k++)
        {
            Tile t = tiles[k].Tile;
            saved[k] = new Saved
            {
                Type = t.type_, Wall = t.wall_, Search = t.TileSeachUID_, SHeader = t.sTileHeader_, FrameX = t.frameX_, FrameY = t.frameY_,
                BHeader = t.bTileHeader_, BHeader2 = t.bTileHeader2_, BHeader3 = t.bTileHeader3_, Liquid = t.liquid_,
                Checking = t.checkingLiquid_(), Skip = t.skipLiquid_(), Framed = t.TileFramed_(),
            };
        }

        var random = new Random(11);
        int rounds = 512, bad = 0, compared = 0;
        try
        {
            for (int r = 0; r < rounds; r++)
            {
                for (int k = 0; k < tiles.Count; k++)
                {
                    Tile t = tiles[k].Tile;
                    t.sTileHeader = (short)random.Next(65536);
                    t.bTileHeader = (byte)random.Next(256);
                    t.bTileHeader2 = (byte)random.Next(256);
                    t.bTileHeader3 = (byte)random.Next(256);
                    t.frameX = (short)random.Next(65536);
                    t.frameY = (short)random.Next(65536);
                    t.liquid = random.Next(4) == 0 ? (byte)0 : (byte)random.Next(256);
                    t.wall = random.Next(4) == 0 ? (ushort)0 : (ushort)random.Next(1, 300);
                    t.checkingLiquid(random.Next(2) == 0);
                    t.skipLiquid(random.Next(2) == 0);
                    t.TileFramed(random.Next(2) == 0);
                }

                for (int k = 0; k < tiles.Count; k++)
                {
                    bad += Getters.Compare(tiles[k].Tile, tiles[k].X, y0);
                    compared++;
                }
            }
        }
        finally
        {
            for (int k = 0; k < tiles.Count; k++)
            {
                Tile t = tiles[k].Tile;
                Saved s = saved[k];
                t.type_ = s.Type;
                t.sTileHeader_ = s.SHeader;
                t.frameX_ = s.FrameX;
                t.frameY_ = s.FrameY;
                t.bTileHeader_ = s.BHeader;
                t.bTileHeader2_ = s.BHeader2;
                t.bTileHeader3_ = s.BHeader3;
                t.wall_ = s.Wall;
                t.liquid_ = s.Liquid;
                t.checkingLiquid(s.Checking);
                t.skipLiquid(s.Skip);
                t.TileFramed(s.Framed);
            }
        }

        int restored = 0;
        for (int k = 0; k < tiles.Count; k++)
        {
            Tile t = tiles[k].Tile;
            Saved s = saved[k];
            if (t.type_ == s.Type && t.sTileHeader_ == s.SHeader && t.frameX_ == s.FrameX && t.frameY_ == s.FrameY && t.bTileHeader_ == s.BHeader &&
                t.bTileHeader2_ == s.BHeader2 && t.bTileHeader3_ == s.BHeader3 && t.wall_ == s.Wall && t.liquid_ == s.Liquid && t.TileSeachUID_ == s.Search &&
                t.checkingLiquid_() == s.Checking && t.skipLiquid_() == s.Skip && t.TileFramed_() == s.Framed)
                restored++;
        }

        if (bad > 0 || restored != tiles.Count) CsTileMemMod.Failures++;
        CsTileMemMod.Log.Info($"cstilemem forced tiles={tiles.Count} rounds={rounds} compared={compared} mismatches={bad} ({Getters.Summary()}) restored={restored}/{tiles.Count}");
    }

    static void NullTile()
    {
        Tile none = Tile.s_Null;
        Tile outside = At(-1, -1);
        Tile far = At(Main.maxTilesX, 0);
        bool ok = none._tileOffset == -1 && outside._tileOffset == -1 && far._tileOffset == -1 &&
                  none.sTileHeader == none.sTileHeader_ && none.active() == none.active_() && none.nactive() == none.nactive_() &&
                  !none.active() && none.sTileHeader == 0;

        if (!ok) CsTileMemMod.Failures++;
        CsTileMemMod.Log.Info($"cstilemem null offset={none._tileOffset} outside={outside._tileOffset} far={far._tileOffset} sTileHeader={none.sTileHeader}/{none.sTileHeader_} active={none.active()}/{none.active_()} nactive={none.nactive()}/{none.nactive_()} ok={ok}");

        var random = new Random(5);
        int w = Main.maxTilesX, h = Main.maxTilesY, wrong = 0, inside = 0;
        for (int k = 0; k < 20000; k++)
        {
            int x = random.Next(-8, w + 8), y = random.Next(-8, h + 8);
            bool within = x >= 0 && y >= 0 && x < w && y < h;
            int expected = within ? Main.tile_.Safe(x, y)._tileOffset : -1;
            if (within) inside++;
            if (Main.tile[x, y]._tileOffset != expected && wrong++ < 5) CsTileMemMod.Log.Warn($"cstilemem indexer {x},{y} got={Main.tile[x, y]._tileOffset} expected={expected}");
        }

        bool same = Main.tile.Pointer == Main.tile_.Pointer && Main.tile.Pointer != 0;
        if (wrong > 0 || !same) CsTileMemMod.Failures++;
        CsTileMemMod.Log.Info($"cstilemem indexer samples=20000 inside={inside} wrong={wrong} main_tile_same={same}");
    }

    static void Safely()
    {
        var random = new Random(9);
        int w = Main.maxTilesX, h = Main.maxTilesY, checks = 0, wrong = 0;

        void Expect(bool same, string what)
        {
            checks++;
            if (!same && wrong++ < 8) CsTileMemMod.Log.Warn($"cstilemem safely mismatch {what}");
        }

        for (int k = 0; k < 20000; k++)
        {
            int x = random.Next(-12, w + 12), y = random.Next(-12, h + 12), fluff = random.Next(0, 12);
            var p = new Microsoft.Xna.Framework.Point(x, y);
            Expect(WorldGen.InWorld(x, y) == WorldGen.InWorld_(x, y), $"InWorld {x},{y}");
            Expect(WorldGen.InWorld(x, y, fluff) == WorldGen.InWorld_(x, y, fluff), $"InWorld {x},{y} fluff={fluff}");
            Expect(WorldGen.InWorld(p, fluff) == WorldGen.InWorld_(p, fluff), $"InWorld(Point) {x},{y} fluff={fluff}");
            Expect(Framing.GetTileSafely(x, y)._tileOffset == Framing.GetTileSafely_(x, y)._tileOffset, $"GetTileSafely {x},{y}");
            Expect(Framing.GetTileSafely(p)._tileOffset == Framing.GetTileSafely_(p)._tileOffset, $"GetTileSafely(Point) {x},{y}");
            if (x >= short.MinValue && x <= short.MaxValue && y >= short.MinValue && y <= short.MaxValue)
            {
                var p16 = new Terraria.DataStructures.Point16(x, y);
                Expect(Framing.GetTileSafely(p16)._tileOffset == Framing.GetTileSafely_(p16)._tileOffset, $"GetTileSafely(Point16) {x},{y}");
            }

            var v = new Microsoft.Xna.Framework.Vector2((float)(random.NextDouble() * (w + 24) - 12) * 16f, (float)(random.NextDouble() * (h + 24) - 12) * 16f);
            Expect(Framing.GetTileSafely(v)._tileOffset == Framing.GetTileSafely_(v)._tileOffset, $"GetTileSafely(Vector2) {v.X},{v.Y}");
        }

        float[] odd = { float.NaN, float.PositiveInfinity, float.NegativeInfinity, 1e20f, -1e20f, -0.5f, -16f, 0f, 15.99f, 16f };
        foreach (float a in odd)
            foreach (float b in odd)
            {
                var v = new Microsoft.Xna.Framework.Vector2(a, b);
                Expect(Framing.GetTileSafely(v)._tileOffset == Framing.GetTileSafely_(v)._tileOffset, $"GetTileSafely(Vector2) {a},{b} fast={Framing.GetTileSafely(v)._tileOffset} game={Framing.GetTileSafely_(v)._tileOffset}");
            }

        if (wrong > 0) CsTileMemMod.Failures++;
        CsTileMemMod.Log.Info($"cstilemem safely checks={checks} wrong={wrong}");
    }

    static readonly Tile[] block = new Tile[4096];

    static void Timing()
    {
        var (px, py) = PlayerTile();
        for (int k = 0; k < block.Length; k++)
            block[k] = At(Math.Clamp(px - 32 + (k & 63), 0, Main.maxTilesX - 1), Math.Clamp(py - 32 + (k >> 6), 0, Main.maxTilesY - 1));

        Tile[] b = block;
        var cases = new (string Name, Func<int, long> Fast, Func<int, long> Game)[]
        {
            ("loop", n => { long s = 0; for (int i = 0; i < n; i++) s += b[i & 4095]._tileOffset; return s; }, n => { long s = 0; for (int i = 0; i < n; i++) s += b[i & 4095]._tileOffset; return s; }),
            ("type", n => { long s = 0; for (int i = 0; i < n; i++) s += b[i & 4095].type; return s; }, n => { long s = 0; for (int i = 0; i < n; i++) s += b[i & 4095].type_; return s; }),
            ("active", n => { long s = 0; for (int i = 0; i < n; i++) if (b[i & 4095].active()) s++; return s; }, n => { long s = 0; for (int i = 0; i < n; i++) if (b[i & 4095].active_()) s++; return s; }),
            ("slope", n => { long s = 0; for (int i = 0; i < n; i++) s += b[i & 4095].slope(); return s; }, n => { long s = 0; for (int i = 0; i < n; i++) s += b[i & 4095].slope_(); return s; }),
            ("halfBrick", n => { long s = 0; for (int i = 0; i < n; i++) if (b[i & 4095].halfBrick()) s++; return s; }, n => { long s = 0; for (int i = 0; i < n; i++) if (b[i & 4095].halfBrick_()) s++; return s; }),
            ("frameX", n => { long s = 0; for (int i = 0; i < n; i++) s += b[i & 4095].frameX; return s; }, n => { long s = 0; for (int i = 0; i < n; i++) s += b[i & 4095].frameX_; return s; }),
            ("wall", n => { long s = 0; for (int i = 0; i < n; i++) s += b[i & 4095].wall; return s; }, n => { long s = 0; for (int i = 0; i < n; i++) s += b[i & 4095].wall_; return s; }),
            ("liquid", n => { long s = 0; for (int i = 0; i < n; i++) s += b[i & 4095].liquid; return s; }, n => { long s = 0; for (int i = 0; i < n; i++) s += b[i & 4095].liquid_; return s; }),
            ("anyWater", n => { long s = 0; for (int i = 0; i < n; i++) if (b[i & 4095].anyWater()) s++; return s; }, n => { long s = 0; for (int i = 0; i < n; i++) if (b[i & 4095].anyWater_()) s++; return s; }),
            ("HasTile+TileType", n => { long s = 0; for (int i = 0; i < n; i++) { Tile t = b[i & 4095]; if (t.HasTile) s += t.TileType; } return s; }, n => { long s = 0; for (int i = 0; i < n; i++) { Tile t = b[i & 4095]; if (t.active_()) s += t.type_; } return s; }),
            ("InWorld", n => { long s = 0; for (int i = 0; i < n; i++) if (WorldGen.InWorld(px - 32 + (i & 63), py - 32 + ((i >> 6) & 63), 2)) s++; return s; }, n => { long s = 0; for (int i = 0; i < n; i++) if (WorldGen.InWorld_(px - 32 + (i & 63), py - 32 + ((i >> 6) & 63), 2)) s++; return s; }),
            ("GetTileSafely", n => { long s = 0; for (int i = 0; i < n; i++) s += Framing.GetTileSafely(px - 32 + (i & 63), py - 32 + ((i >> 6) & 63))._tileOffset; return s; }, n => { long s = 0; for (int i = 0; i < n; i++) s += Framing.GetTileSafely_(px - 32 + (i & 63), py - 32 + ((i >> 6) & 63))._tileOffset; return s; }),
            ("indexer", n => { long s = 0; for (int i = 0; i < n; i++) s += Main.tile[px - 32 + (i & 63), py - 32 + ((i >> 6) & 63)]._tileOffset; return s; }, n => { long s = 0; var data = Main.tile; for (int i = 0; i < n; i++) s += data.Safe(px - 32 + (i & 63), py - 32 + ((i >> 6) & 63))._tileOffset; return s; }),
        };

        var parts = new (string Name, Func<int, long> Body)[]
        {
            ("main_tile", n => { long s = 0; for (int i = 0; i < n; i++) s += Main.tile.Pointer; return s; }),
            ("width_height", n => { long s = 0; var d = Main.tile; for (int i = 0; i < n; i++) s += d._width + d._height; return s; }),
            ("bounds_only", n => { long s = 0; for (int i = 0; i < n; i++) { var d = Main.tile; int x = px - 32 + (i & 63), y = py - 32 + ((i >> 6) & 63); s += x < 0 || y < 0 || x >= d._width || y >= d._height ? -1 : d._width * y + x; } return s; }),
            ("ring_static", n => { long s = 0; for (int i = 0; i < n; i++) s += Rings.Static(px - 32 + (i & 63), py - 32 + ((i >> 6) & 63))._tileOffset; return s; }),
            ("ring_threadstatic", n => { long s = 0; for (int i = 0; i < n; i++) s += Rings.PerThread(px - 32 + (i & 63), py - 32 + ((i >> 6) & 63))._tileOffset; return s; }),
            ("ring_holder", n => { long s = 0; for (int i = 0; i < n; i++) s += Rings.Holder(px - 32 + (i & 63), py - 32 + ((i >> 6) & 63))._tileOffset; return s; }),
        };

        foreach (var (name, body) in parts)
            CsTileMemMod.Log.Info($"cstilemem part {name} {Bench.Measure(body):0.0} ns");

        foreach (var (name, fast, game) in cases)
        {
            double f = Bench.Measure(fast), g = Bench.Measure(game);
            CsTileMemMod.Log.Info($"cstilemem time {name} fast={f:0.0} ns game={g:0.0} ns ratio={g / Math.Max(f, 0.01):0.0}x");
        }
    }

    static void Scan()
    {
        int w = Main.maxTilesX, h = Main.maxTilesY, every = 16;
        long acc = 0;

        long start = Stopwatch.GetTimestamp();
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
            {
                Tile t = Main.tile[x, y];
                if (t.HasTile) acc += t.TileType;
                acc += t.WallType + t.LiquidAmount;
            }
        double whole = Bench.Ms(start);

        start = Stopwatch.GetTimestamp();
        for (int y = 0; y < h; y += every)
            for (int x = 0; x < w; x++)
            {
                Tile t = Main.tile[x, y];
                if (t.HasTile) acc += t.TileType;
                acc += t.WallType + t.LiquidAmount;
            }
        double fastRows = Bench.Ms(start);

        start = Stopwatch.GetTimestamp();
        for (int y = 0; y < h; y += every)
            for (int x = 0; x < w; x++)
            {
                Tile t = Main.tile[x, y];
                if (t.active_()) acc += t.type_;
                acc += t.wall_ + t.liquid_;
            }
        double gameRows = Bench.Ms(start);

        CsTileMemMod.Sink += acc;
        int rows = (h + every - 1) / every;
        CsTileMemMod.Log.Info($"cstilemem scan world={w}x{h} tiles={(long)w * h} whole_fast={whole:0.0} ms rows={rows} rows_fast={fastRows:0.0} ms rows_game={gameRows:0.0} ms whole_game_est={gameRows * h / rows:0.0} ms ns_per_tile fast={whole * 1e6 / ((long)w * h):0.0} game={gameRows * 1e6 / ((long)w * rows):0.0}");
    }
}
