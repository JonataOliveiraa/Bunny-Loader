using System;
using System.Collections.Generic;
using System.IO;
using BunnyLoader.Compiler;

namespace BunnyLoader;

// Credits: Bloa (CoraCora), on-device .fx compiler for Bunny Loader.
// The work is in BunnyLoader.Compiler/FxBuild.cs, shared with the compile step before the game.
internal static unsafe class FxCompiler
{
    static FxCompiler() => FxBuild.UseNative(Host.Native()->FxCompile, Host.Native()->FxCompileFree);

    internal static byte[] Compile(byte[] source, string name) => Checked(FxBuild.Compile(source, name), name);

    // stamps: the file and what it includes, so Reload sees a changed include
    internal static byte[] Load(string path, string root, string name, Dictionary<string, DateTime> stamps)
    {
        FxBuild.Result? result = FxBuild.Cached(root, path);
        if (result == null)
        {
            Log.Info($"fxc: compiling {name}");
            result = FxBuild.Build(root, path, name);
        }
        foreach (string file in result.Files.Keys) stamps[file] = File.GetLastWriteTimeUtc(file);
        return Checked(result, name);
    }

    static byte[] Checked(FxBuild.Result result, string name)
    {
        if (result.Data == null) throw new InvalidDataException($"FxcEffect: {name} did not compile:\n{result.Messages}");
        if (result.Messages.Length > 0) Log.Warn($"fxc: {name}: {result.Messages}");
        return result.Data;
    }
}
