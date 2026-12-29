using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using BunnyLoader;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Terraria.ID;
using Terraria.Localization;
using Terraria.ModLoader.Core;

namespace Terraria.ModLoader;

public static unsafe class WallLoader
{
    static ModWall?[] walls = new ModWall?[WallID.Count];

    static readonly Dictionary<int, int> wallTypeToItemType = new();

    static Dictionary<int, int>? placedBy;

    static bool subscribed;

    internal static readonly List<ModWall> Animated = new();

    internal static readonly List<GlobalWall> Globals = new();

    internal static readonly ConversionTable Conversions = new();

    public static int WallCount => Math.Max((int)WallID.Count, walls.Length);

    public static ModWall? GetWall(int type) => (uint)type < (uint)walls.Length ? walls[type] : null;

    internal static void Register(ModWall wall)
    {
        byte* mod = Host.Utf8(wall.Mod.Uid), name = Host.Utf8(wall.Name), texture = Host.Utf8(ItemLoader.ResolveTexture(wall, wall.Texture));
        int type;
        try
        {
            type = Host.Native()->RegisterWall(mod, name, texture);
        }
        finally
        {
            Host.FreeUtf8(mod);
            Host.FreeUtf8(name);
            Host.FreeUtf8(texture);
        }

        if (type < 0 || type > ushort.MaxValue)
            throw new InvalidOperationException($"{wall.FullName}: wall registration failed ({type})");
        wall.Type = (ushort)type;
        if (type >= walls.Length)
            Array.Resize(ref walls, type + 1);
        walls[type] = wall;
        if (!subscribed)
        {
            Host.Native()->OnWallsInstalled(&Installed);
            subscribed = true;
        }

        WallHooks.Register(wall);
    }

    internal static void Register(GlobalWall wall)
    {
        Globals.Add(wall);
        WallHooks.Register(wall);
    }

    [UnmanagedCallersOnly]
    static void Installed(int first, int last)
    {
        for (int i = first; i <= last; i++)
        {
            if (GetWall(i) is not ModWall wall)
                continue;
            try
            {
                wall.SetupContent();
            }
            catch (Exception e)
            {
                ItemHooks.Report(wall.FullName + ".SetStaticDefaults", e);
            }
        }
    }

    internal static void AddMapEntry(ModWall wall, Color color, LocalizedText name)
    {
        byte* key = Host.Utf8(name.Key ?? wall.FullName);
        try
        {
            if (Host.Native()->WallMapEntry(wall.Type, color.PackedValue, key) < 0)
                throw new InvalidOperationException($"{wall.FullName}: map entry could not be registered");
        }
        finally
        {
            Host.FreeUtf8(key);
        }
    }

    internal static void RegisterItemDrop(int type, int item) => wallTypeToItemType[type] = item;

    internal static int ItemDrop(ModWall wall)
    {
        if (wallTypeToItemType.TryGetValue(wall.Type, out int item))
            return item;

        if (placedBy == null)
        {
            placedBy = new Dictionary<int, int>();
            foreach (Mod mod in Host.Mods)
                foreach (ModItem modItem in mod.GetContent<ModItem>())
                {
                    Item template = new(modItem.Type);
                    if (GetWall(template.createWall) != null)
                        placedBy.TryAdd(template.createWall, modItem.Type);
                }
        }

        return placedBy.GetValueOrDefault(wall.Type);
    }

    public static bool CanExplode(int i, int j, int type)
    {
        foreach (GlobalWall global in Globals)
            if (!global.CanExplode(i, j, type))
                return false;
        return GetWall(type)?.CanExplode(i, j) ?? true;
    }

    public delegate bool ConvertWall(int i, int j, int type, int conversionType);

    public static void RegisterConversion(int wallType, int conversionType, ConvertWall conversionDelegate) =>
        Conversions.Add(wallType, conversionType, (i, j, type, conversion) => conversionDelegate(i, j, type, conversion));

    public static void RegisterConversion(int wallType, int conversionType, int toType) =>
        RegisterConversion(wallType, conversionType, (i, j, type, conversion) =>
        {
            WorldGen.ConvertWall(i, j, toType);
            return false;
        });

    public static void RegisterSimpleConversion(int wallType, int conversionType, int toType, bool purification = true)
    {
        RegisterConversion(wallType, conversionType, toType);
        RegisterConversionFallback(toType, wallType, conversionType);
        if (!purification)
            return;

        RegisterConversion(toType, BiomeConversionID.Purity, wallType);
        RegisterConversion(toType, BiomeConversionID.PurificationPowder, wallType);
    }

    public static void RegisterConversionFallback(int wallType, int fallbackType, params int[] exceptForConversionTypes) =>
        Conversions.AddFallback(wallType, fallbackType, exceptForConversionTypes);

    public static void SetConversionFallback(int wallType, int conversionType, int fallbackType) =>
        Conversions.SetFallback(wallType, conversionType, fallbackType);

    public static bool TryGetConversionFallback(int wallType, int conversionType, out int fallbackType) =>
        Conversions.TryGetFallback(wallType, conversionType, out fallbackType);

    public static bool Convert(int i, int j, int conversionType)
    {
        using var depth = new TileConversionHooks.Depth();
        Tile tile = Main.tile[i, j];
        int type = tile.wall;
        if (!Conversions.Run(i, j, type, conversionType))
            return false;

        GetWall(type)?.Convert(i, j, conversionType);
        if (tile.wall == type && TryGetConversionFallback(type, conversionType, out int fallback))
        {
            tile.wall = (ushort)fallback;
            WorldGen.Convert(i, j, conversionType, tiles: false);
            if (tile.wall == fallback)
                tile.wall = (ushort)type;
            return false;
        }

        return tile.wall == type;
    }
}
