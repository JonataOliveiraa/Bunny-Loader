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
    internal static int MusicSlotFor(int vanillaMusic)
    {
        try
        {
            EnsureLoaded();
            lock (Gate)
            {
                if (MusicSlots.TryGetValue(vanillaMusic, out int slot)) return slot;
                string? file = null;
                foreach (int candidate in MusicCandidates(vanillaMusic))
                    if (MusicFiles.TryGetValue(candidate, out file)) break;
                if (file == null) return -1;
                slot = MusicLoader.RegisterFile(file);
                MusicSlots[vanillaMusic] = slot;
                return slot;
            }
        }
        catch (Exception e)
        {
            ItemHooks.Report("Resource music pack", e);
            return -1;
        }
    }

    static IEnumerable<int> MusicCandidates(int vanillaMusic)
    {
        yield return vanillaMusic;
        if (vanillaMusic is MusicID.TitleJourneysBeginningWithIntro
            or MusicID.TitleJourneysBeginning or MusicID.TitleAlt)
            yield return MusicID.TitleClassic;
        else if (vanillaMusic == MusicID.TitleClassic)
        {
            yield return MusicID.TitleJourneysBeginning;
            yield return MusicID.TitleJourneysBeginningWithIntro;
            yield return MusicID.TitleAlt;
        }
    }

}
