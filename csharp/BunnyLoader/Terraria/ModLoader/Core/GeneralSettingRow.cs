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
    readonly Action press;
    readonly Func<GUISettingEntry> create;
    Func<string> value = () => "";
    Func<bool> isOn = () => false;
    GameHandle? entry;

    GeneralSettingRow(string title, Action press, Func<GUISettingEntry> create)
    {
        this.title = title;
        this.press = press;
        this.create = create;
    }

    internal static void AddButton(string title, Func<string> value, Action press) =>
        Add(new(title, press, () => GUIOpenUIButtonSetting.New((GUISettingID)SettingNone)) { value = value }, "button", InstallButtonHooks);

    internal static void AddToggle(string title, Func<bool> isOn, Action press) =>
        Add(new(title, press, () => GUIToggleSetting.New((GUISettingID)SettingNone)) { isOn = isOn }, "toggle", InstallToggleHooks);

    static void Add(GeneralSettingRow row, string kind, Action installHooks) =>
        ItemHooks.Once("GeneralSettingRow " + row.title, () =>
        {
            rows = [.. rows, row];
            ItemHooks.Once("GeneralSettingRow", () => On_GUISettingsOverlay.SetCategory += SetCategory);
            ItemHooks.Once("GeneralSettingRow." + kind, installHooks);
        });

    static void InstallButtonHooks()
    {
        On_GUIOpenUIButtonSetting.GetOption += (orig, self) => Of(self.Pointer) is { } row ? Text(row.title) : orig(self);
        On_GUIOpenUIButtonSetting.GetButtonCaption += GetButtonCaption;
        On_GUIOpenUIButtonSetting.OpenUI += (orig, self) =>
        {
            if (Of(self.Pointer) is { } row) row.press();
            else orig(self);
        };
    }

    static void InstallToggleHooks()
    {
        On_GUIToggleSetting.GetOption += (orig, self) => Of(self.Pointer) is { } row ? Text(row.title) : orig(self);
        // game has no On/Off text for our id
        On_GUIToggleSetting.GetOptionOn += (orig, self) => Of(self.Pointer) != null ? Language.GetTextValue("Mobile.ToggleSettingOn") : orig(self);
        On_GUIToggleSetting.GetOptionOff += (orig, self) => Of(self.Pointer) != null ? Language.GetTextValue("Mobile.ToggleSettingOff") : orig(self);
        On_GUIToggleSetting.GetSelected += (orig, self) => Of(self.Pointer) is { } row ? row.isOn() : orig(self);
        On_GUIToggleSetting.Toggle += (orig, self) =>
        {
            if (Of(self.Pointer) is { } row) row.press();
            else orig(self);
        };
    }

    internal static string Text(string key) => Language.GetTextValue("BunnyLoader." + key);

    static GeneralSettingRow? Of(nint pointer)
    {
        foreach (GeneralSettingRow row in rows)
            if (row.entry != null && row.entry.Target == pointer) return row;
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
            GUISettingEntry created = create();
            created._category = (SettingsOverlayOptionCategories_Layout.Category)GeneralCategory;
            entry = new GameHandle(created.Pointer);
        }
        if (list.IndexOf(entry.Target) >= 0) return;

        int at = 0;
        while (at < list.Count && (int)new GUISettingEntry(list[at])._id == SettingNone) at++;
        list.Insert(at, entry.Target);
    }

    static string? GetButtonCaption(On_GUIOpenUIButtonSetting.orig_GetButtonCaption orig, GUIOpenUIButtonSetting self)
    {
        if (Of(self.Pointer) is not { } row) return orig(self);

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
}
