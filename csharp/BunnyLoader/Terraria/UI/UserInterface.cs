using System;
using System.Collections.Generic;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Terraria.GameContent.UI.Elements;
using Terraria.ModLoader.Core;

namespace Terraria.UI;

public class UserInterface
{
    const long DoubleClickMs = 500;
    const long StateChangeClickDisableMs = 200;
    const int MaxHistorySize = 32;
    const int HistoryPruneSize = 4;

    sealed class PointerCache
    {
        public long LastTimeDown;
        public bool WasDown;
        public UIElement? LastDown;
        public UIElement? LastClicked;
        public required Action<UIElement, UIMouseEvent> MouseDown;
        public required Action<UIElement, UIMouseEvent> MouseUp;
        public required Action<UIElement, UIMouseEvent> Click;
        public required Action<UIElement, UIMouseEvent> DoubleClick;

        public void Clear()
        {
            LastClicked = null;
            LastDown = null;
            LastTimeDown = 0;
        }
    }

    public static UserInterface ActiveInstance = new();

    readonly List<UIState> history = new();
    readonly PointerCache leftMouse = new()
    {
        MouseDown = (e, evt) => e.LeftMouseDown(evt),
        MouseUp = (e, evt) => e.LeftMouseUp(evt),
        Click = (e, evt) => e.LeftClick(evt),
        DoubleClick = (e, evt) => e.LeftDoubleClick(evt),
    };
    readonly PointerCache rightMouse = new()
    {
        MouseDown = (e, evt) => e.RightMouseDown(evt),
        MouseUp = (e, evt) => e.RightMouseUp(evt),
        Click = (e, evt) => e.RightClick(evt),
        DoubleClick = (e, evt) => e.RightDoubleClick(evt),
    };

    public Vector2 MousePosition;
    public bool IsVisible;

    /// <summary>
    /// Opt-in: while true and a state is open, the game's touch controls
    /// (move/aim/jump buttons and touches behind this UI) are blocked, so
    /// touches only reach this interface. The block is renewed every frame
    /// this UI draws and lapses by itself when the state closes, the UI
    /// stops drawing, or the mod is disabled, so controls can never stay
    /// blocked. Default false keeps the previous behavior.
    /// Equivalent to <see cref="BlockMode"/> = FullScreen; use
    /// <see cref="TouchControlBlockMode.Regional"/> for a panel that only
    /// blocks touches landing on itself.
    /// </summary>
    public bool BlockGameTouchControls
    {
        get => BlockMode == TouchControlBlockMode.FullScreen;
        set => BlockMode = value ? TouchControlBlockMode.FullScreen : TouchControlBlockMode.None;
    }

    /// <summary>
    /// How this UI blocks the game's touch controls while a state is
    /// open. Regional blocks only touches on this UI's elements, so
    /// controls outside the window keep working (side panels). Renewed
    /// every frame this UI draws; lapses by itself on close/error/disable.
    /// </summary>
    public TouchControlBlockMode BlockMode { get; set; }
    UIElement? lastElementHover;
    long clickDisabledUntil;
    bool isStateDirty;
    UIState? currentState;
    int seenInput = UIInput.Sequence;
    Vector2 sizeAtRecalculate;

    public UserInterface() => ActiveInstance = this;

    public UIState? CurrentState => currentState;

    public void ClearPointers()
    {
        leftMouse.Clear();
        rightMouse.Clear();
    }

    public bool MouseCaptured() => (leftMouse.WasDown && leftMouse.LastDown != null) || (rightMouse.WasDown && rightMouse.LastDown != null);

    public void ResetLasts()
    {
        lastElementHover?.MouseOut(new UIMouseEvent(lastElementHover, MousePosition));
        ClearPointers();
        lastElementHover = null;
    }

    public void EscapeElements() => ResetLasts();

    public void Use()
    {
        if (ActiveInstance == this) return;
        ActiveInstance = this;
        Recalculate();
    }

    void ResetState()
    {
        if (!Main.dedServ)
        {
            ReadMouse(UIInput.Current);
            leftMouse.WasDown = UIInput.Current.Left;
            rightMouse.WasDown = UIInput.Current.Right;
            lastElementHover?.MouseOut(new UIMouseEvent(lastElementHover, MousePosition));
        }
        ClearPointers();
        lastElementHover = null;
        clickDisabledUntil = Math.Max(clickDisabledUntil, Environment.TickCount64 + StateChangeClickDisableMs);
    }

    void ReadMouse(UIInput.Touch touch) => MousePosition = new Vector2(touch.X, touch.Y);

    public void Update(GameTime time)
    {
        if (currentState == null)
        {
            seenInput = UIInput.Sequence;
            return;
        }
        int seen = seenInput;
        List<UIInput.Touch> events = UIInput.Events;
        for (int i = 0; i < events.Count; i++)
        {
            UIInput.Touch touch = events[i];
            if (touch.Sequence <= seen) continue;
            UIInput.Saved saved = UIInput.Push(touch);
            try { Pointer(touch); }
            finally { UIInput.Pop(saved); }
        }
        seenInput = UIInput.Sequence;
        UIInput.Touch current = UIInput.Current;
        UIInput.Saved state = UIInput.Push(current);
        try
        {
            Pointer(current);
            currentState?.Update(time);
        }
        finally { UIInput.Pop(state); }
    }

    void Pointer(UIInput.Touch touch)
    {
        UIState? state = currentState;
        if (state == null) return;
        ReadMouse(touch);
        bool touching = touch.Left || leftMouse.WasDown;
        UIElement? hover = touching ? state.GetElementAt(MousePosition) : null;
        if (hover != lastElementHover)
        {
            lastElementHover?.MouseOut(new UIMouseEvent(lastElementHover, MousePosition));
            hover?.MouseOver(new UIMouseEvent(hover, MousePosition));
            lastElementHover = hover;
        }
        if (Environment.TickCount64 < clickDisabledUntil) return;
        HandleClick(leftMouse, touch.Left, hover);
        HandleClick(rightMouse, touch.Right, hover);
    }

    void HandleClick(PointerCache cache, bool isDown, UIElement? element)
    {
        long now = Environment.TickCount64;
        if (isDown && !cache.WasDown && element != null)
        {
            cache.LastDown = element;
            cache.MouseDown(element, new UIMouseEvent(element, MousePosition));
            if (cache.LastClicked == element && now - cache.LastTimeDown < DoubleClickMs)
            {
                cache.DoubleClick(element, new UIMouseEvent(element, MousePosition));
                cache.LastClicked = null;
            }
            cache.LastTimeDown = now;
        }
        else if (!isDown && cache.WasDown && cache.LastDown != null)
        {
            UIElement down = cache.LastDown;
            if (down.ContainsPoint(MousePosition) && !InDraggedList(down))
            {
                cache.Click(down, new UIMouseEvent(down, MousePosition));
                cache.LastClicked = down;
            }
            cache.MouseUp(down, new UIMouseEvent(down, MousePosition));
            cache.LastDown = null;
        }
        cache.WasDown = isDown;
    }

    static bool InDraggedList(UIElement element)
    {
        for (UIElement? e = element; e != null; e = e.Parent)
            if (e is UIList { IsDragging: true }) return true;
        return false;
    }

    public void Draw(SpriteBatch spriteBatch, GameTime time)
    {
        Use();
        if (currentState == null) return;
        UIInput.ScreenSize = new Vector2(Main.screenWidth, Main.screenHeight);
        if (isStateDirty || sizeAtRecalculate != UIInput.ScreenSize)
        {
            currentState.Recalculate();
            sizeAtRecalculate = UIInput.ScreenSize;
            isStateDirty = false;
        }
        UIInput.Drawn(this);
        currentState.Draw(spriteBatch);
    }

    // Rects this UI occupies on screen (its top-level elements), in UI
    // coordinates. Regional blocking and input regions share them.
    internal void CollectElementRects(List<Rectangle> rects)
    {
        if (currentState == null) return;
        foreach (UIElement element in currentState.Children)
        {
            if (element.IgnoresMouseInteraction) continue;
            CalculatedStyle d = element.GetDimensions();
            if (!float.IsFinite(d.X) || !float.IsFinite(d.Y) ||
                !float.IsFinite(d.Width) || !float.IsFinite(d.Height) ||
                d.Width <= 0 || d.Height <= 0) continue;
            rects.Add(new Rectangle((int)d.X, (int)d.Y, (int)Math.Ceiling(d.Width), (int)Math.Ceiling(d.Height)));
        }
    }

    internal void RegisterRegions()
    {
        if (currentState == null) return;
        GUIInputRegionManager manager = GUIInputRegionManager.Instance;
        if (manager.IsNull) return;
        if (BlockMode == TouchControlBlockMode.FullScreen)
        {
            manager.RegisterInputRegion(UIInput.FullScreenRegion);
            return;
        }
        var rects = new List<Rectangle>();
        CollectElementRects(rects);
        foreach (Rectangle rect in rects) manager.RegisterInputRegion(rect);
    }

    public void SetState(UIState? state)
    {
        if (state == currentState) return;
        if (state != null) AddToHistory(state);
        if (currentState != null)
        {
            lastElementHover?.MouseOut(new UIMouseEvent(lastElementHover, MousePosition));
            currentState.Deactivate();
        }
        currentState = state;
        ResetState();
        if (state != null)
        {
            isStateDirty = true;
            state.Activate();
            state.Recalculate();
        }
        IsVisible = currentState != null;
    }

    public void GoBack()
    {
        if (history.Count < 2) return;
        UIState state = history[^2];
        history.RemoveRange(history.Count - 2, 2);
        SetState(state);
    }

    void AddToHistory(UIState state)
    {
        history.Add(state);
        if (history.Count > MaxHistorySize) history.RemoveRange(0, HistoryPruneSize);
    }

    public void Recalculate() => currentState?.Recalculate();

    public CalculatedStyle GetDimensions()
    {
        Vector2 size = UIInput.ScreenSize;
        if (size.X <= 0)
        {
            try { size = new Vector2(Main.screenWidth, Main.screenHeight); }
            catch (Exception) { size = Vector2.Zero; }
        }
        return new CalculatedStyle(0f, 0f, size.X, size.Y);
    }

    internal void RefreshState()
    {
        currentState?.Deactivate();
        ResetState();
        currentState?.Activate();
        currentState?.Recalculate();
    }

    public bool IsElementUnderMouse() => IsVisible && lastElementHover != null && lastElementHover is not UIState;
}
