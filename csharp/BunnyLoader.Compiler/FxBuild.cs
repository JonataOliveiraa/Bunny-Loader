using System;
using System.Collections.Generic;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.RegularExpressions;

namespace BunnyLoader.Compiler;

// Credits: Bloa (CoraCora), on-device .fx compiler for Bunny Loader.
// Compiles the .fx files of a mod to bin/fx, before the game (NativeEntry) or in it (FxcEffect).
public static unsafe class FxBuild
{
    public const string Folder = "fx";

    // same text in EffectBuild.kt; change both when the compiler's output changes
    const string StampHeader = "bl-fx 1";
    const string Missing = "-";
    const int LogCapacity = 8192;
    const int MaxDepth = 32;
    const int MaxIncludes = 256;

    static readonly Regex Located = new(@"^(.+?):(\d+):(\d+): (\w+): (.*)$", RegexOptions.CultureInvariant);

    static delegate* unmanaged<byte*, int, byte*, delegate* unmanaged<byte*, void*, void*, void**, int*, int>, delegate* unmanaged<void*, void*, void>, void*, byte**, byte*, int, int> compiler;
    static delegate* unmanaged<byte*, int, byte*, delegate* unmanaged<byte*, void*, void*, void**, int*, int>, delegate* unmanaged<void*, void*, void>, void*, byte**, int*, byte**, int> library;
    static delegate* unmanaged<byte*, void> release;

    public static void UseNative(void* compile, void* free)
    {
        compiler = (delegate* unmanaged<byte*, int, byte*, delegate* unmanaged<byte*, void*, void*, void**, int*, int>, delegate* unmanaged<void*, void*, void>, void*, byte**, byte*, int, int>)compile;
        release = (delegate* unmanaged<byte*, void>)free;
    }

    // libvkd3d-shader.so by its path, for a host without FxCompiler.cpp (BL Editor); the functions of bl_fx.h
    public static void UseLibrary(string path)
    {
        nint handle = NativeLibrary.Load(path);
        library = (delegate* unmanaged<byte*, int, byte*, delegate* unmanaged<byte*, void*, void*, void**, int*, int>, delegate* unmanaged<void*, void*, void>, void*, byte**, int*, byte**, int>)NativeLibrary.GetExport(handle, "bl_fx_compile");
        release = (delegate* unmanaged<byte*, void>)NativeLibrary.GetExport(handle, "bl_fx_free");
    }

    public sealed class Result
    {
        public byte[]? Data { get; internal set; }

        public string Messages { get; internal set; } = "";

        // full path of the .fx and of each file it includes, with the hash of what was read
        public Dictionary<string, string> Files { get; } = new(StringComparer.Ordinal);

        internal Dictionary<string, string> Names { get; } = new(StringComparer.Ordinal);
    }

    // like fxc.exe, an #include starts at the folder of the file that has it
    sealed class Includes
    {
        internal string? Path;
        internal string? Root;
        internal required Result Result;
        internal readonly Dictionary<nint, string> Open = new();
        internal readonly List<string> Errors = new();
        internal int Count;

        internal byte[]? Read(string name, nint parent, out string full)
        {
            full = "";
            if (Path == null || Root == null) return Fail(name, "only a .fx file of a mod can include files");
            string from = parent == 0 ? Path : Open[parent];
            string root = WithSlash(Root);
            full = System.IO.Path.GetFullPath(System.IO.Path.Combine(System.IO.Path.GetDirectoryName(from)!, name.Replace('\\', '/')));
            if (!full.StartsWith(root, StringComparison.Ordinal)) return Fail(name, "it is outside the mod");
            if (Open.Count >= MaxDepth || ++Count > MaxIncludes) return Fail(name, "too many includes (a file that includes itself?)");
            Result.Names[name] = full;
            if (!File.Exists(full))
            {
                Result.Files[full] = Missing;
                return Fail(name, $"no file {Relative(root, full)} in the mod");
            }
            byte[] data = File.ReadAllBytes(full);
            Result.Files[full] = ModBuild.Sha256(data);
            return data;
        }

        byte[]? Fail(string name, string reason)
        {
            string line = $"#include \"{name}\": {reason}";
            if (!Errors.Contains(line)) Errors.Add(line);
            return null;
        }
    }

    [UnmanagedCallersOnly]
    static int OpenInclude(byte* name, void* parent, void* context, void** data, int* size)
    {
        var includes = (Includes)GCHandle.FromIntPtr((nint)context).Target!;
        try
        {
            byte[]? file = includes.Read(Marshal.PtrToStringUTF8((nint)name) ?? "", (nint)parent, out string full);
            if (file == null) return -1;
            ReadOnlySpan<byte> text = file;
            if (text.StartsWith(new byte[] { 0xEF, 0xBB, 0xBF })) text = text[3..];
            void* copy = NativeMemory.Alloc((nuint)Math.Max(text.Length, 1));
            text.CopyTo(new Span<byte>(copy, text.Length));
            includes.Open[(nint)copy] = full;
            *data = copy;
            *size = text.Length;
            return 0;
        }
        catch (Exception e)
        {
            includes.Errors.Add(e.Message);
            return -1;
        }
    }

    [UnmanagedCallersOnly]
    static void CloseInclude(void* data, void* context)
    {
        ((Includes)GCHandle.FromIntPtr((nint)context).Target!).Open.Remove((nint)data);
        NativeMemory.Free(data);
    }

    // Data is null when it did not compile. path and root are for #include; without them it is refused.
    public static Result Compile(byte[] source, string name, string? path = null, string? root = null)
    {
        if (compiler == null && library == null) throw new InvalidOperationException("the .fx compiler is not set");
        var result = new Result();
        if (path != null) result.Files[System.IO.Path.GetFullPath(path)] = ModBuild.Sha256(source);
        byte* compiled = null;
        nint utf8 = Marshal.StringToCoTaskMemUTF8(name);
        var includes = new Includes { Path = path, Root = root, Result = result };
        GCHandle handle = GCHandle.Alloc(includes);
        try
        {
            int size = Call(source, (byte*)utf8, (void*)GCHandle.ToIntPtr(handle), &compiled, out string messages);
            result.Messages = messages.Trim();
            if (includes.Errors.Count > 0) result.Messages = string.Join('\n', includes.Errors) + "\n" + result.Messages;
            if (size > 0) result.Data = new ReadOnlySpan<byte>(compiled, size).ToArray();
            return result;
        }
        finally
        {
            handle.Free();
            Marshal.FreeCoTaskMem(utf8);
            if (compiled != null) release(compiled);
        }
    }

    // the size of the effect, or 0
    static int Call(byte[] source, byte* name, void* context, byte** compiled, out string messages)
    {
        fixed (byte* s = source)
        {
            if (library == null)
            {
                byte[] log = new byte[LogCapacity];
                fixed (byte* l = log)
                {
                    int length = compiler(s, source.Length, name, &OpenInclude, &CloseInclude, context, compiled, l, LogCapacity);
                    messages = Marshal.PtrToStringUTF8((nint)l) ?? "";
                    return length;
                }
            }
            if (source.Length == 0)
            {
                messages = "empty source";
                return 0;
            }
            int size = 0;
            byte* text = null;
            int status = library(s, source.Length, name, &OpenInclude, &CloseInclude, context, compiled, &size, &text);
            messages = Marshal.PtrToStringUTF8((nint)text) ?? "";
            if (text != null) release(text);
            return status >= 0 ? size : 0;
        }
    }

    // what bin/fx has for this .fx, or null when it, an include or the compiler changed
    public static Result? Cached(string root, string path)
    {
        string output = OutputPath(root, path), stampPath = output + ".build";
        try
        {
            if (!File.Exists(stampPath)) return null;
            string[] stamp = File.ReadAllLines(stampPath);
            if (stamp.Length < 3 || stamp[0] != StampHeader || !stamp[1].StartsWith("ok ", StringComparison.Ordinal)) return null;
            var result = new Result();
            for (int i = 2; i < stamp.Length; i++)
            {
                int space = stamp[i].IndexOf(' ');
                if (space <= 0) return null;
                string full = Path.GetFullPath(Path.Combine(root, stamp[i][(space + 1)..])), hash = stamp[i][..space];
                if (!File.Exists(full) || ModBuild.Sha256(File.ReadAllBytes(full)) != hash) return null;
                result.Files[full] = hash;
            }
            if (!result.Files.ContainsKey(Path.GetFullPath(path))) return null;
            byte[] data = File.ReadAllBytes(output);
            if (ModBuild.Sha256(data) != stamp[1][3..]) return null;
            result.Data = data;
            return result;
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { return null; }
    }

    public static Result Build(string root, string path, string name)
    {
        Result result = Compile(File.ReadAllBytes(path), name, path, root);
        Save(root, path, result, result.Data == null ? "failed" : "ok " + ModBuild.Sha256(result.Data));
        return result;
    }

    static void Save(string root, string path, Result result, string status)
    {
        string output = OutputPath(root, path);
        try
        {
            var stamp = new StringBuilder(StampHeader).Append('\n');
            stamp.Append(status).Append('\n');
            foreach (var (file, hash) in result.Files) stamp.Append(hash).Append(' ').Append(Relative(WithSlash(root), file)).Append('\n');
            if (result.Data != null) ModBuild.WriteAtomic(output, result.Data);
            ModBuild.WriteAtomic(output + ".build", Encoding.UTF8.GetBytes(stamp.ToString()));
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { }
    }

    // a file that only others include has no technique, and does not compile alone
    static bool IsEffect(byte[] source) => source.AsSpan().IndexOf("technique"u8) >= 0;

    // every .fx of the mod without its .fxc next to it, which wins; strict: a bad one fails the build
    public static BuildResult BuildAll(string root, bool strict)
    {
        var watch = System.Diagnostics.Stopwatch.StartNew();
        var errors = new List<string>();
        var warnings = new List<string>();
        int files = 0, compiled = 0;
        foreach (string relative in ModBuild.Effects(root))
        {
            string path = Path.Combine(root, relative);
            if (File.Exists(path + "c")) continue;
            byte[] source = File.ReadAllBytes(path);
            if (!IsEffect(source))
            {
                var none = new Result();
                none.Files[Path.GetFullPath(path)] = ModBuild.Sha256(source);
                Save(root, path, none, "none");
                continue;
            }
            files++;
            if (Cached(root, path) != null) continue;
            compiled++;
            Result result = Build(root, path, relative);
            foreach (string line in result.Messages.Split('\n', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
                (result.Data == null && strict ? errors : warnings).Add(Located.IsMatch(line) ? LikeCSharp(root, line, result) : $"{relative}: {line}");
            if (result.Data == null && result.Messages.Length == 0) (strict ? errors : warnings).Add($"{relative}: did not compile");
        }
        var build = new BuildResult
        {
            Success = errors.Count == 0, Compiled = compiled > 0, Reason = $"{compiled} of {files} .fx compiled",
            Files = files, Milliseconds = watch.ElapsedMilliseconds,
        };
        build.Errors.AddRange(errors);
        build.Warnings.AddRange(warnings);
        return build;
    }

    // file.fx:1:2: E5000: text -> file.fx(1,2): E5000: text, the form BL Editor opens, with an include's path in the mod
    static string LikeCSharp(string root, string line, Result result)
    {
        Match m = Located.Match(line);
        string file = m.Groups[1].Value;
        if (result.Names.TryGetValue(file, out string? full)) file = Relative(WithSlash(root), full);
        return $"{file}({m.Groups[2].Value},{m.Groups[3].Value}): {m.Groups[4].Value}: {m.Groups[5].Value}";
    }

    static string OutputPath(string root, string path) =>
        Path.Combine(root, ModBuild.OutputFolder, Folder, Relative(WithSlash(root), Path.GetFullPath(path)) + "c");

    static string WithSlash(string root) => Path.TrimEndingDirectorySeparator(Path.GetFullPath(root)) + Path.DirectorySeparatorChar;

    static string Relative(string root, string full) => (full.StartsWith(root, StringComparison.Ordinal) ? full[root.Length..] : full).Replace('\\', '/');
}
