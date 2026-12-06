using System;
using System.Collections.Generic;
using BunnyLoader.Interop;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using ReLogic.Content;
using Terraria.DataStructures;
using Terraria.ModLoader;
using Terraria.Utilities;

namespace Terraria;

public static class UtilsExtensions
{
    public static bool NextBool(this UnifiedRandom r) => r.Next(2) == 0;

    public static bool NextBool(this UnifiedRandom r, int consequent)
    {
        if (consequent < 1) throw new ArgumentOutOfRangeException(nameof(consequent), "consequent must be greater than or equal to 1.");
        return r.Next(consequent) == 0;
    }

    public static bool NextBool(this UnifiedRandom r, int numerator, int denominator)
    {
        if (numerator > denominator) throw new ArgumentOutOfRangeException(nameof(numerator), "numerator must be less than or equal to denominator.");
        return r.Next(denominator) < numerator;
    }

    public static T Next<T>(this UnifiedRandom r, IList<T> choices) => choices[r.Next(choices.Count)];

    public static float NextFloat(this UnifiedRandom r) => (float)r.NextDouble();

    public static float NextFloat(this UnifiedRandom r, float maxValue) => (float)r.NextDouble() * maxValue;

    public static float NextFloat(this UnifiedRandom r, float minValue, float maxValue) => (float)r.NextDouble() * (maxValue - minValue) + minValue;

    public static float NextFloatDirection(this UnifiedRandom r) => (float)r.NextDouble() * 2f - 1f;

    public static Vector2 NextVector2FromRectangle(this UnifiedRandom r, Rectangle rect) =>
        new(rect.X + r.NextFloat() * rect.Width, rect.Y + r.NextFloat() * rect.Height);

    public static Vector2 NextVector2Unit(this UnifiedRandom r, float startRotation = 0f, float rotationRange = MathF.PI * 2f) =>
        (startRotation + rotationRange * r.NextFloat()).ToRotationVector2();

    public static Vector2 NextVector2CircularEdge(this UnifiedRandom r, float circleHalfWidth, float circleHalfHeight) =>
        r.NextVector2Unit() * new Vector2(circleHalfWidth, circleHalfHeight);

    public static Vector2 NextVector2Square(this UnifiedRandom r, float min, float max) => new(r.NextFloat(min, max), r.NextFloat(min, max));

    public static Vector2 NextVector2Circular(this UnifiedRandom r, float circleHalfWidth, float circleHalfHeight) =>
        r.NextVector2Unit() * new Vector2(circleHalfWidth, circleHalfHeight) * r.NextFloat();

    public static int ToDirectionInt(this bool value) => value ? 1 : -1;

    public static int ToInt(this bool value) => Utils.ToInt(value);

    public static Vector2 ToWorldCoordinates(this Point p, float autoAddX = 8f, float autoAddY = 8f) => new Vector2(p.X * 16 + autoAddX, p.Y * 16 + autoAddY);

    public static Vector2 ToWorldCoordinates(this Vector2 v, float autoAddX = 8f, float autoAddY = 8f) => v * 16f + new Vector2(autoAddX, autoAddY);

    public static Vector2 ToWorldCoordinates(this Point16 p, float autoAddX = 8f, float autoAddY = 8f) => new(p.X * 16f + autoAddX, p.Y * 16f + autoAddY);

    public static Point ToTileCoordinates(this Vector2 vec) => new((int)vec.X >> 4, (int)vec.Y >> 4);

    public static Point16 ToTileCoordinates16(this Vector2 vec) => new((int)vec.X >> 4, (int)vec.Y >> 4);

    public static Vector2 ToVector2(this Point16 p) => new(p.X, p.Y);

    public static Point ToPoint(this Vector2 value) => Utils.ToPoint(value);

    public static float ToRotation(this Vector2 v) => MathF.Atan2(v.Y, v.X);

    public static Vector2 ToRotationVector2(this float f) => new(MathF.Cos(f), MathF.Sin(f));

    public static Vector2 RotatedBy(this Vector2 spinningpoint, double radians, Vector2 center = default)
    {
        float cos = (float)Math.Cos(radians), sin = (float)Math.Sin(radians);
        Vector2 offset = spinningpoint - center;
        return new Vector2(center.X + offset.X * cos - offset.Y * sin, center.Y + offset.X * sin + offset.Y * cos);
    }

    public static Vector2 RotatedByRandom(this Vector2 spinninpoint, double maxRadians) =>
        spinninpoint.RotatedBy(Main.rand.NextDouble() * maxRadians - Main.rand.NextDouble() * maxRadians);

    public static Vector2 SafeNormalize(this Vector2 v, Vector2 defaultValue)
    {
        if (v.X == 0 && v.Y == 0 || float.IsNaN(v.X) || float.IsNaN(v.Y)) return defaultValue;

        float length = MathF.Sqrt(v.X * v.X + v.Y * v.Y);
        return new Vector2(v.X / length, v.Y / length);
    }

    public static Vector2 Floor(this Vector2 vec) => new(MathF.Floor(vec.X), MathF.Floor(vec.Y));

    public static Vector2 MoveTowards(this Vector2 value, Vector2 target, float amount) => Utils.MoveTowards(value, target, amount);

    public static Vector2 DirectionTo(this Vector2 value, Vector2 target) => Utils.DirectionTo(value, target);

    public static Vector2 DirectionFrom(this Vector2 value, Vector2 target) => Utils.DirectionFrom(value, target);

    public static float AngleLerp(this float curAngle, float targetAngle, float amount)
    {
        float angle;
        if (targetAngle < curAngle)
        {
            float num = targetAngle + MathF.PI * 2f;
            angle = num - curAngle > curAngle - targetAngle ? MathHelper.Lerp(curAngle, targetAngle, amount) : MathHelper.Lerp(curAngle, num, amount);
        }
        else
        {
            if (targetAngle <= curAngle) return curAngle;
            float num = targetAngle - MathF.PI * 2f;
            angle = targetAngle - curAngle > curAngle - num ? MathHelper.Lerp(curAngle, num, amount) : MathHelper.Lerp(curAngle, targetAngle, amount);
        }

        return MathHelper.WrapAngle(angle);
    }

    public static float AngleTowards(this float value, float target, float amount) => Utils.AngleTowards(value, target, amount);

    public static Vector2 TopLeft(this Rectangle r) => new(r.X, r.Y);

    public static Vector2 Size(this Rectangle r) => new(r.Width, r.Height);

    public static Vector2 ClosestPointInRect(this Rectangle rectangle, Vector2 point) => Utils.ClosestPointInRect(rectangle, point);

    public static bool IntersectsConeSlowMoreAccurate(this Rectangle targetRect, Vector2 coneCenter, float coneLength, float coneRotation, float maximumAngle) =>
        Utils.IntersectsConeSlowMoreAccurate(targetRect, coneCenter, coneLength, coneRotation, maximumAngle);

    public static Color MultiplyRGBA(this Color first, Color second) => Utils.MultiplyRGBA(first, second);

    public static Vector2 Size(this Texture2D texture) => new(texture.Width, texture.Height);

    public static Vector2 Size(this Asset<Texture2D> asset) => asset.Value.Size();

    public static int Width(this Asset<Texture2D> asset) => asset.Value.Width;

    public static int Height(this Asset<Texture2D> asset) => asset.Value.Height;

    public static Rectangle Frame(this Texture2D tex, int horizontalFrames = 1, int verticalFrames = 1, int frameX = 0, int frameY = 0, int sizeOffsetX = 0, int sizeOffsetY = 0) =>
        Utils.Frame(tex, horizontalFrames, verticalFrames, frameX, frameY, sizeOffsetX, sizeOffsetY);

    public static Rectangle Frame(this Asset<Texture2D> tex, int horizontalFrames = 1, int verticalFrames = 1, int frameX = 0, int frameY = 0, int sizeOffsetX = 0, int sizeOffsetY = 0) =>
        tex.Value.Frame(horizontalFrames, verticalFrames, frameX, frameY, sizeOffsetX, sizeOffsetY);

    public static Asset<T> Request<T>(this IAssetRepository repository, string assetName, AssetRequestMode mode = AssetRequestMode.AsyncLoad)
        where T : struct, IGameObject =>
        ModContent.Request<T>("Terraria/" + assetName.Replace('\\', '/'), mode);

    public static bool IndexInRange<T>(this T[] t, int index) => index >= 0 && index < t.Length;

    public static bool IndexInRange<T>(this List<T> t, int index) => index >= 0 && index < t.Count;

    public static int[] GetTrueIndexes(this bool[] values)
    {
        var result = new List<int>();
        for (int i = 0; i < values.Length; i++) if (values[i]) result.Add(i);
        return result.ToArray();
    }
}
