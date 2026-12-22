using System;
using System.Collections.Generic;
using System.IO;
using System.Text.Json;

namespace Terraria.ModLoader.Core;

// 1 option per file, in the game save dir
internal static class SettingFile
{
    static string PathOf(string name) => Path.Combine(Main.SavePath, $"BunnyLoader.{name}.json");

    internal static JsonElement? Read(string name, string property)
    {
        string path = PathOf(name);
        if (!File.Exists(path)) return null;

        try
        {
            using JsonDocument json = JsonDocument.Parse(File.ReadAllText(path));
            return json.RootElement.TryGetProperty(property, out JsonElement value) ? value.Clone() : null;
        }
        catch (Exception e)
        {
            BunnyLoader.Log.Warn($"{path} is broken ({e.Message}); using the default");
            return null;
        }
    }

    internal static bool? ReadBool(string name, string property) =>
        Read(name, property) is { ValueKind: JsonValueKind.True or JsonValueKind.False } value ? value.GetBoolean() : null;

    internal static void Write<T>(string name, string property, T value)
    {
        try { File.WriteAllText(PathOf(name), JsonSerializer.Serialize(new Dictionary<string, T> { [property] = value })); }
        catch (Exception e) { ItemHooks.Report($"setting {name} (save)", e); }
    }
}
