using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Runtime.InteropServices;
using BunnyLoader;
using BunnyLoader.Interop;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Terraria.GameContent;
using Terraria.ID;
using Terraria.Localization;
using Terraria.ModLoader.Core;
using Terraria.ObjectData;

namespace Terraria.ModLoader;

public static unsafe class TileLoader
{
    static uint[] methods = new uint[TileID.Count];

    static ModTile?[] tiles = new ModTile?[TileID.Count];

    static readonly List<GlobalTile> globals = new();

    internal static IReadOnlyList<GlobalTile> Globals => globals;

    static readonly Dictionary<(int, int), int> drops = new();

    static readonly List<ModTile> animated = new();

    static bool[] emitters = Array.Empty<bool>();

    static bool subscribed, ready, randomUpdates;

    internal static readonly ConversionTable Conversions = new();

    internal static readonly string[][] Events =
    {
        new[] { "KillTile" },
        new[] { "CanKillTile" },
        new[] { "CanPlace" },
        new[] { "PlaceInWorld" },
        new[] { "NumDust" },
        new[] { "CreateDust" },
        new[] { "CanDrop", "Drop", "GetItemDrops" },
        new[] { "HitWire", "PreHitWire" },
        new[] { "RandomUpdate" },
        new[] { "NearbyEffects" },
        new[] { "ModifyLight" },
        new[] { "AnimateTile" },
        new[] { "SetSpriteEffects", "SetDrawPositions", "AnimateIndividualTile" },
        new[] { "PreDraw", "DrawEffects" },
        new[] { "RightClick" },
        new[] { "MouseOver" },
        new[] { "MouseOverFar" },
        new[] { "TileFrame" },
        new[] { "Slope" },
        new[] { "IsTileDangerous" },
        new[] { "IsTileSpelunkable" },
        new[] { "CanReplace" },
        new[] { "KillSound" },
        new[] { "PostDraw", "DrawEffects", "SpecialDraw", "EmitParticles" },
        Array.Empty<string>(),
        new[] { "CanExplode" },
        new[] { "AdjTiles" },
        new[] { "HasSmartInteract", "RightClick" }
    };

    public static int TileCount => tiles.Length;

    public static ModTile? GetTile(int type) => (uint)type < (uint)tiles.Length ? tiles[type] : null;

    internal static ModTile? At(int i, int j) => GetTile(Main.tile[i, j].type);

    internal static bool EmitsParticles(int type) => (uint)type < (uint)emitters.Length && emitters[type];

    internal static bool Has(ModTile tile, int bit) => (methods[tile.Type] & (1u << bit)) != 0;

    internal static bool Overrides(ModType value, string name)
    {
        foreach (var method in value.GetType().GetMethods(BindingFlags.Public | BindingFlags.Instance))
        {
            if (method.Name != name)
                continue;
            Type? root = method.GetBaseDefinition().DeclaringType;
            if (method.DeclaringType != root && (root == typeof(ModTile) || root == typeof(ModBlockType) || root == typeof(GlobalTile) || root == typeof(ModType)))
                return true;
        }

        return false;
    }

    internal static bool Multi(int type)
    {
        var d = TileObjectData.GetTileData(type, 0, 0);
        return !d.IsNull && (d.Width > 1 || d.Height > 1);
    }

    internal static int StyleAt(int i, int j) => StyleOf(Main.tile[i, j]);

    internal static int StyleOf(Tile tile)
    {
        var data = TileObjectData.GetTileData(tile.type, 0, 0);
        if (data.IsNull)
            return 0;

        int x = tile.frameX / Math.Max(1, data.CoordinateFullWidth), y = tile.frameY / Math.Max(1, data.CoordinateFullHeight);
        return (data.StyleHorizontal ? y / Math.Max(1, data.StyleLineSkip) * Math.Max(1, data.StyleWrapLimit) + x : x / Math.Max(1, data.StyleLineSkip) * Math.Max(1, data.StyleWrapLimit) + y) / Math.Max(1, data.StyleMultiplier);
    }

    internal static void Register(ModTile tile)
    {
        byte* mod = Host.Utf8(tile.Mod.Uid), name = Host.Utf8(tile.Name), texture = Host.Utf8(ItemLoader.ResolveTexture(tile, tile.Texture));
        int type;
        try
        {
            type = Host.Native()->RegisterTile(mod, name, texture);
        }
        finally
        {
            Host.FreeUtf8(mod);
            Host.FreeUtf8(name);
            Host.FreeUtf8(texture);
        }

        if (type < 0 || type > ushort.MaxValue)
            throw new InvalidOperationException($"{tile.FullName}: tile registration failed ({type})");
        tile.Type = (ushort)type;
        if (type >= tiles.Length)
        {
            Array.Resize(ref tiles, type + 1);
            Array.Resize(ref methods, type + 1);
        }

        tiles[type] = tile;
        if (Overrides(tile, nameof(ModTile.EmitParticles)))
        {
            Array.Resize(ref emitters, Math.Max(emitters.Length, type + 1));
            emitters[type] = true;
        }

        TileHooks.InstallExtras(tile);
        TileHooks.InstallWorld(tile);
        if (!subscribed)
        {
            Host.Native()->OnTilesInstalled(&Installed);
            subscribed = true;
        }

        uint flags = Flags(tile) | (1u << 24);
        methods[type] = flags;
        if (Host.Native()->TileEvents(type, flags, &Event) == 0)
            throw new InvalidOperationException($"{tile.FullName}: native tile hooks could not be installed");
        randomUpdates |= (flags & (1u << 8)) != 0;
        TileHooks.Install(flags, true);
        if (tile is ModPylon pylon)
            PylonHooks.Add(pylon);
    }

    internal static void Register(GlobalTile tile)
    {
        globals.Add(tile);
        TileHooks.InstallWorld(tile);
        TileHooks.WantReplace(tile);
        uint flags = Flags(tile);
        if (Host.Native()->TileEvents(-1, flags, &Event) == 0)
            throw new InvalidOperationException($"{tile.FullName}: native global tile hooks could not be installed");
        randomUpdates |= (flags & (1u << 8)) != 0;
        TileHooks.Install(flags, false);
    }

    internal static void Mark(int type, uint flag)
    {
        if (Host.Native()->TileEvents(type, flag, &Event) == 0)
            throw new InvalidOperationException($"tile {type}: native tile hooks could not be installed");
    }

    static uint Flags(ModType tile)
    {
        uint flags = 0;
        for (int i = 0; i < Events.Length; i++)
            if (Events[i].Any(name => Overrides(tile, name)))
                flags |= 1u << i;
        return flags;
    }

    [UnmanagedCallersOnly]
    static void Installed(int first, int last)
    {
        for (int i = first; i <= last; i++)
        {
            if (GetTile(i) is not ModTile tile)
                continue;
            try
            {
                ResetTables(i);
                tile.SetupContent();
                if (Main.tileLavaDeath[i])
                    Main.tileObsidianKill[i] = true;
                if (Main.tileSolid[i])
                    Main.tileNoSunLight[i] = true;
                tile.PostSetDefaults();
                if (tile.IsDoor)
                    TileHooks.InstallDoors();
                if (TileID.Sets.Clock[i])
                {
                    Mark(i, 1u << 9);
                    TileHooks.Install(1u << 9, false);
                }
                Host.Native()->TileAnimation(i, tile.AnimationFrameHeight);
                if (Overrides(tile, nameof(ModTile.AnimateTile)))
                    animated.Add(tile);
                if (TileID.Sets.HasOutlines[i])
                {
                    string? path = tile.Mod.ResolveFile(tile.HighlightTexture.StartsWith(tile.Mod.Name + "/", StringComparison.Ordinal) ? tile.HighlightTexture[(tile.Mod.Name.Length + 1)..] + ".png" : tile.HighlightTexture + ".png");
                    if (path != null && File.Exists(path))
                        TextureAssets.HighlightMask[i] = ModContent.Request<Texture2D>(tile.HighlightTexture);
                    else
                        TileID.Sets.HasOutlines[i] = false;
                }

                RoomNeed(TileID.Sets.RoomNeeds.CountsAsChair, ref TileID.Sets.RoomNeeds.CountsAsChairTypes, i);
                RoomNeed(TileID.Sets.RoomNeeds.CountsAsTable, ref TileID.Sets.RoomNeeds.CountsAsTableTypes, i);
                RoomNeed(TileID.Sets.RoomNeeds.CountsAsTorch, ref TileID.Sets.RoomNeeds.CountsAsTorchTypes, i);
                RoomNeed(TileID.Sets.RoomNeeds.CountsAsDoor, ref TileID.Sets.RoomNeeds.CountsAsDoorTypes, i);
                ChestHooks.Install(tile);
                if (Main.tileSign[i])
                    PageIconHooks.InstallSign();
            }
            catch (Exception e)
            {
                ItemHooks.Report(tile.FullName + ".SetStaticDefaults", e);
            }
        }

        FitPylonSceneMetrics();
    }

    static void ResetTables(int type)
    {
        Main.tileFrameImportant[type] = false;
        Main.tileSolid[type] = false;
        Main.tileSolidTop[type] = false;
        Main.tileNoAttach[type] = false;
        Main.tileLavaDeath[type] = false;
        Main.tileWaterDeath[type] = false;
        Main.tileCut[type] = false;
        Main.tileTable[type] = false;
        Main.tileBlockLight[type] = false;
        Main.tileNoSunLight[type] = false;
        Main.tileLighted[type] = false;
        Main.tileNoFail[type] = false;
        Main.tileObsidianKill[type] = false;
        Main.tileMergeDirt[type] = false;
        Main.tileBrick[type] = false;
    }

    static void RoomNeed(GameArray<bool> flags, ref GameArray<int> list, int type)
    {
        if (!flags[type] || list.AsSpan().Contains(type))
            return;

        int length = list.Length;
        list = list.Resized(length + 1);
        list[length] = type;
    }

    static void FitPylonSceneMetrics()
    {
        TeleportPylonsSystem pylons = Main.PylonSystem;
        if (pylons.IsNull)
            return;

        SceneMetrics metrics = pylons._sceneMetrics;
        if (!metrics.IsNull && !metrics._tileCounts.IsNull && metrics._tileCounts.Length < TileCount)
            metrics._tileCounts = metrics._tileCounts.Resized(TileCount);
    }

    internal static void ContentReady()
    {
        if (ready || (!subscribed && globals.Count == 0))
            return;

        ready = true;
        CacheGlobalHooks();
        bool locked = TileObjectData.readOnlyData;
        TileObjectData.readOnlyData = false;
        try
        {
            foreach (GlobalTile global in globals)
                global.SetupContent();
        }
        finally
        {
            TileObjectData.readOnlyData = locked;
        }

        TileHooks.SetupAdjacency();
        foreach (Mod mod in Host.Mods)
            foreach (ModItem item in mod.GetContent<ModItem>())
            {
                Item template = new(item.Type);
                if (ItemID.Sets.DisableAutomaticPlaceableDrop[item.Type] || GetTile(template.createTile) == null)
                    continue;
                drops.TryAdd((template.createTile, template.placeStyle), item.Type);
                drops.TryAdd((template.createTile, -1), item.Type);
                TileID.Sets.CraftingStationItemId[template.createTile] = item.Type;
            }
        TileHooks.SetupTorches();
        if (randomUpdates && Host.Native()->TileRandomBatch(&RandomBatch) == 0)
            Log.Warn("tiles: RandomUpdate is not batched; it runs once per updated tile");
    }

    static void CacheGlobalHooks()
    {
        Hooks.AdjTiles = globals.Where(g => Overrides(g, nameof(GlobalTile.AdjTiles))).ToArray();
        Hooks.AnimateTile = globals.Where(g => Overrides(g, nameof(GlobalTile.AnimateTile))).ToArray();
        Hooks.CanDrop = globals.Where(g => Overrides(g, nameof(GlobalTile.CanDrop))).ToArray();
        Hooks.CanExplode = globals.Where(g => Overrides(g, nameof(GlobalTile.CanExplode))).ToArray();
        Hooks.CanKillTile = globals.Where(g => Overrides(g, nameof(GlobalTile.CanKillTile))).ToArray();
        Hooks.CanPlace = globals.Where(g => Overrides(g, nameof(GlobalTile.CanPlace))).ToArray();
        Hooks.CanReplace = globals.Where(g => Overrides(g, nameof(GlobalTile.CanReplace))).ToArray();
        Hooks.CreateDust = globals.Where(g => Overrides(g, nameof(GlobalTile.CreateDust))).ToArray();
        Hooks.DrawEffects = globals.Where(g => Overrides(g, nameof(GlobalTile.DrawEffects))).ToArray();
        Hooks.Drop = globals.Where(g => Overrides(g, nameof(GlobalTile.Drop))).ToArray();
        Hooks.HitWire = globals.Where(g => Overrides(g, nameof(GlobalTile.HitWire))).ToArray();
        Hooks.IsTileDangerous = globals.Where(g => Overrides(g, nameof(GlobalTile.IsTileDangerous))).ToArray();
        Hooks.IsTileSpelunkable = globals.Where(g => Overrides(g, nameof(GlobalTile.IsTileSpelunkable))).ToArray();
        Hooks.KillSound = globals.Where(g => Overrides(g, nameof(GlobalTile.KillSound))).ToArray();
        Hooks.KillTile = globals.Where(g => Overrides(g, nameof(GlobalTile.KillTile))).ToArray();
        Hooks.ModifyLight = globals.Where(g => Overrides(g, nameof(GlobalTile.ModifyLight))).ToArray();
        Hooks.MouseOver = globals.Where(g => Overrides(g, nameof(GlobalTile.MouseOver))).ToArray();
        Hooks.MouseOverFar = globals.Where(g => Overrides(g, nameof(GlobalTile.MouseOverFar))).ToArray();
        Hooks.NearbyEffects = globals.Where(g => Overrides(g, nameof(GlobalTile.NearbyEffects))).ToArray();
        Hooks.NumDust = globals.Where(g => Overrides(g, nameof(GlobalTile.NumDust))).ToArray();
        Hooks.PlaceInWorld = globals.Where(g => Overrides(g, nameof(GlobalTile.PlaceInWorld))).ToArray();
        Hooks.PreShakeTree = globals.Where(g => Overrides(g, nameof(GlobalTile.PreShakeTree))).ToArray();
        Hooks.ShakeTree = globals.Where(g => Overrides(g, nameof(GlobalTile.ShakeTree))).ToArray();
        Hooks.EmitParticles = globals.Where(g => Overrides(g, nameof(GlobalTile.EmitParticles))).ToArray();
        Hooks.PostDraw = globals.Where(g => Overrides(g, nameof(GlobalTile.PostDraw))).ToArray();
        Hooks.PreDraw = globals.Where(g => Overrides(g, nameof(GlobalTile.PreDraw))).ToArray();
        Hooks.PreHitWire = globals.Where(g => Overrides(g, nameof(GlobalTile.PreHitWire))).ToArray();
        Hooks.RandomUpdate = globals.Where(g => Overrides(g, nameof(GlobalTile.RandomUpdate))).ToArray();
        Hooks.RightClick = globals.Where(g => Overrides(g, nameof(GlobalTile.RightClick))).ToArray();
        Hooks.SetSpriteEffects = globals.Where(g => Overrides(g, nameof(GlobalTile.SetSpriteEffects))).ToArray();
        Hooks.Slope = globals.Where(g => Overrides(g, nameof(GlobalTile.Slope))).ToArray();
        Hooks.SpecialDraw = globals.Where(g => Overrides(g, nameof(GlobalTile.SpecialDraw))).ToArray();
        Hooks.TileFrame = globals.Where(g => Overrides(g, nameof(GlobalTile.TileFrame))).ToArray();
    }

    internal static void AddMapEntry(ModTile tile, Color color, LocalizedText name, Func<string, int, int, string>? nameFunc)
    {
        if (nameFunc != null)
            TileHooks.AddMapName(tile.Type, name, nameFunc);
        byte* key = Host.Utf8(name.Key ?? tile.FullName);
        try
        {
            if (Host.Native()->TileMapEntry(tile.Type, color.PackedValue, key) < 0)
                throw new InvalidOperationException($"{tile.FullName}: map entry could not be registered");
        }
        finally
        {
            Host.FreeUtf8(key);
        }
    }

    public static bool CanGrowModCactus(int type) => PlantLoader.Exists(TileID.Cactus, type);

    public static Texture2D? GetCactusTexture(int type) => PlantLoader.Get<ModCactus>(TileID.Cactus, type)?.GetTexture().Value;

    internal static void RegisterItemDrop(int type, int item, int[] styles)
    {
        if (styles.Length == 0)
            drops[(type, -1)] = item;
        else
            foreach (int style in styles)
                drops[(type, style)] = item;
    }

    public static int GetItemDropFromTypeAndStyle(int type, int style = 0) => DropType(type, style);

    internal static int DropType(int type, int style)
    {
        return drops.GetValueOrDefault((type, style), drops.GetValueOrDefault((type, -1)));
    }

    internal static IEnumerable<Item> DefaultDrops(ModTile tile, int i, int j)
    {
        int item = DropType(tile.Type, StyleAt(i, j));
        if (item > 0)
            yield return new Item(item);
    }

    public static bool CanExplode(int i, int j)
    {
        int type = Main.tile[i, j].type;
        if (GetTile(type)?.CanExplode(i, j) == false)
            return false;
        foreach (GlobalTile g in Hooks.CanExplode)
            if (!g.CanExplode(i, j, type))
                return false;
        return true;
    }

    public static void ModifySmartInteractCoords(int type, ref int width, ref int height, ref int frameWidth, ref int frameHeight, ref int extraY)
    {
        if (GetTile(type) is not ModTile tile)
            return;
        TileObjectData data = TileObjectData.GetTileData(type, 0);
        if (data.IsNull)
            return;

        width = data.Width;
        height = data.Height;
        frameWidth = data.CoordinateWidth + data.CoordinatePadding;
        frameHeight = data.CoordinateHeights[0] + data.CoordinatePadding;
        extraY = data.CoordinateFullHeight % frameHeight;
        tile.ModifySmartInteractCoords(ref width, ref height, ref frameWidth, ref frameHeight, ref extraY);
    }

    public static string DefaultContainerName(int type, int frameX, int frameY) =>
        GetTile(type) is ModTile tile && tile.DefaultContainerName(frameX, frameY) is { IsNull: false } name ? name.Value ?? string.Empty : string.Empty;

    public static bool IsLockedChest(int i, int j, int type) => GetTile(type)?.IsLockedChest(i, j) ?? false;

    public static bool UnlockChest(int i, int j, int type, ref short frameXAdjustment, ref int dustType, ref bool manual) =>
        GetTile(type)?.UnlockChest(i, j, ref frameXAdjustment, ref dustType, ref manual) ?? false;

    public static bool LockChest(int i, int j, int type, ref short frameXAdjustment, ref bool manual) =>
        GetTile(type)?.LockChest(i, j, ref frameXAdjustment, ref manual) ?? false;

    public static int OpenDoorID(Tile tile)
    {
        if (GetTile(tile.type) is ModTile mod)
            return TileID.Sets.OpenDoorID[mod.Type];
        return tile.type == TileID.ClosedDoor && (tile.frameY < 594 || tile.frameY > 646 || tile.frameX >= 54) ? TileID.OpenDoor : -1;
    }

    public static int CloseDoorID(Tile tile)
    {
        if (GetTile(tile.type) is ModTile mod)
            return TileID.Sets.CloseDoorID[mod.Type];
        return tile.type == TileID.OpenDoor ? TileID.ClosedDoor : -1;
    }

    public static bool IsClosedDoor(Tile tile) => IsClosedDoor(tile.type);

    public static bool IsClosedDoor(int type) => GetTile(type) != null ? TileID.Sets.OpenDoorID[type] > -1 : type == TileID.ClosedDoor;

    public static void SetDrawPositions(int i, int j, ref int width, ref int offsetY, ref int height, ref short tileFrameX, ref short tileFrameY)
    {
        Tile tile = Main.tile[i, j];
        int type = tile.type;
        GetTile(type)?.SetDrawPositions(i, j, ref width, ref offsetY, ref height, ref tileFrameX, ref tileFrameY);
    }

    public static void SetAnimationFrame(int type, int i, int j, ref int frameXOffset, ref int frameYOffset)
    {
        if (GetTile(type) is not ModTile tile)
            return;

        frameYOffset = tile.AnimationFrameHeight * Main.tileFrame[type];
        tile.AnimateIndividualTile(type, i, j, ref frameXOffset, ref frameYOffset);
    }

    internal static void Animate()
    {
        foreach (ModTile tile in animated)
            tile.AnimateTile(ref Main.tileFrame[tile.Type], ref Main.tileFrameCounter[tile.Type]);
        foreach (GlobalTile global in Hooks.AnimateTile)
            global.AnimateTile();
    }

    public delegate bool ConvertTile(int i, int j, int type, int conversionType);

    public static void RegisterConversion(int tileType, int conversionType, ConvertTile conversionDelegate) =>
        Conversions.Add(tileType, conversionType, (i, j, type, conversion) => conversionDelegate(i, j, type, conversion));

    public static void RegisterConversion(int tileType, int conversionType, int toType) =>
        RegisterConversion(tileType, conversionType, (i, j, type, conversion) =>
        {
            WorldGen.ConvertTile(i, j, toType);
            return false;
        });

    public static void RegisterSimpleConversion(int tileType, int conversionType, int toType, bool purification = true)
    {
        RegisterConversion(tileType, conversionType, toType);
        RegisterConversionFallback(toType, tileType, conversionType);
        if (!purification)
            return;

        RegisterConversion(toType, BiomeConversionID.Purity, tileType);
        RegisterConversion(toType, BiomeConversionID.PurificationPowder, tileType);
        if (conversionType != BiomeConversionID.Hallow)
            RegisterConversion(toType, BiomeConversionID.ChlorophyteSpread, tileType);
    }

    public static void RegisterConversionFallback(int tileType, int fallbackType, params int[] exceptForConversionTypes) =>
        Conversions.AddFallback(tileType, fallbackType, exceptForConversionTypes);

    public static void SetConversionFallback(int tileType, int conversionType, int fallbackType) =>
        Conversions.SetFallback(tileType, conversionType, fallbackType);

    public static bool TryGetConversionFallback(int tileType, int conversionType, out int fallbackType) =>
        Conversions.TryGetFallback(tileType, conversionType, out fallbackType);

    public static bool Convert(int i, int j, int conversionType)
    {
        using var depth = new TileConversionHooks.Depth();
        Tile tile = Main.tile[i, j];
        int type = tile.type;
        if (!Conversions.Run(i, j, type, conversionType))
            return false;

        GetTile(type)?.Convert(i, j, conversionType);
        if (tile.type == type && TryGetConversionFallback(type, conversionType, out int fallback))
        {
            tile.type = (ushort)fallback;
            WorldGen.Convert(i, j, conversionType, walls: false);
            if (tile.type == fallback)
                tile.type = (ushort)type;
            return false;
        }

        return tile.type == type;
    }

    internal static void OnTileConverted(int i, int j, int fromType, int toType, int conversionType)
    {
        foreach (GlobalTile global in globals)
            global.OnTileConverted(i, j, fromType, toType, conversionType);
    }

    [StructLayout(LayoutKind.Sequential)]
    internal struct DrawData
    {
        internal int FrameX, FrameY, Width, Height, Top, AddX, AddY;

        internal SpriteEffects Effects;
    }

    [StructLayout(LayoutKind.Sequential)]
    struct HighlightArgs
    {
        internal IntPtr Player;

        internal int Result;
    }

    [UnmanagedCallersOnly]
    static void RandomBatch(int* entries, int count)
    {
        for (int k = 0; k < count; k++)
        {
            int* entry = entries + k * 4;
            int i = entry[0], j = entry[1], type = entry[2];
            try
            {
                int at = TileData.RawOffset(i, j);
                if (!TileData.RawActive(at) || TileData.RawType(at) != type)
                    continue;
                bool underground = entry[3] != 0;
                GetTile(type)?.RandomUpdate(i, j, underground);
                foreach (GlobalTile g in Hooks.RandomUpdate)
                    g.RandomUpdate(i, j, type, underground);
            }
            catch (Exception e)
            {
                ItemHooks.Report("TileLoader.RandomUpdate", e);
            }
        }
    }

    [UnmanagedCallersOnly]
    static int Event(int kind, int i, int j, int type, void* args)
    {
        try
        {
            ModTile? tile = GetTile(type);
            if (kind == 19 || kind == 20)
            {
                ref HighlightArgs h = ref *(HighlightArgs*)args;
                bool? result = kind == 19 ? tile?.IsTileDangerous(i, j, new Player(h.Player)) == true ? true : null : tile?.IsTileSpelunkable(i, j) == true ? true : null;
                foreach (GlobalTile g in (kind == 19 ? Hooks.IsTileDangerous : Hooks.IsTileSpelunkable))
                {
                    bool? own = kind == 19 ? g.IsTileDangerous(i, j, type, new Player(h.Player)) : g.IsTileSpelunkable(i, j, type);
                    if (own == false)
                    {
                        h.Result = 0;
                        return 1;
                    }

                    if (own == true)
                        result = true;
                }

                if (result.HasValue)
                    h.Result = result.Value ? 1 : 0;
            }

            if (kind == 24)
            {
                return TileHooks.CheckObject(i, j, type) ? 1 : 0;
            }

            if (kind == 8)
            {
                bool underground = *(int*)args != 0;
                tile?.RandomUpdate(i, j, underground);
                foreach (GlobalTile g in Hooks.RandomUpdate)
                    g.RandomUpdate(i, j, type, underground);
            }

            if (kind == 17)
            {
                int* a = (int*)args;
                bool reset = a[0] != 0, keep = a[1] != 0;
                bool result = tile?.TileFrame(i, j, ref reset, ref keep) ?? true;
                foreach (GlobalTile g in Hooks.TileFrame)
                    result &= g.TileFrame(i, j, type, ref reset, ref keep);
                a[0] = reset ? 1 : 0;
                a[1] = keep ? 1 : 0;
                return result ? 1 : 0;
            }

            if (kind == 12)
            {
                ref DrawData d = ref *(DrawData*)args;
                short x = (short)d.FrameX, y = (short)d.FrameY;
                tile?.SetDrawPositions(i, j, ref d.Width, ref d.Top, ref d.Height, ref x, ref y);
                d.FrameX = x;
                d.FrameY = y;
                tile?.AnimateIndividualTile(type, i, j, ref d.AddX, ref d.AddY);
                tile?.SetSpriteEffects(i, j, ref d.Effects);
                foreach (GlobalTile g in Hooks.SetSpriteEffects)
                    g.SetSpriteEffects(i, j, type, ref d.Effects);
            }
        }
        catch (Exception e)
        {
            ItemHooks.Report("TileLoader event " + kind, e);
        }

        return 1;
    }

    internal static class Hooks
    {
        internal static GlobalTile[] AdjTiles = Array.Empty<GlobalTile>();

        internal static GlobalTile[] AnimateTile = Array.Empty<GlobalTile>();

        internal static GlobalTile[] CanDrop = Array.Empty<GlobalTile>();

        internal static GlobalTile[] CanExplode = Array.Empty<GlobalTile>();

        internal static GlobalTile[] CanKillTile = Array.Empty<GlobalTile>();

        internal static GlobalTile[] CanPlace = Array.Empty<GlobalTile>();

        internal static GlobalTile[] CanReplace = Array.Empty<GlobalTile>();

        internal static GlobalTile[] CreateDust = Array.Empty<GlobalTile>();

        internal static GlobalTile[] DrawEffects = Array.Empty<GlobalTile>();

        internal static GlobalTile[] EmitParticles = Array.Empty<GlobalTile>();

        internal static GlobalTile[] PreShakeTree = Array.Empty<GlobalTile>();

        internal static GlobalTile[] ShakeTree = Array.Empty<GlobalTile>();

        internal static GlobalTile[] Drop = Array.Empty<GlobalTile>();

        internal static GlobalTile[] HitWire = Array.Empty<GlobalTile>();

        internal static GlobalTile[] IsTileDangerous = Array.Empty<GlobalTile>();

        internal static GlobalTile[] IsTileSpelunkable = Array.Empty<GlobalTile>();

        internal static GlobalTile[] KillSound = Array.Empty<GlobalTile>();

        internal static GlobalTile[] KillTile = Array.Empty<GlobalTile>();

        internal static GlobalTile[] ModifyLight = Array.Empty<GlobalTile>();

        internal static GlobalTile[] MouseOver = Array.Empty<GlobalTile>();

        internal static GlobalTile[] MouseOverFar = Array.Empty<GlobalTile>();

        internal static GlobalTile[] NearbyEffects = Array.Empty<GlobalTile>();

        internal static GlobalTile[] NumDust = Array.Empty<GlobalTile>();

        internal static GlobalTile[] PlaceInWorld = Array.Empty<GlobalTile>();

        internal static GlobalTile[] PostDraw = Array.Empty<GlobalTile>();

        internal static GlobalTile[] PreDraw = Array.Empty<GlobalTile>();

        internal static GlobalTile[] PreHitWire = Array.Empty<GlobalTile>();

        internal static GlobalTile[] RandomUpdate = Array.Empty<GlobalTile>();

        internal static GlobalTile[] RightClick = Array.Empty<GlobalTile>();

        internal static GlobalTile[] SetSpriteEffects = Array.Empty<GlobalTile>();

        internal static GlobalTile[] Slope = Array.Empty<GlobalTile>();

        internal static GlobalTile[] SpecialDraw = Array.Empty<GlobalTile>();

        internal static GlobalTile[] TileFrame = Array.Empty<GlobalTile>();
    }
}
