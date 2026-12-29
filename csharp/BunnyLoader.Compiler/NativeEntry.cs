using System;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;

namespace BunnyLoader.Compiler;

public static unsafe class NativeEntry
{
    [UnmanagedCallersOnly]
    static byte* Build(byte* entry, byte* runtimeDir, int force) => Run(entry, runtimeDir, null, force);

    [UnmanagedCallersOnly]
    static byte* Build(byte* entry, byte* runtimeDir, byte* modReferences, int force) => Run(entry, runtimeDir, modReferences, force);

    // compile, free: bl::graphics::fxCompile and fxCompileFree
    [UnmanagedCallersOnly]
    static byte* BuildEffects(byte* folder, void* compile, void* free, int strict)
    {
        FxBuild.UseNative(compile, free);
        return RunEffects(folder, null, strict);
    }

    // library: libvkd3d-shader.so; BL Editor calls this one
    [UnmanagedCallersOnly]
    static byte* BuildEffects(byte* folder, byte* library, int strict) => RunEffects(folder, library, strict);

    static byte* RunEffects(byte* folder, byte* library, int strict)
    {
        string report;
        try
        {
            if (library != null) FxBuild.UseLibrary(Marshal.PtrToStringUTF8((IntPtr)library)!);
            report = FxBuild.BuildAll(Marshal.PtrToStringUTF8((IntPtr)folder)!, strict != 0).ToReport();
        }
        catch (Exception e)
        {
            report = "status failed\nerror " + BuildResult.OneLine(e.GetType().Name + ": " + e.Message) + "\n";
        }
        return (byte*)Marshal.StringToCoTaskMemUTF8(report);
    }

    static byte* Run(byte* entry, byte* runtimeDir, byte* modReferences, int force)
    {
        var text = new StringBuilder();
        try
        {
            string entryPath = Marshal.PtrToStringUTF8((IntPtr)entry)!;
            string runtime = Marshal.PtrToStringUTF8((IntPtr)runtimeDir)!;
            string[] mods = (Marshal.PtrToStringUTF8((IntPtr)modReferences) ?? "").Split('\n', StringSplitOptions.RemoveEmptyEntries);
            BuildResult r = ModCompiler.Build(Path.GetDirectoryName(entryPath)!, Path.GetFileName(entryPath),
                ModBuild.References(runtime), force != 0, mods);
            text.Append(r.ToReport());
        }
        catch (Exception e)
        {
            text.Clear();
            text.Append("status failed\nerror ").Append(BuildResult.OneLine(e.GetType().Name + ": " + e.Message)).Append('\n');
        }
        return (byte*)Marshal.StringToCoTaskMemUTF8(text.ToString());
    }
}
