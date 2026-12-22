namespace Terraria.ModLoader.Core;

internal static class BossBarStyleSetting
{
    internal static void Install() =>
        GeneralSettingRow.AddButton("BossBarStyleRow", () => BossBarLoader.CurrentStyle.DisplayName, BossBarLoader.NextBossBarStyle);
}
