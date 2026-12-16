using System;
using System.Collections.Generic;
using System.Globalization;
using System.Text;
using Microsoft.Xna.Framework;
using Terraria;

namespace MpKit;

public abstract class MpTest
{
    public virtual string Group => "mp";

    public virtual string Name => Kebab(GetType().Name);

    public string Id => $"{Group}/{Name}";

    public virtual int Order => 0;

    public virtual bool NeedsClient => true;

    internal MpRunner Runner = null!;

    public abstract IEnumerable<Step> Steps();

    public virtual MpTest Fresh() => (MpTest)Activator.CreateInstance(GetType())!;

    public static bool IsHost => (Main.netMode & 2) != 0;

    public static bool IsClient => Main.netMode == 1;

    public static Player Me => Main.LocalPlayer;

    public static Player Other
    {
        get
        {
            for (int i = 0; i < 255; i++)
                if (i != Main.myPlayer && Main.player[i].active) return Main.player[i];
            throw new MpFail("no other player is connected");
        }
    }

    public static int OtherIndex => Other.whoAmI;

    public static int ClientIndex
    {
        get
        {
            if (IsClient) return Main.myPlayer;
            return OtherIndex;
        }
    }

    public static int HostIndex
    {
        get
        {
            if (IsHost) return Main.myPlayer;
            return OtherIndex;
        }
    }

    protected Step Host(string name, Action action, double timeout = 20) => new(Side.Host, name, () => { action(); return true; }, timeout);

    protected Step Client(string name, Action action, double timeout = 20) => new(Side.Client, name, () => { action(); return true; }, timeout);

    protected Step Everyone(string name, Action action, double timeout = 20) => new(Side.Everyone, name, () => { action(); return true; }, timeout);

    protected Step HostWait(string name, Func<bool> until, double timeout = 10, Func<string>? why = null) =>
        new Step(Side.Host, name, until, timeout) { Why = why };

    protected Step ClientWait(string name, Func<bool> until, double timeout = 10, Func<string>? why = null) =>
        new Step(Side.Client, name, until, timeout) { Why = why };

    protected Step EveryoneWait(string name, Func<bool> until, double timeout = 10, Func<string>? why = null) =>
        new Step(Side.Everyone, name, until, timeout) { Why = why };

    protected Step Settle(Side side, string name, Func<bool> done, double seconds = 6)
    {
        DateTime? start = null;
        return new Step(side, name, () =>
        {
            start ??= DateTime.UtcNow;
            return done() || (DateTime.UtcNow - start.Value).TotalSeconds >= seconds;
        }, seconds + 15);
    }

    protected Step On(Side side, string name, Action action, double timeout = 20) => new(side, name, () => { action(); return true; }, timeout);

    protected static Side OtherSide(Side side) => side == Side.Host ? Side.Client : Side.Host;

    protected static string SideName(Side side) => side == Side.Host ? "host" : "client";

    protected Step HostTicks(int ticks, string name = "wait")
    {
        int left = ticks;
        return new Step(Side.Host, $"{name} {ticks} ticks", () => --left <= 0, ticks / 10.0 + 20);
    }

    protected Step ClientTicks(int ticks, string name = "wait")
    {
        int left = ticks;
        return new Step(Side.Client, $"{name} {ticks} ticks", () => --left <= 0, ticks / 10.0 + 20);
    }

    protected Step Pause(double seconds, Side side = Side.Host)
    {
        DateTime? until = null;
        return new Step(side, $"pause {seconds}s", () =>
        {
            until ??= DateTime.UtcNow.AddSeconds(seconds);
            return DateTime.UtcNow >= until;
        }, seconds + 20);
    }

    protected void Expect(bool ok, string detail)
    {
        if (!ok) throw new MpFail(detail);
    }

    protected bool Check(string name, bool ok, string detail = "")
    {
        Runner.Check(this, name, ok ? "ok" : "FAIL", detail);
        return ok;
    }

    protected void Skip(string name, string detail) => Runner.Check(this, name, "SKIP", detail);

    protected void Share(string key, object value) => Runner.Shared[key] = Convert.ToString(value, CultureInfo.InvariantCulture) ?? "";

    protected string Shared(string key) => Runner.Shared.TryGetValue(key, out string? value) ? value : throw new MpFail($"nothing shared as '{key}'");

    protected int SharedInt(string key) => int.Parse(Shared(key), CultureInfo.InvariantCulture);

    protected float SharedFloat(string key) => float.Parse(Shared(key), CultureInfo.InvariantCulture);

    protected bool HasShared(string key) => Runner.Shared.ContainsKey(key);

    protected void Log(string text) => Runner.Log(this, text);

    protected void Marker(string text) => Runner.Log(null, text);

    protected int ReadyClients => Runner.ReadyCount;

    protected static string V(Vector2 v) => $"({v.X:0.#},{v.Y:0.#})";

    public static string Kebab(string name)
    {
        var sb = new StringBuilder();
        for (int i = 0; i < name.Length; i++)
        {
            char c = name[i];
            if (char.IsUpper(c) && i > 0 && !char.IsUpper(name[i - 1])) sb.Append('-');
            sb.Append(char.ToLowerInvariant(c));
        }
        return sb.ToString();
    }
}
