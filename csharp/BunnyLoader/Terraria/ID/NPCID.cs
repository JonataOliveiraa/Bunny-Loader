using System;
using System.Collections.Generic;
using BunnyLoader.Interop;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Terraria.ModLoader;
using Terraria.ModLoader.Core;

namespace Terraria.ID;

public readonly partial struct NPCID
{
    public static partial class Sets
    {
        static bool[] neverDropsResourcePickups = Array.Empty<bool>();

        public static bool[] NeverDropsResourcePickups
        {
            get
            {
                int count = NPCLoader.NPCCount;
                if (neverDropsResourcePickups.Length >= count) return neverDropsResourcePickups;
                bool first = neverDropsResourcePickups.Length == 0;
                Array.Resize(ref neverDropsResourcePickups, count);
                if (first)
                {
                    foreach (int type in new[] { MotherSlime, CorruptSlime, Slimer })
                    {
                        if (type < count) neverDropsResourcePickups[type] = true;
                    }
                }
                return neverDropsResourcePickups;
            }
        }

        static bool[] cannotDropSouls = Array.Empty<bool>();

        public static bool[] CannotDropSouls
        {
            get
            {
                int count = NPCLoader.NPCCount;
                if (cannotDropSouls.Length >= count) return cannotDropSouls;
                bool first = cannotDropSouls.Length == 0;
                Array.Resize(ref cannotDropSouls, count);
                if (first)
                {
                    foreach (int type in new[] { 1, 13, 14, 15, 121, 535 })
                    {
                        if (type < count) cannotDropSouls[type] = true;
                    }
                }
                return cannotDropSouls;
            }
        }

        static bool[] actsLikeTownNPC = Array.Empty<bool>(), noTownNPCHappiness = Array.Empty<bool>(), spawnsWithCustomName = Array.Empty<bool>(), cannotSitOnFurniture = Array.Empty<bool>(), isPetSmallForPetting = Array.Empty<bool>();
        static int[] playerDistanceWhilePetting = Array.Empty<int>();

        static T[] Sized<T>(ref T[] set)
        {
            int count = NPCLoader.NPCCount;
            if (set.Length < count) Array.Resize(ref set, count);
            return set;
        }

        public static bool[] ActsLikeTownNPC => Sized(ref actsLikeTownNPC);
        public static bool[] NoTownNPCHappiness => Sized(ref noTownNPCHappiness);
        public static bool[] SpawnsWithCustomName => Sized(ref spawnsWithCustomName);
        public static bool[] CannotSitOnFurniture => Sized(ref cannotSitOnFurniture);
        public static bool[] IsPetSmallForPetting => Sized(ref isPetSmallForPetting);
        public static int[] PlayerDistanceWhilePetting => Sized(ref playerDistanceWhilePetting);

        internal static bool[] WhipImmunity = Array.Empty<bool>();
        internal static bool[] RegularImmunity = Array.Empty<bool>();
        internal static bool?[][] SpecificImmunity = Array.Empty<bool?[]>();

        public static ref bool[] ImmuneToWhipTags { get { NPCImmunity.Enable(); return ref WhipImmunity; } }
        public static ref bool[] ImmuneToRegularBuffs { get { NPCImmunity.Enable(); return ref RegularImmunity; } }
        public static ref bool?[][] SpecificDebuffImmunity { get { NPCImmunity.Enable(); return ref SpecificImmunity; } }

        public static BestiaryDrawOffsets NPCBestiaryDrawOffset { get; } = new();

        public static PortraitTable NPCPortraits { get; } = new();

        public static PortraitOffsetTable NPCPortraitsCloseUpOffsets { get; } = new(() => NPCPortraitsCloseUpOffsets_);

        public static PortraitOffsetTable NPCPortraitsFullBodyRetroOffsets { get; } = new(() => NPCPortraitsFullBodyRetroOffsets_);

        public static BasicNPCPortrait BasicPortrait(string texturePath)
        {
            BasicNPCPortrait portrait = BasicPortrait_(texturePath);
            if (!texturePath.StartsWith("Images/", StringComparison.Ordinal)) portrait._image = ModContent.Request<Texture2D>(texturePath);
            return portrait;
        }

        public partial struct NPCBestiaryDrawModifiers
        {
            public NPCBestiaryDrawModifiers()
            {
                Scale = 1f;
                PortraitScale = 1f;
            }
        }
    }

    public sealed class BestiaryDrawOffsets
    {
        readonly Dictionary<int, string> modTextures = new();

        static GameDictionary Table => new(Sets.NPCBestiaryDrawOffset_);

        public bool ContainsKey(int npcNetId) => Table.ContainsKey(npcNetId);

        public bool TryGetValue(int npcNetId, out Sets.NPCBestiaryDrawModifiers value)
        {
            if (!Table.TryGetValue(npcNetId, out value)) return false;
            lock (modTextures)
                if (modTextures.TryGetValue(npcNetId, out string? texture)) value.CustomTexturePath = texture;
            return true;
        }

        public Sets.NPCBestiaryDrawModifiers this[int npcNetId]
        {
            get => TryGetValue(npcNetId, out var value) ? value : throw new KeyNotFoundException($"NPCBestiaryDrawOffset has no entry for NPC {npcNetId}");
            set
            {
                string? texture = value.CustomTexturePath;
                lock (modTextures)
                {
                    if (texture != null && !texture.StartsWith("Images/", StringComparison.Ordinal))
                    {
                        modTextures[npcNetId] = texture;
                        value.CustomTexturePath = default;
                    }
                    else modTextures.Remove(npcNetId);
                }
                Table.Set(npcNetId, value);
            }
        }

        public void Add(int npcNetId, Sets.NPCBestiaryDrawModifiers value)
        {
            if (ContainsKey(npcNetId)) throw new ArgumentException($"NPCBestiaryDrawOffset already has an entry for NPC {npcNetId}");
            this[npcNetId] = value;
        }

        public bool Remove(int npcNetId)
        {
            lock (modTextures) modTextures.Remove(npcNetId);
            return Table.Remove(npcNetId);
        }

        internal string? ModTexture(int npcNetId)
        {
            lock (modTextures) return modTextures.TryGetValue(npcNetId, out string? texture) ? texture : null;
        }
    }

    public sealed class PortraitTable
    {
        static GameDictionary Table => new(Sets.NPCPortraits_);

        public bool ContainsKey(int npcNetId) => Table.ContainsKey(npcNetId);

        public bool TryGetValue(int npcNetId, out Sets.NPCPortraitProvider value) => Table.TryGetValue(npcNetId, out value);

        public Sets.NPCPortraitProvider this[int npcNetId]
        {
            get => TryGetValue(npcNetId, out var value) ? value : throw new KeyNotFoundException($"NPCPortraits has no entry for NPC {npcNetId}");
            set => Table.Set(npcNetId, value);
        }

        public void Add(int npcNetId, Sets.NPCPortraitProvider value)
        {
            if (ContainsKey(npcNetId)) throw new ArgumentException($"NPCPortraits already has an entry for NPC {npcNetId}");
            this[npcNetId] = value;
        }

        public bool Remove(int npcNetId) => Table.Remove(npcNetId);
    }

    public sealed class PortraitOffsetTable
    {
        readonly Func<GameObject> dictionary;

        internal PortraitOffsetTable(Func<GameObject> dictionary) => this.dictionary = dictionary;

        GameDictionary Table => new(dictionary());

        public bool ContainsKey(int npcNetId) => Table.ContainsKey(npcNetId);

        public bool TryGetValue(int npcNetId, out Vector2 value) => Table.TryGetValue(npcNetId, out value);

        public Vector2 this[int npcNetId]
        {
            get => TryGetValue(npcNetId, out var value) ? value : throw new KeyNotFoundException($"portrait offsets have no entry for NPC {npcNetId}");
            set => Table.Set(npcNetId, value);
        }

        public void Add(int npcNetId, Vector2 value)
        {
            if (ContainsKey(npcNetId)) throw new ArgumentException($"portrait offsets already have an entry for NPC {npcNetId}");
            this[npcNetId] = value;
        }

        public bool Remove(int npcNetId) => Table.Remove(npcNetId);
    }
}
