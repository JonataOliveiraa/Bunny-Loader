using System.Text;

namespace AbiCheck;

sealed class UsageException(string message) : Exception(message);

sealed class Options
{
    public const string Usage = """
        usage: dotnet run -c Release --project tools/abi -- [--old <apk|aab|dll>] [--new <apk|dll>] [--mods <dll|dir|zip>...] [--no-hints]

          --old       the last released runtime (default: out/bunny-loader-beta.apk, unless only --mods is given)
          --new       the runtime being checked (default: app/src/main/csharp/BunnyLoader/bin/Release/net10.0/BunnyLoader.dll)
          --mods      mod DLLs, folders searched for *.dll, or archives (.bl, .zip) whose .dll entries are checked against --new
          --no-hints  do not list what --new has under the same name
        """;

    const string OldDefault = "out/bunny-loader-beta.apk";
    const string NewDefault = "app/src/main/csharp/BunnyLoader/bin/Release/net10.0/BunnyLoader.dll";

    public string? Old { get; private set; }

    public string New { get; private set; } = "";

    public List<string> Mods { get; } = [];

    public bool Hints { get; private set; } = true;

    public bool Help { get; private set; }

    public static Options Parse(string[] args)
    {
        var options = new Options();
        string? current = null;

        for (int i = 0; i < args.Length; i++)
        {
            string arg = args[i];

            switch (arg)
            {
                case "--old":
                    options.Old = Value(args, ref i);
                    break;

                case "--new":
                    current = Value(args, ref i);
                    break;

                case "--mods":
                    int start = options.Mods.Count;
                    while (i + 1 < args.Length && !args[i + 1].StartsWith("--", StringComparison.Ordinal)) options.Mods.Add(args[++i]);
                    if (options.Mods.Count == start) throw new UsageException("--mods needs at least one path");
                    break;

                case "--no-hints":
                    options.Hints = false;
                    break;

                case "-h" or "--help":
                    options.Help = true;
                    return options;

                default:
                    throw new UsageException($"unknown argument {arg}");
            }
        }

        string? root = null;

        if (options.Old == null && options.Mods.Count == 0) options.Old = Path.Combine(root ??= Repository(), OldDefault);

        options.New = current ?? Path.Combine(root ?? Repository(), NewDefault);
        return options;
    }

    static string Value(string[] args, ref int i)
    {
        if (i + 1 >= args.Length) throw new UsageException($"{args[i]} needs a path");
        return args[++i];
    }

    static string Repository()
    {
        for (string? dir = Environment.CurrentDirectory; dir != null; dir = Path.GetDirectoryName(dir))
        {
            if (File.Exists(Path.Combine(dir, "app", "src", "main", "csharp", "BunnyLoader", "BunnyLoader.csproj"))) return dir;
        }

        throw new UsageException("not inside the Bunny Loader repository; pass --old and --new");
    }
}

static class Program
{
    static int Main(string[] args)
    {
        var output = new StreamWriter(Console.OpenStandardOutput(), new UTF8Encoding(false)) { AutoFlush = false };

        try
        {
            Options options = Options.Parse(args);

            if (options.Help)
            {
                output.WriteLine(Options.Usage);
                return 0;
            }

            return Run(options, output);
        }
        catch (UsageException e)
        {
            output.Flush();
            Console.Error.WriteLine(e.Message);
            Console.Error.WriteLine(Options.Usage);
            return 2;
        }
        catch (Exception e) when (e is IOException or InvalidDataException or BadImageFormatException or UnauthorizedAccessException)
        {
            output.Flush();
            Console.Error.WriteLine($"error: {e.Message}");
            return 2;
        }
        finally
        {
            output.Flush();
        }
    }

    static int Run(Options options, TextWriter output)
    {
        using AssemblyImage image = AssemblyImage.OpenRuntime(options.New);
        var current = new Surface(image);
        int failures = 0;

        if (options.Old != null)
        {
            using AssemblyImage oldImage = AssemblyImage.OpenRuntime(options.Old);

            if (oldImage.Mvid == image.Mvid) throw new InvalidDataException($"{oldImage.Source} and {image.Source} are the same build ({image.Mvid}); --old must be the last released version");

            var old = new Surface(oldImage);
            SurfaceReport report = SurfaceCheck.Run(old, current);

            SurfaceCheck.Print(output, report, old, current, options.Hints);
            failures += report.Failures;
        }

        if (options.Mods.Count > 0)
        {
            if (options.Old != null) output.WriteLine();
            output.WriteLine($"mods against {image}");

            foreach (string path in options.Mods)
            {
                int found = 0;

                foreach (var (source, mod) in AssemblyImage.OpenMods(path))
                {
                    using (mod)
                    {
                        ModReport report = ModCheck.Run(source, mod, current);
                        ModCheck.Print(output, report, options.Hints);
                        failures += report.Missing.Count;
                        found++;
                    }
                }

                if (found == 0) output.WriteLine($"{AssemblyImage.Display(path)}: no .dll found");
            }
        }

        output.WriteLine();
        output.WriteLine(failures == 0 ? "OK: nothing missing" : $"FAIL: {failures} missing");
        return failures == 0 ? 0 : 1;
    }
}
