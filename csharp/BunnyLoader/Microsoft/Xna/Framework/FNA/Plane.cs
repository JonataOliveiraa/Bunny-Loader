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

public partial struct Plane
{
    public readonly float Dot(Vector4 value) => (Normal.X * value.X) + (Normal.Y * value.Y) + (Normal.Z * value.Z) + (D * value.W);

    public readonly float DotCoordinate(Vector3 value) => (Normal.X * value.X) + (Normal.Y * value.Y) + (Normal.Z * value.Z) + D;

    public readonly float DotNormal(Vector3 value) => (Normal.X * value.X) + (Normal.Y * value.Y) + (Normal.Z * value.Z);

    public void Normalize() => this = FnaMathCore.PlaneNormalize(this);

    public static Plane Normalize(Plane value) => FnaMathCore.PlaneNormalize(value);

    public static Plane Transform(Plane plane, Matrix matrix) => FnaMathCore.PlaneTransform(plane, matrix);

    public static Plane Transform(Plane plane, Quaternion rotation) => FnaMathCore.PlaneTransform(plane, rotation);

    public PlaneIntersectionType Intersects(BoundingBox box)
    {
        return box.Intersects(this);
    }

    public void Intersects(ref BoundingBox box, out PlaneIntersectionType result)
    {
        box.Intersects(ref this, out result);
    }

    public PlaneIntersectionType Intersects(BoundingSphere sphere)
    {
        return sphere.Intersects(this);
    }

    public void Intersects(ref BoundingSphere sphere, out PlaneIntersectionType result)
    {
        sphere.Intersects(ref this, out result);
    }

    public PlaneIntersectionType Intersects(BoundingFrustum frustum)
    {
        return frustum.Intersects(this);
    }

    internal PlaneIntersectionType Intersects(ref Vector3 point)
    {
        float distance = (Normal.X * point.X) + (Normal.Y * point.Y) + (Normal.Z * point.Z) + D;

        if (distance > 0)
        {
            return PlaneIntersectionType.Front;
        }

        if (distance < 0)
        {
            return PlaneIntersectionType.Back;
        }

        return PlaneIntersectionType.Intersecting;
    }
}
