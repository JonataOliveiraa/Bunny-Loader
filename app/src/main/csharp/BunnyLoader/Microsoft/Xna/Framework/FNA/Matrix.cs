/* FNA - XNA4 Reimplementation for Desktop Platforms
 * Copyright 2009-2024 Ethan Lee and the MonoGame Team
 *
 * Released under the Microsoft Public License.
 * See LICENSE for details.
 */

/* Derived from code by the Mono.Xna Team (Copyright 2006).
 * Released under the MIT License. See monoxna.LICENSE for details.
 */

namespace Microsoft.Xna.Framework;

public partial struct Matrix
{
    public Vector3 Backward
    {
        readonly get => new(M31, M32, M33);
        set
        {
            M31 = value.X;
            M32 = value.Y;
            M33 = value.Z;
        }
    }

    public Vector3 Forward
    {
        readonly get => new(-M31, -M32, -M33);
        set
        {
            M31 = -value.X;
            M32 = -value.Y;
            M33 = -value.Z;
        }
    }

    public Vector3 Up
    {
        readonly get => new(M21, M22, M23);
        set
        {
            M21 = value.X;
            M22 = value.Y;
            M23 = value.Z;
        }
    }

    public Vector3 Down
    {
        readonly get => new(-M21, -M22, -M23);
        set
        {
            M21 = -value.X;
            M22 = -value.Y;
            M23 = -value.Z;
        }
    }

    public Vector3 Right
    {
        readonly get => new(M11, M12, M13);
        set
        {
            M11 = value.X;
            M12 = value.Y;
            M13 = value.Z;
        }
    }

    public Vector3 Left
    {
        readonly get => new(-M11, -M12, -M13);
        set
        {
            M11 = -value.X;
            M12 = -value.Y;
            M13 = -value.Z;
        }
    }

    public Vector3 Translation
    {
        readonly get => new(M41, M42, M43);
        set
        {
            M41 = value.X;
            M42 = value.Y;
            M43 = value.Z;
        }
    }

    public readonly float Determinant()
    {
        float num18 = (M33 * M44) - (M34 * M43);
        float num17 = (M32 * M44) - (M34 * M42);
        float num16 = (M32 * M43) - (M33 * M42);
        float num15 = (M31 * M44) - (M34 * M41);
        float num14 = (M31 * M43) - (M33 * M41);
        float num13 = (M31 * M42) - (M32 * M41);

        return (
            (M11 * (((M22 * num18) - (M23 * num17)) + (M24 * num16))) -
            (M12 * (((M21 * num18) - (M23 * num15)) + (M24 * num14))) +
            (M13 * (((M21 * num17) - (M22 * num15)) + (M24 * num13))) -
            (M14 * (((M21 * num16) - (M22 * num14)) + (M23 * num13)))
        );
    }

    public static Matrix Add(Matrix matrix1, Matrix matrix2) => matrix1 + matrix2;

    public static Matrix Subtract(Matrix matrix1, Matrix matrix2) => matrix1 - matrix2;

    public static Matrix Multiply(Matrix matrix1, Matrix matrix2) => matrix1 * matrix2;

    public static Matrix Multiply(Matrix matrix1, float factor) => matrix1 * factor;

    public static Matrix Divide(Matrix matrix1, Matrix matrix2) => matrix1 / matrix2;

    public static Matrix Divide(Matrix matrix1, float divider) => matrix1 / divider;

    public static Matrix Negate(Matrix matrix) => -matrix;

    public static Matrix Transpose(Matrix matrix) => FnaMathCore.MatrixTranspose(matrix);

    public static Matrix Invert(Matrix matrix) => FnaMathCore.MatrixInvert(matrix);

    public static Matrix Lerp(Matrix matrix1, Matrix matrix2, float amount) => FnaMathCore.MatrixLerp(matrix1, matrix2, amount);

    public static Matrix Transform(Matrix value, Quaternion rotation) => FnaMathCore.MatrixTransform(value, rotation);

    public static Matrix CreateTranslation(float xPosition, float yPosition, float zPosition) =>
        new(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, xPosition, yPosition, zPosition, 1f);

    public static Matrix CreateTranslation(Vector3 position) => CreateTranslation(position.X, position.Y, position.Z);

    public static Matrix CreateScale(float xScale, float yScale, float zScale) =>
        new(xScale, 0f, 0f, 0f, 0f, yScale, 0f, 0f, 0f, 0f, zScale, 0f, 0f, 0f, 0f, 1f);

    public static Matrix CreateScale(float scale) => CreateScale(scale, scale, scale);

    public static Matrix CreateScale(Vector3 scales) => CreateScale(scales.X, scales.Y, scales.Z);

    public static Matrix CreateRotationX(float radians) => FnaMathCore.MatrixCreateRotationX(radians);

    public static Matrix CreateRotationY(float radians) => FnaMathCore.MatrixCreateRotationY(radians);

    public static Matrix CreateRotationZ(float radians) => FnaMathCore.MatrixCreateRotationZ(radians);

    public static Matrix CreateFromAxisAngle(Vector3 axis, float angle) => FnaMathCore.MatrixCreateFromAxisAngle(axis, angle);

    public static Matrix CreateFromQuaternion(Quaternion quaternion) => FnaMathCore.MatrixCreateFromQuaternion(quaternion);

    public static Matrix CreateFromYawPitchRoll(float yaw, float pitch, float roll) => FnaMathCore.MatrixCreateFromYawPitchRoll(yaw, pitch, roll);

    public static Matrix CreateOrthographic(float width, float height, float zNearPlane, float zFarPlane) =>
        FnaMathCore.MatrixCreateOrthographic(width, height, zNearPlane, zFarPlane);

    public static Matrix CreateOrthographicOffCenter(float left, float right, float bottom, float top, float zNearPlane, float zFarPlane) =>
        FnaMathCore.MatrixCreateOrthographicOffCenter(left, right, bottom, top, zNearPlane, zFarPlane);

    public static Matrix CreatePerspective(float width, float height, float nearPlaneDistance, float farPlaneDistance) =>
        FnaMathCore.MatrixCreatePerspective(width, height, nearPlaneDistance, farPlaneDistance);

    public static Matrix CreatePerspectiveFieldOfView(float fieldOfView, float aspectRatio, float nearPlaneDistance, float farPlaneDistance) =>
        FnaMathCore.MatrixCreatePerspectiveFieldOfView(fieldOfView, aspectRatio, nearPlaneDistance, farPlaneDistance);

    public static Matrix CreatePerspectiveOffCenter(float left, float right, float bottom, float top, float nearPlaneDistance, float farPlaneDistance) =>
        FnaMathCore.MatrixCreatePerspectiveOffCenter(left, right, bottom, top, nearPlaneDistance, farPlaneDistance);

    public static Matrix CreateShadow(Vector3 lightDirection, Plane plane) => FnaMathCore.MatrixCreateShadow(lightDirection, plane);

    public static Matrix CreateReflection(Plane value) => FnaMathCore.MatrixCreateReflection(value);
}
