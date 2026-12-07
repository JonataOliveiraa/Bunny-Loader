using System;
using Microsoft.Xna.Framework;

namespace Terraria.ModLoader.Core;

internal sealed class TouchScroll
{
    const float DragThreshold = 10f;
    const float Dampen = 0.92f;
    const float Elastic = 0.25f;
    const float Overscroll = 0.4f;

    float glide, dragStart, offsetAtStart, lastPointer, velocity;
    bool wasDown, dragging, moved;
    int pressedItem = -1;

    internal float Offset { get; private set; }

    internal bool Pressed { get; private set; }

    internal bool Dragging => dragging && moved;

    internal bool Moved => moved;

    internal void Reset()
    {
        Offset = 0f;
        glide = 0f;
        dragging = false;
        pressedItem = -1;
    }

    internal void Touch(int item)
    {
        if (Pressed && dragging && pressedItem < 0) pressedItem = item;
    }

    internal int Update(Rectangle window, float max, float pointer)
    {
        bool down = Main.mouseLeft;
        Pressed = down && !wasDown;
        int tapped = -1;

        if (Pressed)
        {
            dragging = window.Contains(Main.mouseX, Main.mouseY);
            moved = false;
            dragStart = pointer;
            lastPointer = pointer;
            offsetAtStart = Offset;
            velocity = 0f;
            pressedItem = -1;
            if (dragging) glide = 0f;
        }
        else if (down && dragging)
        {
            float delta = pointer - dragStart;
            if (!moved && Math.Abs(delta) > DragThreshold)
            {
                moved = true;
                dragStart = pointer;
                offsetAtStart = Offset;
                delta = 0f;
            }

            if (moved)
            {
                float target = offsetAtStart - delta;
                if (target < 0f) target *= Overscroll;
                else if (target > max) target = max + (target - max) * Overscroll;
                Offset = target;
                velocity = velocity * 0.5f + (lastPointer - pointer) * 0.5f;
            }

            lastPointer = pointer;
        }
        else if (!down && wasDown)
        {
            if (dragging && moved) glide = velocity;
            else if (dragging && pressedItem >= 0) tapped = pressedItem;
            dragging = false;
            pressedItem = -1;
        }

        if (!down || !dragging) Glide(max);
        wasDown = down;
        return tapped;
    }

    void Glide(float max)
    {
        Offset += glide;
        glide *= Dampen;
        float edge = Math.Clamp(Offset, 0f, Math.Max(0f, max));
        if (Offset != edge)
        {
            glide *= 0.5f;
            Offset += (edge - Offset) * Elastic;
            if (Math.Abs(Offset - edge) < 0.5f) Offset = edge;
        }

        if (Math.Abs(glide) < 0.05f) glide = 0f;
    }
}
