using System;
using BunnyLoader.Interop;
using Microsoft.Xna.Framework.Graphics;
using Terraria.Localization;

namespace Terraria.ModLoader.Core;

// one row in Settings > General; hooks shared by all rows
internal sealed class GeneralSettingRow
{
    const int SettingNone = 192;
    const int GeneralCategory = 0;
    const float CaptionPadding = 16;

    static GeneralSettingRow[] rows = Array.Empty<GeneralSettingRow>();

    readonly string title;
    readonly Func<string> value;
    readonly Action press;
    GameHandle? entry;

    GeneralSettingRow(string title, Func<string> value, Action press)
    {
        this.title = title;
        this.value = value;
        this.press = press;
    }

    internal static void Add(string title, Func<string> value, Action press) =>
        ItemHooks.Once("GeneralSettingRow " + title, () =>
        {
            rows = [.. rows, new GeneralSettingRow(title, value, press)];
            ItemHooks.Once("GeneralSettingRow", InstallHooks);
        });

    static void InstallHooks()
    {
        On_GUISettingsOverlay.SetCategory += SetCategory;
        On_GUIOpenUIButtonSetting.GetOption += GetOption;
        On_GUIOpenUIButtonSetting.GetButtonCaption += GetButtonCaption;
        On_GUIOpenUIButtonSetting.OpenUI += OpenUI;
    }

    internal static string Text(string key) => Language.GetTextValue("BunnyLoader." + key);

    static GeneralSettingRow? Of(GUIOpenUIButtonSetting self)
    {
        foreach (GeneralSettingRow row in rows)
            if (row.entry != null && row.entry.Target == self.Pointer) return row;
        return null;
    }

    static void SetCategory(On_GUISettingsOverlay.orig_SetCategory orig, GUISettingsOverlay self, SettingsOverlayOptionCategories_Layout.Category category)
    {
        orig(self, category);

        foreach (GeneralSettingRow row in rows)
        {
            try { row.AddTo(self); }
            catch (Exception e) { ItemHooks.Report(row.title, e); }
        }
    }

    void AddTo(GUISettingsOverlay overlay)
    {
        if ((int)overlay.Selected != GeneralCategory) return;

        var list = new GameList(overlay._categorySettings);
        if (list.IsNull) return;

        if (entry == null)
        {
            GUIOpenUIButtonSetting created = GUIOpenUIButtonSetting.New((GUISettingID)SettingNone);
            created._category = (SettingsOverlayOptionCategories_Layout.Category)GeneralCategory;
            entry = new GameHandle(created.Pointer);
        }
        if (list.IndexOf(entry.Target) >= 0) return;

        int at = 0;
        for (int k = 0; k < list.Count; k++)
        {
            var item = new GameObject(list[k]);
            if (!GUIOpenUIButtonSetting.Is(item) || (int)new GUIOpenUIButtonSetting(list[k])._id != SettingNone) break;
            at = k + 1;
        }
        list.Insert(at, entry.Target);
    }

    static string? GetOption(On_GUIOpenUIButtonSetting.orig_GetOption orig, GUIOpenUIButtonSetting self) =>
        Of(self) is { } row ? Text(row.title) : orig(self);

    static string? GetButtonCaption(On_GUIOpenUIButtonSetting.orig_GetButtonCaption orig, GUIOpenUIButtonSetting self)
    {
        if (Of(self) is not { } row) return orig(self);

        string value = row.value();
        try { return Fit(value, self.GetLayout().Caption); }
        catch (Exception e) { ItemHooks.Report(row.title + " (caption width)", e); }
        return value;
    }

    static string Fit(string value, TransactionButton_Layout caption)
    {
        String_Layout label = caption.Label;
        SpriteFont font = label.GetFont();
        float width = caption.overloadedSize.X - CaptionPadding;
        if (font.IsNull || width <= 0) return value;

        float Measure(string text) => font.MeasureString(text).X * label.Scale;
        if (Measure(value) <= width) return value;

        string cut = value;
        while (cut.Length > 1 && Measure(cut + "...") > width) cut = cut[..^1];
        return cut + "...";
    }

    static void OpenUI(On_GUIOpenUIButtonSetting.orig_OpenUI orig, GUIOpenUIButtonSetting self)
    {
        if (Of(self) is { } row) row.press();
        else orig(self);
    }
}
