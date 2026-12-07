using System;
using Terraria.ModLoader;
using Terraria.ModLoader.Core;

namespace Terraria.ID;

public readonly partial struct TileID
{
    public static partial class Sets
    {
        static readonly object Gate = new();

        public static int[] CountsAsPylon = new int[] { TeleportationPylon };

        static bool[] treeSapling = Array.Empty<bool>();

        static bool[] isValidSpawnPoint = Array.Empty<bool>();

        static bool[] countsAsHoneyForCrafting = Array.Empty<bool>();

        static bool[] countsAsLavaForCrafting = Array.Empty<bool>();

        static bool[] multiTileSway = Array.Empty<bool>();

        static bool[] clock = Array.Empty<bool>();

        static int[] openDoorID = Array.Empty<int>();

        static int[] closeDoorID = Array.Empty<int>();

        public static bool[] IsValidSpawnPoint => Grow(ref isValidSpawnPoint, Beds);

        public static bool[] TreeSapling => Grow(ref treeSapling, Saplings, GemSaplings, VanityTreeSakuraSaplings, VanityTreeWillowSaplings);

        public static bool[] CountsAsHoneyForCrafting => Grow(ref countsAsHoneyForCrafting);

        public static bool[] CountsAsLavaForCrafting => Grow(ref countsAsLavaForCrafting);

        public static bool[] MultiTileSway => Grow(ref multiTileSway);

        public static bool[] Clock => Grow(ref clock, GrandfatherClocks);

        public static int[] OpenDoorID => GrowInt(ref openDoorID);

        public static int[] CloseDoorID => GrowInt(ref closeDoorID);

        static bool[] Grow(ref bool[] set, params int[] vanilla)
        {
            int count = Math.Max(TileLoader.TileCount, Main.tileFrameImportant.Length);
            lock (Gate)
            {
                if (set.Length >= count) return set;
                bool first = set.Length == 0;
                Array.Resize(ref set, count);
                if (first)
                {
                    foreach (int type in vanilla)
                    {
                        if (type < count) set[type] = true;
                    }
                }
                return set;
            }
        }

        static int[] GrowInt(ref int[] set)
        {
            int count = Math.Max(TileLoader.TileCount, Main.tileFrameImportant.Length);
            lock (Gate)
            {
                if (set.Length >= count) return set;
                int old = set.Length;
                Array.Resize(ref set, count);
                Array.Fill(set, -1, old, count - old);
                return set;
            }
        }

        public static readonly ContentTable<FallingBlockProjectileInfo> FallingBlockProjectile = NewFalling();

        static ContentTable<FallingBlockProjectileInfo> NewFalling()
        {
            var table = new ContentTable<FallingBlockProjectileInfo>(FallingBlockHooks.WantTiles);
            table.Seed(TileID.Sand, new FallingBlockProjectileInfo(ProjectileID.SandBallFalling));
            table.Seed(TileID.Ebonsand, new FallingBlockProjectileInfo(ProjectileID.EbonsandBallFalling));
            table.Seed(TileID.Mud, new FallingBlockProjectileInfo(ProjectileID.MudBall));
            table.Seed(TileID.Pearlsand, new FallingBlockProjectileInfo(ProjectileID.PearlSandBallFalling));
            table.Seed(TileID.Silt, new FallingBlockProjectileInfo(ProjectileID.SiltBall));
            table.Seed(TileID.Slush, new FallingBlockProjectileInfo(ProjectileID.SlushBall));
            table.Seed(TileID.Crimsand, new FallingBlockProjectileInfo(ProjectileID.CrimsandBallFalling));
            table.Seed(TileID.CopperCoinPile, new FallingBlockProjectileInfo(ProjectileID.CopperCoinsFalling, 0));
            table.Seed(TileID.SilverCoinPile, new FallingBlockProjectileInfo(ProjectileID.SilverCoinsFalling, 0));
            table.Seed(TileID.GoldCoinPile, new FallingBlockProjectileInfo(ProjectileID.GoldCoinsFalling, 0));
            table.Seed(TileID.PlatinumCoinPile, new FallingBlockProjectileInfo(ProjectileID.PlatinumCoinsFalling, 0));
            table.Seed(TileID.ShellPile, new FallingBlockProjectileInfo(ProjectileID.ShellPileFalling));
            return table;
        }

        public static readonly ContentBoolTable Infectable = new()
        {
            1, 2, 53, 60, 69, 161, 179, 180, 181, 182, 183, 381, 396, 397, 534, 536, 539, 625, 627
        };

        public static readonly ContentIntTable PressurePlate = NewPlates();

        static ContentIntTable NewPlates()
        {
            var table = new ContentIntTable(-1, PressurePlateHooks.Want);
            table.Seed(TileID.PressurePlates, -2);
            table.Seed(TileID.WeightedPressurePlate, -3);
            table.Seed(TileID.ProjectilePressurePad, -4);
            return table;
        }

        public sealed class FallingBlockProjectileInfo
        {
            public FallingBlockProjectileInfo(int FallingProjectileType, int FallingProjectileDamage = 10)
            {
                this.FallingProjectileType = FallingProjectileType;
                this.FallingProjectileDamage = FallingProjectileDamage;
            }

            public int FallingProjectileType { get; set; }

            public int FallingProjectileDamage { get; set; }
        }
    }
}
