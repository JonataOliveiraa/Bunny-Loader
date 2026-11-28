using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text;
using Microsoft.Xna.Framework;
using Terraria;
using Terraria.ModLoader;

namespace CsMpDiff;

public sealed class CsMpDiffMod : Mod
{
    const byte Request = 1, View = 2;
    const int Period = 240, WindowW = 70, WindowH = 36;
    const float NpcRange = 1600f;

    static int ticks, seq, snaps, mismatches, shots, worldTicks;
    static readonly Dictionary<string, (string Host, string Client, int Seq)> pending = new();
    static readonly HashSet<string> reported = new();

    static CsMpDiffMod Self => ModContent.GetInstance<CsMpDiffMod>();

    public override void Load() => On_Main.DoUpdate += DoUpdate;

    static void DoUpdate(On_Main.orig_DoUpdate orig, Main self, GameTime gameTime)
    {
        orig(self, gameTime);
        if (Main.gameMenu)
        {
            worldTicks = 0;
            return;
        }

        worldTicks++;
        if (Main.netMode != 3 || worldTicks < 600 || ++ticks % Period != 0) return;
        try
        {
            if (!AnyClient()) return;
            seq++;
            ModPacket p = Self.GetPacket(16);
            p.Write(Request);
            p.Write(seq);
            p.Send();
            if (ticks % (Period * 15) == 0) Self.Logger.Info($"csmpdiff STATS snaps={snaps} mismatches={mismatches}");
        }
        catch (Exception e) { Self.Logger.Info($"csmpdiff threw {e.Message}"); }
    }

    static bool AnyClient()
    {
        for (int i = 0; i < 255; i++)
            if (i != Main.myPlayer && Main.player[i].active) return true;
        return false;
    }

    public override void HandlePacket(BinaryReader reader, int whoAmI)
    {
        try
        {
            byte kind = reader.ReadByte();
            if (kind == Request && Main.netMode == 1)
            {
                int s = reader.ReadInt32();
                var mine = Snapshot(Main.myPlayer);
                ModPacket p = GetPacket(8192);
                p.Write(View);
                p.Write(s);
                p.Write(mine.Count);
                foreach (var (k, v) in mine)
                {
                    p.Write(k);
                    p.Write(v);
                }

                p.Send();
            }
            else if (kind == View && Main.netMode == 3)
            {
                int s = reader.ReadInt32();
                int n = reader.ReadInt32();
                var theirs = new Dictionary<string, string>(n);
                for (int i = 0; i < n; i++) theirs[reader.ReadString()] = reader.ReadString();
                Compare(s, whoAmI, theirs);
            }
        }
        catch (Exception e) { Logger.Info($"csmpdiff packet threw {e.Message}"); }
    }

    static Dictionary<string, string> Snapshot(int around, Point? origin = null)
    {
        var d = new Dictionary<string, string>();
        Vector2 focus = Main.player[around].Center;
        for (int i = 0; i < Main.maxNPCs; i++)
        {
            NPC n = Main.npc[i];
            if (!n.active || Vector2.Distance(n.Center, focus) > NpcRange) continue;
            if (n.townNPC) TownTypes.Add(n.type);
            d[$"npc:{i}"] = $"{n.type}|{n.life}|{(int)n.Center.X}|{(int)n.Center.Y}|{(int)(n.velocity.Length() * 100)}";
        }

        for (int i = 0; i < Main.maxItems; i++)
        {
            WorldItem it = Main.item[i];
            if (!it.active) continue;
            d[$"item:{i}"] = $"{it.type}|{it.stack}|{it.prefix}";
        }

        for (int i = 0; i < 255; i++)
        {
            Player p = Main.player[i];
            if (!p.active) continue;
            d[$"player:{i}:life"] = $"{p.statLife}/{p.statLifeMax}";
            d[$"player:{i}:inventory"] = Hash(p.inventory, 58);
            d[$"player:{i}:armor"] = Hash(p.armor, p.armor.Length);
            d[$"player:{i}:dye"] = Hash(p.dye, p.dye.Length);
            var buffs = new List<int>();
            for (int b = 0; b < p.buffType.Length; b++)
                if (p.buffType[b] > 0 && p.buffTime[b] > 0 && !Main.buffNoTimeDisplay[p.buffType[b]]) buffs.Add(p.buffType[b]);
            buffs.Sort();
            d[$"player:{i}:buffs"] = string.Join(",", buffs);
            d[$"player:{i}:mount"] = p.mount.Active ? p.mount.Type.ToString() : "-";
        }

        Player c = Main.player[around];
        int cx = origin?.X ?? (int)(c.Center.X / 16) - WindowW / 2, cy = origin?.Y ?? (int)(c.Center.Y / 16) - WindowH / 2;
        d["origin"] = $"{cx},{cy}";
        TileData tiles = Main.tile;
        for (int bx = 0; bx < WindowW; bx += 10)
            for (int by = 0; by < WindowH; by += 12)
            {
                int x0 = cx + bx, y0 = cy + by;
                if (Main.netMode == 1 && (!Main.sectionManager.TileLoaded(x0, y0) || !Main.sectionManager.TileLoaded(x0 + 9, y0 + 11)))
                {
                    d[$"tiles:{x0},{y0}"] = "unloaded";
                    continue;
                }

                var sb = new StringBuilder();
                int solid = 0, walls = 0, first = -1;
                for (int x = cx + bx; x < cx + bx + 10; x++)
                    for (int y = cy + by; y < cy + by + 12; y++)
                    {
                        if (x < 1 || y < 1 || x >= Main.maxTilesX - 1 || y >= Main.maxTilesY - 1) continue;
                        Tile t = tiles[x, y];
                        sb.Append(t.HasTile ? t.TileType : -1).Append(':').Append(t.WallType).Append(';');
                        if (t.HasTile) solid++;
                        if (t.WallType != 0) walls++;
                        if (first < 0 && (t.HasTile || t.WallType != 0)) first = x * 10000 + y;
                    }

                d[$"tiles:{cx + bx},{cy + by}"] = $"{Fnv(sb.ToString()):x8} tiles={solid} walls={walls} first={first / 10000},{first % 10000}";
            }

        return d;
    }

    static uint Fnv(string text)
    {
        uint h = 2166136261;
        foreach (char c in text)
        {
            h ^= c;
            h *= 16777619;
        }

        return h;
    }

    static string Hash(Item[] items, int count)
    {
        var sb = new StringBuilder();
        for (int i = 0; i < count && i < items.Length; i++)
        {
            Item it = items[i];
            if (it.IsAir) continue;
            sb.Append(i).Append('=').Append(it.type).Append('x').Append(it.stack).Append('p').Append(it.prefix).Append(' ');
        }

        return sb.ToString().Trim();
    }

    static readonly HashSet<int> TownTypes = new();

    static string Kind(string value) => value.Split('|')[0];

    static bool Equivalent(string key, string host, string client)
    {
        if (host == client) return true;
        if (!key.StartsWith("npc:")) return false;
        var a = host.Split('|');
        var b = client.Split('|');
        if (a.Length != 5 || b.Length != 5 || a[0] != b[0]) return false;
        int lifeA = int.Parse(a[1]), lifeB = int.Parse(b[1]);
        if (Math.Abs(lifeA - lifeB) > Math.Max(2, Math.Max(lifeA, lifeB) / 50)) return false;
        float dx = int.Parse(a[2]) - int.Parse(b[2]), dy = int.Parse(a[3]) - int.Parse(b[3]);
        float speed = Math.Max(int.Parse(a[4]), int.Parse(b[4])) / 100f;
        float tolerance = 96f + speed * 60f;
        if (TownTypes.Contains(int.Parse(a[0]))) tolerance = Math.Max(tolerance, 320f);
        return dx * dx + dy * dy < tolerance * tolerance;
    }

    static void Compare(int s, int client, Dictionary<string, string> theirs)
    {
        snaps++;
        Point? origin = null;
        if (theirs.TryGetValue("origin", out string? o))
        {
            var parts = o.Split(',');
            origin = new Point(int.Parse(parts[0]), int.Parse(parts[1]));
        }

        var mine = Snapshot(client, origin);
        var keys = new HashSet<string>(mine.Keys.Where(k => !k.StartsWith("tiles:")));
        keys.UnionWith(theirs.Keys.Where(k => !k.StartsWith("tiles:")));
        foreach (string k in theirs.Keys.Where(k => k.StartsWith("tiles:"))) keys.Add(k);
        var now = new HashSet<string>();
        foreach (string k in keys)
        {
            mine.TryGetValue(k, out string? h);
            theirs.TryGetValue(k, out string? c);
            h ??= "absent";
            c ??= "absent";
            if (c == "unloaded") continue;
            if (Equivalent(k, h, c)) continue;
            now.Add(k);
            if (pending.TryGetValue(k, out var before) && before.Seq == s - 1 && (k.StartsWith("npc:") ? Kind(before.Host) == Kind(h) && Kind(before.Client) == Kind(c) : before.Host == h && before.Client == c))
            {
                if (reported.Add(k))
                {
                    mismatches++;
                    Self.Logger.Info($"csmpdiff MISMATCH {k} host={h} client={c} (also at the last snapshot: host={before.Host} client={before.Client})");
                    if (shots < 3)
                    {
                        shots++;
                        Self.Logger.Info($"csmpdiff SHOT diff{shots}");
                    }
                }
            }

            pending[k] = (h, c, s);
        }

        foreach (string k in pending.Keys.Where(k => !now.Contains(k)).ToList()) pending.Remove(k);
    }
}
