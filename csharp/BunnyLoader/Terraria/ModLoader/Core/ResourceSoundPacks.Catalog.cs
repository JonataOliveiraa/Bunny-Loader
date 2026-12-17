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

}
