using System;
using System.Collections.Generic;
using Terraria.ID;
using Terraria.ModLoader.Core;

namespace Terraria.ModLoader;

public abstract class ModBiomeConversion : ModType
{
    public int Type { get; internal set; }

    protected sealed override void Register() => Type = BiomeConversionLoader.Register(this);

    public sealed override void SetupContent() => SetStaticDefaults();

    public virtual void PostSetupContent()
    {
    }
}

public static class BiomeConversionLoader
{
    internal static int BiomeConversionCount { get; private set; } = BiomeConversionID.Count;

    static readonly List<ModBiomeConversion> conversions = new();

    public static ModBiomeConversion? GetBiomeConversion(int type) =>
        type >= BiomeConversionID.Count && type < BiomeConversionCount ? conversions[type - BiomeConversionID.Count] : null;

    public static int Register(ModBiomeConversion conversion)
    {
        int type = BiomeConversionCount++;
        conversions.Add(conversion);
        TileConversionHooks.Install();
        return type;
    }

    internal static void PostSetupContent()
    {
        foreach (ModBiomeConversion conversion in conversions)
        {
            try
            {
                conversion.PostSetupContent();
            }
            catch (Exception e)
            {
                ItemHooks.Report(conversion.FullName + ".PostSetupContent", e);
            }
        }
    }
}

internal sealed class ConversionTable
{
    readonly Dictionary<int, Dictionary<int, List<Func<int, int, int, int, bool>>>> handlers = new();

    readonly Dictionary<int, int[]> fallbacks = new();

    internal void Add(int type, int conversionType, Func<int, int, int, int, bool> handler)
    {
        TileConversionHooks.Install();
        if (!handlers.TryGetValue(type, out var byConversion))
            handlers[type] = byConversion = new();
        if (!byConversion.TryGetValue(conversionType, out var list))
            byConversion[conversionType] = list = new();
        list.Add(handler);
    }

    internal bool Run(int i, int j, int type, int conversionType)
    {
        if (!handlers.TryGetValue(type, out var byConversion) || !byConversion.TryGetValue(conversionType, out var list))
            return true;
        foreach (var handler in list)
        {
            if (!handler(i, j, type, conversionType))
                return false;
        }

        return true;
    }

    int[] FallbacksOf(int type)
    {
        if (fallbacks.TryGetValue(type, out int[]? found))
        {
            if (found.Length >= BiomeConversionLoader.BiomeConversionCount)
                return found;
            int old = found.Length;
            Array.Resize(ref found, BiomeConversionLoader.BiomeConversionCount);
            Array.Fill(found, -1, old, found.Length - old);
            return fallbacks[type] = found;
        }

        found = new int[BiomeConversionLoader.BiomeConversionCount];
        Array.Fill(found, -1);
        return fallbacks[type] = found;
    }

    internal void AddFallback(int type, int fallback, int[] exceptions)
    {
        int[] table = FallbacksOf(type);
        int[] backup = (int[])table.Clone();
        Array.Fill(table, fallback);
        foreach (int conversion in exceptions)
            table[conversion] = backup[conversion];
    }

    internal void SetFallback(int type, int conversionType, int fallback) => FallbacksOf(type)[conversionType] = fallback;

    internal bool TryGetFallback(int type, int conversionType, out int fallback)
    {
        fallback = fallbacks.TryGetValue(type, out int[]? table) && conversionType < table.Length ? table[conversionType] : -1;
        return fallback >= 0;
    }
}
