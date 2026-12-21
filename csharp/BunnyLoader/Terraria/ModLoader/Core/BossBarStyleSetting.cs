namespace Terraria.ModLoader.Core;

internal static class BossBarStyleSetting
{
    internal static void Install() =>
        GeneralSettingRow.Add("BossBarStyleRow", () => BossBarLoader.CurrentStyle.DisplayName, BossBarLoader.NextBossBarStyle);
}
