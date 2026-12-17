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

    // Full-screen input region: the game's own way to keep touches away from
    // its touch controls (same rect the config menu popup registers).
    internal static readonly Microsoft.Xna.Framework.Rectangle FullScreenRegion =
        new(-4000, -4000, 12000, 12000);

    // A block request stays valid only briefly; it is renewed every frame
    // the UI draws (or every frame the mod calls SuppressGameControlsThisFrame).
    // If renewals stop for any reason (UI closed, mod error, mod disabled),
    // the block lapses by itself and the controls come back.
    const long BlockValidMs = 150;

    static readonly List<Touch> events = new();
    static readonly HashSet<UserInterface> drawn = new();
    static readonly List<UserInterface> registering = new();
    static bool hooked;
    static long blockUntil;
    static bool blocking;
    static bool loggedBlock;

    internal static int Sequence { get; private set; }

    internal static Touch Current { get; private set; }

    internal static Vector2 ScreenSize;

    internal static List<Touch> Events => events;

    internal static bool BlockActive => Environment.TickCount64 < blockUntil;

    internal static void Drawn(UserInterface ui)
    {
        drawn.Add(ui);
        if (ui.BlockGameTouchControls && ui.CurrentState != null)
            blockUntil = Environment.TickCount64 + BlockValidMs;
        EnsureHooked();
    }

    internal static void SuppressTouchControls()
    {
        blockUntil = Environment.TickCount64 + BlockValidMs;
        EnsureHooked();
    }

    static void EnsureHooked()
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
        });
    }

    // The native move/aim/jump buttons are driven by the virtual input
    // controller, not by GUI input regions: a full-screen region alone
    // never stopped them: touches kept working with the UI open. While a block is active, zero both axes, drop button
    // presses and invalidate in-flight touches, but let the rest of the
    // controller update run so the UI cursor/mouse keeps working and the
    // close button stays clickable.
    static void MovementAxis(On_GUIVirtualInputController.orig_UpdateMovementAxis orig, GUIVirtualInputController self, Vector2 rawAxis) =>
        orig(self, BlockActive ? Vector2.Zero : rawAxis);

    static void FireAxis(On_GUIVirtualInputController.orig_UpdateFireAxis orig, GUIVirtualInputController self, Vector2 rawAxis) =>
        orig(self, BlockActive ? Vector2.Zero : rawAxis);

    static void TouchCursorDown(On_GUIVirtualInputController.orig_HandleTouchCursorDown orig, GUIVirtualInputController self, int slot, Vector2 cursorUIPosition, Cursor cursor)
    {
        if (!BlockActive) orig(self, slot, cursorUIPosition, cursor);
    }

    static void VirtualControllerUpdate(On_GUIVirtualInputController.orig_Update orig, GUIVirtualInputController self, float elapsedTime)
    {
        orig(self, elapsedTime);
        if (!BlockActive)
        {
            blocking = false;
            return;
        }
        try
        {
            if (!self.IsNull)
            {
                self.InvalidateAllTouches();
                ClearPressed(self.Pressed);
                ClearPressed(self.WasPressed);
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
        orig(self, gameTime);
        // Regions must be registered AFTER the game's interface draw, like
        // the config menu popup does during its own draw: registering before
        // orig let the game's draw clear them before the next update ever
        // consulted them, so the full-screen region never took effect.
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
        if (BlockActive)
        {
            try
            {
                GUIInputRegionManager manager = GUIInputRegionManager.Instance;
                if (!manager.IsNull) manager.RegisterInputRegion(FullScreenRegion);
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
