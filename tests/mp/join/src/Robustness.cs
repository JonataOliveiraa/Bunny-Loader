using System.Collections.Generic;
using MpKit;
using Terraria;

namespace CsMpJoin;

public sealed class RejoinAfterCut : MpTest
{
    public override string Group => "m11";

    public override IEnumerable<Step> Steps()
    {
        yield return Client("mark the value and ask for the cut", () =>
        {
            Me.GetModPlayer<JoinPlayer>().Value = 31;
            Marker("CUT-NOW");
        });
        yield return HostWait("the host loses the client", () => Who.ByName("MPCliente") < 0, 60);
        yield return HostWait("the client comes back through the relay", () => Who.ByName("MPCliente") >= 0 && ReadyClients > 0, 180);
        yield return HostTicks(90);
        yield return Host("after the cut", () => Check("the client is back after a network cut", Who.ByName("MPCliente") >= 0));
        yield return Client("the client runs steps again", () => Check("client sees the host after the cut", Other.name == "BagTest", Other.name));
    }
}

public sealed class BackgroundClient : MpTest
{
    public override string Group => "m11";

    public override IEnumerable<Step> Steps()
    {
        yield return Client("go to the background", () => Marker("BG-CLIENT-NOW"));
        yield return Pause(25);
        yield return HostWait("the client is still there or back", () => Who.ByName("MPCliente") >= 0 && ReadyClients > 0, 120);
        yield return Client("after the pause", () =>
        {
            Check("the client keeps working after the background", Other.name == "BagTest", Other.name);
            Arena.Teleport(Arena.SpawnX + 14);
            Share("x", Me.position.X);
        });
        yield return Settle(Side.Host, "position", () => System.Math.Abs(Other.position.X - SharedFloat("x")) < 32, 8);
        yield return Host("host", () => Check("positions sync after the client returns", System.Math.Abs(Other.position.X - SharedFloat("x")) < 32, $"host sees {Other.position.X} client {Shared("x")}"));
    }
}

public sealed class BackgroundHost : MpTest
{
    public override string Group => "m11";

    public override IEnumerable<Step> Steps()
    {
        yield return Host("go to the background", () => Marker("BG-HOST-NOW"));
        yield return Pause(25);
        yield return Client("after the pause", () =>
        {
            Check("the client is still connected after the host's background", Other.name == "BagTest", Other.name);
            Arena.Teleport(Arena.SpawnX + 16);
            Share("x", Me.position.X);
        });
        yield return Settle(Side.Host, "position", () => System.Math.Abs(Other.position.X - SharedFloat("x")) < 32, 8);
        yield return Host("host", () => Check("positions sync after the host returns", System.Math.Abs(Other.position.X - SharedFloat("x")) < 32, $"host sees {Other.position.X} client {Shared("x")}"));
    }
}
