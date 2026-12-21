using System;

namespace Terraria.ModLoader.Core;

internal static unsafe class MenuButtonSetting
{
    const string Name = "menubutton", Property = "Visible";

    static bool visible = true;

    internal static void Install() =>
        ItemHooks.Once("MenuButtonSetting", () =>
        {
            try { visible = SettingFile.ReadBool(Name, Property) ?? true; }
            catch (Exception e) { BunnyLoader.Log.Warn($"MenuButton: save path unavailable ({e.Message}); the button stays visible"); }

            // Mod Menu off in the launcher: no button, no row
            if (!Apply()) return;
            GeneralSettingRow.AddToggle("MenuButtonRow", () => visible, Toggle);
        });

    static void Toggle()
    {
        visible = !visible;
        Apply();
        SettingFile.Write(Name, Property, visible);
    }

    static bool Apply() => BunnyLoader.Host.Native()->ShowMenuButton(visible ? 1 : 0) != 0;
}
