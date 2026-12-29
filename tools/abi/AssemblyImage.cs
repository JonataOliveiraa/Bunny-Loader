using System.IO.Compression;
using System.Reflection.Metadata;
using System.Reflection.PortableExecutable;

namespace AbiCheck;

sealed class AssemblyImage : IDisposable
{
    const string RuntimeEntry = "assets/dotnet/BunnyLoader.dll";

    readonly PEReader pe;

    public MetadataReader Reader { get; }

    public string Source { get; }

    public string Name { get; }

    public Version Version { get; }

    public Guid Mvid { get; }

    AssemblyImage(PEReader pe, string source)
    {
        this.pe = pe;
        Reader = pe.GetMetadataReader();
        Source = source;

        AssemblyDefinition assembly = Reader.GetAssemblyDefinition();
        Name = Reader.GetString(assembly.Name);
        Version = assembly.Version;
        Mvid = Reader.GetGuid(Reader.GetModuleDefinition().Mvid);
    }

    public void Dispose() => pe.Dispose();

    public override string ToString() => $"{Source} ({Name} {Version})";

    public static AssemblyImage OpenRuntime(string path)
    {
        if (!IsZip(path)) return FromBytes(File.ReadAllBytes(path), Display(path)) ?? throw new InvalidDataException($"{path} has no .NET metadata");

        using ZipArchive zip = ZipFile.OpenRead(path);
        List<ZipArchiveEntry> entries = zip.Entries.Where(e => e.FullName.EndsWith(RuntimeEntry, StringComparison.OrdinalIgnoreCase)).ToList();

        if (entries.Count == 0) throw new InvalidDataException($"{path} has no {RuntimeEntry}");
        if (entries.Count > 1) throw new InvalidDataException($"{path} has more than one {RuntimeEntry}: {string.Join(", ", entries.Select(e => e.FullName))}");

        ZipArchiveEntry entry = entries[0];
        return FromBytes(ReadEntry(entry), $"{Display(path)}!{entry.FullName}") ?? throw new InvalidDataException($"{entry.FullName} in {path} has no .NET metadata");
    }

    public static IEnumerable<(string Source, AssemblyImage? Image)> OpenMods(string path)
    {
        if (Directory.Exists(path))
        {
            foreach (string file in Directory.EnumerateFiles(path, "*.dll", SearchOption.AllDirectories).Order(StringComparer.OrdinalIgnoreCase))
            {
                yield return (Display(file), FromBytes(File.ReadAllBytes(file), Display(file)));
            }

            yield break;
        }

        if (!File.Exists(path)) throw new FileNotFoundException($"{path} does not exist");

        if (!IsZip(path))
        {
            yield return (Display(path), FromBytes(File.ReadAllBytes(path), Display(path)));
            yield break;
        }

        using ZipArchive zip = ZipFile.OpenRead(path);
        foreach (ZipArchiveEntry entry in zip.Entries.Where(e => e.FullName.EndsWith(".dll", StringComparison.OrdinalIgnoreCase)).OrderBy(e => e.FullName, StringComparer.OrdinalIgnoreCase))
        {
            string source = $"{Display(path)}!{entry.FullName}";
            yield return (source, FromBytes(ReadEntry(entry), source));
        }
    }

    static AssemblyImage? FromBytes(byte[] bytes, string source)
    {
        var pe = new PEReader(new MemoryStream(bytes, writable: false));

        try
        {
            if (pe.HasMetadata && pe.GetMetadataReader().IsAssembly) return new AssemblyImage(pe, source);
        }
        catch (BadImageFormatException)
        {
        }

        pe.Dispose();
        return null;
    }

    static byte[] ReadEntry(ZipArchiveEntry entry)
    {
        using Stream stream = entry.Open();
        var buffer = new MemoryStream(checked((int)entry.Length));
        stream.CopyTo(buffer);
        return buffer.ToArray();
    }

    static bool IsZip(string path)
    {
        using FileStream file = File.OpenRead(path);
        Span<byte> magic = stackalloc byte[4];
        return file.Read(magic) == 4 && magic[0] == 'P' && magic[1] == 'K' && magic[2] == 3 && magic[3] == 4;
    }

    public static string Display(string path)
    {
        string full = Path.GetFullPath(path);
        string relative = Path.GetRelativePath(Environment.CurrentDirectory, full);
        return relative.StartsWith("..", StringComparison.Ordinal) ? full : relative;
    }
}
