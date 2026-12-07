using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text.RegularExpressions;
using Terraria;
using Terraria.ModLoader;

namespace MpKit;

public sealed class MpRunner
{
    const byte MsgHello = 1, MsgBegin = 2, MsgDone = 3, MsgEnd = 4;
    const string Tag = "csmp";

    readonly MpTestMod mod;
    readonly object gate = new();
    List<MpTest>? tests;

    public readonly Dictionary<string, string> Shared = new();

    readonly HashSet<int> ready = new();
    DateTime readyAt;
    bool started, finished;
    int worldTicks;
    DateTime helloAt;

    int ti = -1, si;
    MpTest? current;
    List<Step>? steps;
    bool stepStarted, hostDone;
    DateTime stepAt, testAt;
    readonly Dictionary<int, (bool Ok, string Detail)> clientDone = new();
    readonly List<int> targets = new();
    string? failure;
    readonly List<(string Name, string Status, string Detail)> checks = new();
    int testsOk, testsFail, testsSkipped, checksOk, checksFail, checksSkipped;

    int cti = -1, csi = -1;
    bool begunSinceJoin, ended, hostLeaving;
    DateTime leaveAt, endedAt;
    MpTest? ctest;
    List<Step>? csteps;
    bool crunning;
    DateTime cstepAt;
    readonly List<(string Name, string Status, string Detail)> cchecks = new();

    public MpRunner(MpTestMod mod) => this.mod = mod;

    public static bool InWorld => !Main.gameMenu && Main.netMode != 0;

    public int ReadyCount
    {
        get
        {
            lock (gate) return ActiveClients();
        }
    }

    public void Log(MpTest? test, string text) => mod.Logger.Info($"{Tag} {(test == null ? "" : test.Id + " ")}{text}");

    List<MpTest> Build()
    {
        var patterns = new List<Regex>();
        string path = Path.Combine(mod.Folder, "select.txt");
        if (File.Exists(path))
            foreach (string line in File.ReadAllLines(path))
                if (line.Trim().Length > 0) patterns.Add(new Regex(line.Trim()));
        var list = mod.CreateTests().OrderBy(t => t.Order).ThenBy(t => t.Id, StringComparer.Ordinal).ToList();
        if (patterns.Count > 0) list = list.Where(t => patterns.Any(p => p.IsMatch(t.Id))).ToList();
        foreach (var t in list) t.Runner = this;
        return list;
    }

    public void Tick()
    {
        if (Main.gameMenu)
        {
            if (worldTicks > 0 && Main.netMode != 1 && ended) Log(null, "LOCAL ok host/left-the-world");
            if (worldTicks > 0) ClientLeft();
            worldTicks = 0;
            begunSinceJoin = false;
            return;
        }

        if (Main.netMode == 0) return;
        worldTicks++;
        lock (gate)
        {
            if (Main.netMode == 1) ClientTick();
            else HostTick();
        }
    }

    void Send(int to, Action<BinaryWriter> write)
    {
        ModPacket packet = mod.GetPacket(512);
        write(packet);
        packet.Send(to);
    }

    static void WriteShared(BinaryWriter w, Dictionary<string, string> shared)
    {
        w.Write(shared.Count);
        foreach (var (k, v) in shared)
        {
            w.Write(k);
            w.Write(v);
        }
    }

    static void ReadShared(BinaryReader r, Dictionary<string, string> into)
    {
        int n = r.ReadInt32();
        for (int i = 0; i < n; i++) into[r.ReadString()] = r.ReadString();
    }

    public void Handle(BinaryReader r, int from)
    {
        byte kind = r.ReadByte();
        if (kind >= 100)
        {
            mod.HandleOwn(kind, r, from);
            return;
        }

        lock (gate)
        {
            switch (kind)
            {
                case MsgHello when Main.netMode != 1:
                    if (ready.Add(from)) readyAt = DateTime.UtcNow;
                    Log(null, $"client {from} ready ({ready.Count})");
                    break;
                case MsgBegin when Main.netMode == 1:
                {
                    int t = r.ReadInt32(), s = r.ReadInt32();
                    ReadShared(r, Shared);
                    BeginOnClient(t, s);
                    break;
                }
                case MsgDone when Main.netMode != 1:
                {
                    int t = r.ReadInt32(), s = r.ReadInt32();
                    bool ok = r.ReadBoolean();
                    string detail = r.ReadString();
                    ReadShared(r, Shared);
                    int n = r.ReadInt32();
                    var got = new List<(string, string, string)>();
                    for (int i = 0; i < n; i++) got.Add((r.ReadString(), r.ReadString(), r.ReadString()));
                    if (t != ti || s != si) break;
                    foreach (var c in got) checks.Add(c);
                    clientDone[from] = (ok, detail);
                    break;
                }
                case MsgEnd when Main.netMode == 1:
                    ended = true;
                    endedAt = DateTime.UtcNow;
                    Log(null, $"END {r.ReadString()}");
                    break;
            }
        }
    }

    public void Check(MpTest test, string name, string status, string detail)
    {
        if (Main.netMode == 1) cchecks.Add((name, status, detail));
        else checks.Add((name, status, detail));
    }

    void ClientTick()
    {
        if (worldTicks > 90 && DateTime.UtcNow >= helloAt && !begunSinceJoin && !ended)
        {
            helloAt = DateTime.UtcNow.AddSeconds(5);
            Send(-1, w => w.Write(MsgHello));
        }

        if (!crunning || ctest == null || csteps == null) return;
        Step step = csteps[csi];
        bool done;
        string detail = "";
        bool ok = true;
        try { done = step.Run(); }
        catch (Exception e)
        {
            done = true;
            ok = false;
            detail = Describe(e);
        }

        if (!done && (DateTime.UtcNow - cstepAt).TotalSeconds > step.Timeout)
        {
            done = true;
            ok = false;
            detail = $"timed out on the client after {step.Timeout:0}s" + Why(step);
        }

        if (!done) return;
        crunning = false;
        if (!ok) Log(ctest, $"client step '{step.Name}' failed: {detail}");
        var sent = cchecks.ToList();
        cchecks.Clear();
        int t = cti, s = csi;
        Send(-1, w =>
        {
            w.Write(MsgDone);
            w.Write(t);
            w.Write(s);
            w.Write(ok);
            w.Write(detail);
            WriteShared(w, Shared);
            w.Write(sent.Count);
            foreach (var c in sent)
            {
                w.Write(c.Name);
                w.Write(c.Status);
                w.Write(c.Detail);
            }
        });
    }

    void ClientLeft()
    {
        if (Main.netMode == 1 || cti >= 0 || ended)
        {
            crunning = false;
            if (ended && (DateTime.UtcNow - endedAt).TotalSeconds < 120)
                Log(null, $"LOCAL ok client/back-to-menu-after-the-host-left mode={Main.menuMode} status=\"{Main.statusText}\"");
        }
    }

    void BeginOnClient(int t, int s)
    {
        begunSinceJoin = true;
        tests ??= Build();
        if (t < 0 || t >= tests.Count) return;
        if (t != cti)
        {
            cti = t;
            ctest = tests[t].Fresh();
            ctest.Runner = this;
            csteps = ctest.Steps().ToList();
        }

        csi = s;
        cchecks.Clear();
        cstepAt = DateTime.UtcNow;
        crunning = csteps != null && s < csteps.Count;
    }

    static string Describe(Exception e) => e is MpFail ? e.Message : $"{e.GetType().Name}: {e.Message.Split('\n')[0]}";

    static string Why(Step step)
    {
        if (step.Why == null) return "";
        try { return " (" + step.Why() + ")"; }
        catch (Exception e) { return $" (why threw {e.GetType().Name})"; }
    }

    int ActiveClients()
    {
        ready.RemoveWhere(i => i < 0 || i >= 255 || !Main.player[i].active);
        return ready.Count;
    }

    void HostTick()
    {
        if (finished)
        {
            if (hostLeaving && DateTime.UtcNow >= leaveAt)
            {
                hostLeaving = false;
                Log(null, "host leaves the world");
                WorldGen.SaveAndQuit();
            }

            return;
        }

        int clients = ActiveClients();
        if (!started)
        {
            if (worldTicks < 120 || clients < mod.ClientsAtStart || (DateTime.UtcNow - readyAt).TotalSeconds < 3) return;
            started = true;
            tests = Build();
            Log(null, $"START {tests.Count} test(s), {clients} client(s)");
            NextTest();
            return;
        }

        if (current == null || steps == null) return;
        Step step = steps[si];
        if (!stepStarted)
        {
            stepStarted = true;
            stepAt = DateTime.UtcNow;
            hostDone = (step.Side & Side.Host) == 0;
            clientDone.Clear();
            targets.Clear();
            if ((step.Side & Side.Client) != 0)
            {
                targets.AddRange(ready);
                if (targets.Count == 0)
                {
                    Fail($"step '{step.Name}' needs a client and none is connected");
                    return;
                }

                int t = ti, s = si;
                foreach (int c in targets)
                    Send(c, w =>
                    {
                        w.Write(MsgBegin);
                        w.Write(t);
                        w.Write(s);
                        WriteShared(w, Shared);
                    });
            }
        }

        if (!hostDone)
        {
            try { hostDone = step.Run(); }
            catch (Exception e)
            {
                Fail($"host step '{step.Name}': {Describe(e)}");
                return;
            }
        }

        double elapsed = (DateTime.UtcNow - stepAt).TotalSeconds;
        if (!hostDone && elapsed > step.Timeout)
        {
            Fail($"host step '{step.Name}' timed out after {step.Timeout:0}s" + Why(step));
            return;
        }

        foreach (int c in targets)
        {
            if (clientDone.TryGetValue(c, out var r))
            {
                if (!r.Ok)
                {
                    clientDone.Remove(c);
                    targets.Remove(c);
                    Fail($"client step '{step.Name}': {r.Detail}");
                    return;
                }

                continue;
            }

            if (!Main.player[c].active)
            {
                Fail($"client {c} left during '{step.Name}'");
                return;
            }

            if (elapsed > step.Timeout + 8)
            {
                Fail($"client {c} did not finish '{step.Name}' in {step.Timeout:0}s");
                return;
            }
        }

        if (!hostDone || targets.Any(c => !clientDone.ContainsKey(c))) return;
        Advance();
    }

    void Advance()
    {
        stepStarted = false;
        if (steps == null) return;
        si++;
        if (failure != null)
            while (si < steps.Count && !steps[si].Always) si++;
        if (si >= steps.Count) FinishTest();
    }

    void Fail(string detail)
    {
        if (failure == null)
        {
            failure = detail;
            Log(current, $"failed: {detail}");
        }

        Advance();
    }

    void NextTest()
    {
        while (true)
        {
            ti++;
            if (tests == null || ti >= tests.Count)
            {
                Finish();
                return;
            }

            MpTest proto = tests[ti];
            if (proto.NeedsClient && ActiveClients() == 0)
            {
                testsSkipped++;
                Log(null, $"RESULT SKIP {proto.Id} no client");
                continue;
            }

            current = proto.Fresh();
            current.Runner = this;
            try { steps = current.Steps().ToList(); }
            catch (Exception e)
            {
                steps = new List<Step>();
                failure = $"steps threw {Describe(e)}";
            }

            si = 0;
            stepStarted = false;
            checks.Clear();
            Shared.Clear();
            testAt = DateTime.UtcNow;
            Log(current, "begin");
            if (steps.Count == 0)
            {
                FinishTest();
                return;
            }

            return;
        }
    }

    void FinishTest()
    {
        MpTest test = current!;
        double seconds = (DateTime.UtcNow - testAt).TotalSeconds;
        if (checks.Count == 0 && failure == null) checks.Add(("completed", "ok", ""));
        foreach (var c in checks)
        {
            if (c.Status == "ok") checksOk++;
            else if (c.Status == "SKIP") checksSkipped++;
            else checksFail++;
            Log(null, $"CHECK {c.Status} {test.Id}/{c.Name.Replace(' ', '_')} {c.Detail}");
        }

        if (failure != null)
        {
            checksFail++;
            Log(null, $"CHECK FAIL {test.Id}/run {failure}");
        }

        bool ok = failure == null && checks.All(c => c.Status != "FAIL");
        if (ok) testsOk++;
        else testsFail++;
        Log(null, $"RESULT {(ok ? "ok" : "FAIL")} {test.Id} {seconds:0.0}s {failure ?? ""}");
        failure = null;
        current = null;
        steps = null;
        NextTest();
    }

    void Finish()
    {
        finished = true;
        string summary = $"pass={testsOk} fail={testsFail} skip={testsSkipped} checks={checksOk + checksFail} checkfail={checksFail} checkskip={checksSkipped}";
        foreach (int c in ready) Send(c, w =>
        {
            w.Write(MsgEnd);
            w.Write(summary);
        });
        Log(null, $"END {summary}");
        ended = true;
        if (File.Exists(Path.Combine(mod.Folder, "hostleave.txt")))
        {
            hostLeaving = true;
            leaveAt = DateTime.UtcNow.AddSeconds(4);
        }
    }
}
