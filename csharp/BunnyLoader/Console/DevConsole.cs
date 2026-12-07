using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Runtime.CompilerServices;
using System.Runtime.Loader;
using System.Threading;
using System.Threading.Tasks;
using BunnyLoader.Compiler;
using Terraria.ModLoader;

namespace BunnyLoader;

internal static unsafe class DevConsole
{
    const string ResetCommand = "#reset";

    static readonly ConcurrentQueue<object> Ready = new();
    static readonly object ResetMarker = new();
    static readonly object Gate = new();
    static readonly object Roslyn = new();
    static readonly Dictionary<string, Assembly> Loaded = new();
    static readonly List<Running> Pending = new();
    static readonly ConsoleGlobals Globals = new();

    static Task worker = Task.CompletedTask;
    static ScriptSession? session;
    static object?[] states = NewStates();
    static int executed;
    static List<string>? references;
    static string[]? usings;
    static bool resolving;
    static CompletionRequest? wanted;
    static int completing;

    static readonly string[] Candidates =
    {
        "System", "System.Collections.Generic", "System.Linq",
        "Microsoft.Xna.Framework", "Terraria", "Terraria.ID", "Terraria.ModLoader", "BunnyLoader",
    };

    public static void Submit(string code)
    {
        if (code.Trim() == ResetCommand)
        {
            Enqueue(() =>
            {
                lock (Gate) session = null;
                return ResetMarker;
            });
            return;
        }

        List<string> refs = References();
        string[] open = Usings();
        Enqueue(() => Compile(code, refs, open));
    }

    public static void Complete(string code, int cursor, int serial)
    {
        Interlocked.Exchange(ref wanted, new CompletionRequest(code, cursor, serial, References(), Usings()));
        if (Interlocked.CompareExchange(ref completing, 1, 0) == 0) Task.Run(CompleteLoop);
    }

    public static void Tick()
    {
        while (Ready.TryDequeue(out object? item))
        {
            if (ReferenceEquals(item, ResetMarker)) Reset();
            else Run((ScriptSubmission)item);
        }

        if (Pending.Count > 0) Pending.RemoveAll(running => running.Task.IsCompleted && Report(running.Task, running.HasResult));
    }

    static void Enqueue(Func<object> work)
    {
        lock (Gate)
        {
            worker = worker.ContinueWith(_ =>
            {
                object result;
                try
                {
                    result = work();
                }
                catch (Exception e)
                {
                    var failed = new ScriptSubmission();
                    failed.Errors.Add(e.Message);
                    result = failed;
                }
                Ready.Enqueue(result);
            }, TaskScheduler.Default);
        }
    }

    [MethodImpl(MethodImplOptions.NoInlining)]
    static object Compile(string code, List<string> refs, string[] open)
    {
        lock (Roslyn) return Session(refs, open).Compile(code);
    }

    [MethodImpl(MethodImplOptions.NoInlining)]
    static IReadOnlyList<string> Suggest(CompletionRequest request)
    {
        lock (Roslyn) return Session(request.References, request.Usings).Complete(request.Code, request.Cursor);
    }

    static ScriptSession Session(List<string> refs, string[] open)
    {
        lock (Gate) return session ??= new ScriptSession(refs, open, typeof(ConsoleGlobals));
    }

    static void CompleteLoop()
    {
        while (true)
        {
            CompletionRequest? request = Interlocked.Exchange(ref wanted, null);
            if (request == null)
            {
                Volatile.Write(ref completing, 0);
                if (Volatile.Read(ref wanted) == null || Interlocked.CompareExchange(ref completing, 1, 0) != 0) return;
                continue;
            }

            IReadOnlyList<string> items;
            try
            {
                items = Suggest(request);
            }
            catch (Exception)
            {
                items = Array.Empty<string>();
            }
            Print('c', request.Serial + "\n" + string.Join("\n", items));
        }
    }

    static void Reset()
    {
        states = NewStates();
        executed = 0;
        Pending.Clear();
        Print('h', "C#: new session");
    }

    static object?[] NewStates()
    {
        var array = new object?[16];
        array[0] = Globals;
        return array;
    }

    static void Run(ScriptSubmission submission)
    {
        if (submission.Errors.Count > 0)
        {
            foreach (string error in submission.Errors) Print('x', "C# " + error);
            return;
        }
        if (submission.Assembly == null) return;

        try
        {
            Assembly assembly = Load(submission);
            MethodInfo factory = assembly.GetType(submission.EntryType, true)!
                .GetMethod(submission.EntryMethod, BindingFlags.Public | BindingFlags.NonPublic | BindingFlags.Static)!;

            executed++;
            if (states.Length <= executed + 1) Array.Resize(ref states, states.Length * 2);

            var task = (Task<object>)factory.Invoke(null, new object?[] { states })!;
            if (task.IsCompleted) Report(task, submission.HasResult);
            else Pending.Add(new Running(task, submission.HasResult));
        }
        catch (TargetInvocationException e) when (e.InnerException != null)
        {
            Print('x', e.InnerException.ToString());
        }
        catch (Exception e)
        {
            Print('x', e.ToString());
        }
    }

    static bool Report(Task<object> task, bool hasResult)
    {
        if (task.IsFaulted) Print('x', (task.Exception!.InnerException ?? task.Exception).ToString());
        else if (task.IsCanceled) Print('x', "C#: the code was canceled");
        else if (hasResult) Print('r', Format(task.Result));
        return true;
    }

    static Assembly Load(ScriptSubmission submission)
    {
        if (!resolving)
        {
            AssemblyLoadContext.Default.Resolving += Resolve;
            resolving = true;
        }

        using var stream = new MemoryStream(submission.Assembly!);
        Assembly assembly = AssemblyLoadContext.Default.LoadFromStream(stream);
        lock (Loaded) Loaded[submission.AssemblyName] = assembly;
        return assembly;
    }

    static Assembly? Resolve(AssemblyLoadContext context, AssemblyName name)
    {
        lock (Loaded) return name.Name != null && Loaded.TryGetValue(name.Name, out Assembly? found) ? found : null;
    }

    internal static string Format(object? value) => value switch
    {
        null => "null",
        string s => "\"" + s + "\"",
        bool b => b ? "true" : "false",
        _ => value.ToString() ?? "",
    };

    internal static void Print(char kind, string text)
    {
        byte* utf8 = Host.Utf8(text);
        try
        {
            Host.Native()->ConsolePrint(kind, utf8);
        }
        finally
        {
            Host.FreeUtf8(utf8);
        }
    }

    static List<string> References()
    {
        if (references != null) return references;
        List<string> list = ModBuild.References(AppContext.BaseDirectory);
        foreach (Mod mod in Host.Mods)
        {
            string path = mod.GetType().Assembly.Location;
            if (path.Length > 0 && !list.Contains(path)) list.Add(path);
        }
        return references = list;
    }

    static string[] Usings()
    {
        if (usings != null) return usings;
        var present = new HashSet<string>(typeof(Host).Assembly.GetTypes().Select(t => t.Namespace ?? ""));
        return usings = Candidates.Where(ns => ns.StartsWith("System", StringComparison.Ordinal) || present.Contains(ns)).ToArray();
    }

    sealed record Running(Task<object> Task, bool HasResult);

    sealed record CompletionRequest(string Code, int Cursor, int Serial, List<string> References, string[] Usings);
}
