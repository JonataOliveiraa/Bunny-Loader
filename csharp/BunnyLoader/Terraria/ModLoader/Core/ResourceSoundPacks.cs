using System;
using System.Collections.Generic;
using System.IO;
using System.Text;
using BunnyLoader;
using Microsoft.Xna.Framework.Audio;
using Terraria.Audio;
using Terraria.ID;

namespace Terraria.ModLoader.Core;

/// <summary>
/// Resource packs de som: Content/Sounds e Content/Music de PC, já
/// normalizados pelo launcher para Sounds/ e Music/ (XNB vira wav).
/// O jogo toca efeito vanilla por (tipo, estilo) no LegacySoundPlayer;
/// aqui o nome do arquivo é traduzido para esse par e a reprodução sai
/// pelo mesmo SoundPool dos sons de mod. Pack ligado primeiro vence.
/// </summary>
internal static unsafe class ResourceSoundPacks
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
        // Música de pack usa o mesmo caminho da música de mod.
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

    /// <summary>Slot de música do pack para a faixa vanilla, ou -1.</summary>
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

    // Pack de menu costuma substituir Music_6 (título clássico), mas o
    // menu mobile toca a intro/loop do Journey (50/51) ou o alt (60):
    // sem o alias, a música da tela inicial nunca mudava. E vice-versa.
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

    static void EnsureLoaded()
    {
        lock (Gate)
        {
            if (loaded) return;
            loaded = true;
            try { Load(); }
            catch (Exception e) { ItemHooks.Report("Resource sound pack (load)", e); }
        }
    }

    static void Load()
    {
        string[] packs = PackFolders();
        if (packs.Length == 0) return;

        var filesByName = new Dictionary<string, string>(StringComparer.Ordinal);
        foreach (string pack in packs)
        {
            foreach (string file in AudioFiles(Path.Combine(pack, "Sounds")))
            {
                string name = Canonical(Path.GetFileNameWithoutExtension(file));
                if (name.Length > 0 && !filesByName.ContainsKey(name))
                    filesByName[name] = file;
            }
            foreach (string file in AudioFiles(Path.Combine(pack, "Music")))
            {
                string name = Canonical(Path.GetFileNameWithoutExtension(file));
                if (TryNumbered(name, "music", out int id) && id > 0 &&
                    !MusicFiles.ContainsKey(id))
                    MusicFiles[id] = file;
            }
        }

        int group = GroupBase;
        void Add(int type, int style, string file, string name)
        {
            if (ByKey.ContainsKey((type, style))) return;
            ByKey[(type, style)] = new Replacement
            {
                File = file,
                Group = group++,
                Loop = type is 34 or 35 || name.Contains("loop"),
            };
        }

        foreach ((string name, string file) in filesByName)
            foreach ((int type, int style) in LegacyKeys(name))
                Add(type, style, file, name);

        // Sons nomeados (dd2_*, líquidos, Abigail, ...): o próprio jogo
        // diz o caminho de cada id trackable; casa pelo nome do arquivo.
        int trackable = 0;
        try { trackable = SoundID.TrackableLegacySoundCount; }
        catch { /* jogo sem a lista: os legados acima já cobrem o comum */ }
        for (int id = 0; id < trackable; id++)
        {
            string? path = null;
            try { path = SoundID.GetTrackableLegacySoundPath(id); }
            catch { break; }
            if (string.IsNullOrEmpty(path)) continue;
            string name = Canonical(Path.GetFileNameWithoutExtension(
                path.Replace('\\', '/').TrimEnd('/')));
            if (filesByName.TryGetValue(name, out string? file))
                Add(SoundID.Trackable, id, file, name);
        }

        if (ByKey.Count > 0 || MusicFiles.Count > 0)
            Log.Info($"Sound packs: {ByKey.Count} effect(s), {MusicFiles.Count} music track(s) " +
                     $"from {packs.Length} pack(s)");
    }

    static string[] PackFolders()
    {
        var buffer = new byte[64 * 1024];
        int length;
        fixed (byte* outPtr = buffer)
            length = Host.Native()->SoundPackInfo(outPtr, buffer.Length);
        if (length <= 0) return Array.Empty<string>();
        string text = Encoding.UTF8.GetString(buffer, 0, Math.Min(length, buffer.Length - 1));
        return text.Split('\n', StringSplitOptions.RemoveEmptyEntries);
    }

    static IEnumerable<string> AudioFiles(string folder)
    {
        if (!Directory.Exists(folder)) yield break;
        string[] files;
        try { files = Directory.GetFiles(folder, "*", SearchOption.AllDirectories); }
        catch { yield break; }
        Array.Sort(files, StringComparer.OrdinalIgnoreCase);
        foreach (string file in files)
            if (Array.IndexOf(Extensions, Path.GetExtension(file).ToLowerInvariant()) >= 0)
                yield return file;
    }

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

    /// <summary>Nome canônico do arquivo -> pares (tipo, estilo) do jogo.</summary>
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
            // Zombie_0 é também o gemido ambiente (tipo ZombieMoan).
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
                // Chamadas antigas usam estilo 0 ou 1 para som único.
                yield return (type, style == 1 ? 0 : 1);
                yield break;
            }
    }
}
