using System;
using System.Collections.Generic;
using System.IO;
using System.Text;
using BunnyLoader;
using Microsoft.Xna.Framework.Audio;
using Terraria.Audio;
using Terraria.ID;

namespace Terraria.ModLoader.Core;

internal static unsafe partial class ResourceSoundPacks
{
    internal static string Canonical(string name)
    {
        var sb = new StringBuilder(name.Length);
        foreach (char c in name)
            if (char.IsLetterOrDigit(c)) sb.Append(char.ToLowerInvariant(c));
        return sb.ToString();
    }

    static bool TryNumbered(string name, string prefix, out int number)
    {
        number = 0;
        return name.StartsWith(prefix, StringComparison.Ordinal) &&
               int.TryParse(name.AsSpan(prefix.Length), out number);
    }

    internal static IEnumerable<(int, int)> LegacyKeys(string name)
    {
        (string, int)[] numbered =
        {
            ("dig", SoundID.Dig), ("playerhit", SoundID.PlayerHit),
            ("item", SoundID.Item), ("npchit", SoundID.NPCHit),
            ("npckilled", SoundID.NPCKilled), ("npcdeath", SoundID.NPCKilled),
            ("roar", SoundID.Roar), ("splash", SoundID.Splash),
            ("femalehit", SoundID.FemaleHit), ("tink", SoundID.Tink),
            ("coin", SoundID.CoinPickup), ("drip", SoundID.Drip),
            ("mech", SoundID.Mech), ("thunder", SoundID.Thunder),
            ("research", SoundID.Research), ("zombie", SoundID.Zombie),
        };
        foreach ((string prefix, int type) in numbered)
        {
            if (!TryNumbered(name, prefix, out int style)) continue;
            yield return (type, style);
            if (type == SoundID.Zombie && style == 0)
                yield return (SoundID.ZombieMoan, 0);
            yield break;
        }
        if (TryNumbered(name, "liquid", out int liquid))
        {
            yield return (liquid == 0 ? SoundID.Waterfall : SoundID.Lavafall, liquid);
            yield break;
        }
        (string, int, int)[] singles =
        {
            ("playerkilled", SoundID.PlayerKilled, 1), ("grass", SoundID.Grass, 1),
            ("grab", SoundID.Grab, 1), ("dooropened", SoundID.DoorOpen, 1),
            ("dooropen", SoundID.DoorOpen, 1), ("doorclosed", SoundID.DoorClosed, 1),
            ("menuopen", SoundID.MenuOpen, 1), ("menuclose", SoundID.MenuClose, 1),
            ("menutick", SoundID.MenuTick, 1), ("shatter", SoundID.Shatter, 1),
            ("doublejump", SoundID.DoubleJump, 1), ("run", SoundID.Run, 1),
            ("coins", SoundID.Coins, 1), ("unlock", SoundID.Unlock, 1),
            ("drown", SoundID.Drown, 1), ("chat", SoundID.Chat, 1),
            ("maxmana", SoundID.MaxMana, 1), ("pixie", SoundID.Pixie, 1),
            ("camera", SoundID.Camera, 1), ("moonlord", SoundID.MoonLord, 1),
            ("moonlordcry", SoundID.MoonLord, 1),
            ("guitarc", SoundID.GuitarC, 1), ("guitard", SoundID.GuitarD, 1),
            ("guitarem", SoundID.GuitarEm, 1), ("guitarg", SoundID.GuitarG, 1),
            ("guitarbm", SoundID.GuitarBm, 1), ("guitaram", SoundID.GuitarAm, 1),
            ("drumhihat", SoundID.DrumHiHat, 1), ("drumtomhigh", SoundID.DrumTomHigh, 1),
            ("drumtomlow", SoundID.DrumTomLow, 1), ("drumtommiddle", SoundID.DrumTomMid, 1),
            ("drumtommidd", SoundID.DrumTomMid, 1), ("drumclosedhihat", SoundID.DrumClosedHiHat, 1),
            ("drumcymbal1", SoundID.DrumCymbal1, 1), ("drumcymbal2", SoundID.DrumCymbal2, 1),
            ("drumkick", SoundID.DrumKick, 1), ("drumtamasnare", SoundID.DrumTamaSnare, 1),
            ("drumfloortom", SoundID.DrumFloorTom, 1),
        };
        foreach ((string key, int type, int style) in singles)
            if (name == key)
            {
                yield return (type, style);
                yield return (type, style == 1 ? 0 : 1);
                yield break;
            }
    }
}
