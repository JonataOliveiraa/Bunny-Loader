using System;
using System.IO;
using System.Reflection;
using Microsoft.Xna.Framework;
using Terraria;
using Terraria.ID;
using Terraria.IO;
using Terraria.Map;
using Terraria.ModLoader;
using Terraria.ObjectData;

namespace CsTile;

public sealed class CsTileMod : Mod
{
    public override void Load()
    {
        On_Player.Update += Update;
        On_Lighting.AddLight_int_int_float_float_float += Light;
    }

    static void Light(On_Lighting.orig_AddLight_int_int_float_float_float orig, int i, int j, float r, float g, float b)
    {
        Checks.ObserveLight(i, j, r, g, b);
        orig(i, j, r, g, b);
    }

    static void Update(On_Player.orig_Update orig, Player self, int i)
    {
        orig(self, i);
        if (!Main.gameMenu && i == Main.myPlayer)
            Checks.Frame(self);
    }
}

public static class Checks
{
    public static bool Veto, GlobalVeto, DropVeto;

    public static bool HighlightCoordinatesValid = true;

    public static int Danger, Spelunk, GlobalDraw, AppliedLight, Sprite, Individual, Placed;

    public static int Kills, NumDust, Dust, Random, Light, Clicks, Mouse, Wires, Near, Anim, Pre, Post, Effects, Special, Multi, GlobalCan, GlobalKill, GlobalDrop, GlobalLight, GlobalFrame;

    static int frames, pass, fail, x, y;

    static bool done;

    public static int StatueNpc = -1;
    public static int StatuePre;
    public static int StatuePost;
    public static int StatueTeleports;
    public static bool WireVeto;

    public static void ObserveLight(int i, int j, float r, float g, float b)
    {
        if (frames >= 120 && i == x && j == y && r >= 0.39f && g >= 0.59f && b >= 0.79f)
            AppliedLight++;
    }

    static void Log(string text) => ModContent.GetInstance<CsTileMod>().Logger.Info(text);

    static void Check(string name, bool ok, string detail = "")
    {
        if (ok)
            pass++;
        else
            fail++;
        Log($"cstile {name}: {(ok ? "ok" : "FAIL")} {detail}");
    }

    public static void Frame(Player player)
    {
        if (done)
            return;
        if (frames >= 120)
        {
            player.dangerSense = true;
            player.findTreasure = true;
        }

        try
        {
            if (++frames == 120)
                Run(player);
            if (frames == 240)
                Finish();
        }
        catch (Exception e)
        {
            Check("run", false, e.ToString());
            End();
        }
    }

    static bool Active(int i, int j, int type)
    {
        Tile t = Main.tile[i, j];
        return t.active() && t.type == type;
    }

    static void Run(Player player)
    {
        player.dangerSense = true;
        player.findTreasure = true;
        int block = ModContent.TileType<Block>(), obj = ModContent.TileType<ObjectTile>();
        x = (int)player.Center.X / 16 + 5;
        y = (int)player.Center.Y / 16 - 2;
        Tile saved = Main.tile[64, 64];
        bool reopened = saved.active() && saved.type == block;
        Log($"cstile persistence reopened={reopened}");
        string priorSidecar = (Main.ActiveWorldFileData.Path ?? "") + ".tiles.bl";
        bool expectedReload = File.Exists(priorSidecar) && File.ReadAllText(priorSidecar).Contains("cbd56088-bc74-47ac-8e52-577889e145b1/Block");
        if (expectedReload)
            Check("tile restored after reopening", reopened && saved.frameX == 18 && saved.frameY == 36, $"type={saved.type}, frame={saved.frameX},{saved.frameY}");
        Check("tile registration", block >= TileID.Count && obj > block);
        Check("static tables", Main.tileSolid[block] && Main.tileLighted[block] && Main.tileFrameImportant[obj]);
        Check("object data locked after setup", TileObjectData.readOnlyData);
        var data = TileObjectData.GetTileData(obj, 0, 0);
        Check("object shape", !data.IsNull && data.Width == 2 && data.Height == 2 && data.CoordinateHeights[1] == 18 && data.Origin.Y == 1);
        Item item = new(ModContent.ItemType<BlockItem>());
        Check("placeable item", item.createTile == block && item.consumable);
        int map = MapHelper.tileLookup[block];
        Check("map entry", map > 0 && Lang.GetMapObjectName(map) == "C# tile test", $"map={map}");
        // #26: map colors = AddMapEntry colors
        var blockColor = MapHelper.colorLookup[map];
        var objColor = MapHelper.colorLookup[MapHelper.tileLookup[obj]];
        Check("map colors", blockColor.R == 30 && blockColor.G == 160 && blockColor.B == 240 && blockColor.A == 255
            && objColor.R == 180 && objColor.G == 90 && objColor.B == 40,
            $"block={blockColor.R},{blockColor.G},{blockColor.B},{blockColor.A} obj={objColor.R},{objColor.G},{objColor.B}");
        for (int i = x - 1; i <= x + 12; i++)
            for (int j = y - 2; j <= y + 2; j++)
                WorldGen.KillTile(i, j, false, false, true);
        Check("place simple", WorldGen.PlaceTile(x, y, block, true, true, -1, 0) && Active(x, y, block));
        Veto = true;
        HookOrder.Reset();
        Check("own CanKill veto", !WorldGen.CanKillTile(x, y, out _));
        Check("CanKillTile runs the GlobalTile before the ModTile", HookOrder.InOrder("global.CanKillTile", "mod.CanKillTile"), HookOrder.Calls);
        Veto = false;
        Check("minimum pick power", player.GetPickaxeDamage(x, y, 49, 0, Main.tile[x, y]) == 0);
        int wired = Wires;
        Wiring.HitWireSingle(x, y);
        Check("wire callback", Wires == wired + 1);
        Statues(player, x + 12, y);
        DropVeto = true;
        HookOrder.Reset();
        WorldGen.KillTile_GetItemDrops(x, y, Main.tile[x, y], out int suppressed, out _, out _, out _, out _, false);
        DropVeto = false;
        Check("CanDrop veto", suppressed == 0);
        Check("a ModTile's CanDrop veto still calls the GlobalTile's", HookOrder.InOrder("mod.CanDrop", "global.CanDrop"), HookOrder.Calls);
        int random = Random;
        for (int n = 0; n < 8; n++)
            WorldGen.UpdateWorld_OvergroundTile(x, y, false, 0);
        Check("filtered random update", Random - random == 8, $"calls={Random - random}");
        Player.tileTargetX = x;
        Player.tileTargetY = y;
        player.TileInteractionsMouseOver(x, y);
        Check("cursor icon", Mouse > 0 && player.cursorItemIconEnabled);
        player.tileInteractAttempted = true;
        player.releaseUseTile = true;
        int clicked = Clicks;
        player.TileInteractionsUse(x, y);
        player.TileInteractionsUse(x, y);
        player.TileInteractionsUse(x, y);
        Check("one right click per frame", Clicks - clicked == 1, $"calls={Clicks - clicked}");
        WorldGen.KillTile_GetItemDrops(x, y, Main.tile[x, y], out int drop, out _, out _, out _, out _, false);
        Check("automatic item drop", drop == item.type, $"drop={drop}");
        int kills = Kills;
        HookOrder.Reset();
        WorldGen.KillTile(x, y, false, false, false);
        Check("break simple", !Active(x, y, block) && Kills > kills);
        Check("dust hooks", NumDust > 0 && Dust > 0, $"num={NumDust}, dust={Dust}");
        Check("KillSound runs the GlobalTile before the ModTile", HookOrder.InOrder("global.KillSound", "mod.KillSound"), HookOrder.Calls);
        Check("CreateDust runs the GlobalTile before the ModTile", HookOrder.InOrder("global.CreateDust", "mod.CreateDust"), HookOrder.Calls);
        Check("GlobalTile.Drop runs after CanDrop and before the ModTile's drops", HookOrder.InOrder("mod.CanDrop", "global.CanDrop", "global.Drop", "mod.GetItemDrops"), HookOrder.Calls);
        WorldGen.PlaceTile(x, y, block, true, true, -1, 0);
        PlacementHooks(player, block);
        for (int i = x + 3; i <= x + 4; i++)
            WorldGen.PlaceTile(i, y + 2, TileID.Stone, true, true, -1, 0);
        bool can = TileObject.CanPlace(x + 3, y + 1, obj, 0, 1, out TileObject objectData, false, default);
        bool placed = can && TileObject.Place(objectData);
        Check("place 2x2", placed && Active(x + 3, y, obj) && Active(x + 4, y + 1, obj), $"can={can}");
        if (placed)
        {
            HookOrder.Reset();
            TileObjectData.CallPostPlacementPlayerHook(x + 3, y + 1, obj, 0, 1, 0, objectData);
            Check("placement callback", Placed == 1);
            Check("PlaceInWorld runs the GlobalTile before the ModTile", HookOrder.InOrder("global.PlaceInWorld", "mod.PlaceInWorld"), HookOrder.Calls);
            Vector2 previousPosition = player.position;
            try
            {
                player.position = new Vector2((x + 3) * 16, (y + 2) * 16 - player.height);
                player.AdjTiles();
                Check("cached station adjacency", player.adjTile[TileID.WorkBenches]);
            }
            finally
            {
                player.position = previousPosition;
            }
            WorldGen.KillTile_DropItems(x + 3, y, Main.tile[x + 3, y], false);
            WorldGen.KillTile_GetItemDrops(x + 3, y, Main.tile[x + 3, y], out int small, out _, out _, out _, out _, false);
            WorldGen.KillTile_GetItemDrops(x + 3, y, Main.tile[x + 3, y], out int large, out _, out _, out _, out _, true);
            Check("multi-cell drop", small == 0 && large == ItemID.DirtBlock);
            WorldGen.KillTile(x + 3, y, false, false, false);
            WorldGen.TileFrame(x + 4, y, false, false);
            Check("break whole object", !Active(x + 4, y + 1, obj) && Multi == 1, $"multi={Multi}");
        }

        WorldGen.PlaceTile(x + 7, y, TileID.Dirt, true, true, -1, 0);
        GlobalVeto = true;
        Check("global CanKill veto", !WorldGen.CanKillTile(x + 7, y, out _));
        GlobalVeto = false;
        WorldGen.TileFrame(x + 7, y, false, false);
        WorldGen.KillTile(x + 7, y, false, false, false);
        Check("global vanilla hooks", GlobalCan > 0 && GlobalKill > 0 && GlobalDrop > 0 && GlobalFrame > 0, $"can={GlobalCan},kill={GlobalKill},drop={GlobalDrop},frame={GlobalFrame}");
        WorldGen.PlaceTile(x + 8, y, TileID.Dirt, true, true, -1, 0);
        WorldGen.PlaceTile(64, 64, block, true, true, -1, 0);
        Tile marker = Main.tile[64, 64];
        marker.frameX = 18;
        marker.frameY = 36;
        HookOrder.Reset();
    }

    static void PlacementHooks(Player player, int block)
    {
        Item held = player.inventory[player.selectedItem];
        int oldType = held.type, oldStack = held.stack, oldX = Player.tileTargetX, oldY = Player.tileTargetY;
        held.SetDefaults(ModContent.ItemType<BlockItem>(), default);
        Player.tileTargetX = x + 1;
        Player.tileTargetY = y;
        HookOrder.Reset();
        try
        {
            player.PlaceThing_Tiles_BlockPlacementForAssortedThings(true);
        }
        finally
        {
            Player.tileTargetX = oldX;
            Player.tileTargetY = oldY;
            held.SetDefaults(oldType, default);
            held.stack = oldStack;
        }

        Check("CanPlace runs the GlobalTile before the ModTile", HookOrder.InOrder("global.CanPlace", "mod.CanPlace"), HookOrder.Calls);
        HookOrder.Reset();
        WorldGen.SlopeTile(x, y, 1, false, true);
        Check("Slope runs the GlobalTile before the ModTile", HookOrder.InOrder("global.Slope", "mod.Slope"), HookOrder.Calls);
        HookOrder.Reset();
        WorldGen.ReplaceTile(x, y, TileID.Stone, 0);
        Check("CanReplace runs the GlobalTile before the ModTile", HookOrder.InOrder("global.CanReplace", "mod.CanReplace") && Active(x, y, block), HookOrder.Calls);
    }

    static void Finish()
    {
        Check("DrawEffects runs the ModTile before the GlobalTile", HookOrder.InOrder("mod.DrawEffects", "global.DrawEffects"), HookOrder.Calls);
        Check("EmitParticles runs the GlobalTile before the ModTile", HookOrder.InOrder("global.EmitParticles", "mod.EmitParticles"), HookOrder.Calls);
        Check("animation callback", Anim > 0, $"calls={Anim}");
        Check("light callback", Light > 0 && GlobalLight > 0 && AppliedLight > 0, $"own={Light},global={GlobalLight},applied={AppliedLight}");
        Check("draw callbacks", Pre > 0 && Effects > 0 && Post > 0 && Special > 0, $"pre={Pre},effects={Effects},post={Post},special={Special}");
        Check("native draw data callbacks", Sprite > 0 && Individual > 0, $"sprite={Sprite},individual={Individual}");
        Check("tile highlighting", Danger > 0 && Spelunk > 0 && HighlightCoordinatesValid, $"danger={Danger},spelunk={Spelunk}");
        Check("global vanilla drawing", GlobalDraw > 0, $"calls={GlobalDraw}");
        Check("nearby effects", Near > 0, $"calls={Near}");
        WorldFile.SaveWorld();
        string? path = Main.ActiveWorldFileData.Path;
        string sidecar = (path ?? "") + ".tiles.bl";
        Check("native tile sidecar", File.Exists(sidecar) && File.ReadAllText(sidecar).StartsWith("bunny-tiles 1\n") && File.ReadAllText(sidecar).Contains("cbd56088-bc74-47ac-8e52-577889e145b1/Block"), sidecar);
        End();
    }

    static On_Wiring.hook_HitWireSingle WiringHook(string type, string name)
    {
        Type owner = typeof(ModContent).Assembly.GetType(type, true)!;
        MethodInfo method = owner.GetMethod(name, BindingFlags.Static | BindingFlags.NonPublic)!;
        return method.CreateDelegate<On_Wiring.hook_HitWireSingle>();
    }

    static void Statues(Player player, int left, int top)
    {
        var tile = WiringHook("Terraria.ModLoader.Core.TileHooks", "Wire");
        var npc = WiringHook("Terraria.ModLoader.Core.NPCExtraHooks", "HitWireSingle");
        StatueNpc = NPC.NewNPC(player.GetSource_FromThis(), (int)player.Center.X, (int)player.Bottom.Y, NPCID.Merchant);
        if ((uint)StatueNpc >= 200u) throw new InvalidOperationException("No NPC slot for statue checks");
        Main.npc[StatueNpc].townNPC = true;
        try
        {
            for (int order = 0; order < 2; order++)
            {
                On_Wiring.HitWireSingle -= tile;
                On_Wiring.HitWireSingle -= npc;
                if (order == 0)
                {
                    On_Wiring.HitWireSingle += npc;
                    On_Wiring.HitWireSingle += tile;
                }
                else
                {
                    On_Wiring.HitWireSingle += tile;
                    On_Wiring.HitWireSingle += npc;
                }
                for (int style = 40; style <= 41; style++)
                {
                    int x = left + order * 8 + (style - 40) * 3;
                    PlaceStatue(x, top, style);
                    int pre = StatuePre;
                    int post = StatuePost;
                    int teleports = StatueTeleports;
                    Wiring.HitWireSingle(x, top);
                    Check($"statue {style} hook order {order}", StatuePre == pre + 1 && StatuePost == post + 1 && StatueTeleports == teleports + 1,
                        $"pre={StatuePre - pre}, post={StatuePost - post}, teleport={StatueTeleports - teleports}");
                }
                int vetoX = left + order * 8 + 6;
                PlaceStatue(vetoX, top, 40);
                WireVeto = true;
                int before = StatueTeleports;
                int after = StatuePost;
                Wiring.HitWireSingle(vetoX, top);
                Check($"statue veto hook order {order}", StatueTeleports == before && StatuePost == after);
                WireVeto = false;
            }
        }
        finally
        {
            WireVeto = false;
            Main.npc[StatueNpc].active = false;
            StatueNpc = -1;
        }
    }

    static void PlaceStatue(int left, int top, int style)
    {
        for (int x = 0; x < 2; x++)
        {
            for (int y = 0; y < 3; y++)
            {
                Tile tile = Main.tile[left + x, top + y];
                tile.active(true);
                tile.type = TileID.Statues;
                tile.frameX = (short)(style * 36 + x * 18);
                tile.frameY = (short)(y * 18);
            }
        }
    }

    static void End()
    {
        done = true;
        Log($"cstile END pass={pass} fail={fail}");
    }
}
