using System;
using System.Collections.Generic;
using BunnyLoader;
using Microsoft.Xna.Framework;
using Terraria.GameContent.UI.Elements;
using Terraria.ModLoader.Core;

namespace Terraria.UI;

internal static class UIInput
{
    internal readonly record struct Touch(int Sequence, bool Left, bool Right, int X, int Y);

    internal readonly struct Saved
    {
        internal readonly bool Changed, Left, Right;
        internal readonly int X, Y;

        internal Saved(bool left, bool right, int x, int y)
        {
            Changed = true;
            Left = left;
            Right = right;
            X = x;
            Y = y;
        }
    }

    const int MaxEvents = 32;

    // Same full-screen rect the game's config menu popup registers.
    internal static readonly Microsoft.Xna.Framework.Rectangle FullScreenRegion =
        new(-4000, -4000, 12000, 12000);

    // Renewed every frame the UI draws; if renewals stop, the block lapses and controls return.
    const long BlockValidMs = 150;

    static readonly List<Touch> events = new();
    static readonly HashSet<UserInterface> drawn = new();
    static readonly List<UserInterface> registering = new();
    static readonly List<(Rectangle Rect, long Until)> regionalRects = new();
    const int MaxRegionalRects = 64;
    static bool hooked;
    static long blockUntil;
    static long slotVisibleUntil;

    internal static bool AllowInventory => Environment.TickCount64 < slotVisibleUntil;

    internal static void SlotVisible() => slotVisibleUntil = Environment.TickCount64 + BlockValidMs;
    static bool blocking;
    static bool loggedBlock;
    static bool loggedRegional;

    internal static int Sequence { get; private set; }

    internal static Touch Current { get; private set; }

    internal static Vector2 ScreenSize;

    internal static List<Touch> Events => events;

    internal static bool BlockActive => Environment.TickCount64 < blockUntil;

    internal static bool RegionalActive
    {
        get
        {
            long now = Environment.TickCount64;
            foreach ((Rectangle _, long until) in regionalRects)
                if (now < until) return true;
            return false;
        }
    }

    internal static bool InRegionalBlock(Vector2 uiPosition)
    {
        long now = Environment.TickCount64;
        foreach ((Rectangle rect, long until) in regionalRects)
        {
            if (now >= until) continue;
            if (uiPosition.X >= rect.X && uiPosition.X < rect.X + rect.Width &&
                uiPosition.Y >= rect.Y && uiPosition.Y < rect.Y + rect.Height)
                return true;
        }
        return false;
    }

    static void AddRegionalRect(Rectangle rect)
    {
        if (rect.Width <= 0 || rect.Height <= 0) return;
        long until = Environment.TickCount64 + BlockValidMs;
        for (int i = regionalRects.Count - 1; i >= 0; i--)
        {
            if (regionalRects[i].Rect == rect)
            {
                regionalRects[i] = (rect, until);
                return;
            }
            if (Environment.TickCount64 >= regionalRects[i].Until)
                regionalRects.RemoveAt(i);
        }
        if (regionalRects.Count < MaxRegionalRects)
            regionalRects.Add((rect, until));
    }

    internal static void Drawn(UserInterface ui)
    {
        if (ui == null) return;
        drawn.Add(ui);
        if (ui.CurrentState != null)
        {
            if (ui.BlockMode == TouchControlBlockMode.FullScreen)
                blockUntil = Environment.TickCount64 + BlockValidMs;
            else if (ui.BlockMode == TouchControlBlockMode.Regional)
            {
                var rects = new List<Rectangle>();
                try { ui.CollectElementRects(rects); }
                catch (Exception e) { ItemHooks.Report("TouchControls (regional rects)", e); }
                foreach (Rectangle rect in rects) AddRegionalRect(rect);
            }
        }
        EnsureHooked();
    }

    internal static void SuppressTouchControls()
    {
        blockUntil = Environment.TickCount64 + BlockValidMs;
        EnsureHooked();
    }

    internal static void SuppressTouchControlsInRegion(Rectangle region)
    {
        AddRegionalRect(region);
        EnsureHooked();
    }

    internal static void EnsureHooked()
    {
        if (hooked) return;
        hooked = true;
        ItemHooks.Once("UIInput", () =>
        {
            On_Main.DrawInterface += DrawInterface;
            On_GUIVirtualInputController.Update += VirtualControllerUpdate;
            On_GUIVirtualInputController.UpdateMovementAxis += MovementAxis;
            On_GUIVirtualInputController.UpdateFireAxis += FireAxis;
            On_GUIVirtualInputController.HandleTouchCursorDown += TouchCursorDown;
            On_GUIVirtualInputController.UpdateCursor += CursorDispatch;
            On_GUIVirtualInputController.SecondaryUpdateCursor += SecondaryCursorDispatch;
            On_GUIVirtualInputController.UpdateCursorMovement += CursorMovement;
            On_GUIVirtualInputController.FilterFireAxis += FilterFire;
            On_GUIVirtualInputController.UpdateCursorButtonControl += ButtonControl;
            On_GUIVirtualInputController.UpdateCursorSecondaryButtonControl += SecondaryButtonControl;
            On_GUIVirtualInputController.UpdateCursorGroupControl += GroupControl;
            On_GUIVirtualInputController.UpdateExpandedCursorGroupControl += ExpandedGroupControl;
        });
    }

    // Buttons come from the virtual controller, not GUI regions: a region alone never stops them.
    // Zero axes/drop presses, but let the rest run so the UI cursor and close button work.
    static void MovementAxis(On_GUIVirtualInputController.orig_UpdateMovementAxis orig, GUIVirtualInputController self, Vector2 rawAxis) =>
        orig(self, BlockActive ? Vector2.Zero : rawAxis);

    static void FireAxis(On_GUIVirtualInputController.orig_UpdateFireAxis orig, GUIVirtualInputController self, Vector2 rawAxis) =>
        orig(self, BlockActive ? Vector2.Zero : rawAxis);

    static void TouchCursorDown(On_GUIVirtualInputController.orig_HandleTouchCursorDown orig, GUIVirtualInputController self, int slot, Vector2 cursorUIPosition, Cursor cursor)
    {
        if (!BlockActive && !InRegionalBlock(cursorUIPosition)) orig(self, slot, cursorUIPosition, cursor);
    }

    // Drop the whole dispatch on the panel; cursors outside dispatch normally.
    static bool CursorOnRegionalPanel(Cursor cursor)
    {
        if (!RegionalActive || cursor.IsNull) return false;
        try { return InRegionalBlock(XNAUnityRunner.AdjustRealScreenForUI(cursor.Position)); }
        catch (Exception e) { ItemHooks.Report("TouchControls (regional cursor)", e); return false; }
    }

    // Aim/inventory dispatch per cursor before any cleanup could run: drop it at the source.
    // UI click reads Main.mouseLeft, not this dispatch, so the close button stays clickable.
    static void CursorDispatch(On_GUIVirtualInputController.orig_UpdateCursor orig, GUIVirtualInputController self, Cursor cursor)
    {
        // Visible UIItemSlot: dispatch runs for the inventory button; ButtonControl filters the rest.
        if ((!BlockActive || AllowInventory) && !CursorOnRegionalPanel(cursor)) orig(self, cursor);
    }

    static void SecondaryCursorDispatch(On_GUIVirtualInputController.orig_SecondaryUpdateCursor orig, GUIVirtualInputController self, Cursor cursor)
    {
        if ((!BlockActive || AllowInventory) && !CursorOnRegionalPanel(cursor)) orig(self, cursor);
    }

    static bool ButtonAllowed(VirtualControlsHardwareConfigurationMapping_Layout.ContolType action, Vector2 cursorUIPosition) =>
        !InRegionalBlock(cursorUIPosition) &&
        (!BlockActive || (AllowInventory &&
            action == VirtualControlsHardwareConfigurationMapping_Layout.ContolType.InventoryToggle));

    static void ButtonControl(On_GUIVirtualInputController.orig_UpdateCursorButtonControl orig, GUIVirtualInputController self, Vector2 cursorUIPosition, Cursor cursor, int slot, VirtualControlsHardwareConfigurationMapping_Layout.ContolType action, VirtualControlsHardwareConfigurationMapping_Layout slotConfig, bool expanded, ref float expandedSize)
    {
        if (ButtonAllowed(action, cursorUIPosition)) orig(self, cursorUIPosition, cursor, slot, action, slotConfig, expanded, ref expandedSize);
    }

    static void SecondaryButtonControl(On_GUIVirtualInputController.orig_UpdateCursorSecondaryButtonControl orig, GUIVirtualInputController self, Vector2 cursorUIPosition, Cursor cursor, int slot, VirtualControlsHardwareConfigurationMapping_Layout.ContolType action, VirtualControlsHardwareConfigurationMapping_Layout slotConfig, bool expanded, ref float expandedSize)
    {
        if (ButtonAllowed(action, cursorUIPosition)) orig(self, cursorUIPosition, cursor, slot, action, slotConfig, expanded, ref expandedSize);
    }

    static void GroupControl(On_GUIVirtualInputController.orig_UpdateCursorGroupControl orig, GUIVirtualInputController self, Vector2 cursorUIPosition, Cursor cursor, int slot, VirtualControlsBinding_Layout binding, VirtualControlsHardwareConfigurationMapping_Layout slotConfig, bool expanded, ref float expandedSize)
    {
        if (!BlockActive && !InRegionalBlock(cursorUIPosition)) orig(self, cursorUIPosition, cursor, slot, binding, slotConfig, expanded, ref expandedSize);
    }

    static void ExpandedGroupControl(On_GUIVirtualInputController.orig_UpdateExpandedCursorGroupControl orig, GUIVirtualInputController self, Vector2 cursorUIPosition, Cursor cursor, int slot, VirtualControlsBinding_Layout binding, VirtualControlsHardwareConfigurationMapping_Layout slotConfig, bool expanded, ref float expandedSize)
    {
        if (!BlockActive && !InRegionalBlock(cursorUIPosition)) orig(self, cursorUIPosition, cursor, slot, binding, slotConfig, expanded, ref expandedSize);
    }

    static void CursorMovement(On_GUIVirtualInputController.orig_UpdateCursorMovement orig, GUIVirtualInputController self)
    {
        if (!BlockActive) orig(self);
    }

    static Vector2 FilterFire(On_GUIVirtualInputController.orig_FilterFireAxis orig, GUIVirtualInputController self, Vector2 fireAxis) =>
        BlockActive ? Vector2.Zero : orig(self, fireAxis);

    static void VirtualControllerUpdate(On_GUIVirtualInputController.orig_Update orig, GUIVirtualInputController self, float elapsedTime)
    {
        bool inventoryBefore = Main.playerInventory;
        orig(self, elapsedTime);
        if (!BlockActive)
        {
            blocking = false;
            // Clicking the panel must not use the held item.
            try
            {
                if (RegionalActive && InRegionalBlock(new Vector2(Main.mouseX, Main.mouseY)))
                {
                    Player local = Main.LocalPlayer;
                    if (!local.IsNull) local.mouseInterface = true;
                    if (!loggedRegional)
                    {
                        loggedRegional = true;
                        Log.Info("touch controls: regional block by mod UI (only touches on the panel)");
                    }
                }
            }
            catch (Exception e) { ItemHooks.Report("TouchControls (regional)", e); }
            return;
        }
        try
        {
            // Revert an inventory toggle applied inside orig; scrub sustained fire.
            if (!AllowInventory) Main.playerInventory = inventoryBefore;
            Player local = Main.LocalPlayer;
            if (!local.IsNull) local.mouseInterface = true;
            if (!self.IsNull)
            {
                self.InvalidateAllTouches();
                ClearPressed(self.Pressed);
                ClearPressed(self.WasPressed);
                self.fireAxis = Vector2.Zero;
                self.lastFireAxisRaw = Vector2.Zero;
                self.grappleAxis = Vector2.Zero;
                self.fireAxisActive = self.fireAxisFiring = self.fireButtonFiring = false;
                self.wasFireAxisActive = self.wasFireButtonFiring = false;
                self.grappleAxisActive = self.grappleAxisPressed = self.grappleFired = false;
                self.UseButtonPressed = self.InventoryToggle = self.anyActive = false;
                self.pulseLeft = self.pulseRight = false;
                self.pulseLeftTime = self.pulseRightTime = 0;
            }
        }
        catch (Exception e) { ItemHooks.Report("TouchControls (block)", e); }
        if (!blocking && !loggedBlock)
        {
            loggedBlock = true;
            Log.Info("touch controls: blocked by mod UI (BlockGameTouchControls)");
        }
        blocking = true;
    }

    static void ClearPressed(BunnyLoader.Interop.GameArray<bool> pressed)
    {
        if (pressed.IsNull) return;
        for (int i = 0; i < pressed.Length; i++) pressed[i] = false;
    }

    internal static Saved Push(Touch touch)
    {
        bool left = Main.mouseLeft, right = Main.mouseRight;
        int x = Main.mouseX, y = Main.mouseY;
        if (left == touch.Left && right == touch.Right && x == touch.X && y == touch.Y) return default;
        Main.mouseLeft = touch.Left;
        Main.mouseRight = touch.Right;
        Main.mouseX = touch.X;
        Main.mouseY = touch.Y;
        return new Saved(left, right, x, y);
    }

    internal static void Pop(in Saved saved)
    {
        if (!saved.Changed) return;
        Main.mouseLeft = saved.Left;
        Main.mouseRight = saved.Right;
        Main.mouseX = saved.X;
        Main.mouseY = saved.Y;
    }

    static void DrawInterface(On_Main.orig_DrawInterface orig, Main self, GameTime gameTime)
    {
        try { CaptureTouch(); }
        catch (Exception e) { ItemHooks.Report("UserInterface (touch)", e); }
        // Drops resolve BEFORE the native draw, which returns outside-slot drops to origin;
        // in Update it ran a frame late, after the item was already back.
        UIItemSlot.ProcessBeforeNativeInterface();
        try { orig(self, gameTime); }
        finally
        {
            // Leftover in hand returns to the mod slot; finally, so a throwing draw can't stick it.
            UIItemSlot.ProcessAfterNativeInterface();
        }
        // Register regions AFTER the game draw, like the config popup: before orig, the draw clears them.
        try { RegisterRegions(); }
        catch (Exception e) { ItemHooks.Report("UserInterface (touch regions)", e); }
    }

    static void CaptureTouch()
    {
        bool left = Main.mouseLeft, right = Main.mouseRight;
        if (left != Current.Left || right != Current.Right)
        {
            events.Add(new Touch(++Sequence, left, right, Main.mouseX, Main.mouseY));
            if (events.Count > MaxEvents) events.RemoveAt(0);
        }
        Current = new Touch(Sequence, left, right, Main.mouseX, Main.mouseY);
    }

    static void RegisterRegions()
    {
        if (BlockActive || RegionalActive)
        {
            try
            {
                GUIInputRegionManager manager = GUIInputRegionManager.Instance;
                if (!manager.IsNull)
                {
                    if (BlockActive) manager.RegisterInputRegion(FullScreenRegion);
                    else
                    {
                        long now = Environment.TickCount64;
                        foreach ((Rectangle rect, long until) in regionalRects)
                            if (now < until) manager.RegisterInputRegion(rect);
                    }
                }
            }
            catch (Exception e) { ItemHooks.Report("TouchControls (region)", e); }
        }
        if (drawn.Count == 0) return;
        registering.AddRange(drawn);
        drawn.Clear();
        try
        {
            foreach (UserInterface ui in registering)
            {
                try { ui.RegisterRegions(); }
                catch (Exception e) { ItemHooks.Report("UserInterface (touch regions)", e); }
            }
        }
        finally { registering.Clear(); }
    }
}
