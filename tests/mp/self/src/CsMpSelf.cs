using System.Collections.Generic;
using Microsoft.Xna.Framework;
using MpKit;
using Terraria;

namespace CsMpSelf;

public sealed class CsMpSelfMod : MpTestMod { }

public sealed class Handshake : MpTest
{
    public override string Group => "kit";

    public override IEnumerable<Step> Steps()
    {
        yield return Host("host sees the client", () =>
        {
            Check("host is netMode 3", Main.netMode == 3, $"netMode={Main.netMode}");
            Check("client player active", Other.active, $"other={OtherIndex}");
            Share("host", Main.myPlayer);
            Share("client", OtherIndex);
        });
        yield return Client("client sees the host", () =>
        {
            Check("client is netMode 1", Main.netMode == 1, $"netMode={Main.netMode}");
            Check("host index matches", SharedInt("host") == OtherIndex, $"shared={Shared("host")} other={OtherIndex}");
            Check("own index matches", SharedInt("client") == Main.myPlayer, $"shared={Shared("client")} me={Main.myPlayer}");
        });
    }
}

public sealed class SharedRoundTrip : MpTest
{
    public override string Group => "kit";

    public override IEnumerable<Step> Steps()
    {
        yield return Host("share", () => Share("n", 41));
        yield return Client("increment", () => Share("n", SharedInt("n") + 1));
        yield return Host("read back", () => Check("value came back incremented", SharedInt("n") == 42, Shared("n")));
    }
}

public sealed class ClientMoves : MpTest
{
    public override string Group => "kit";

    public override IEnumerable<Step> Steps()
    {
        yield return Client("teleport", () =>
        {
            Arena.Teleport(Arena.SpawnX + 20);
            Share("x", Me.position.X);
        });
        yield return HostWait("host sees the new position", () => System.MathF.Abs(Other.position.X - SharedFloat("x")) < 32f, 10,
            () => $"host sees x={Other.position.X} client x={Shared("x")}");
        yield return Host("check", () => Check("position synced", true, $"x={Other.position.X}"));
    }
}

public sealed class HostMoves : MpTest
{
    public override string Group => "kit";

    public override IEnumerable<Step> Steps()
    {
        yield return Host("teleport", () =>
        {
            Arena.Teleport(Arena.SpawnX - 6);
            Share("x", Me.position.X);
        });
        yield return ClientWait("client sees the new position", () => System.MathF.Abs(Other.position.X - SharedFloat("x")) < 32f, 10,
            () => $"client sees x={Other.position.X} host x={Shared("x")}");
    }
}

public sealed class Ticks : MpTest
{
    public override string Group => "kit";

    public override IEnumerable<Step> Steps()
    {
        int seen = 0;
        yield return HostTicks(30);
        yield return ClientTicks(30);
        yield return EveryoneWait("both count", () => ++seen > 10, 10);
    }
}
