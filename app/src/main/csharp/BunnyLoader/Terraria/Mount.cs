using System;
using System.Collections.Generic;
using BunnyLoader.Interop;
using Microsoft.Xna.Framework;

namespace Terraria;

public readonly partial struct Mount
{
    static readonly Dictionary<IntPtr, object?> SpecificData = new();

    public object? _mountSpecificData
    {
        get
        {
            lock (SpecificData) return SpecificData.TryGetValue(Pointer, out object? data) ? data : null;
        }
        set
        {
            lock (SpecificData)
            {
                if (value == null) SpecificData.Remove(Pointer);
                else SpecificData[Pointer] = value;
            }
        }
    }

    public readonly partial struct MountData
    {
        public int[] playerYOffsets
        {
            get
            {
                GameArray<int> offsets = playerYOffsets_;
                return offsets.IsNull ? null! : offsets.AsSpan().ToArray();
            }
            set
            {
                if (value == null)
                {
                    playerYOffsets_ = default;
                    return;
                }
                GameArray<int> offsets = GameArray<int>.New(new GameClass("System", "Int32", ""), value.Length);
                value.AsSpan().CopyTo(offsets.AsSpan());
                playerYOffsets_ = offsets;
            }
        }
    }

    public readonly partial struct MountDelegatesData
    {
        public Action<Vector2>? MinecartDust
        {
            get => MountDelegates.Dust(MinecartDust_);
            set => MinecartDust_ = MountDelegates.Dust(value);
        }

        public Action<Player, Vector2, int, int>? MinecartJumpingSound
        {
            get => MountDelegates.Sound(MinecartJumpingSound_);
            set => MinecartJumpingSound_ = MountDelegates.Sound(value);
        }

        public Action<Player, Vector2, int, int>? MinecartLandingSound
        {
            get => MountDelegates.Sound(MinecartLandingSound_);
            set => MinecartLandingSound_ = MountDelegates.Sound(value);
        }

        public Action<Player, Vector2, int, int>? MinecartBumperSound
        {
            get => MountDelegates.Sound(MinecartBumperSound_);
            set => MinecartBumperSound_ = MountDelegates.Sound(value);
        }
    }
}
