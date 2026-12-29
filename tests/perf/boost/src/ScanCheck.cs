using System;
using System.Collections.Generic;
using Microsoft.Xna.Framework;
using Terraria;

namespace CsBoost;

// runs a skipped scan again with the boost off: nothing may change
static class ScanCheck
{
    public static int Skipped, Changed;
    public static int Every = 8;
    public static readonly HashSet<int> Types = new(), ChangedTypes = new();
    static int calls;

    public static void Damage(On_Projectile.orig_Damage_PVE orig, Projectile self, ref Rectangle hitbox, float multiplier)
    {
        if (++calls % Every != 0)
        {
            orig(self, ref hitbox, multiplier);
            return;
        }
        bool old = Boost.Set(true);
        long[] before = Snapshot(self);
        long skipped = Boost.Skipped;
        orig(self, ref hitbox, multiplier);
        if (Boost.Skipped != skipped)
        {
            Skipped++;
            Types.Add(self.type);
            Boost.Set(false);
            orig(self, ref hitbox, multiplier);
            if (!before.AsSpan().SequenceEqual(Snapshot(self)))
            {
                Changed++;
                ChangedTypes.Add(self.type);
            }
        }
        Boost.Set(old);
    }

    static long[] Snapshot(Projectile p)
    {
        var state = new long[6 + 200 * 4];
        state[0] = p.penetrate;
        state[1] = p.numHits;
        state[2] = p.damage;
        state[3] = Bits(p.velocity);
        state[4] = Bits(p.position);
        state[5] = p.active ? 1 : 0;
        var npcs = Main.npc;
        for (int i = 0, k = 6; i < 200; i++, k += 4)
        {
            NPC n = npcs[i];
            state[k] = n.life;
            state[k + 1] = Bits(n.position);
            state[k + 2] = Bits(n.velocity);
            state[k + 3] = n.immune[p.owner];
        }
        return state;
    }

    public static long Bits(Vector2 v) => (long)BitConverter.SingleToInt32Bits(v.X) << 32 | (uint)BitConverter.SingleToInt32Bits(v.Y);
}
