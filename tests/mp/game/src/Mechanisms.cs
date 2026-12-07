using System;
using System.Collections.Generic;
using System.Linq;
using Microsoft.Xna.Framework;
using MpKit;
using Terraria;
using Terraria.ID;

namespace CsMpGame;

public static class Circuit
{
    public static void Wire(int x0, int x1, int y)
    {
        for (int x = x0; x <= x1; x++)
        {
            Tile t = Main.tile[x, y];
            t.RedWire = true;
        }
    }

    public static void Unwire(int x0, int x1)
    {
        for (int x = x0; x <= x1; x++)
            for (int y = Build.G - 8; y < Build.G; y++)
            {
                Tile t = Main.tile[x, y];
                t.RedWire = false;
            }
    }

    public static void Switch(int x)
    {
        WorldGen.PlaceWall(x, Build.G - 1, WallID.Wood, true);
        WorldGen.PlaceTile(x, Build.G - 1, TileID.Switches, true, true);
    }

    public static bool Lamp(int x) => Build.PlaceObject(x, Build.G - 1, TileID.Lamps, 0, false);

    public static int LampFrame(int x)
    {
        for (int y = Build.G - 4; y < Build.G; y++)
            if (Main.tile[x, y].HasTile && Main.tile[x, y].TileType == TileID.Lamps) return Main.tile[x, y].TileFrameX;
        return -1;
    }

    public static void Send(int x0, int width) => NetMessage.SendTileSquare(-1, x0, Build.G - 8, width, 9);

    public static void Clear(int x0, int width)
    {
        Unwire(x0, x0 + width);
        Build.Clear(x0, width);
    }
}

public sealed class MusicBoxByWire : MpTest
{
    public override string Group => "m2";

    static int X => Arena.SpawnX + 80;

    static int Frame()
    {
        Point? at = Build.Find(X - 1, 3, Sample.Tile("ExampleMusicBoxTile"), 5);
        return at == null ? -1 : Main.tile[at.Value.X, at.Value.Y].TileFrameX;
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("build", () =>
        {
            Circuit.Clear(X - 3, 12);
            Expect(Build.PlaceObject(X, Build.G - 1, Sample.Tile("ExampleMusicBoxTile"), 0, false), "the music box cannot be placed");
            Circuit.Switch(X + 4);
            Circuit.Wire(X - 1, X + 4, Build.G - 1);
            Circuit.Send(X - 3, 12);
            Share("frame", Frame());
            Expect(Frame() >= 0, "no music box");
        });
        yield return Settle(Side.Client, "the client gets it", () => Frame() == SharedInt("frame") && Main.tile[X + 4, Build.G - 1].TileType == TileID.Switches, 6);
        yield return Client("flip the switch", () => NetMessage.SendData(MessageID.HitSwitch, number: X + 4, number2: Build.G - 1));
        yield return Settle(Side.Host, "wait", () => Frame() != SharedInt("frame"), 6);
        yield return Host("host", () => Check("a switch flipped by the client toggles the mod music box on the host", Frame() != SharedInt("frame"), $"frame {SharedInt("frame")} -> {Frame()}"));
        yield return Settle(Side.Client, "wait on the client", () => Frame() != SharedInt("frame"), 6);
        yield return Client("client", () => Check("the client sees the mod music box toggle", Frame() != SharedInt("frame"), $"frame {SharedInt("frame")} -> {Frame()}"));
        yield return Host("clear", () => Circuit.Clear(X - 3, 12)).Cleanup();
    }
}

public sealed class StatueByWire : MpTest
{
    public override string Group => "m2";

    static int X => Arena.SpawnX + 80;

    static readonly int[] coins = { ItemID.CopperCoin, ItemID.SilverCoin, ItemID.GoldCoin, ItemID.PlatinumCoin };

    static Vector2 Center => new((X + 1) * 16f, (Build.G - 2) * 16f);

    static int Spawned()
    {
        int items = Enumerable.Range(0, Main.maxItems).Count(i => Main.item[i].active && coins.Contains(Main.item[i].type) && Vector2.Distance(Main.item[i].Center, Center) < 320f);
        int npcs = Enumerable.Range(0, Main.maxNPCs).Count(i => Main.npc[i].active && !Main.npc[i].townNPC && Vector2.Distance(Main.npc[i].Center, Center) < 320f);
        return items + npcs;
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("build", () =>
        {
            Circuit.Clear(X - 3, 12);
            Arena.ClearNpcs();
            Expect(Build.PlaceObject(X, Build.G - 1, Sample.Tile("ExampleStatue"), 0, false), "the statue cannot be placed");
            Circuit.Switch(X + 4);
            Circuit.Wire(X - 1, X + 4, Build.G - 1);
            Circuit.Send(X - 3, 12);
            Expect(Spawned() == 0, "something is already near the statue");
        });
        yield return Settle(Side.Client, "the client gets it", () => Build.Find(X - 1, 3, Sample.Tile("ExampleStatue"), 5) != null && Main.tile[X + 4, Build.G - 1].TileType == TileID.Switches, 6);
        yield return Client("flip the switch from afar", () => NetMessage.SendData(MessageID.HitSwitch, number: X + 4, number2: Build.G - 1));
        yield return Settle(Side.Host, "wait", () => Spawned() > 0, 6);
        yield return Host("host", () => Check("a statue wired by the client spawns its coin or NPC on the host", Spawned() > 0, $"spawned {Spawned()}"));
        yield return Settle(Side.Client, "wait on the client", () => Spawned() > 0, 6);
        yield return Client("client", () => Check("the client sees what the statue spawned", Spawned() > 0, $"spawned {Spawned()}"));
        yield return Host("clear", () =>
        {
            Circuit.Clear(X - 3, 12);
            Arena.ClearNpcs();
            Arena.ClearItems();
        }).Cleanup();
    }
}

public abstract class PressurePlateTest : MpTest
{
    public override string Group => "m2";

    protected abstract int PlateTile();

    protected virtual int PlateStyle => 0;

    protected abstract bool TogglesOnLeave { get; }

    static int X => Arena.SpawnX + 96;

    static int Lamp => Circuit.LampFrame(X + 5);

    static bool HasPlate(int type) => Main.tile[X, Build.G - 1].HasTile && Main.tile[X, Build.G - 1].TileType == type;

    public override IEnumerable<Step> Steps()
    {
        yield return Host("build", () =>
        {
            Circuit.Clear(X - 8, 16);
            Expect(Circuit.Lamp(X + 5), "the lamp cannot be placed");
            WorldGen.PlaceTile(X, Build.G - 1, PlateTile(), true, true, -1, PlateStyle);
            Expect(HasPlate(PlateTile()), "the plate cannot be placed");
            Circuit.Wire(X, X + 5, Build.G - 1);
            Circuit.Send(X - 8, 16);
            Share("lamp", Lamp);
            Share("plate", PlateTile());
            Expect(Lamp >= 0, "no lamp");
        });
        yield return Settle(Side.Client, "the client gets it", () => Lamp == SharedInt("lamp") && HasPlate(SharedInt("plate")), 6);
        yield return Client("stand left of the plate", () => Arena.Teleport(X - 5));
        yield return ClientTicks(30, "land");
        yield return Settle(Side.Client, "walk onto the plate", () =>
        {
            float target = X * 16f + 8f - Me.width / 2f;
            if (Me.position.X >= target)
            {
                Me.velocity.X = 0f;
                return true;
            }

            Me.velocity.X = 2f;
            return false;
        }, 8);
        yield return Settle(Side.Host, "wait", () => Lamp != SharedInt("lamp"), 6);
        yield return Host("host", () => Check("a client stepping on the plate toggles the lamp on the host", Lamp != SharedInt("lamp"), $"frame {SharedInt("lamp")} -> {Lamp}"));
        yield return Settle(Side.Client, "wait on the client", () => Lamp != SharedInt("lamp"), 6);
        yield return Client("client", () => Check("the client sees the lamp toggle", Lamp != SharedInt("lamp"), $"frame {SharedInt("lamp")} -> {Lamp}"));
        if (TogglesOnLeave)
        {
            yield return Client("step off", () => Arena.Teleport(X + 3));
            yield return Settle(Side.Host, "wait for the release", () => Lamp == SharedInt("lamp"), 6);
            yield return Host("released", () => Check("stepping off the plate toggles the lamp back on the host", Lamp == SharedInt("lamp"), $"frame {Lamp} expected {SharedInt("lamp")}"));
        }

        yield return Client("back", () => Arena.Teleport(Arena.SpawnX + 12)).Cleanup();
        yield return Host("clear", () => Circuit.Clear(X - 8, 16)).Cleanup();
    }
}

public sealed class PressurePlateVanilla : PressurePlateTest
{
    protected override int PlateTile() => TileID.PressurePlates;

    protected override bool TogglesOnLeave => false;
}

public sealed class PressurePlateWeighted : PressurePlateTest
{
    protected override int PlateTile() => TileID.WeightedPressurePlate;

    protected override bool TogglesOnLeave => true;
}

public sealed class PressurePlateMod : PressurePlateTest
{
    protected override int PlateTile() => Sample.Tile("ExamplePressurePlate");

    protected override bool TogglesOnLeave => true;
}

public abstract class SignTest : MpTest
{
    public override string Group => "m2";

    protected abstract int SignTile();

    protected abstract int SignItem();

    static int X => Arena.SpawnX + 108;

    static int SignAt(int x, int y)
    {
        for (int i = 0; i < Main.sign.Length; i++)
        {
            Sign s = Main.sign[i];
            if (!s.IsNull && s.x == x && s.y == y) return i;
        }

        return -1;
    }

    static string TextAt(int x, int y)
    {
        int i = SignAt(x, y);
        return i < 0 ? "(none)" : Main.sign[i].text ?? "";
    }

    static void CloseSign()
    {
        Main.LocalPlayer.sign = -1;
        Main.editSign = false;
        Main.npcChatText = "";
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("place", () =>
        {
            Build.Clear(X - 3, 8);
            bool placed = false;
            foreach (int y in new[] { Build.G - 1, Build.G - 2 })
                if (!placed) placed = Build.PlaceAsPlayer(X, y, SignItem()) && Build.Find(X - 1, 3, SignTile(), 4) != null;
            Arena.ResetLocalPlayer();
            Arena.Teleport(Arena.SpawnX);
            Expect(placed, "the sign cannot be placed");
            Point p = Build.Find(X - 1, 3, SignTile(), 4)!.Value;
            int s = Sign.ReadSign(p.X, p.Y, true);
            Expect(s >= 0, "no sign entry on the host");
            Sign.TextSign(s, "written by the host");
            Share("s", s);
            Share("sx", Main.sign[s].x);
            Share("sy", Main.sign[s].y);
            Circuit.Send(X - 3, 8);
        });
        yield return Settle(Side.Client, "the client gets the tile", () => Main.tile[SharedInt("sx"), SharedInt("sy")].HasTile && Main.tile[SharedInt("sx"), SharedInt("sy")].TileType == SignTile(), 6);
        yield return Client("ask to read it", () =>
        {
            Arena.Teleport(SharedInt("sx") - 2);
            NetMessage.SendData(MessageID.OpenSignRequest, number: SharedInt("sx"), number2: SharedInt("sy"));
        });
        yield return Settle(Side.Client, "wait for the text", () => TextAt(SharedInt("sx"), SharedInt("sy")) == "written by the host", 6);
        yield return Client("client reads and writes", () =>
        {
            int i = SignAt(SharedInt("sx"), SharedInt("sy"));
            Check("the client reads the host's text", TextAt(SharedInt("sx"), SharedInt("sy")) == "written by the host", $"text '{TextAt(SharedInt("sx"), SharedInt("sy"))}'");
            Check("same sign slot on both sides", i == SharedInt("s"), $"client {i} host {SharedInt("s")}");
            CloseSign();
            Expect(i >= 0, "the client has no sign entry");
            Sign.TextSign(i, "written by the client");
            NetMessage.SendData(MessageID.OpenSignResponse, number: i, number2: Main.myPlayer, number3: 1);
        });
        yield return Settle(Side.Host, "wait", () => Main.sign[SharedInt("s")].text == "written by the client", 6);
        yield return Host("host", () => Check("the host gets the text the client wrote", Main.sign[SharedInt("s")].text == "written by the client", $"text '{Main.sign[SharedInt("s")].text}'"));
        yield return Client("close", () =>
        {
            CloseSign();
            Arena.Teleport(Arena.SpawnX + 12);
        }).Cleanup();
        yield return Host("clear", () => Build.Clear(X - 3, 8)).Cleanup();
    }
}

public sealed class SignVanilla : SignTest
{
    protected override int SignTile() => TileID.Signs;

    protected override int SignItem() => ItemID.Sign;
}

public sealed class SignMod : SignTest
{
    protected override int SignTile() => Sample.Tile("ExampleSign");

    protected override int SignItem() => Sample.Item("ExampleSignItem");
}
