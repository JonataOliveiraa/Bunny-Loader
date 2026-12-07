using System;
using System.Collections.Generic;
using BunnyLoader;
using BunnyLoader.Hooks;
using BunnyLoader.Interop;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Terraria.Audio;
using Terraria.DataStructures;
using Terraria.Enums;
using Terraria.GameContent;
using Terraria.GameContent.Drawing;
using Terraria.ID;
using Terraria.Localization;
using Terraria.ObjectData;

namespace Terraria.ModLoader.Core;

internal static unsafe class TileHooks
{
    static readonly HashSet<string> installed = new();

    [ThreadStatic]
    static int dustBudget;

    [ThreadStatic]
    static int killing;

    [ThreadStatic]
    static int placing;

    static Adjacency[] adjacency = Array.Empty<Adjacency>();

    internal static void AddMapName(int type, LocalizedText name, Func<string, int, int, string> callback)
    {
        throw new NotSupportedException("Coordinate-dependent map entry names are not supported by the mobile map legend");
    }

    static void Once(string name, Action action)
    {
        if (installed.Add(name))
            action();
    }

    internal static void Install(uint flags, bool own)
    {
        bool Has(int bit) => (flags & (1u << bit)) != 0;
        if (Has(0) || Has(4))
            Once("Kill", () => On_WorldGen.KillTile += Kill);
        if (Has(1))
            Once("CanKill", () => On_WorldGen.CanKillTile_int_int_outbool += CanKill);
        if (own || Has(6))
        {
            Once("Drop", () => On_WorldGen.KillTile_DropItems += Drop);
            Once("Drops", () => On_WorldGen.KillTile_GetItemDrops += Drops);
        }

        if (own || Has(5) || Has(4))
            Once("Dust", () => On_WorldGen.KillTile_MakeTileDust += MakeDust);
        if (own || Has(22))
            Once("Sound", () => On_WorldGen.KillTile_PlaySounds += Sound);
        if (own)
        {
            Once("PlaceModObject", () => On_WorldGen.PlaceTile += PlaceModObject);
            Once("Pick", () => On_Player.GetPickaxeDamage += Pick);
            Once("Resting", InstallResting);
        }

        if (Has(2))
            Once("CanPlace", () => On_Player.PlaceThing_Tiles_BlockPlacementForAssortedThings += CanPlace);
        if (Has(3))
        {
            Once("Placing", () => On_Player.PlaceThing_Tiles += Placing);
            Once("Place", () => On_WorldGen.PlaceTile += Place);
            Once("PlaceObject", () => On_TileObjectData.CallPostPlacementPlayerHook += PlaceObject);
        }

        if (Has(7))
            Once("Wire", () => On_Wiring.HitWireSingle += Wire);
        if (Has(18))
        {
            Once("Slope", () => On_WorldGen.SlopeTile += Slope);
            Once("Pound", () => On_WorldGen.PoundTile += Pound);
        }

        if (Has(25))
            Once("Explode", () => On_Projectile.CanExplodeTile += Explode);
        if (Has(21))
            Once("Replace", () => On_WorldGen.ReplaceTile += Replace);
        if (Has(11))
            Once("Animate", () => On_Main.AnimateTiles += Animate);
        if (Has(14))
            Once("Click", () => On_Player.TileInteractionsUse += Click);
        if (Has(14) || Has(15))
            Once("Mouse", () => On_Player.TileInteractionsMouseOver += Mouse);
        if (Has(16))
            Once("Far", () => On_Player.TileInteractionsCheckLongDistance += Far);
        if (Has(27))
        {
            Once("Smart", () => GameContent.ObjectInteractions.On_TileSmartInteractCandidateProvider.FillPotentialTargetTiles += Smart);
            Once("SmartCandidate", () => GameContent.ObjectInteractions.On_TileSmartInteractCandidateProvider.ProvideCandidate += SmartCandidate);
        }
        InstallDrawing(flags);
    }

    static int[] smartCells = new int[768];

    static void Smart(GameContent.ObjectInteractions.On_TileSmartInteractCandidateProvider.orig_FillPotentialTargetTiles orig, GameContent.ObjectInteractions.TileSmartInteractCandidateProvider self, GameContent.ObjectInteractions.SmartInteractScanSettings settings)
    {
        orig(self, settings);
        int count = Scan(ref smartCells, settings.LX, settings.LY, settings.HX - settings.LX + 1, settings.HY - settings.LY + 1, 1u << 27);
        if (count == 0)
            return;
        var targets = new GameList(self.targets);
        for (int k = 0; k < count; k++)
        {
            int i = smartCells[k * 3], j = smartCells[k * 3 + 1];
            if (TileLoader.GetTile(smartCells[k * 3 + 2]) is not ModTile tile)
                continue;
            try
            {
                if (!tile.HasSmartInteract(i, j, settings))
                    continue;
            }
            catch (Exception e)
            {
                ItemHooks.Report($"{tile.FullName}.HasSmartInteract", e);
                continue;
            }

            int value = self.JoinValue(i, j);
            if (!targets.Contains(value))
                targets.Add(value);
        }
    }

    static bool SmartCandidate(GameContent.ObjectInteractions.On_TileSmartInteractCandidateProvider.orig_ProvideCandidate orig, GameContent.ObjectInteractions.TileSmartInteractCandidateProvider self, GameContent.ObjectInteractions.SmartInteractScanSettings settings, out GameContent.ObjectInteractions.ISmartInteractCandidate candidate)
    {
        bool result = orig(self, settings, out candidate);
        var targets = new GameList(self.targets);
        int closestX = -1, closestY = -1;
        float best = -1f;
        bool any = false;
        Vector2 mouse = settings.mousevec;
        for (int k = 0; k < targets.Count; k++)
        {
            int value = targets.Get<int>(k);
            int x = value & 0xFFFF, y = value >> 16;
            any |= Main.tile[x, y].type >= ID.TileID.Count;
            float distance = Vector2.Distance(new Vector2(x * 16 + 8, y * 16 + 8), mouse);
            if (best == -1f || distance <= best)
            {
                best = distance;
                closestX = x;
                closestY = y;
            }
        }
        if (!any)
            return result;
        if (!Collision.InTileBounds(closestX, closestY, settings.LX, settings.LY, settings.HX, settings.HY))
            closestX = closestY = -1;
        int mouseX = (int)mouse.X / 16, mouseY = (int)mouse.Y / 16, aimedX = -1, aimedY = -1;
        bool chosen = false, full = settings.FullInteraction;
        var added = new GameDictionary(self.AddedTileObjects);
        var selected = new GameDictionary(Main.SmartInteractTileCoordsSelected);
        for (int k = 0; k < targets.Count; k++)
        {
            int value = targets.Get<int>(k);
            int x = value & 0xFFFF, y = value >> 16;
            Tile tile = Main.tile[x, y];
            if (tile.type < ID.TileID.Count)
                continue;
            int width = 0, height = 0, frameWidth = 18, frameHeight = 18, extraY = 2;
            TileLoader.ModifySmartInteractCoords(tile.type, ref width, ref height, ref frameWidth, ref frameHeight, ref extraY);
            if (width == 0 || height == 0)
                continue;
            int left = x - tile.frameX % (frameWidth * width) / frameWidth;
            int top = y - tile.frameY % (frameHeight * height + extraY) / frameHeight;
            int key = left | top << 16;
            if (added.ContainsKey(key))
                continue;
            added.Set(key, true);
            bool closest = Collision.InTileBounds(closestX, closestY, left, top, left + width - 1, top + height - 1);
            bool aimed = Collision.InTileBounds(mouseX, mouseY, left, top, left + width - 1, top + height - 1);
            if (aimed)
            {
                aimedX = mouseX;
                aimedY = mouseY;
            }
            bool pick = closest && (full || aimed) && !chosen;
            if (pick || full)
            {
                for (int a = left; a < left + width; a++)
                    for (int b = top; b < top + height; b++)
                        selected.Set(a | b << 16, pick);
                Main.SmartInteractTileCoordsCount++;
            }
            chosen |= pick;
        }
        if (settings.DemandOnlyZeroDistanceTargets && aimedX != -1)
        {
            self._candidate.Reuse(true, 0f, aimedX, aimedY, settings.LX - 10, settings.LY - 10, settings.HX + 10, settings.HY + 10);
            candidate = new GameContent.ObjectInteractions.ISmartInteractCandidate(self._candidate.Pointer);
            return true;
        }
        return result;
    }

    internal static void InstallMusicBoxes()
    {
        Once("Click", () => On_Player.TileInteractionsUse += Click);
        Once("Mouse", () => On_Player.TileInteractionsMouseOver += Mouse);
        Once("Wire", () => On_Wiring.HitWireSingle += Wire);
    }

    static bool Explode(On_Projectile.orig_CanExplodeTile orig, Projectile projectile, int i, int j, bool ores)
    {
        return orig(projectile, i, j, ores) && TileLoader.CanExplode(i, j);
    }

    static bool CanKill(On_WorldGen.orig_CanKillTile_int_int_outbool orig, int i, int j, out bool damaged)
    {
        damaged = false;
        int type = TileData.RawType(TileData.RawOffset(i, j));
        foreach (GlobalTile g in TileLoader.Hooks.CanKillTile)
            if (!g.CanKillTile(i, j, type, ref damaged))
                return false;
        if (TileLoader.GetTile(type)?.CanKillTile(i, j, ref damaged) == false)
            return false;
        return orig(i, j, out damaged);
    }

    static void Kill(On_WorldGen.orig_KillTile orig, int i, int j, bool fail, bool effects, bool noItem)
    {
        int at = TileData.RawOffset(i, j);
        if (!TileData.RawActive(at))
        {
            orig(i, j, fail, effects, noItem);
            return;
        }

        int type = TileData.RawType(at);
        ModTile? mod = TileLoader.GetTile(type);
        if (mod == null && killing == 0 && TileLoader.Hooks.KillTile.Length == 0 && TileLoader.Hooks.NumDust.Length == 0)
        {
            orig(i, j, fail, effects, noItem);
            return;
        }

        mod?.KillTile(i, j, ref fail, ref effects, ref noItem);
        foreach (GlobalTile g in TileLoader.Hooks.KillTile)
            g.KillTile(i, j, type, ref fail, ref effects, ref noItem);
        int previous = dustBudget, count = fail ? 3 : 10;
        mod?.NumDust(i, j, fail, ref count);
        foreach (GlobalTile g in TileLoader.Hooks.NumDust)
            g.NumDust(i, j, type, fail, ref count);
        dustBudget = Math.Max(0, count);
        killing++;
        try
        {
            orig(i, j, fail, effects, noItem);
        }
        finally
        {
            dustBudget = previous;
            killing--;
        }
    }

    static bool AllowDrop(int i, int j, int type)
    {
        bool allow = TileLoader.GetTile(type)?.CanDrop(i, j) ?? true;
        foreach (GlobalTile g in TileLoader.Hooks.CanDrop)
            allow &= g.CanDrop(i, j, type);
        return allow;
    }

    static void Drop(On_WorldGen.orig_KillTile_DropItems orig, int i, int j, Tile tile, bool large)
    {
        int type = TileData.RawType(tile._tileOffset);
        if (!AllowDrop(i, j, type))
            return;
        ModTile? mod = TileLoader.GetTile(type);
        if (mod != null && !large && TileLoader.Multi(type))
            return;
        foreach (GlobalTile g in TileLoader.Hooks.Drop)
            g.Drop(i, j, type);
        if (mod == null)
        {
            orig(i, j, tile, large);
            return;
        }

        foreach (Item item in mod.GetItemDrops(i, j))
            if (item.type > 0 && item.stack > 0)
                Item.NewItem(WorldGen.GetItemSource_FromTileBreak(i, j), new Vector2(i * 16 + 8, j * 16 + 8), item.type, item.stack);
    }

    static void Drops(On_WorldGen.orig_KillTile_GetItemDrops orig, int i, int j, Tile tile, out int item, out int stack, out int second, out int secondStack, out bool noPrefix, bool large)
    {
        orig(i, j, tile, out item, out stack, out second, out secondStack, out noPrefix, large);
        int type = TileData.RawType(tile._tileOffset);
        if (!AllowDrop(i, j, type))
        {
            item = second = 0;
            return;
        }

        if (TileLoader.GetTile(type) is not ModTile mod)
            return;
        item = second = 0;
        stack = secondStack = 1;
        if (!large && TileLoader.Multi(type))
            return;
        using var list = mod.GetItemDrops(i, j).GetEnumerator();
        if (list.MoveNext())
        {
            item = list.Current.type;
            stack = list.Current.stack;
        }

        if (list.MoveNext())
        {
            second = list.Current.type;
            secondStack = list.Current.stack;
        }
    }

    static int MakeDust(On_WorldGen.orig_KillTile_MakeTileDust orig, int i, int j, Tile tile)
    {
        if (killing > 0 && dustBudget <= 0)
            return 6000;
        if (killing > 0)
            dustBudget--;
        int type = TileData.RawType(tile._tileOffset);
        ModTile? mod = TileLoader.GetTile(type);
        if (mod == null)
        {
            if (TileLoader.Hooks.CreateDust.Length == 0)
                return orig(i, j, tile);
            int index = orig(i, j, tile);
            if ((uint)index >= 6000u)
                return index;
            Dust d = Main.dust[index];
            int dust = d.type;
            foreach (GlobalTile g in TileLoader.Hooks.CreateDust)
                if (!g.CreateDust(i, j, type, ref dust))
                {
                    d.active = false;
                    return 6000;
                }

            d.type = dust;
            return index;
        }

        int kind = mod.DustType;
        foreach (GlobalTile g in TileLoader.Hooks.CreateDust)
            if (!g.CreateDust(i, j, type, ref kind))
                return 6000;
        if (!mod.CreateDust(i, j, ref kind))
            return 6000;
        return Dust.NewDust(new Vector2(i * 16, j * 16), 16, 16, kind, 0, 0, 0, default, 1);
    }

    static void Sound(On_WorldGen.orig_KillTile_PlaySounds orig, int i, int j, bool fail, Tile tile)
    {
        int type = TileData.RawType(tile._tileOffset);
        foreach (GlobalTile g in TileLoader.Hooks.KillSound)
            if (!g.KillSound(i, j, type, fail))
                return;
        ModTile? mod = TileLoader.GetTile(type);
        if (mod == null)
        {
            orig(i, j, fail, tile);
            return;
        }

        if (!mod.KillSound(i, j, fail) || mod.HitSound is not SoundStyle sound)
            return;
        SoundEngine.PlaySound(sound.Legacy, new Vector2(i * 16, j * 16), 0, 1);
    }

    static int Pick(On_Player.orig_GetPickaxeDamage orig, Player player, int i, int j, int power, int buffer, Tile tile)
    {
        int damage = orig(player, i, j, power, buffer, tile);
        ModTile? mod = TileLoader.GetTile(TileData.RawType(tile._tileOffset));
        return mod == null ? damage : power < mod.MinPick ? 0 : mod.MineResist > 0 ? (int)(damage / mod.MineResist) : damage;
    }

    static bool CanPlace(On_Player.orig_PlaceThing_Tiles_BlockPlacementForAssortedThings orig, Player player, bool canPlace)
    {
        if (!orig(player, canPlace))
            return false;
        int type = player.HeldItem.createTile, i = Player.tileTargetX, j = Player.tileTargetY;
        if (type < 0)
            return true;
        foreach (GlobalTile g in TileLoader.Hooks.CanPlace)
            if (!g.CanPlace(i, j, type))
                return false;
        return TileLoader.GetTile(type)?.CanPlace(i, j) ?? true;
    }

    static void Placing(On_Player.orig_PlaceThing_Tiles orig, Player player, bool action)
    {
        placing++;
        try
        {
            orig(player, action);
        }
        finally
        {
            placing--;
        }
    }

    static bool Place(On_WorldGen.orig_PlaceTile orig, int i, int j, int type, bool mute, bool force, int player, int style)
    {
        bool result = orig(i, j, type, mute, force, player, style);
        if (result && placing > 0 && TileObjectData.GetTileData(type, style, 0).IsNull)
            Placed(i, j, type);
        return result;
    }

    static bool PlaceModObject(On_WorldGen.orig_PlaceTile orig, int i, int j, int type, bool mute, bool force, int player, int style)
    {
        if (type < TileID.Count || TileObjectData.GetTileData(type, style, 0).IsNull)
            return orig(i, j, type, mute, force, player, style);
        if (i < 0 || j < 0 || i >= Main.maxTilesX || j >= Main.maxTilesY)
            return false;
        if (!force && !Collision.EmptyTile(i, j, false) && Main.tileSolid[type])
            return false;
        WorldGen.PlaceObject(i, j, type, mute, style);
        WorldGen.SquareTileFrame(i, j);
        return true;
    }

    static bool PlaceObject(On_TileObjectData.orig_CallPostPlacementPlayerHook orig, int i, int j, int type, int style, int dir, int alternate, TileObject data)
    {
        bool result = orig(i, j, type, style, dir, alternate, data);
        Placed(i, j, type);
        return result;
    }

    static void Placed(int i, int j, int type)
    {
        Item item = Main.LocalPlayer.HeldItem;
        foreach (GlobalTile g in TileLoader.Hooks.PlaceInWorld)
            g.PlaceInWorld(i, j, type, item);
        TileLoader.GetTile(type)?.PlaceInWorld(i, j, item);
    }

    [ThreadStatic]
    static int wireDepth;

    [ThreadStatic]
    static int wireX;

    [ThreadStatic]
    static int wireY;

    internal readonly struct WireScope : IDisposable
    {
        internal readonly bool Allowed;

        readonly bool owner;

        readonly int x;

        readonly int y;

        readonly int type;

        readonly int previousDepth;

        readonly int previousX;

        readonly int previousY;

        internal WireScope(int i, int j)
        {
            this = default;
            if (wireDepth > 0 && wireX == i && wireY == j)
            {
                Allowed = true;
                return;
            }

            type = Main.tile[i, j].type;
            foreach (GlobalTile global in TileLoader.Hooks.PreHitWire)
            {
                if (!global.PreHitWire(i, j, type))
                    return;
            }

            Allowed = true;
            owner = true;
            x = i;
            y = j;
            previousDepth = wireDepth;
            previousX = wireX;
            previousY = wireY;
            wireDepth++;
            wireX = i;
            wireY = j;
        }

        public void Dispose()
        {
            if (!owner)
                return;
            try
            {
                TileLoader.GetTile(type)?.HitWire(x, y);
                foreach (GlobalTile global in TileLoader.Hooks.HitWire)
                    global.HitWire(x, y, type);
            }
            finally
            {
                wireDepth = previousDepth;
                wireX = previousX;
                wireY = previousY;
            }
        }
    }

    internal static WireScope BeginWire(int i, int j) => new(i, j);

    static void Wire(On_Wiring.orig_HitWireSingle orig, int i, int j)
    {
        using WireScope scope = BeginWire(i, j);
        if (!scope.Allowed)
            return;
        orig(i, j);
        Tile tile = Main.tile[i, j];
        int type = tile.type;
        if (tile.active() && TileLoader.GetTile(type) != null)
            WireDoor(i, j, type);

        if (MusicLoader.IsModMusicBox(type) && TileLoader.GetTile(type) is ModTile box && !TileLoader.Has(box, 7))
            MusicBoxHooks.Toggle(i, j, true);
    }

    static void WireDoor(int i, int j, int type)
    {
        if (TileID.Sets.OpenDoorID[type] >= 0)
        {
            int direction = Main.rand.Next(2) == 0 ? -1 : 1;
            if (WorldGen.OpenDoor(i, j, direction))
                NetMessage.SendData(MessageID.ToggleDoorState, -1, -1, default, 0, i, j, direction);
            else if (WorldGen.OpenDoor(i, j, -direction))
                NetMessage.SendData(MessageID.ToggleDoorState, -1, -1, default, 0, i, j, -direction);
            return;
        }

        if (TileID.Sets.CloseDoorID[type] >= 0 && WorldGen.CloseDoor(i, j, true))
            NetMessage.SendData(MessageID.ToggleDoorState, -1, -1, default, 1, i, j);
    }

    static bool AllowSlope(int i, int j)
    {
        int type = Main.tile[i, j].type;
        foreach (GlobalTile g in TileLoader.Hooks.Slope)
            if (!g.Slope(i, j, type))
                return false;
        return TileLoader.GetTile(type)?.Slope(i, j) ?? true;
    }

    static bool Slope(On_WorldGen.orig_SlopeTile orig, int i, int j, int slope, bool effects, bool quiet)
    {
        return AllowSlope(i, j) && orig(i, j, slope, effects, quiet);
    }

    static bool Pound(On_WorldGen.orig_PoundTile orig, int i, int j) => AllowSlope(i, j) && orig(i, j);

    static bool Replace(On_WorldGen.orig_ReplaceTile orig, int i, int j, int target, int style)
    {
        int type = Main.tile[i, j].type;
        foreach (GlobalTile g in TileLoader.Hooks.CanReplace)
            if (!g.CanReplace(i, j, type, target))
                return false;
        if (TileLoader.GetTile(type)?.CanReplace(i, j, target) == false)
            return false;
        return orig(i, j, target, style);
    }

    static void Animate(On_Main.orig_AnimateTiles orig)
    {
        orig();
        TileLoader.Animate();
    }

    readonly struct Adjacency
    {
        internal readonly int Type;

        internal readonly int[] Extras;

        internal Adjacency(int type, int[] extras)
        {
            Type = type;
            Extras = extras;
        }
    }

    static void Adj(On_Player.orig_AdjTiles orig, Player player)
    {
        orig(player);
        foreach (Adjacency entry in adjacency)
        {
            if (!player.adjTile[entry.Type])
                continue;
            foreach (int extra in entry.Extras)
            {
                if ((uint)extra < (uint)player.adjTile.Length)
                    player.adjTile[extra] = true;
            }
        }

        foreach (int type in honeySources)
            player.adjHoney |= player.adjTile[type];
        foreach (int type in lavaSources)
            player.adjLava |= player.adjTile[type];
    }

    static int[] honeySources = Array.Empty<int>(), lavaSources = Array.Empty<int>();

    internal static void SetupAdjacency()
    {
        var entries = new List<Adjacency>();
        for (int type = 0; type < TileLoader.TileCount; type++)
        {
            var extras = new List<int>();
            if (TileLoader.GetTile(type) is ModTile tile)
                extras.AddRange(tile.AdjTiles);
            foreach (GlobalTile global in TileLoader.Hooks.AdjTiles)
                extras.AddRange(global.AdjTiles(type));
            if (extras.Count > 0)
                entries.Add(new Adjacency(type, extras.ToArray()));
        }

        adjacency = entries.ToArray();
        var honey = new List<int>();
        var lava = new List<int>();
        for (int type = 0; type < TileLoader.TileCount; type++)
        {
            if (TileID.Sets.CountsAsHoneyForCrafting[type])
                honey.Add(type);
            if (TileID.Sets.CountsAsLavaForCrafting[type])
                lava.Add(type);
        }

        honeySources = honey.ToArray();
        lavaSources = lava.ToArray();
        if (adjacency.Length > 0 || honey.Count > 0 || lava.Count > 0)
            Once("Adj", () => On_Player.AdjTiles += Adj);
    }

    static readonly ulong[] lastPress = new ulong[256];

    static readonly bool[] hadPress = new bool[256];

    static bool Fresh(Player player)
    {
        if (!player.tileInteractAttempted)
            return false;
        int id = player.whoAmI;
        if ((uint)id >= 256u)
            return false;
        ulong frame = Main.GameUpdateCount, last = lastPress[id];
        bool had = hadPress[id];
        lastPress[id] = frame;
        hadPress[id] = true;
        return (!had || last != frame) && (player.releaseUseTile || !had || frame - last > 1);
    }

    static void Click(On_Player.orig_TileInteractionsUse orig, Player player, int i, int j)
    {
        int type = TileData.RawType(TileData.RawOffset(i, j));
        ModTile? mod = TileLoader.GetTile(type);
        bool fresh = Fresh(player);
        if (mod == null && TileLoader.Hooks.RightClick.Length == 0)
        {
            orig(player, i, j);
            return;
        }

        if (mod != null && !fresh)
            return;
        bool chest = TileID.Sets.BasicChest[type], dresser = TileID.Sets.BasicDresser[type], fire = TileID.Sets.Campfires[type];
        bool right = mod != null && TileLoader.Has(mod, 14);
        if (right)
        {
            TileID.Sets.BasicChest[type] = false;
            TileID.Sets.BasicDresser[type] = false;
            TileID.Sets.Campfires[type] = false;
        }

        try
        {
            orig(player, i, j);
        }
        finally
        {
            if (right)
            {
                TileID.Sets.BasicChest[type] = chest;
                TileID.Sets.BasicDresser[type] = dresser;
                TileID.Sets.Campfires[type] = fire;
            }
        }

        if (!fresh)
            return;
        if (mod?.RightClick(i, j) == true)
            player.tileInteractionHappened = true;
        else if (mod != null && mod.IsDoor && ToggleDoor(player, i, j, type))
            player.tileInteractionHappened = true;
        else if (mod != null && !right && MusicLoader.IsModMusicBox(type))
        {
            MusicBoxHooks.Toggle(i, j, false);
            player.tileInteractionHappened = true;
        }
        foreach (GlobalTile g in TileLoader.Hooks.RightClick)
            g.RightClick(i, j, type);
    }

    static void Mouse(On_Player.orig_TileInteractionsMouseOver orig, Player player, int i, int j)
    {
        orig(player, i, j);
        if (i != Player.tileTargetX || j != Player.tileTargetY)
            return;
        int type = TileData.RawType(TileData.RawOffset(i, j));
        ModTile? mod = TileLoader.GetTile(type);
        if (mod == null && TileLoader.Hooks.MouseOver.Length == 0)
            return;
        mod?.MouseOver(i, j);
        foreach (GlobalTile g in TileLoader.Hooks.MouseOver)
            g.MouseOver(i, j, type);
        if (mod != null && TileLoader.Has(mod, 14) && !player.cursorItemIconEnabled && !(Main.tileSign[type] && Sign.ReadSign(i, j, false) != -1))
        {
            player.noThrow = 2;
            player.cursorItemIconEnabled = true;
            player.cursorItemIconID = TileLoader.DropType(type, TileLoader.StyleAt(i, j));
        }
    }

    static void Far(On_Player.orig_TileInteractionsCheckLongDistance orig, Player player, int i, int j)
    {
        orig(player, i, j);
        int type = TileData.RawType(TileData.RawOffset(i, j));
        ModTile? mod = TileLoader.GetTile(type);
        if (mod == null && TileLoader.Hooks.MouseOverFar.Length == 0)
            return;
        mod?.MouseOverFar(i, j);
        foreach (GlobalTile g in TileLoader.Hooks.MouseOverFar)
            g.MouseOverFar(i, j, type);
    }

    internal static bool CheckingExisting;

    internal static bool CheckObject(int i, int j, int type)
    {
        if (TileID.Sets.Torches[type] || TileID.Sets.Platforms[type])
            return false;
        var data = TileObjectData.GetTileData(type, 0, 0);
        if (data.IsNull)
            return false;
        if (WorldGen.destroyObject)
            return true;
        Tile cell = Main.tile[i, j];
        if (!cell.active())
            return true;
        int frameX = cell.frameX, frameY = cell.frameY, style = TileLoader.StyleAt(i, j);
        data = TileObjectData.GetTileData(cell);
        if (data.IsNull)
            return true;
        int partFrameX = frameX % data.CoordinateFullWidth, partFrameY = frameY % data.CoordinateFullHeight;
        int partX = partFrameX / (data.CoordinateWidth + data.CoordinatePadding), partY = 0, remaining = partFrameY;
        var heights = data.CoordinateHeights_;
        while (partY + 1 < data.Height && remaining - heights[partY] - data.CoordinatePadding >= 0)
        {
            remaining -= heights[partY] + data.CoordinatePadding;
            partY++;
        }

        int left = i - partX, top = j - partY;
        bool whole = true;
        for (int x = left; x < left + data.Width; x++)
            for (int y = top; y < top + data.Height; y++)
            {
                Tile t = Main.tile[x, y];
                if (!t.active() || t.type != type)
                    whole = false;
            }

        bool breakable = TileID.Sets.BreakableWhenPlacing[type], stay;
        TileID.Sets.BreakableWhenPlacing[type] = true;
        CheckingExisting = true;
        try
        {
            stay = whole && TileObject.CanPlace(left + data.Origin.X, top + data.Origin.Y, type, style, 0, out _, false, default);
        }
        finally
        {
            TileID.Sets.BreakableWhenPlacing[type] = breakable;
            CheckingExisting = false;
        }

        if (stay)
            return true;
        bool removed = false;
        WorldGen.destroyObject = true;
        try
        {
            if (data.Width > 1 || data.Height > 1)
                WorldGen.KillTile_DropItems(i, j, cell, true);
            for (int x = left; x < left + data.Width; x++)
                for (int y = top; y < top + data.Height; y++)
                {
                    Tile t = Main.tile[x, y];
                    if (t.active() && t.type == type)
                    {
                        WorldGen.KillTile(x, y, false, false, false);
                        Tile after = Main.tile[x, y];
                        removed |= !after.active() || after.type != type;
                    }
                }

            TileLoader.GetTile(type)?.KillMultiTile(left, top, frameX - partFrameX, frameY - partFrameY);
        }
        finally
        {
            WorldGen.destroyObject = false;
        }

        if (!removed)
            return true;
        for (int x = left - 1; x <= left + data.Width; x++)
            for (int y = top - 1; y <= top + data.Height; y++)
                WorldGen.TileFrame(x, y, false, false);
        return true;
    }

    internal static void InstallWorld(ModTile tile)
    {
        if (TileLoader.Overrides(tile, nameof(ModTile.FloorVisuals)))
            Once("FloorVisuals", () => On_Player.FloorVisuals += FloorVisuals);
        if (TileLoader.Overrides(tile, nameof(ModTile.HasWalkDust)))
            Once("WalkDust", () => On_Player.MakeFloorDust += WalkDust);
        if (TileLoader.Overrides(tile, nameof(ModTile.DropCritterChance)))
            Once("Bait", () => On_WorldGen.KillTile_DropBait += DropBait);
        if (TileLoader.Overrides(tile, nameof(ModTile.SwitchTiles)))
            Once("SwitchTiles", () => On_Collision.SwitchTiles += SwitchTiles);
        if (TileLoader.Overrides(tile, nameof(ModTile.HitSwitch)))
            Once("HitSwitch", () => On_Wiring.HitSwitch += HitSwitch);
        if (TileLoader.Overrides(tile, nameof(ModTile.Convert)))
            TileConversionHooks.Install();
    }

    internal static void InstallWorld(GlobalTile global)
    {
        if (TileLoader.Overrides(global, nameof(GlobalTile.PreShakeTree)) || TileLoader.Overrides(global, nameof(GlobalTile.ShakeTree)))
        {
            Once("ShakeTree", () => On_WorldGen.ShakeTree += ShakeTree);
            Once("BlockLoot", () => On_Item.NewItem_IEntitySource_int_int_int_int_int_int_bool_int_NewItemOwnership_Nullable_NewItemModifier += BlockLoot);
        }
        if (TileLoader.Overrides(global, nameof(GlobalTile.OnTileConverted)))
            TileConversionHooks.Install();
    }

    static void FloorVisuals(On_Player.orig_FloorVisuals orig, Player self, bool falling)
    {
        orig(self, falling);
        int x = (int)((self.position.X + self.width / 2) / 16f), y = (int)((self.position.Y + self.height) / 16f);
        if (self.gravDir == -1f)
            y = (int)(self.position.Y - 0.1f) / 16;
        if (!WorldGen.InWorld(x, y, 1))
            return;
        Tile tile = Main.tile[x, y];
        if (tile.active() && (Main.tileSolid[tile.type] || Main.tileSolidTop[tile.type]))
            TileLoader.GetTile(tile.type)?.FloorVisuals(self);
    }

    static void WalkDust(On_Player.orig_MakeFloorDust orig, Player self, bool falling, int type, int frameX, int frameY, int paintColor)
    {
        if (TileLoader.GetTile(type) is not ModTile tile || !tile.HasWalkDust())
        {
            orig(self, falling, type, frameX, frameY, paintColor);
            return;
        }

        int dustType = -1;
        bool make = true;
        Color color = default;
        tile.WalkDust(ref dustType, ref make, ref color);
        if (dustType < 0 || !make)
            return;
        int count = falling ? 20 : 1;
        float speed = MathHelper.Clamp(self.velocity.X, -6f, 6f);
        for (int k = 0; k < count; k++)
        {
            if (!falling && Main.rand.Next(100) > Math.Abs(self.velocity.X) / 3f * 100f)
                continue;
            if (!self.CanSpawnWalkingEffects() && !falling)
                continue;
            int index = Dust.NewDust(new Vector2(self.position.X, self.position.Y + self.height - 2f), self.width, 6, dustType, 0f, 0f, 50, color);
            Dust dust = Main.dust[index];
            if (self.gravDir == -1f)
                dust.position.Y -= self.height + 4;
            dust.noGravity = true;
            if (count > 1)
            {
                dust.velocity.X *= 1.2f;
                dust.velocity.Y *= 0.8f;
                dust.velocity.Y -= 1f;
                dust.velocity *= 0.8f;
                dust.scale += Main.rand.Next(3) * 0.1f;
                dust.velocity.X = (dust.position.X - (self.position.X + self.width / 2)) * 0.2f;
                if (dust.velocity.Y > 0f)
                    dust.velocity.Y *= -1f;
                dust.velocity.X += speed * 0.3f;
            }
            else
                dust.velocity *= 0.2f;
            dust.position.X -= speed;
            if (self.gravDir == -1f)
                dust.velocity.Y *= -1f;
        }
    }

    static void DropBait(On_WorldGen.orig_KillTile_DropBait orig, int i, int j, Tile tileCache)
    {
        if (TileLoader.GetTile(tileCache.type) is not ModTile tile)
        {
            orig(i, j, tileCache);
            return;
        }

        int worm = -1, grasshopper = -1, grub = -1;
        tile.DropCritterChance(i, j, ref worm, ref grasshopper, ref grub);
        int closest = Player.FindClosest(new Vector2(i * 16, j * 16), 16, 16);
        int wormType = Main.player[closest].ZoneGraveyard ? NPCID.Maggot : NPCID.Worm;
        IEntitySource source = new EntitySource_TileBreak(i, j);
        if (worm > 0 && NPC.CountNPCS(wormType) < 5 && WorldGen.genRand.Next(worm) == 0)
            NPC.NewNPC(source, i * 16 + 10, j * 16, wormType);
        if (grasshopper > 0 && NPC.CountNPCS(NPCID.Grasshopper) < 5 && WorldGen.genRand.Next(grasshopper) == 0)
            NPC.NewNPC(source, i * 16 + 10, j * 16, NPCID.Grasshopper);
        if (grub > 0 && NPC.CountNPCS(NPCID.Grubby) < 5 && WorldGen.genRand.Next(grub) == 0)
            NPC.NewNPC(source, i * 16 + 10, j * 16, NPCID.Grubby);
    }

    static bool SwitchTiles(On_Collision.orig_SwitchTiles orig, Entity entity, Vector2 position, int width, int height, Vector2 oldPosition, int objType)
    {
        int left = Math.Max((int)(position.X / 16f) - 1, 0), right = Math.Min((int)((position.X + width) / 16f) + 2, Main.maxTilesX - 1);
        int top = Math.Max((int)(position.Y / 16f) - 1, 0), bottom = Math.Min((int)((position.Y + height) / 16f) + 2, Main.maxTilesY - 1);
        for (int i = left; i < right; i++)
        {
            for (int j = top; j < bottom; j++)
            {
                Tile tile = Main.tile[i, j];
                if (tile.active() && TileLoader.GetTile(tile.type) is ModTile mod && mod.SwitchTiles(i, j, entity, position, width, height, oldPosition, objType))
                    return true;
            }
        }

        return orig(entity, position, width, height, oldPosition, objType);
    }

    static void HitSwitch(On_Wiring.orig_HitSwitch orig, int i, int j)
    {
        if (WorldGen.InWorld(i, j))
            TileLoader.GetTile(Main.tile[i, j].type)?.HitSwitch(i, j);
        orig(i, j);
    }

    static int BlockLoot(On_Item.orig_NewItem_IEntitySource_int_int_int_int_int_int_bool_int_NewItemOwnership_Nullable_NewItemModifier orig, global::Terraria.DataStructures.IEntitySource source, int X, int Y, int Width, int Height, int type, int stack, bool noBroadcast, int prefix, global::Terraria.NewItemOwnership ownership, global::BunnyLoader.Interop.GameNullable<global::Microsoft.Xna.Framework.Vector2> velocity, global::Terraria.Item.NewItemModifier modifier)
    {
        if (NPCLoader.blockLoot.Count > 0 && NPCLoader.blockLoot.Contains(type))
            return Main.maxItems;
        return orig(source, X, Y, Width, Height, type, stack, noBroadcast, prefix, ownership, velocity, modifier);
    }

    static void ShakeTree(On_WorldGen.orig_ShakeTree orig, int i, int j)
    {
        if (WorldGen.numTreeShakes == WorldGen.maxTreeShakes)
            return;
        TreeTypes treeType = WorldGen.GetTreeTypeAndTreeBottom(i, j, out int x, out int y);
        if (treeType == TreeTypes.None)
            return;
        for (int k = 0; k < WorldGen.numTreeShakes; k++)
        {
            if (WorldGen.treeShakeX[k] == x && WorldGen.treeShakeY[k] == y)
                return;
        }

        int ground = y, top = y - 1;
        while (top > 10 && Main.tile[x, top].active() && TileID.Sets.IsShakeable[Main.tile[x, top].type])
            top--;
        top++;
        if (!WorldGen.IsTileALeafyTreeTop(x, top) || Collision.SolidTiles(x - 2, x + 2, top - 2, top + 2))
        {
            orig(i, j);
            return;
        }

        foreach (GlobalTile global in TileLoader.Hooks.PreShakeTree)
            global.PreShakeTree(x, top, treeType);
        bool handled = false;
        foreach (GlobalTile global in TileLoader.Hooks.ShakeTree)
            handled |= global.ShakeTree(x, top, treeType);
        if (!handled)
        {
            orig(i, j);
            NPCLoader.blockLoot.Clear();
            return;
        }

        NPCLoader.blockLoot.Clear();
        WorldGen.treeShakeX[WorldGen.numTreeShakes] = x;
        WorldGen.treeShakeY[WorldGen.numTreeShakes] = y;
        WorldGen.numTreeShakes++;
        int treeHeight = 0;
        WorldGen.GetTreeLeaf(x, Main.tile[x, top], Main.tile[x, ground], ref treeHeight, out int _, out int passStyle);
        if (passStyle == -1)
            return;
        if ((Main.netMode & NetmodeID.Server) != 0)
            NetMessage.SendData(MessageID.SpecialFX, -1, -1, default, 1, x, top, 1f, passStyle);
        if (Main.netMode != NetmodeID.MultiplayerClient)
            WorldGen.TreeGrowFX(x, top, 1, passStyle, true);
    }

    internal static void InstallDoors()
    {
        Once("Click", () => On_Player.TileInteractionsUse += Click);
        Once("OpenDoor", () => On_WorldGen.OpenDoor += OpenDoor);
        Once("CloseDoor", () => On_WorldGen.CloseDoor += CloseDoor);
        Once("DoorHandler", () => On_DoorOpeningHelper.TryGetHandler += DoorHandler);
    }

    static bool ToggleDoor(Player player, int i, int j, int type)
    {
        if (TileID.Sets.OpenDoorID[type] >= 0)
        {
            WorldGen.OpenDoor(i, j, player.direction);
            if (Main.tile[i, j].type != type)
            {
                NetMessage.SendData(MessageID.ToggleDoorState, -1, -1, default, 0, i, j, player.direction);
                return true;
            }

            WorldGen.OpenDoor(i, j, -player.direction);
            if (Main.tile[i, j].type != type)
                NetMessage.SendData(MessageID.ToggleDoorState, -1, -1, default, 0, i, j, -player.direction);
            return true;
        }

        if (TileID.Sets.CloseDoorID[type] < 0)
            return false;
        if (WorldGen.CloseDoor(i, j))
            NetMessage.SendData(MessageID.ToggleDoorState, -1, -1, default, 1, i, j, player.direction);
        return true;
    }

    static bool DoorHandler(On_DoorOpeningHelper.orig_TryGetHandler orig, DoorOpeningHelper self, Point tileCoords, out DoorOpeningHelper.DoorAutoHandler infoProvider)
    {
        Tile tile = Main.tile[tileCoords.X, tileCoords.Y];
        int type = tile.type;
        if (TileLoader.GetTile(type) == null || TileID.Sets.OpenDoorID[type] < 0)
            return orig(self, tileCoords, out infoProvider);
        tile.type = TileID.ClosedDoor;
        try
        {
            return orig(self, tileCoords, out infoProvider);
        }
        finally
        {
            tile.type = (ushort)type;
        }
    }

    static bool OpenDoor(On_WorldGen.orig_OpenDoor orig, int i, int j, int direction)
    {
        Tile door = Main.tile[i, j];
        int closed = door.type;
        if (TileLoader.GetTile(closed) == null)
            return orig(i, j, direction);
        int open = TileID.Sets.OpenDoorID[closed];
        if (open < 0)
            return false;

        short frameX = 0;
        int frameY = door.frameY, style = 0;
        while (frameY >= 54)
        {
            frameY -= 54;
            style++;
        }

        if (door.frameX >= 54)
        {
            int column = door.frameX / 54;
            style += 36 * column;
            frameX += (short)(72 * column);
        }

        int top = j - frameY / 18;
        if (!WorldGen.ValidateTileSquareIsActiveAndOfType(i, top, 1, 3, closed))
            return false;
        TileColorCache[] colors = new TileColorCache[3];
        for (int k = 0; k < 3; k++)
            colors[k] = Main.tile[i, top + k].BlockColorAndCoating();

        int x, swing;
        if (direction == -1)
        {
            x = i - 1;
            frameX += 36;
            swing = i - 1;
        }
        else
        {
            x = i;
            swing = i + 1;
        }

        for (int y = top; y < top + 3; y++)
        {
            Tile blocker = Framing.GetTileSafely(swing, y);
            if (blocker.active() && !Main.tileCut[blocker.type] && blocker.type != TileID.Rope && !TileID.Sets.IsADripTile[blocker.type])
                return false;
        }

        for (int y = top; y < top + 3; y++)
        {
            Tile blocker = Main.tile[swing, y];
            if (blocker.active() && (Main.tileCut[blocker.type] || blocker.type == TileID.Rope || TileID.Sets.IsADripTile[blocker.type]))
                WorldGen.KillTile(swing, y);
        }

        if (Main.netMode != NetmodeID.MultiplayerClient && Wiring.running)
        {
            for (int k = 0; k < 3; k++)
            {
                Wiring.SkipWire(x, top + k);
                Wiring.SkipWire(x + 1, top + k);
            }
        }

        int row = style % 36 * 54;
        SoundEngine.PlaySound(SoundID.DoorOpen, i * 16, j * 16);
        for (int k = 0; k < 3; k++)
        {
            for (int side = 0; side < 2; side++)
            {
                Tile cell = Main.tile[x + side, top + k];
                cell.active(true);
                cell.type = (ushort)open;
                cell.frameY = (short)(row + 18 * k);
                cell.frameX = (short)(frameX + 18 * side);
                cell.UseBlockColors(colors[k]);
            }
        }

        for (int a = x - 1; a <= x + 2; a++)
        {
            for (int b = top - 1; b <= top + 2; b++)
                WorldGen.TileFrame(a, b);
        }

        return true;
    }

    static bool CloseDoor(On_WorldGen.orig_CloseDoor orig, int i, int j, bool forced)
    {
        Tile door = Main.tile[i, j];
        int open = door.type;
        if (TileLoader.GetTile(open) == null)
            return orig(i, j, forced);
        int closed = TileID.Sets.CloseDoorID[open];
        if (closed < 0)
            return false;

        int frameX = door.frameX, frameY = door.frameY, column = 0;
        while (frameY >= 54)
            frameY -= 54;
        if (frameX >= 72)
            column = 54 * (frameX / 72);
        int top = j - frameY / 18, hinge = i, side = 0;
        switch (frameX % 72)
        {
            case 0:
                side = 1;
                break;
            case 18:
                hinge = i - 1;
                side = 1;
                break;
            case 36:
                hinge = i + 1;
                side = -1;
                break;
            case 54:
                side = -1;
                break;
        }

        int left = side == -1 ? hinge - 1 : hinge;
        if (!forced)
        {
            for (int y = top; y < top + 3; y++)
            {
                if (!Collision.EmptyTile(hinge, y, true))
                    return false;
            }
        }

        if (!WorldGen.ValidateTileSquareIsActiveAndOfType(left, top, 2, 3, open))
            return false;
        for (int x = left; x < left + 2; x++)
        {
            for (int y = top; y < top + 3; y++)
            {
                Tile cell = Main.tile[x, y];
                if (!cell.active() || cell.type != open)
                    continue;
                if (x == hinge)
                {
                    cell.type = (ushort)closed;
                    cell.frameX = (short)(WorldGen.genRand.Next(3) * 18 + column);
                }
                else
                    cell.active(false);
            }
        }

        if (Main.netMode != NetmodeID.MultiplayerClient && Wiring.running)
        {
            for (int k = 0; k < 3; k++)
                Wiring.SkipWire(hinge, top + k);
        }

        for (int a = hinge - 1; a <= hinge + 1; a++)
        {
            for (int b = top - 1; b <= top + 2; b++)
                WorldGen.TileFrame(a, b);
        }

        SoundEngine.PlaySound(SoundID.DoorClosed, i * 16, j * 16);
        return true;
    }

    static void InstallResting()
    {
        On_PlayerSittingHelper.GetSittingTargetInfo += Sitting;
        On_PlayerSleepingHelper.GetSleepingTargetInfo += Sleeping;
        On_Player.CheckSpawn += CheckSpawn;
    }

    static Vector2 RestingPosition(in TileRestingInfo info, int extraRow) =>
        new(info.AnchorTilePosition.X * 16 + 8 + info.TargetDirection * info.DirectionOffset + info.FinalOffset.X,
            (info.AnchorTilePosition.Y + extraRow) * 16 + 16 + info.FinalOffset.Y);

    static bool Sitting(On_PlayerSittingHelper.orig_GetSittingTargetInfo orig, Player player, int x, int y, out int direction, out Vector2 position, out Vector2 seatOffset, out ExtraSeatInfo extra)
    {
        if (!orig(player, x, y, out direction, out position, out seatOffset, out extra))
            return false;
        Tile tile = Main.tile[x, y];
        if (!tile.active() || TileLoader.GetTile(tile.type) is not ModTile mod)
            return true;
        var info = new TileRestingInfo(player, new Point(x, y), seatOffset, direction, 6, Vector2.Zero, extra);
        try
        {
            mod.ModifySittingTargetInfo(x, y, ref info);
        }
        catch (System.Exception e)
        {
            ItemHooks.Report($"{mod.FullName}.ModifySittingTargetInfo", e);
        }

        direction = info.TargetDirection;
        seatOffset = info.VisualOffset;
        extra = info.ExtraInfo;
        position = RestingPosition(info, 0);
        return true;
    }

    static bool Sleeping(On_PlayerSleepingHelper.orig_GetSleepingTargetInfo orig, int x, int y, out int direction, out Vector2 anchor, out Vector2 visualOffset)
    {
        if (!orig(x, y, out direction, out anchor, out visualOffset))
            return false;
        Tile tile = Main.tile[x, y];
        if (!tile.active() || TileLoader.GetTile(tile.type) is not ModTile mod)
            return true;
        var info = new TileRestingInfo(default, new Point((int)System.MathF.Round((anchor.X - 8) / 16), (int)System.MathF.Round((anchor.Y - 16) / 16) - 1), visualOffset, direction);
        try
        {
            mod.ModifySleepingTargetInfo(x, y, ref info);
        }
        catch (System.Exception e)
        {
            ItemHooks.Report($"{mod.FullName}.ModifySleepingTargetInfo", e);
        }

        direction = info.TargetDirection;
        visualOffset = info.VisualOffset;
        anchor = RestingPosition(info, 1);
        return true;
    }

    static bool CheckSpawn(On_Player.orig_CheckSpawn orig, int x, int y)
    {
        Tile tile = Main.tile[x, y - 1];
        int type = tile.type;
        if (!tile.active() || TileLoader.GetTile(type) == null || !TileID.Sets.IsValidSpawnPoint[type])
            return orig(x, y);
        tile.type = TileID.Beds;
        try
        {
            return orig(x, y);
        }
        finally
        {
            Tile restore = Main.tile[x, y - 1];
            restore.type = (ushort)type;
        }
    }

    static readonly HashSet<int>[] modTorches = new HashSet<int>[256];

    internal static HashSet<int> ModTorches(int player) => modTorches[player] ??= new HashSet<int>();

    internal static void WantReplace(ModType tile)
    {
        if (TileLoader.Overrides(tile, nameof(ModTile.ReplaceTile)))
            Once("ReplaceTile", () => On_WorldGen.ReplaceTile_DoActualReplacement += ReplaceTile);
    }

    static void ReplaceTile(On_WorldGen.orig_ReplaceTile_DoActualReplacement orig, int targetType, int targetStyle, int topLeftX, int topLeftY, Tile t)
    {
        int replaced = t.TileType;
        orig(targetType, targetStyle, topLeftX, topLeftY, t);
        foreach (GlobalTile global in TileLoader.Globals)
        {
            try { global.ReplaceTile(topLeftX, topLeftY, replaced, targetType, targetStyle); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.ReplaceTile", e); }
        }
        if (TileLoader.GetTile(replaced) is ModTile tile)
        {
            try { tile.ReplaceTile(topLeftX, topLeftY, targetType, targetStyle); }
            catch (Exception e) { ItemHooks.Report($"{tile.FullName}.ReplaceTile", e); }
        }
    }

    internal static void InstallExtras(ModTile tile)
    {
        WantReplace(tile);
        if (TileLoader.Overrides(tile, nameof(ModTile.GetTorchLuck)))
        {
            Once("TorchRow", () => On_Player.TryRecalculatingTorchLuck += TorchRow);
            Once("TorchLuck", () => On_Player.UpdateTorchLuck_ConsumeCountersAndCalculate += TorchLuck);
        }

        if (TileLoader.Overrides(tile, nameof(ModTile.GetTileFlameData)))
            Once("TileFlame", () => On_TileDrawing.GetTileFlameData += TileFlame);
        if (TileLoader.Overrides(tile, nameof(ModTile.AdjustMultiTileVineParameters)))
            Once("VineWind", () => On_TileDrawing.DrawMultiTileVinesInWind += VineWind);
    }

    static void EmitParticles(TileDrawing self, ModTile? mod, Tile cell, int i, int j, int type)
    {
        bool own = mod != null && TileLoader.EmitsParticles(type);
        if ((!own && TileLoader.Hooks.EmitParticles.Length == 0) || !self._isActiveAndNotPaused || Main.rand.Next(4) != 0)
            return;
        short frameX = cell.frameX, frameY = cell.frameY;
        Color light = Lighting.GetColor(i, j);
        bool visible = TileDrawing.IsVisible(cell);
        foreach (GlobalTile global in TileLoader.Hooks.EmitParticles)
            global.EmitParticles(i, j, cell, (ushort)type, frameX, frameY, light, visible);
        if (own)
            mod!.EmitParticles(i, j, cell, frameX, frameY, light, visible);
    }

    const uint TorchFlag = 1u << 28;

    static int[] torchCells = new int[243];

    static bool anyModTorch;

    internal static void SetupTorches()
    {
        if (!installed.Contains("TorchRow"))
            return;
        for (int type = TileID.Count; type < TileLoader.TileCount; type++)
        {
            if (TileLoader.GetTile(type) == null || !TileID.Sets.Torches[type])
                continue;
            TileLoader.Mark(type, TorchFlag);
            anyModTorch = true;
        }
    }

    static void TorchRow(On_Player.orig_TryRecalculatingTorchLuck orig, Player self)
    {
        if (anyModTorch && !self.happyFunTorchTime)
        {
            Vector2 center = self._nextTorchLuckCheckCenter;
            int row = (int)center.Y / 16 - 40 + self.luckyTorchCounter;
            if (row >= 10 && row <= Main.maxTilesY - 10)
            {
                int first = Utils.Clamp((int)center.X / 16 - 40, 10, Main.maxTilesX - 10);
                int last = Utils.Clamp((int)center.X / 16 + 40, 10, Main.maxTilesX - 10);
                int count = last >= first ? Scan(ref torchCells, first, row, last - first + 1, 1, TorchFlag) : 0;
                for (int k = 0; k < count; k++)
                {
                    int x = torchCells[k * 3], type = torchCells[k * 3 + 2];
                    short frameX = TileData.RawFrameX(TileData.RawOffset(x, row));
                    if (frameX >= 0 && frameX < 66)
                        ModTorches(self.whoAmI).Add(type);
                }
            }
        }

        orig(self);
    }

    static void TorchLuck(On_Player.orig_UpdateTorchLuck_ConsumeCountersAndCalculate orig, Player self)
    {
        HashSet<int> torches = ModTorches(self.whoAmI);
        int held = self.inventory[self.selectedItem].createTile;
        if (held >= 0 && TileLoader.GetTile(held) != null && TileID.Sets.Torches[held])
            torches.Add(held);
        orig(self);
        if (torches.Count == 0)
            return;
        float positive = 0f, negative = 0f;
        foreach (int type in torches)
        {
            float luck = TileLoader.GetTile(type)!.GetTorchLuck(self);
            if (luck > 0f)
                positive += luck;
            else
                negative -= luck;
        }

        torches.Clear();
        float result = self.torchLuck;
        if (positive >= 1f)
            result += 1f;
        else if (positive > 0f)
            result += 0.5f;
        if (negative >= 2f)
            result -= 1.5f;
        else if (negative >= 1f)
            result -= 1f;
        else if (negative > 0f)
            result -= 0.5f;
        self.torchLuck = MathHelper.Clamp(result, 0f, 1f);
    }

    static TileDrawing.TileFlameData TileFlame(On_TileDrawing.orig_GetTileFlameData orig, TileDrawing self, int tileX, int tileY, int type, int tileFrameY)
    {
        TileDrawing.TileFlameData data = orig(self, tileX, tileY, type, tileFrameY);
        TileLoader.GetTile(type)?.GetTileFlameData(tileX, tileY, ref data);
        return data;
    }

    static void VineWind(On_TileDrawing.orig_DrawMultiTileVinesInWind orig, TileDrawing self, Vector2 screenPosition, Vector2 offSet, int topLeftX, int topLeftY, int sizeX, int sizeY)
    {
        Tile top = Main.tile[topLeftX, topLeftY];
        int type = top.type;
        if (TileLoader.GetTile(type) is not ModTile mod || !TileLoader.Overrides(mod, nameof(ModTile.AdjustMultiTileVineParameters)))
        {
            orig(self, screenPosition, offSet, topLeftX, topLeftY, sizeX, sizeY);
            return;
        }

        float cycle = self.GetWindCycle(topLeftX, topLeftY, self._sunflowerWindCounter);
        float wind = cycle + self.GetHighestWindGridPushComplex(topLeftX, topLeftY, sizeX, sizeY, 60, 1.26f, 3, true);
        Vector2 anchor = new Vector2(topLeftX * 16 - (int)screenPosition.X + sizeX * 16f * 0.5f, topLeftY * 16 - (int)screenPosition.Y) + offSet;
        Vector2 shift = new Vector2(0f, -2f);
        bool underPlatform = true;
        for (int k = 0; k < sizeX && underPlatform; k++)
            underPlatform = WorldGen.IsBelowANonHammeredPlatform(topLeftX + k, topLeftY);
        if (underPlatform)
            shift.Y -= 8f;
        anchor += shift;

        Texture2D glow = default;
        Color glowColor = Color.Transparent;
        float? overrideCycle = null;
        float pushX = 1f, pushY = -4f, multiplier = 0.15f;
        bool steadyTop = false;
        mod.AdjustMultiTileVineParameters(topLeftX, topLeftY, ref overrideCycle, ref pushX, ref pushY, ref steadyTop, ref multiplier, ref glow, ref glowColor);
        if (steadyTop)
            anchor += new Vector2(0f, 16f);
        float spin = multiplier * -1f;
        if (!self.InAPlaceWithWind(topLeftX, topLeftY, sizeX, sizeY))
            wind -= cycle;

        SpriteBatch batch = Main.spriteBatch;
        ulong seed = 0;
        for (int x = topLeftX; x < topLeftX + sizeX; x++)
        {
            for (int y = topLeftY; y < topLeftY + sizeY; y++)
            {
                Tile cell = Main.tile[x, y];
                if (cell.type != type || !TileDrawing.IsVisible(cell))
                    continue;
                float height = (y - topLeftY + 1) / (float)sizeY;
                if (overrideCycle.HasValue)
                    height = overrideCycle.Value;
                if (steadyTop && y == topLeftY)
                    height = 0f;

                TileLoader.DrawData d = new() { FrameX = cell.frameX, FrameY = cell.frameY, Width = 16, Height = 16 };
                int half = 0;
                BunnyLoader.Host.Native()->ReadTileDrawData(self.Pointer, x, y, cell._tileOffset, type, &d, &half);
                Texture2D texture = self.GetTileDrawTexture(cell, x, y, out _, false);
                if (texture.IsNull)
                    continue;
                Vector2 place = new Vector2(x * 16 - (int)screenPosition.X, y * 16 - (int)screenPosition.Y + d.Top) + offSet + shift;
                Vector2 origin = anchor - place;
                Vector2 position = anchor + new Vector2(0f, Math.Abs(wind) * pushY * height);
                position.X += wind * pushX;
                Rectangle source = new Rectangle(d.FrameX + d.AddX, d.FrameY + d.AddY, d.Width, d.Height - half);
                float rotation = wind * spin * height;
                batch.Draw(texture, position, source, Lighting.GetColor(x, y), rotation, origin, 1f, d.Effects, 0f);
                if (!glow.IsNull)
                    batch.Draw(glow, position, source, glowColor, rotation, origin, 1f, d.Effects, 0f);

                TileDrawing.TileFlameData flame = self.GetTileFlameData(x, y, type, d.FrameY);
                if (seed == 0)
                    seed = flame.flameSeed;
                flame.flameSeed = seed;
                for (int k = 0; k < flame.flameCount; k++)
                {
                    float jitterX = Utils.RandomInt(ref flame.flameSeed, flame.flameRangeXMin, flame.flameRangeXMax) * flame.flameRangeMultX;
                    float jitterY = Utils.RandomInt(ref flame.flameSeed, flame.flameRangeYMin, flame.flameRangeYMax) * flame.flameRangeMultY;
                    batch.Draw(flame.flameTexture, position + new Vector2(jitterX, jitterY), source, flame.flameColor, rotation, origin, 1f, d.Effects, 0f);
                }
            }
        }
    }

    static int[] drawCells = new int[12288], nearbyCells = new int[12288];

    static readonly List<Point> special = new();

    static readonly List<Point> vines = new();

    static readonly List<Point> vineRoots = new(), reverseVineRoots = new();

    static SceneMetrics scanning;

    internal static SceneMetrics ScanningMetrics => scanning.IsNull ? Main.PlayerSceneMetrics : scanning;

    static GameHandle? drawHandle;

    static bool drawing;

    internal static int Scan(ref int[] cells, int x, int y, int width, int height, uint mask)
    {
        while (true)
        {
            int count;
            fixed (int* buffer = cells)
                count = BunnyLoader.Host.Native()->ScanTiles(x, y, width, height, mask, buffer, cells.Length / 3);
            if (count >= 0)
                return count;
            Array.Resize(ref cells, checked(cells.Length * 2));
        }
    }

    static void InstallDrawing(uint flags)
    {
        if ((flags & ((1u << 13) | (1u << 23))) != 0)
        {
            Once("Draw", () =>
            {
                HookGates.Define<On_TileDrawing.hook_PostDrawTiles>(() => HookGates.Pointer(1, HookGates.Invert));
                HookGates.Want<On_TileDrawing.hook_PostDrawTiles>();
                On_TileDrawing.PostDrawTiles += Draw;
            });
            Once("Special", () => On_TileDrawing.AddSpecialLegacyPoint_Point += AddSpecial);
            Once("SpecialXY", () => On_TileDrawing.AddSpecialLegacyPoint_int_int += AddSpecialXY);
            Once("SpecialPoint", () => On_TileDrawing.AddSpecialPoint += AddSpecialPoint);
        }

        if ((flags & (1u << 10)) != 0)
            TileLightHooks.WantTiles();

        if ((flags & (1u << 9)) != 0)
            Once("Nearby", () => On_SceneMetrics.Scan += Nearby);
    }

    static void Nearby(On_SceneMetrics.orig_Scan orig, SceneMetrics self, SceneMetricsScanSettings settings)
    {
        orig(self, settings);
        int x = (int)settings.BiomeScanCenterPositionInWorld.X / 16, y = (int)settings.BiomeScanCenterPositionInWorld.Y / 16;
        int width = Main.buffScanAreaWidth, height = Main.buffScanAreaHeight;
        SceneMetrics outer = scanning;
        scanning = self;
        try
        {
            NearArea(x - width / 2, y - height / 2, width, height, false);
            if (settings.VisualScanArea.HasValue)
            {
                Rectangle area = settings.VisualScanArea.Value;
                NearArea(area.X, area.Y, area.Width, area.Height, true);
            }
        }
        finally
        {
            scanning = outer;
        }
    }

    static void NearArea(int x, int y, int width, int height, bool closer)
    {
        int count = Scan(ref nearbyCells, x, y, width, height, 1u << 9);
        for (int k = 0; k < count; k++)
        {
            int i = nearbyCells[k * 3], j = nearbyCells[k * 3 + 1], type = nearbyCells[k * 3 + 2];
            TileLoader.GetTile(type)?.NearbyEffects(i, j, closer);
            if (!closer && TileID.Sets.Clock[type])
            {
                SceneMetrics metrics = ScanningMetrics;
                metrics.HasClock = true;
            }
            foreach (GlobalTile global in TileLoader.Hooks.NearbyEffects)
                global.NearbyEffects(i, j, type, closer);
        }
    }

    static void AddSpecial(On_TileDrawing.orig_AddSpecialLegacyPoint_Point orig, TileDrawing self, Point point)
    {
        if (drawing)
            special.Add(point);
        else
            orig(self, point);
    }

    static void AddSpecialXY(On_TileDrawing.orig_AddSpecialLegacyPoint_int_int orig, TileDrawing self, int x, int y)
    {
        if (drawing)
            special.Add(new Point(x, y));
        else
            orig(self, x, y);
    }

    static void AddSpecialPoint(On_TileDrawing.orig_AddSpecialPoint orig, TileDrawing self, int x, int y, TileDrawing.TileCounterType type)
    {
        if (drawing && type == TileDrawing.TileCounterType.MultiTileVine)
            vines.Add(new Point(x, y));
        else
            orig(self, x, y, type);
    }

    internal static void AddVine(int i, int j)
    {
        if (drawing)
            vines.Add(new Point(i, j));
    }

    internal static bool AddVineRoot(int i, int j, bool reverse)
    {
        if (!drawing)
            return false;

        int y = j;
        if (reverse)
        {
            for (int k = j; k < Main.maxTilesY; k++)
            {
                if (WorldGen.TopEdgeCanBeAttachedTo(i, k) || !Main.tile[i, k].HasTile)
                {
                    y = k - 1;
                    break;
                }
            }
        }
        else
        {
            for (int k = j - 1; k > 0; k--)
            {
                if (WorldGen.BottomEdgeCanBeAttachedTo(i, k) || !Main.tile[i, k].HasTile)
                {
                    y = k + 1;
                    break;
                }
            }
        }

        List<Point> roots = reverse ? reverseVineRoots : vineRoots;
        var root = new Point(i, y);
        if (!roots.Contains(root))
            roots.Add(root);
        return true;
    }

    static void Draw(On_TileDrawing.orig_PostDrawTiles orig, TileDrawing self, bool solid, bool targets, bool intoTargets)
    {
        orig(self, solid, targets, intoTargets);
        if (solid || intoTargets || Main.gameMenu)
            return;
        int x = (int)Main.screenPosition.X / 16 - 2, y = (int)Main.screenPosition.Y / 16 - 2;
        int count = Scan(ref drawCells, x, y, Main.screenWidth / 16 + 5, Main.screenHeight / 16 + 5, (1u << 13) | (1u << 23));
        if (count == 0)
            return;
        SpriteBatch batch = Main.spriteBatch;
        bool begun = batch._beginCalled;
        if (!begun)
            batch.Begin(SpriteSortMode.Deferred, BlendState.AlphaBlend, Main.DefaultSamplerState, DepthStencilState.None, Main.Rasterizer, default, Main.Transform, true);
        bool toScreen = Main.drawToScreen;
        Main.drawToScreen = true;
        drawing = true;
        special.Clear();
        vines.Clear();
        vineRoots.Clear();
        reverseVineRoots.Clear();
        if (drawHandle == null)
            drawHandle = new GameHandle(TileDrawInfo.New().Pointer);
        bool globalHidden = TileLoader.Hooks.PreDraw.Length > 0 || TileLoader.Hooks.DrawEffects.Length > 0;
        try
        {
            for (int k = 0; k < count; k++)
            {
                int i = drawCells[k * 3], j = drawCells[k * 3 + 1], type = drawCells[k * 3 + 2];
                try
                {
                    Tile cell = Main.tile[i, j];
                    ModTile? mod = TileLoader.GetTile(type);
                    EmitParticles(self, mod, cell, i, j, type);
                    bool draw = true, hidden = globalHidden || (mod != null && TileLoader.Has(mod, 13));
                    if (!hidden)
                    {
                        mod?.PostDraw(i, j, batch);
                        foreach (GlobalTile global in TileLoader.Hooks.PostDraw)
                            global.PostDraw(i, j, type, batch);
                        continue;
                    }

                    foreach (GlobalTile global in TileLoader.Hooks.PreDraw)
                        draw &= global.PreDraw(i, j, type, batch);
                    if (draw && mod != null)
                        draw = mod.PreDraw(i, j, batch);
                    var info = new TileDrawInfo(drawHandle.Target);
                    short fx = TileData.RawFrameX(cell._tileOffset), fy = TileData.RawFrameY(cell._tileOffset);
                    TileLoader.DrawData d = new()
                    {
                        FrameX = fx,
                        FrameY = fy,
                        Width = 16,
                        Height = 16
                    };
                    int half = 0;
                    BunnyLoader.Host.Native()->ReadTileDrawData(self.Pointer, i, j, cell._tileOffset, type, &d, &half);
                    fx = (short)d.FrameX;
                    fy = (short)d.FrameY;
                    int width = d.Width, height = d.Height, top = d.Top, ax = d.AddX, ay = d.AddY;
                    SpriteEffects effects = d.Effects;
                    info.spriteBatch = batch;
                    info.typeCache = (ushort)type;
                    info.tileIndex = cell._tileOffset;
                    info.tileFrameX = fx;
                    info.tileFrameY = fy;
                    info.tileWidth = width;
                    info.tileHeight = height;
                    info.tileTop = top;
                    info.halfBrickHeight = half;
                    info.addFrX = ax;
                    info.addFrY = ay;
                    info.tileSpriteEffect = effects;
                    info.tileLight = Lighting.GetColor(i, j);
                    info.finalColor = info.tileLight;
                    info.drawTexture = TextureAssets.Tile[type].Value;
                    info.glowTexture = default;
                    info.glowSourceRect = default;
                    info.glowColor = default;
                    mod?.DrawEffects(i, j, batch, ref info);
                    foreach (GlobalTile global in TileLoader.Hooks.DrawEffects)
                        global.DrawEffects(i, j, type, batch, ref info);
                    if (draw && hidden && info.tileWidth > 0 && info.tileHeight > info.halfBrickHeight)
                    {
                        var source = new Rectangle(info.tileFrameX + info.addFrX, info.tileFrameY + info.addFrY, info.tileWidth, info.tileHeight - info.halfBrickHeight);
                        float center = Terraria.ID.TileID.Sets.DoNotAdjustDrawPositionBasedOnTileWidth[type] ? 0 : (info.tileWidth - 16) * 0.5f;
                        Vector2 position = new Vector2(i * 16 - center - (int)Main.screenPosition.X, j * 16 + info.tileTop + info.halfBrickHeight - (int)Main.screenPosition.Y);
                        batch.Draw(info.drawTexture, position, source, info.tileLight, 0, Vector2.Zero, 1, info.tileSpriteEffect, 0);
                    }

                    mod?.PostDraw(i, j, batch);
                    foreach (GlobalTile global in TileLoader.Hooks.PostDraw)
                        global.PostDraw(i, j, type, batch);
                }
                catch (Exception e)
                {
                    ItemHooks.Report("TileLoader.Draw", e);
                }
            }

            for (int k = 0; k < special.Count; k++)
            {
                Point point = special[k];
                int type = Main.tile[point.X, point.Y].type;
                TileLoader.GetTile(type)?.SpecialDraw(point.X, point.Y, batch);
                foreach (GlobalTile global in TileLoader.Hooks.SpecialDraw)
                    global.SpecialDraw(point.X, point.Y, type, batch);
            }

            for (int k = 0; k < vines.Count; k++)
            {
                Point point = vines[k];
                var data = TileObjectData.GetTileData(Main.tile[point.X, point.Y]);
                if (!data.IsNull)
                    self.DrawMultiTileVinesInWind(Main.screenPosition, Vector2.Zero, point.X, point.Y, data.Width, data.Height);
            }

            for (int k = 0; k < vineRoots.Count; k++)
                self.DrawVineStrip(Main.screenPosition, Vector2.Zero, vineRoots[k].X, vineRoots[k].Y);

            for (int k = 0; k < reverseVineRoots.Count; k++)
                self.DrawRisingVineStrip(Main.screenPosition, Vector2.Zero, reverseVineRoots[k].X, reverseVineRoots[k].Y);
        }
        finally
        {
            drawing = false;
            Main.drawToScreen = toScreen;
            if (!begun)
                batch.End();
        }
    }
}
