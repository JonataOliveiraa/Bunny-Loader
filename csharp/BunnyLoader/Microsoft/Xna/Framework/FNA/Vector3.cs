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

public partial struct Vector3
{
    public static Vector3 Add(Vector3 value1, Vector3 value2) => new(value1.X + value2.X, value1.Y + value2.Y, value1.Z + value2.Z);

    public static Vector3 Subtract(Vector3 value1, Vector3 value2) => new(value1.X - value2.X, value1.Y - value2.Y, value1.Z - value2.Z);

    public static Vector3 Multiply(Vector3 value1, Vector3 value2) => new(value1.X * value2.X, value1.Y * value2.Y, value1.Z * value2.Z);

    public static Vector3 Multiply(Vector3 value1, float scaleFactor) => new(value1.X * scaleFactor, value1.Y * scaleFactor, value1.Z * scaleFactor);

    public static Vector3 Divide(Vector3 value1, Vector3 value2) => new(value1.X / value2.X, value1.Y / value2.Y, value1.Z / value2.Z);

    public static Vector3 Divide(Vector3 value1, float value2)
    {
        float factor = 1f / value2;
        return new(value1.X * factor, value1.Y * factor, value1.Z * factor);
    }

    public static Vector3 Negate(Vector3 value) => new(-value.X, -value.Y, -value.Z);

    public static float Dot(Vector3 vector1, Vector3 vector2) => (vector1.X * vector2.X) + (vector1.Y * vector2.Y) + (vector1.Z * vector2.Z);

    public static Vector3 Cross(Vector3 vector1, Vector3 vector2) => FnaMathCore.Vector3Cross(vector1, vector2);

    public static float Distance(Vector3 value1, Vector3 value2) => FnaMathCore.Vector3Distance(value1, value2);

    public static float DistanceSquared(Vector3 value1, Vector3 value2) => FnaMathCore.Vector3DistanceSquared(value1, value2);

    public readonly float Length() => MathF.Sqrt((X * X) + (Y * Y) + (Z * Z));

    public readonly float LengthSquared() => (X * X) + (Y * Y) + (Z * Z);

    public void Normalize() => this = FnaMathCore.Vector3Normalize(this);

    public static Vector3 Normalize(Vector3 value) => FnaMathCore.Vector3Normalize(value);

    public static Vector3 Lerp(Vector3 value1, Vector3 value2, float amount) => FnaMathCore.Vector3Lerp(value1, value2, amount);

    public static Vector3 SmoothStep(Vector3 value1, Vector3 value2, float amount) => FnaMathCore.Vector3SmoothStep(value1, value2, amount);

    public static Vector3 Max(Vector3 value1, Vector3 value2) => FnaMathCore.Vector3Max(value1, value2);

    public static Vector3 Min(Vector3 value1, Vector3 value2) => FnaMathCore.Vector3Min(value1, value2);

    public static Vector3 Reflect(Vector3 vector, Vector3 normal) => FnaMathCore.Vector3Reflect(vector, normal);

    public static Vector3 Transform(Vector3 position, Matrix matrix) => FnaMathCore.Vector3Transform(position, matrix);

    public static Vector3 Transform(Vector3 value, Quaternion rotation) => FnaMathCore.Vector3Transform(value, rotation);

    public static Vector3 TransformNormal(Vector3 normal, Matrix matrix) => FnaMathCore.Vector3TransformNormal(normal, matrix);
}
