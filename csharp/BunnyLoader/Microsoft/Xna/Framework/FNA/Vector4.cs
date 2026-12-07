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

public partial struct Vector4
{
    public static Vector4 Add(Vector4 value1, Vector4 value2) =>
        new(value1.X + value2.X, value1.Y + value2.Y, value1.Z + value2.Z, value1.W + value2.W);

    public static Vector4 Subtract(Vector4 value1, Vector4 value2) =>
        new(value1.X - value2.X, value1.Y - value2.Y, value1.Z - value2.Z, value1.W - value2.W);

    public static Vector4 Multiply(Vector4 value1, Vector4 value2) =>
        new(value1.X * value2.X, value1.Y * value2.Y, value1.Z * value2.Z, value1.W * value2.W);

    public static Vector4 Multiply(Vector4 value1, float scaleFactor) =>
        new(value1.X * scaleFactor, value1.Y * scaleFactor, value1.Z * scaleFactor, value1.W * scaleFactor);

    public static Vector4 Divide(Vector4 value1, Vector4 value2) =>
        new(value1.X / value2.X, value1.Y / value2.Y, value1.Z / value2.Z, value1.W / value2.W);

    public static Vector4 Divide(Vector4 value1, float divider)
    {
        float factor = 1f / divider;
        return new(value1.X * factor, value1.Y * factor, value1.Z * factor, value1.W * factor);
    }

    public static Vector4 Negate(Vector4 value) => new(-value.X, -value.Y, -value.Z, -value.W);

    public static float Dot(Vector4 vector1, Vector4 vector2) => FnaMathCore.Vector4Dot(vector1, vector2);

    public static float Distance(Vector4 value1, Vector4 value2) => FnaMathCore.Vector4Distance(value1, value2);

    public static float DistanceSquared(Vector4 value1, Vector4 value2) => FnaMathCore.Vector4DistanceSquared(value1, value2);

    public readonly float Length() => MathF.Sqrt((X * X) + (Y * Y) + (Z * Z) + (W * W));

    public readonly float LengthSquared() => (X * X) + (Y * Y) + (Z * Z) + (W * W);

    public void Normalize() => this = FnaMathCore.Vector4Normalize(this);

    public static Vector4 Normalize(Vector4 vector) => FnaMathCore.Vector4Normalize(vector);

    public static Vector4 Max(Vector4 value1, Vector4 value2) => FnaMathCore.Vector4Max(value1, value2);

    public static Vector4 Min(Vector4 value1, Vector4 value2) => FnaMathCore.Vector4Min(value1, value2);

    public static Vector4 Transform(Vector2 position, Matrix matrix) => FnaMathCore.Vector4Transform(position, matrix);

    public static Vector4 Transform(Vector3 position, Matrix matrix) => FnaMathCore.Vector4Transform(position, matrix);

    public static Vector4 Transform(Vector4 vector, Matrix matrix) => FnaMathCore.Vector4Transform(vector, matrix);

    public static Vector4 Transform(Vector2 value, Quaternion rotation) => FnaMathCore.Vector4Transform(value, rotation);

    public static Vector4 Transform(Vector3 value, Quaternion rotation) => FnaMathCore.Vector4Transform(value, rotation);

    public static Vector4 Transform(Vector4 value, Quaternion rotation) => FnaMathCore.Vector4Transform(value, rotation);
}
