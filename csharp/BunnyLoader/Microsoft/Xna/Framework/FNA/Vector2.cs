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

public partial struct Vector2
{
    public static Vector2 Add(Vector2 value1, Vector2 value2) => new(value1.X + value2.X, value1.Y + value2.Y);

    public static Vector2 Subtract(Vector2 value1, Vector2 value2) => new(value1.X - value2.X, value1.Y - value2.Y);

    public static Vector2 Multiply(Vector2 value1, Vector2 value2) => new(value1.X * value2.X, value1.Y * value2.Y);

    public static Vector2 Multiply(Vector2 value1, float scaleFactor) => new(value1.X * scaleFactor, value1.Y * scaleFactor);

    public static Vector2 Divide(Vector2 value1, Vector2 value2) => new(value1.X / value2.X, value1.Y / value2.Y);

    public static Vector2 Divide(Vector2 value1, float divider)
    {
        float factor = 1f / divider;
        return new(value1.X * factor, value1.Y * factor);
    }

    public static Vector2 Negate(Vector2 value) => new(-value.X, -value.Y);

    public static float Dot(Vector2 value1, Vector2 value2) => (value1.X * value2.X) + (value1.Y * value2.Y);

    public static float Distance(Vector2 value1, Vector2 value2) => FnaMathCore.Vector2Distance(value1, value2);

    public static float DistanceSquared(Vector2 value1, Vector2 value2) => FnaMathCore.Vector2DistanceSquared(value1, value2);

    public readonly float Length() => MathF.Sqrt((X * X) + (Y * Y));

    public readonly float LengthSquared() => (X * X) + (Y * Y);

    public void Normalize() => this = FnaMathCore.Vector2Normalize(this);

    public static Vector2 Normalize(Vector2 value) => FnaMathCore.Vector2Normalize(value);

    public static Vector2 Lerp(Vector2 value1, Vector2 value2, float amount) => FnaMathCore.Vector2Lerp(value1, value2, amount);

    public static Vector2 SmoothStep(Vector2 value1, Vector2 value2, float amount) => FnaMathCore.Vector2SmoothStep(value1, value2, amount);

    public static Vector2 Barycentric(Vector2 value1, Vector2 value2, Vector2 value3, float amount1, float amount2) =>
        FnaMathCore.Vector2Barycentric(value1, value2, value3, amount1, amount2);

    public static Vector2 Clamp(Vector2 value1, Vector2 min, Vector2 max) => FnaMathCore.Vector2Clamp(value1, min, max);

    public static Vector2 Max(Vector2 value1, Vector2 value2) => FnaMathCore.Vector2Max(value1, value2);

    public static Vector2 Min(Vector2 value1, Vector2 value2) => FnaMathCore.Vector2Min(value1, value2);

    public static Vector2 Reflect(Vector2 vector, Vector2 normal) => FnaMathCore.Vector2Reflect(vector, normal);

    public static Vector2 Transform(Vector2 position, Matrix matrix) => FnaMathCore.Vector2Transform(position, matrix);

    public static Vector2 Transform(Vector2 value, Quaternion rotation) => FnaMathCore.Vector2Transform(value, rotation);

    public static Vector2 TransformNormal(Vector2 normal, Matrix matrix) => FnaMathCore.Vector2TransformNormal(normal, matrix);
}
