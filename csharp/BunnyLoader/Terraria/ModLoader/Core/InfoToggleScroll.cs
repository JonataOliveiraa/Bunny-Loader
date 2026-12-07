using System;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Terraria.GameContent;

namespace Terraria.ModLoader.Core;

internal static class InfoToggleScroll
{
    const uint ResetAfterTicks = 30;
    const int BarThickness = 2;

    static readonly TouchScroll Scroll = new();
    static Vector2[] home = Array.Empty<Vector2>();
    static int captured;
    static float scale;
    static bool capturing, forwarding;
    static uint lastDrawn;

    internal static void Install() => ItemHooks.Once("InfoToggleScroll", () =>
    {
        On_GUIAccessoryInfoToggles.InfoAccDraw += InfoAccDraw;
        On_GUIAccessoryInfoToggles.DrawInfoAccesoriesToggles += DrawInfoAccesoriesToggles;
    });

    static void InfoAccDraw(On_GUIAccessoryInfoToggles.orig_InfoAccDraw orig, GUIAccessoryInfoToggles self, ItemGrid_Layout gridLayout, int index, Vector2 position, float scale)
    {
        if (!capturing)
        {
            orig(self, gridLayout, index, position, scale);
            return;
        }

        if (index < 0 || index >= home.Length) return;
        home[index] = position;
        InfoToggleScroll.scale = scale;
        captured |= 1 << index;
    }

    static void DrawInfoAccesoriesToggles(On_GUIAccessoryInfoToggles.orig_DrawInfoAccesoriesToggles orig, GUIAccessoryInfoToggles self)
    {
        bool handled = false;
        try { handled = DrawScrolled(orig, self); }
        catch (Exception e) { ItemHooks.Report("info toggle scroll", e); }
        if (!handled) orig(self);
    }

    static bool DrawScrolled(On_GUIAccessoryInfoToggles.orig_DrawInfoAccesoriesToggles orig, GUIAccessoryInfoToggles self)
    {
        uint now = Main.GameUpdateCount;
        if (now - lastDrawn > ResetAfterTicks) Scroll.Reset();
        lastDrawn = now;

        GUIAccessoryInfo info = GUIInstance.Active.GUIAccessoryInfo;
        if (info.IsNull) return false;
        info.BuildInfoAccs();
        ItemGrid_Layout grid = Equipment_Layout.Instance.DisplayInfoAccessories;
        int total = info.numInfoAccessories;
        int slots = grid.IsNull ? 0 : grid.ItemCount;
        int perLine = grid.IsNull ? 0 : grid.ItemLineCount;
        if (perLine <= 0 || slots < perLine || slots > 30 || total <= slots)
        {
            Scroll.Reset();
            return false;
        }

        if (!Capture(orig, self, info, slots)) return false;
        self.accOver = -1;
        DrawGrid(self, grid, total, slots, perLine);
        return true;
    }

    static bool Capture(On_GUIAccessoryInfoToggles.orig_DrawInfoAccesoriesToggles orig, GUIAccessoryInfoToggles self, GUIAccessoryInfo info, int slots)
    {
        if (home.Length != slots) home = new Vector2[slots];
        int total = info.numInfoAccessories;
        bool picking = GUIItemGrid.disablePickingCallbacks;
        captured = 0;
        capturing = true;
        info.numInfoAccessories = slots;
        GUIItemGrid.disablePickingCallbacks = true;
        try { orig(self); }
        finally
        {
            capturing = false;
            info.numInfoAccessories = total;
            GUIItemGrid.disablePickingCallbacks = picking;
        }

        return captured == (1 << slots) - 1;
    }

    static void DrawGrid(GUIAccessoryInfoToggles self, ItemGrid_Layout grid, int total, int slots, int perLine)
    {
        bool rows = grid.Horizontal;
        Texture2D back = TextureAssets.InventoryBack7.Value;
        Point size = new((int)(back.Width * scale), (int)(back.Height * scale));

        Vector2 min = home[0], max = home[0];
        foreach (Vector2 at in home)
        {
            min = Vector2.Min(min, at);
            max = Vector2.Max(max, at);
        }

        int visible = slots / perLine;
        float span = rows ? max.Y - min.Y : max.X - min.X;
        float gap = visible > 1 ? span / (visible - 1) : (rows ? size.Y : size.X) + 2f;
        int lines = (total - slots + perLine - 1) / perLine;
        float limit = lines * gap;

        Rectangle window = new((int)min.X, (int)min.Y, (int)(max.X - min.X) + size.X, (int)(max.Y - min.Y) + size.Y);
        int tapped = Scroll.Update(window, limit, rows ? Main.mouseY : Main.mouseX);
        if (tapped >= 0 && tapped < total) Over(self, tapped, true);

        Vector2 shift = rows ? new Vector2(0f, -MathF.Round(Scroll.Offset)) : new Vector2(-MathF.Round(Scroll.Offset), 0f);
        Vector2 border = grid.PickingBorder, pickOffset = grid.PickingOffset;
        bool picking = !GUIItemGrid.disablePickingCallbacks;
        GUIInputRegionManager regions = GUIInputRegionManager.Instance;
        SpriteBatch batch = Main.spriteBatch;

        for (int index = 0; index < total; index++)
        {
            Vector2 at = Position(index, slots, perLine, rows, max, gap) + shift;
            Rectangle cell = new((int)at.X, (int)at.Y, size.X, size.Y);
            if (!cell.Intersects(window)) continue;

            if (picking)
            {
                Rectangle pick = Rectangle.Intersect(new Rectangle((int)(at.X - border.X + pickOffset.X), (int)(at.Y - border.Y + pickOffset.Y),
                    (int)(size.X + border.X * 2f), (int)(size.Y + border.Y * 2f)), window);
                if (pick.Width > 0 && pick.Height > 0 && regions.RegisterInputRegion(pick))
                {
                    Scroll.Touch(index);
                    if (!Scroll.Moved) Over(self, index, false);
                }
            }

            bool inside = window.Contains(cell);
            if (!inside) SpriteBatchItem.EnableClipping(window, window, batch, rows);
            self.InfoAccDraw(grid, index, at, scale);
            if (!inside) SpriteBatchItem.DisabledClipping();
        }

        DrawBar(window, rows, visible, visible + lines, limit);
    }

    static Vector2 Position(int index, int slots, int perLine, bool rows, Vector2 max, float gap)
    {
        if (index < slots) return home[index];
        int extra = index - slots;
        Vector2 slot = home[extra % perLine];
        float along = (rows ? max.Y : max.X) + (extra / perLine + 1) * gap;
        return rows ? new Vector2(slot.X, along) : new Vector2(along, slot.Y);
    }

    static void DrawBar(Rectangle window, bool rows, int visible, int lines, float limit)
    {
        if (limit <= 0f) return;
        int length = rows ? window.Height : window.Width;
        int thumb = Math.Max(BarThickness * 6, length * visible / lines);
        float progress = Math.Clamp(Scroll.Offset / limit, 0f, 1f);
        int along = (int)MathF.Round((length - thumb) * progress);
        Rectangle bar = rows
            ? new Rectangle(window.Right + BarThickness, window.Y + along, BarThickness, thumb)
            : new Rectangle(window.X + along, window.Bottom + BarThickness, thumb, BarThickness);
        Color color = Color.White * (Scroll.Dragging ? 0.9f : 0.65f);
        Main.spriteBatch.Draw(TextureAssets.MagicPixel.Value, bar, color);
    }

    static void Over(GUIAccessoryInfoToggles self, int index, bool click)
    {
        if (forwarding) return;
        bool left = Main.mouseLeft, release = Main.mouseLeftRelease;
        Main.mouseLeft = click;
        if (click) Main.mouseLeftRelease = true;
        forwarding = true;
        try { self.InfoAccOver(index); }
        finally
        {
            forwarding = false;
            Main.mouseLeft = left;
            Main.mouseLeftRelease = release;
        }
    }
}
