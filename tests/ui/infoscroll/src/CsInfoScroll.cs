using System;
using System.Collections;
using System.Collections.Generic;
using System.Linq;
using System.Reflection;
using log4net;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Terraria;
using Terraria.GameContent;
using Terraria.ID;
using Terraria.ModLoader;

namespace CsInfoScroll;

[Autoload(false)]
public sealed class ScrollInfo : InfoDisplay
{
    readonly int slot;

    public ScrollInfo(int slot) => this.slot = slot;

    public override string Name => "ScrollInfo" + slot;

    public override string Texture => "Terraria/Images/Item_" + (slot + 1);

    public override bool Active() => slot < CsInfoScrollMod.Extra;

    public override string DisplayValue(ref Color displayColor, ref Color displayShadowColor) => "scroll " + slot;
}

public sealed class CsInfoScrollMod : Mod
{
    internal static int Extra;

    const int ExtraDisplays = 10;
    const int Patience = 1800;
    const float Near = 1.5f;

    static int frame, pass, fail, commands, stable, lastSeen = -100;
    static float lastOffset;
    static bool hooked, swapLayout, finished;
    static IEnumerator<Func<bool>>? script;
    static Func<bool>? waiting;
    static Item[] kept = Array.Empty<Item>();
    static readonly Dictionary<int, Vector2> drawing = new();
    static Dictionary<int, Vector2> seen = new();
    static Vector2 drawScreen = new(1019f, 573f);

    static ILog Log => ModContent.GetInstance<CsInfoScrollMod>().Logger;

    public override void Load()
    {
        for (int slot = 0; slot < ExtraDisplays; slot++) AddContent(new ScrollInfo(slot));
        On_Player.Update += Update;
    }

    static void InfoAccDraw(On_GUIAccessoryInfoToggles.orig_InfoAccDraw orig, GUIAccessoryInfoToggles self, ItemGrid_Layout gridLayout, int index, Vector2 position, float scale)
    {
        if (!GUIItemGrid.disablePickingCallbacks)
        {
            drawing[index] = position;
            drawScreen = new Vector2(Main.screenWidth, Main.screenHeight);
        }

        orig(self, gridLayout, index, position, scale);
    }

    static ItemGrid_Layout DisplayInfoAccessories(On_Equipment_Layout.orig_get_DisplayInfoAccessories orig, Equipment_Layout self)
    {
        ItemGrid_Layout grid = orig(self);
        if (!swapLayout) return grid;
        return grid.Pointer == self.InfoAccessories.Pointer ? self.InfoAccessories_Horizontal : self.InfoAccessories;
    }

    static void Report(string name, bool ok, string detail = "")
    {
        if (ok) pass++;
        else fail++;
        Log.Info($"csinfoscroll {name}: {(ok ? "ok" : "FAIL")} {detail}");
    }

    static void Update(On_Player.orig_Update orig, Player self, int i)
    {
        orig(self, i);
        if (Main.gameMenu || i != Main.myPlayer || finished) return;
        self.creativeGodMode = true;
        frame++;
        if (!hooked)
        {
            hooked = true;
            On_GUIAccessoryInfoToggles.InfoAccDraw += InfoAccDraw;
            On_Equipment_Layout.get_DisplayInfoAccessories += DisplayInfoAccessories;
        }

        if (drawing.Count > 0)
        {
            seen = new Dictionary<int, Vector2>(drawing);
            lastSeen = frame;
            drawing.Clear();
        }

        float offset = Offset();
        stable = Math.Abs(offset - lastOffset) < 0.01f ? stable + 1 : 0;
        lastOffset = offset;

        try
        {
            script ??= Script(self).GetEnumerator();
            if (waiting != null && !waiting()) return;
            waiting = script.MoveNext() ? script.Current : null;
            if (waiting == null) Finish(self);
        }
        catch (Exception e)
        {
            Report("frame " + frame, false, e.ToString());
            Finish(self);
        }
    }

    static Func<bool> Frames(int count)
    {
        int until = frame + count;
        return () => frame >= until;
    }

    static Func<bool> Until(Func<bool> condition, int timeout = Patience)
    {
        int until = frame + timeout;
        return () => condition() || frame >= until;
    }

    static float Offset()
    {
        Type type = typeof(InfoDisplay).Assembly.GetType("Terraria.ModLoader.Core.InfoToggleScroll")!;
        object scroll = type.GetField("Scroll", BindingFlags.NonPublic | BindingFlags.Static)!.GetValue(null)!;
        return (float)scroll.GetType().GetProperty("Offset", BindingFlags.NonPublic | BindingFlags.Instance)!.GetValue(scroll)!;
    }

    static bool Hidden(InfoDisplay display)
    {
        Type hooks = typeof(InfoDisplay).Assembly.GetType("Terraria.ModLoader.Core.InfoDisplayHooks")!;
        MethodInfo isHidden = hooks.GetMethod("IsHidden", BindingFlags.NonPublic | BindingFlags.Static)!;
        return (bool)isHidden.Invoke(null, new object[] { Main.LocalPlayer, display })!;
    }

    static InfoDisplay ModRowAt(int index, int vanilla)
    {
        Type hooks = typeof(InfoDisplay).Assembly.GetType("Terraria.ModLoader.Core.InfoDisplayHooks")!;
        IList rows = (IList)hooks.GetField("Rows", BindingFlags.NonPublic | BindingFlags.Static)!.GetValue(null)!;
        object row = rows[index - vanilla]!;
        return (InfoDisplay)row.GetType().GetProperty("Display")!.GetValue(row)!;
    }

    static string HideInfo(Player player)
    {
        var flags = player.hideInfo;
        return new string(Enumerable.Range(0, flags.Length).Select(k => flags[k] ? '1' : '0').ToArray());
    }

    static GUIAccessoryInfo Info => GUIInstance.Active.GUIAccessoryInfo;

    static GUIAccessoryInfoToggles Toggles => GUIInstance.Active.GUIAccessoryInfoToggles;

    static ItemGrid_Layout Grid => Equipment_Layout.Instance.DisplayInfoAccessories;

    static Vector2 CellSize()
    {
        var back = TextureAssets.InventoryBack7.Value;
        float scale = Toggles.InfoAccScale(0);
        return new Vector2((int)(back.Width * scale), (int)(back.Height * scale));
    }

    static bool Fresh => frame - lastSeen < 6;

    static bool DrawnAt(int index, Vector2 at) => Fresh && seen.TryGetValue(index, out Vector2 drawn) && Vector2.Distance(drawn, at) < Near;

    static string Seen() => (Fresh ? "" : "(stale) ") + string.Join(" ", seen.OrderBy(p => p.Key).Select(p => $"{p.Key}:{p.Value.X:0},{p.Value.Y:0}"));

    static string Fraction(Vector2 at) => $"{at.X / drawScreen.X:0.0000} {at.Y / drawScreen.Y:0.0000}";

    static Func<bool> Hold(Vector2 at, int ms = 160)
    {
        Log.Info($"csinfoscroll FHOLD {++commands} {Fraction(at)} {ms}");
        return Frames(1);
    }

    static Func<bool> Tap(Vector2 at)
    {
        Log.Info($"csinfoscroll FTAP {++commands} {Fraction(at)}");
        return Frames(1);
    }

    static void Swipe(Vector2 from, Vector2 to, int ms = 900) => Log.Info($"csinfoscroll FSWIPE {++commands} {Fraction(from)} {Fraction(to)} {ms}");

    static void Shot() => Log.Info($"csinfoscroll SHOT {++commands}");

    static void LogLayout(string name, ItemGrid_Layout grid)
    {
        if (grid.IsNull)
        {
            Log.Info($"csinfoscroll layout {name}: null");
            return;
        }

        Log.Info($"csinfoscroll layout {name}: horizontal={grid.Horizontal} reorder={grid.Reorder} count={grid.ItemCount} line={grid.ItemLineCount} " +
            $"spacing={grid.ExtraElementSpacing} border={grid.PickingBorder} anchor={grid.FirstAnchorControl}/{grid.FirstItemAnchor} location={grid.FirstItemLocation}");
    }

    static IEnumerable<Func<bool>> Script(Player player)
    {
        yield return Frames(30);

        kept = Enumerable.Range(46, 4).Select(k => player.inventory[k].Clone()).ToArray();
        for (int k = 46; k < 50; k++) player.inventory[k] = new Item(0);
        player.inventory[48] = new Item(ItemID.CellPhone);
        Extra = 0;

        Equipment_Layout layout = Equipment_Layout.Instance;
        LogLayout("InfoAccessories", layout.InfoAccessories);
        LogLayout("InfoAccessories_Horizontal", layout.InfoAccessories_Horizontal);

        foreach (Func<bool> step in Scenario(player, "game layout")) yield return step;

        swapLayout = true;
        foreach (Func<bool> step in Scenario(player, "other layout")) yield return step;
        swapLayout = false;

        foreach (Func<bool> step in Leftovers(player)) yield return step;
    }

    static IEnumerable<Func<bool>> OpenPanel()
    {
        Main.playerInventory = true;
        GUIInstance.Active.GUIPageIcons.OpenUI(GUIPageIcons.Category.Inventory, GUIPageIcons.Category.Equipment);
        yield return Frames(30);
        Toggles.Expanded = true;
        yield return Until(() => Fresh && seen.Count > 0, 300);
        yield return Frames(20);
    }

    static IEnumerable<Func<bool>> ClosePanel()
    {
        Toggles.Expanded = false;
        GUIInstance.Active.GUIPageIcons.Close();
        Main.playerInventory = false;
        yield return Frames(30);
    }

    static IEnumerable<Func<bool>> Settle(float before)
    {
        yield return Until(() => Math.Abs(Offset() - before) > 1f);
        yield return Until(() => stable > 30, 900);
        yield return Frames(5);
    }

    static IEnumerable<Func<bool>> Scenario(Player player, string tag)
    {
        Extra = 0;
        player.inventory[49] = new Item(0);
        foreach (Func<bool> step in OpenPanel()) yield return step;

        ItemGrid_Layout grid = Grid;
        int perLine = grid.ItemLineCount, slots = grid.ItemCount, visible = slots / perLine;
        Vector2 cell = CellSize(), half = cell / 2f;

        int vanilla = Info.numInfoAccessories;
        Report($"{tag}: the cell phone fills the panel", vanilla == slots && Fresh && seen.Count == slots, $"count={vanilla} slots={slots} drawn={Seen()} screen={drawScreen}");
        if (vanilla != slots || seen.Count != slots || !grid.Horizontal)
        {
            Report($"{tag}: scenario needs a full panel of rows", false, $"rows={grid.Horizontal}; skipping the rest of the scenario");
            foreach (Func<bool> step in ClosePanel()) yield return step;
            yield break;
        }

        Dictionary<int, Vector2> home = new(seen);
        float top = home.Values.Min(p => p.Y), bottom = home.Values.Max(p => p.Y);
        float left = home.Values.Min(p => p.X), right = home.Values.Max(p => p.X);
        float gap = (bottom - top) / (visible - 1);
        Rectangle window = new((int)left, (int)top, (int)(right - left + cell.X), (int)(bottom - top + cell.Y));
        int topRow = home.First(p => p.Value.Y == top).Key, bottomRow = home.First(p => p.Value.Y == bottom).Key;
        Vector2 upFrom = home[bottomRow] + half, upTo = home[topRow] + half;

        Func<int, int, Vector2> expected = (index, shift) => index < slots
            ? home[index] - new Vector2(0f, shift * gap)
            : new Vector2(home[(index - slots) % perLine].X, bottom + ((index - slots) / perLine + 1) * gap - shift * gap);
        Func<int, int, bool> page = (shift, total) =>
        {
            for (int index = 0; index < total; index++)
            {
                Vector2 at = expected(index, shift);
                bool shown = window.Contains(new Rectangle((int)at.X, (int)at.Y, (int)cell.X, (int)cell.Y));
                if (shown && !DrawnAt(index, at)) return false;
                if (!shown && seen.ContainsKey(index)) return false;
            }
            return Fresh && Math.Abs(Offset() - shift * gap) < 0.6f;
        };

        Log.Info($"csinfoscroll {tag}: window={window} gap={gap} cell={cell} first={home[0]} screen={drawScreen}");
        Report($"{tag}: the game's own panel draws 12 entries without scrolling", page(0, slots), Seen());
        Shot();
        yield return Frames(90);

        player.inventory[49] = new Item(ModContent.Find<ModItem>("ExampleMod/ExampleInfoAccessory").Type);
        yield return Until(() => Info.numInfoAccessories == slots + 1, 300);
        yield return Frames(20);
        InfoDisplay example = ModContent.Find<InfoDisplay>("ExampleMod/ExampleInfoDisplay");
        Report($"{tag}: the Example Mod display is the 13th entry", Info.numInfoAccessories == slots + 1 && ModRowAt(slots, vanilla) == example, $"count={Info.numInfoAccessories}");
        Report($"{tag}: with 13 entries the first 12 stay where the game draws them and the 13th waits below", page(0, slots + 1), Seen());
        Shot();
        yield return Frames(90);

        float before = Offset();
        Swipe(upFrom, upTo);
        foreach (Func<bool> step in Settle(before)) yield return step;
        Report($"{tag}: a swipe up scrolls one line and stops at the end", page(1, slots + 1), $"offset={Offset():0.0} {Seen()}");
        Report($"{tag}: the 13th entry shows up under the game's last line", DrawnAt(slots, expected(slots, 1)), $"at={expected(slots, 1)} {Seen()}");
        Shot();
        yield return Frames(90);

        Vector2 exampleAt = expected(slots, 1) + half;
        yield return Hold(exampleAt);
        yield return Until(() => Hidden(example));
        Report($"{tag}: holding the 13th entry hides the Example Mod display", Hidden(example), $"offset={Offset():0.0}");
        yield return Frames(30);
        Report($"{tag}: the tap does not move the list", Math.Abs(Offset() - gap) < 0.6f, $"offset={Offset():0.0}");
        Report($"{tag}: a hidden display stays in the panel", Info.numInfoAccessories == slots + 1 && seen.ContainsKey(slots), $"count={Info.numInfoAccessories}");
        Shot();
        yield return Frames(60);
        yield return Tap(exampleAt);
        yield return Until(() => !Hidden(example));
        Report($"{tag}: a quick tap shows it again", !Hidden(example), $"offset={Offset():0.0}");

        int vanillaIndex = Enumerable.Range(0, slots).First(index =>
        {
            Vector2 at = expected(index, 1);
            return window.Contains(new Rectangle((int)at.X, (int)at.Y, (int)cell.X, (int)cell.Y));
        });
        string flags = HideInfo(player);
        Vector2 vanillaAt = expected(vanillaIndex, 1) + half;
        yield return Hold(vanillaAt);
        yield return Until(() => HideInfo(player) != flags);
        string changed = HideInfo(player);
        int flipped = Enumerable.Range(0, flags.Length).Count(k => flags[k] != changed[k]);
        Report($"{tag}: tapping a vanilla toggle after scrolling flips one info", flipped == 1, $"index={vanillaIndex} {flags} -> {changed}");
        yield return Frames(60);
        yield return Tap(vanillaAt);
        yield return Until(() => HideInfo(player) == flags);
        Report($"{tag}: tapping it again restores it", HideInfo(player) == flags, HideInfo(player));
        yield return Frames(30);

        Extra = ExtraDisplays;
        Info.lastRebuild = -1;
        int total = slots + 1 + ExtraDisplays;
        int lines = (total - slots + perLine - 1) / perLine;
        yield return Until(() => Info.numInfoAccessories == total, 300);
        yield return Frames(20);
        Report($"{tag}: ten more displays keep the scroll where it was", Info.numInfoAccessories == total && page(1, total), $"count={Info.numInfoAccessories} {Seen()}");

        for (int swipe = 0; swipe < 3; swipe++)
        {
            before = Offset();
            Swipe(upFrom, upTo);
            foreach (Func<bool> step in Settle(before)) yield return step;
            Log.Info($"csinfoscroll {tag}: after swipe {swipe + 1} offset={Offset():0.0}");
        }

        Report($"{tag}: three swipes reach the last line and stop there", page(lines, total), $"offset={Offset():0.0} max={lines * gap:0.0} {Seen()}");
        Shot();
        yield return Frames(90);

        int target = total - 1;
        InfoDisplay targetDisplay = ModRowAt(target, vanilla);
        Vector2 targetAt = expected(target, lines) + half;
        yield return Hold(targetAt);
        yield return Until(() => Hidden(targetDisplay));
        Report($"{tag}: tapping the last entry hides the right display", Hidden(targetDisplay), targetDisplay.FullName);
        yield return Frames(60);
        yield return Tap(targetAt);
        yield return Until(() => !Hidden(targetDisplay));
        Report($"{tag}: and the next tap shows it", !Hidden(targetDisplay), targetDisplay.FullName);

        for (int swipe = 0; swipe < 2; swipe++)
        {
            before = Offset();
            Swipe(upTo, upFrom, 500);
            foreach (Func<bool> step in Settle(before)) yield return step;
        }

        Report($"{tag}: swiping down returns to the top and the overscroll springs back", page(0, total), $"offset={Offset():0.0} {Seen()}");
        Shot();
        yield return Frames(90);

        for (int swipe = 0; swipe < 2; swipe++)
        {
            before = Offset();
            Swipe(upFrom, upTo, 400);
            foreach (Func<bool> step in Settle(before)) yield return step;
        }

        Log.Info($"csinfoscroll {tag}: before shrinking offset={Offset():0.0}");
        Extra = 0;
        Info.lastRebuild = -1;
        yield return Until(() => Info.numInfoAccessories == slots + 1, 300);
        yield return Frames(10);
        yield return Until(() => stable > 30 && Fresh, 600);
        Report($"{tag}: shrinking the list while scrolled pulls it back to the new end", page(1, slots + 1), $"offset={Offset():0.0} {Seen()}");

        Toggles.Expanded = false;
        yield return Frames(60);
        Toggles.Expanded = true;
        yield return Until(() => Fresh, 300);
        yield return Frames(10);
        Report($"{tag}: closing and opening the panel starts at the top", page(0, slots + 1), $"offset={Offset():0.0} {Seen()}");

        foreach (Func<bool> step in ClosePanel()) yield return step;
    }

    static IEnumerable<Func<bool>> Leftovers(Player player)
    {
        player.inventory[48] = new Item(0);
        player.inventory[49] = new Item(0);
        Extra = 0;
        Info.lastRebuild = -1;
        yield return Frames(60);
        int baseline = Info.numInfoAccessories;

        player.inventory[49] = new Item(ModContent.Find<ModItem>("ExampleMod/ExampleInfoAccessory").Type);
        Extra = 3;
        Info.lastRebuild = -1;
        yield return Until(() => Info.numInfoAccessories == baseline + 4, 300);
        foreach (Func<bool> step in OpenPanel()) yield return step;
        int count = Info.numInfoAccessories;
        Report("a short list uses the game's own panel", count == baseline + 4 && count <= Grid.ItemCount && Fresh && seen.Count == count && Offset() == 0f, $"baseline={baseline} count={count} expanded={Toggles.Expanded} {Seen()}");
        Shot();
        yield return Frames(90);

        foreach (Func<bool> step in ClosePanel()) yield return step;
        player.inventory[48] = new Item(ItemID.CellPhone);
        Extra = ExtraDisplays;
        Info.lastRebuild = -1;
        yield return Frames(90);
        Report("the info list on the screen counts all 23 displays", Info.numInfoAccessories == 23, $"count={Info.numInfoAccessories}");
        Shot();
        yield return Frames(90);
    }

    static void Finish(Player player)
    {
        finished = true;
        script = null;
        waiting = null;
        swapLayout = false;
        Extra = 0;
        for (int k = 0; k < kept.Length; k++) player.inventory[46 + k] = kept[k];
        Log.Info($"csinfoscroll END pass={pass} fail={fail}");
    }
}
