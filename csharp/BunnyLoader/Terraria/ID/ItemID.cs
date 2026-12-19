using System;
using Terraria.ModLoader;
using Terraria.ModLoader.Core;

namespace Terraria.ID;

public readonly partial struct ItemID
{
    public readonly partial struct Sets
    {
        static readonly object Gate = new();

        static bool[] preHardmodeLikeBossBag = Array.Empty<bool>();

        static bool[] disableAutomaticPlaceableDrop = Array.Empty<bool>();

        static bool[] spears = Array.Empty<bool>();

        static bool[] catchingTools = Array.Empty<bool>();

        static bool[] golfClubs = Array.Empty<bool>();

        static bool[] bossSummon = Array.Empty<bool>();

        public static bool[] DisableAutomaticPlaceableDrop
        {
            get
            {
                int count = BossBag.Length;
                lock (Gate)
                {
                    if (disableAutomaticPlaceableDrop.Length < count)
                        Array.Resize(ref disableAutomaticPlaceableDrop, count);
                    return disableAutomaticPlaceableDrop;
                }
            }
        }

        public static bool[] Spears
        {
            get
            {
                int count = BossBag.Length;
                lock (Gate)
                {
                    if (spears.Length >= count) return spears;
                    bool first = spears.Length == 0;
                    Array.Resize(ref spears, count);
                    if (first)
                    {
                        foreach (int type in new[] { Spear, Trident, Swordfish, ThunderSpear, TheRottedFork, DarkLance, CobaltNaginata, PalladiumPike, MythrilHalberd, OrichalcumHalberd, AdamantiteGlaive, TitaniumTrident, ObsidianSwordfish, Gungnir, MushroomSpear, MonkStaffT1, MonkStaffT2, MonkStaffT3, ChlorophytePartisan, NorthPole, SlimeSpear })
                        {
                            if (type < count) spears[type] = true;
                        }
                    }
                    return spears;
                }
            }
        }

        public static bool[] PreHardmodeLikeBossBag
        {
            get
            {
                int count = BossBag.Length;
                lock (Gate)
                {
                    if (preHardmodeLikeBossBag.Length >= count) return preHardmodeLikeBossBag;
                    bool first = preHardmodeLikeBossBag.Length == 0;
                    Array.Resize(ref preHardmodeLikeBossBag, count);
                    if (first)
                    {
                        foreach (int type in new[] { KingSlimeBossBag, EyeOfCthulhuBossBag, EaterOfWorldsBossBag, BrainOfCthulhuBossBag, QueenBeeBossBag, SkeletronBossBag, DeerclopsBossBag })
                        {
                            if (type < count) preHardmodeLikeBossBag[type] = true;
                        }
                    }
                    return preHardmodeLikeBossBag;
                }
            }
        }

        public static bool[] BossSummon
        {
            get
            {
                int count = BossBag.Length;
                lock (Gate)
                {
                    if (bossSummon.Length >= count) return bossSummon;
                    bool first = bossSummon.Length == 0;
                    Array.Resize(ref bossSummon, count);
                    if (first)
                    {
                        foreach (int type in new[] { SuspiciousLookingEye, WormFood, BloodySpine, SlimeCrown, Abeemination, DeerThing, QueenSlimeCrystal, MechanicalEye, MechanicalWorm, MechanicalSkull, LihzahrdPowerCell, TruffleWorm, EmpressButterfly, CelestialSigil, BloodMoonStarter, SolarTablet })
                        {
                            if (type < count) bossSummon[type] = true;
                        }
                    }
                    return bossSummon;
                }
            }
        }

        public static bool[] CatchingTool
        {
            get
            {
                ItemExampleHooks.WantCatchingTools();
                lock (Gate)
                {
                    int count = ItemLoader.ItemCount;
                    if (catchingTools.Length < count) Array.Resize(ref catchingTools, count);
                    catchingTools[BugNet] = catchingTools[GoldenBugNet] = catchingTools[FireproofBugNet] = true;
                    return catchingTools;
                }
            }
        }

        public static bool[] IsAGolfClub
        {
            get
            {
                ItemExampleHooks.WantGolfItems();
                lock (Gate)
                {
                    if (golfClubs.Length < ItemLoader.ItemCount) Array.Resize(ref golfClubs, ItemLoader.ItemCount);
                    return golfClubs;
                }
            }
        }

        public static readonly ContentTable<SandgunAmmoInfo> SandgunAmmoProjectileData = new(FallingBlockHooks.WantAmmo);

        public sealed class SandgunAmmoInfo
        {
            public SandgunAmmoInfo(int ProjectileType, int BonusDamage = 0)
            {
                this.ProjectileType = ProjectileType;
                this.BonusDamage = BonusDamage;
            }

            public int ProjectileType { get; set; }

            public int BonusDamage { get; set; }
        }
    }
}
