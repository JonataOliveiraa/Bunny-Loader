using System;
using System.Collections.Generic;
using BunnyLoader.Interop;
using Terraria.DataStructures;
using Terraria.ModLoader;
using Terraria.ModLoader.Core;

namespace Terraria.ID;

public readonly partial struct BuffID
{
    public readonly partial struct Sets
    {
        internal static bool[] TagBuffs = Array.Empty<bool>();
        internal static List<int>[] ImmunityParents = Array.Empty<List<int>>();

        public static ref bool[] IsATagBuff { get { NPCImmunity.Enable(); return ref TagBuffs; } }
        public static ref List<int>[] GrantImmunityWith { get { NPCImmunity.Enable(); return ref ImmunityParents; } }

        public static BuffTextHandlerTable BuffTextHandlers { get; } = new();

        internal static void ResizeImmunity()
        {
            int count = BuffLoader.BuffCount, old = ImmunityParents.Length;
            Array.Resize(ref TagBuffs, count);
            Array.Resize(ref ImmunityParents, count);
            for (int i = old; i < count; i++) ImmunityParents[i] = new List<int>();
            if (old != 0) return;

            TagBuffs[310] = TagBuffs[362] = true;
            ImmunityParents[OnFire3].Add(OnFire);
            ImmunityParents[OnFire].Add(OnFire3);
            ImmunityParents[Frostburn2].Add(Frostburn);
            ImmunityParents[Frostburn].Add(Frostburn2);
            ImmunityParents[Poisoned].Add(Venom);
        }

        public sealed class BuffTextHandlerTable
        {
            static GameDictionary Table => new(BuffTextHandlers_);

            public IBuffTextHandler this[int buffType]
            {
                get => TryGetValue(buffType, out IBuffTextHandler handler) ? handler : throw new KeyNotFoundException($"BuffTextHandlers has no buff {buffType}");
                set => Table.Set(buffType, value.Pointer);
            }

            public void Add(int buffType, IBuffTextHandler handler)
            {
                if (Table.ContainsKey(buffType)) throw new ArgumentException($"BuffTextHandlers already has buff {buffType}");
                Table.Set(buffType, handler.Pointer);
            }

            public bool ContainsKey(int buffType) => Table.ContainsKey(buffType);

            public bool TryGetValue(int buffType, out IBuffTextHandler handler)
            {
                bool found = Table.TryGetValue(buffType, out IntPtr pointer) && pointer != IntPtr.Zero;
                handler = new IBuffTextHandler(found ? pointer : IntPtr.Zero);
                return found;
            }

            public bool Remove(int buffType) => Table.Remove(buffType);
        }
    }
}
