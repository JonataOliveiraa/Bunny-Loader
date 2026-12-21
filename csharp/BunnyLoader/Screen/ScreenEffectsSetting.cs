using System;
using Terraria.ModLoader.Core;

namespace BunnyLoader;

internal static class ScreenEffectsSetting
{
    const string Name = "screen", Property = "Enabled";

    static bool restored;

    internal static void Install() =>
        GeneralSettingRow.AddButton("ScreenEffectsRow", Caption, () => Set(!ScreenEffects.Enabled));

    static string Caption()
    {
        Restore();
        return GeneralSettingRow.Text(ScreenEffects.Enabled ? "ScreenEffectsOn" : "ScreenEffectsOff");
    }

    internal static void Restore()
    {
        if (restored) return;
        try
        {
            ScreenEffects.Enabled = SettingFile.ReadBool(Name, Property) ?? ScreenEffects.Enabled;
            restored = true;
        }
        catch (Exception) { }
    }

    internal static void Set(bool enabled)
    {
        restored = true;
        ScreenEffects.Enabled = enabled;
        SettingFile.Write(Name, Property, enabled);
    }
}
