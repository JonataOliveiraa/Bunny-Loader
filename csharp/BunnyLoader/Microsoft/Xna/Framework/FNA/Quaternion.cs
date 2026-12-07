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

public partial struct Quaternion
{
    public static Quaternion Add(Quaternion quaternion1, Quaternion quaternion2) => quaternion1 + quaternion2;

    public static Quaternion Subtract(Quaternion quaternion1, Quaternion quaternion2) => quaternion1 - quaternion2;

    public static Quaternion Multiply(Quaternion quaternion1, Quaternion quaternion2) => FnaMathCore.QuaternionMultiply(quaternion1, quaternion2);

    public static Quaternion Multiply(Quaternion quaternion1, float scaleFactor) => FnaMathCore.QuaternionMultiply(quaternion1, scaleFactor);

    public static Quaternion Divide(Quaternion quaternion1, Quaternion quaternion2) => FnaMathCore.QuaternionDivide(quaternion1, quaternion2);

    public static Quaternion Negate(Quaternion quaternion) => -quaternion;

    public static float Dot(Quaternion quaternion1, Quaternion quaternion2) => FnaMathCore.QuaternionDot(quaternion1, quaternion2);

    public static Quaternion Concatenate(Quaternion value1, Quaternion value2) => FnaMathCore.QuaternionConcatenate(value1, value2);

    public void Conjugate()
    {
        X = -X;
        Y = -Y;
        Z = -Z;
    }

    public static Quaternion Conjugate(Quaternion value) => FnaMathCore.QuaternionConjugate(value);

    public static Quaternion Inverse(Quaternion quaternion) => FnaMathCore.QuaternionInverse(quaternion);

    public readonly float Length() => MathF.Sqrt((X * X) + (Y * Y) + (Z * Z) + (W * W));

    public readonly float LengthSquared() => (X * X) + (Y * Y) + (Z * Z) + (W * W);

    public void Normalize() => this = FnaMathCore.QuaternionNormalize(this);

    public static Quaternion Normalize(Quaternion quaternion) => FnaMathCore.QuaternionNormalize(quaternion);

    public static Quaternion CreateFromAxisAngle(Vector3 axis, float angle) => FnaMathCore.QuaternionCreateFromAxisAngle(axis, angle);

    public static Quaternion CreateFromYawPitchRoll(float yaw, float pitch, float roll) => FnaMathCore.QuaternionCreateFromYawPitchRoll(yaw, pitch, roll);

    public static Quaternion CreateFromRotationMatrix(Matrix matrix) => FnaMathCore.QuaternionCreateFromRotationMatrix(matrix);
}
