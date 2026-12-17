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
    const int GroupBase = 2 << 20;
    static readonly string[] Extensions = { ".wav", ".ogg", ".mp3" };

    sealed class Replacement
    {
        public string File = "";
        public int Id;
        public int Group;
        public bool Loop;
    }

    static readonly object Gate = new();
    static bool loaded;
    static readonly Dictionary<(int, int), Replacement> ByKey = new();
    static readonly Dictionary<int, string> MusicFiles = new();
    static readonly Dictionary<int, int> MusicSlots = new();

    internal static void Install()
    {
        ItemHooks.Once("ResourceSounds", () => On_LegacySoundPlayer.PlaySound += PlaySound);
        MusicHooks.Install();
    }

    static SoundEffectInstance PlaySound(
        On_LegacySoundPlayer.orig_PlaySound orig, LegacySoundPlayer self,
        int type, int x, int y, int style, float volumeScale, float pitchOffset)
    {
        try
        {
            if (TryPlay(type, style, x, y, volumeScale, pitchOffset))
                return default;
        }
        catch (Exception e)
        {
            ItemHooks.Report("Resource sound pack", e);
        }
        return orig(self, type, x, y, style, volumeScale, pitchOffset);
    }

    static bool TryPlay(int type, int style, int x, int y, float volumeScale, float pitchOffset)
    {
        EnsureLoaded();
        Replacement? sound;
        lock (Gate)
        {
            if (!ByKey.TryGetValue((type, style), out sound))
                return false;
            if (sound.Id == 0)
            {
                byte* path = Host.Utf8(sound.File);
                try { sound.Id = Host.Native()->SoundLoad(path); }
                finally { Host.FreeUtf8(path); }
                if (sound.Id <= 0)
                {
                    Log.Warn($"Sound pack: Android refused {sound.File}; vanilla sound kept");
                    ByKey.Remove((type, style));
                    return false;
                }
            }
        }

        float volume = 1f, pan = 0f;
        if (x != -1 && y != -1)
        {
            float attenuation = LegacySoundPlayer.SoundAttenuationDistance;
            if (!(attenuation > 0)) attenuation = 2500f;
            var screen = Main.screenPosition;
            float halfWidth = Main.screenWidth / 2f;
            float cx = screen.X + halfWidth, cy = screen.Y + Main.screenHeight / 2f;
            float distance = MathF.Sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy));
            if (distance >= attenuation) return true;
            pan = Math.Clamp((x - cx) / halfWidth, -1f, 1f);
            volume = 1f - distance / attenuation;
        }
        float master = type is 34 or 35 ? Main.ambientVolume : Main.soundVolume;
        volume *= volumeScale * master;
        if (!(volume > 0)) return true;
        float rate = MathF.Pow(2f, pitchOffset);
        Host.Native()->SoundEnqueue(
            sound.Group, sound.Id,
            volume * Math.Min(1f, 1f - pan), volume * Math.Min(1f, 1f + pan), rate,
            sound.Loop ? 1 : 0, sound.Loop ? 1 : 0);
        return true;
    }

}
