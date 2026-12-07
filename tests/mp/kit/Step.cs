using System;

namespace MpKit;

[Flags]
public enum Side
{
    Host = 1,
    Client = 2,
    Everyone = Host | Client
}

public sealed class MpFail : Exception
{
    public MpFail(string message) : base(message) { }
}

public sealed class Step
{
    public readonly Side Side;
    public readonly string Name;
    public readonly Func<bool> Run;
    public readonly double Timeout;
    public Func<string>? Why;
    public bool Always;

    public Step(Side side, string name, Func<bool> run, double timeout)
    {
        Side = side;
        Name = name;
        Run = run;
        Timeout = timeout;
    }

    public Step Cleanup()
    {
        Always = true;
        return this;
    }

    public Step Explain(Func<string> why)
    {
        Why = why;
        return this;
    }
}
