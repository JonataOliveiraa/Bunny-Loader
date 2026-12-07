/* FNA - XNA4 Reimplementation for Desktop Platforms
 * Copyright 2009-2024 Ethan Lee and the MonoGame Team
 *
 * Released under the Microsoft Public License.
 * See LICENSE for details.
 */

/* Derived from code by the Mono.Xna Team (Copyright 2006).
 * Released under the MIT License. See monoxna.LICENSE for details.
 */

using System;

namespace Microsoft.Xna.Framework;

public partial struct Rectangle
{
    public readonly int Left => X;

    public readonly int Right => X + Width;

    public readonly int Top => Y;

    public readonly int Bottom => Y + Height;

    public readonly Point Center => new(X + (Width / 2), Y + (Height / 2));

    public Point Location
    {
        readonly get => new(X, Y);
        set
        {
            X = value.X;
            Y = value.Y;
        }
    }

    public readonly bool IsEmpty => Width == 0 && Height == 0 && X == 0 && Y == 0;

    public readonly bool Contains(int x, int y) => X <= x && x < X + Width && Y <= y && y < Y + Height;

    public readonly bool Contains(Point value) => Contains(value.X, value.Y);

    public readonly bool Contains(Rectangle value) =>
        X <= value.X && value.X + value.Width <= X + Width && Y <= value.Y && value.Y + value.Height <= Y + Height;

    public readonly bool Intersects(Rectangle rect) =>
        rect.Left < Right && Left < rect.Right && rect.Top < Bottom && Top < rect.Bottom;

    public void Offset(int offsetX, int offsetY)
    {
        X += offsetX;
        Y += offsetY;
    }

    public void Offset(Point offset) => Offset(offset.X, offset.Y);

    public void Inflate(int horizontalValue, int verticalValue)
    {
        X -= horizontalValue;
        Y -= verticalValue;
        Width += horizontalValue * 2;
        Height += verticalValue * 2;
    }

    public static Rectangle Intersect(Rectangle value1, Rectangle value2)
    {
        if (!value1.Intersects(value2)) return default;

        int right = Math.Min(value1.X + value1.Width, value2.X + value2.Width);
        int left = Math.Max(value1.X, value2.X);
        int top = Math.Max(value1.Y, value2.Y);
        int bottom = Math.Min(value1.Y + value1.Height, value2.Y + value2.Height);
        return new(left, top, right - left, bottom - top);
    }

    public static Rectangle Union(Rectangle value1, Rectangle value2)
    {
        int x = Math.Min(value1.X, value2.X);
        int y = Math.Min(value1.Y, value2.Y);
        return new(x, y, Math.Max(value1.Right, value2.Right) - x, Math.Max(value1.Bottom, value2.Bottom) - y);
    }
}
