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

public static partial class MathHelper
{
    public static float Barycentric(float value1, float value2, float value3, float amount1, float amount2) =>
        value1 + (value2 - value1) * amount1 + (value3 - value1) * amount2;

    public static float CatmullRom(float value1, float value2, float value3, float value4, float amount) =>
        FnaMathCore.MathHelperCatmullRom(value1, value2, value3, value4, amount);

    public static float Clamp(float value, float min, float max)
    {
        value = (value > max) ? max : value;
        value = (value < min) ? min : value;
        return value;
    }

    public static float Distance(float value1, float value2) => Math.Abs(value1 - value2);

    public static float Hermite(float value1, float tangent1, float value2, float tangent2, float amount) =>
        FnaMathCore.MathHelperHermite(value1, tangent1, value2, tangent2, amount);

    public static float Lerp(float value1, float value2, float amount) => value1 + (value2 - value1) * amount;

    public static float Max(float value1, float value2) => value1 > value2 ? value1 : value2;

    public static float Min(float value1, float value2) => value1 < value2 ? value1 : value2;

    public static float SmoothStep(float value1, float value2, float amount) => FnaMathCore.MathHelperSmoothStep(value1, value2, amount);

    public static float ToDegrees(float radians) => (float)(radians * 57.295779513082320876798154814105);

    public static float ToRadians(float degrees) => (float)(degrees * 0.017453292519943295769236907684886);

    public static float WrapAngle(float angle) => FnaMathCore.MathHelperWrapAngle(angle);
}
