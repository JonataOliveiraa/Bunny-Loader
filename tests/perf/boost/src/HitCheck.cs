using System;
using System.Collections.Generic;
using Microsoft.Xna.Framework;
using Terraria;

namespace CsBoost;

// the same shot with the same random seed must hurt the same NPCs with and without the boost
static class HitCheck
{
    public static int Hits, Different, Unstable;
    public static readonly HashSet<int> Types = new(), DifferentTypes = new();
    static readonly Vector2[] position = new Vector2[200], velocity = new Vector2[200];
    static readonly int[] life = new int[200];
    static readonly bool[] active = new bool[200];

    public static void Run(Action shoot, int type, int seed)
    {
        for (int i = 0; i < 200; i++)
        {
            NPC n = Main.npc[i];
            position[i] = n.position;
            velocity[i] = n.velocity;
            life[i] = n.life;
            active[i] = n.active;
        }
        bool old = Boost.Set(false);
        long[] first = Once(shoot, seed);
        Boost.Set(true);
        long skipped = Boost.Skipped;
        long[] boosted = Once(shoot, seed);
        skipped = Boost.Skipped - skipped;
        // the boosted run sits between two plain ones: if those disagree, the shot itself is not repeatable
        Boost.Set(false);
        long[] plain = Once(shoot, seed);
        Boost.Set(old);
        Main.rand.SetSeed(Environment.TickCount);
        bool hit = false;
        for (int i = 0; i < 200; i++) hit |= (int)plain[i * 3] != life[i];
        if (!hit) return;
        if (!first.AsSpan().SequenceEqual(plain))
        {
            Unstable++;
            return;
        }
        Hits++;
        Types.Add(type);
        if (plain.AsSpan().SequenceEqual(boosted)) return;
        // nothing skipped: the game's own code ran whole, so the shot is not repeatable
        if (skipped == 0)
        {
            Unstable++;
            return;
        }
        Different++;
        DifferentTypes.Add(type);
        Report(plain, boosted, type);
    }

    static void Report(long[] plain, long[] boosted, int type)
    {
        for (int i = 0; i < 600; i++)
            if (plain[i] != boosted[i])
            {
                CsBoostMod.Log($"csboost DIFF type={type} npc={i / 3}:{Main.npc[i / 3].type} field={i % 3} plain={plain[i]} boost={boosted[i]} life={life[i / 3]}");
                return;
            }
    }

    static long[] Once(Action shoot, int seed)
    {
        Restore();
        Main.rand.SetSeed(seed);
        shoot();
        var state = new long[600];
        for (int i = 0; i < 200; i++)
        {
            NPC n = Main.npc[i];
            state[i * 3] = n.life;
            state[i * 3 + 1] = ScanCheck.Bits(n.position);
            state[i * 3 + 2] = ScanCheck.Bits(n.velocity);
        }
        Restore();
        return state;
    }

    static void Restore()
    {
        for (int i = 0; i < 200; i++)
        {
            NPC n = Main.npc[i];
            if (!active[i])
            {
                n.active = false;
                continue;
            }
            n.active = true;
            n.position = position[i];
            n.velocity = velocity[i];
            n.life = life[i];
            n.immune[Main.myPlayer] = 0;
            for (int b = 0; b < NPC.maxBuffs; b++) n.buffTime[b] = n.buffType[b] = 0;
        }
    }
}
