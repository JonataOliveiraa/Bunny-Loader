using System;
using System.Collections.Generic;
using System.Linq;
using Microsoft.Xna.Framework;
using MpKit;
using Terraria;
using Terraria.ID;
using Terraria.ModLoader;

namespace CsMpPlay;

public sealed class CsMpPlayMod : MpTestMod { }

public sealed class LongPlay : MpTest
{
    public override string Group => "m11";

    const int Rounds = 200;

    static object? Env(string what, bool on) => ModLoader.TryGetMod("CsMpEnv", out Mod env) ? env.Call(what, on) : null;

    static int Npcs() => Enumerable.Range(0, Main.maxNPCs).Count(i => Main.npc[i].active);

    static void Act(Random rng, int round)
    {
        Player me = Main.LocalPlayer;
        int dx = rng.Next(-30, 31);
        Arena.Teleport(Arena.SpawnX + (Main.netMode == 1 ? 12 : 0) + dx);
        int target = Arena.FindNpc(n => !n.friendly && !n.townNPC && Vector2.Distance(n.Center, me.Center) < 900);
        switch (rng.Next(6))
        {
            case 0 when target >= 0:
                Main.npc[target].StrikeNPC(rng.Next(5, 40), 2f, rng.Next(2) * 2 - 1);
                break;
            case 1 when target >= 0:
                Vector2 v = Vector2.Normalize(Main.npc[target].Center - me.Center) * 9f;
                Projectile.NewProjectile(me.GetSource_FromThis(), me.Center, v, ProjectileID.WoodenArrowFriendly, 15, 1f, Main.myPlayer, 0f, 0f, 0f, (Action<Projectile>?)null);
                break;
            case 2:
            {
                int i = Item.NewItem((int)me.Center.X + rng.Next(-60, 60), (int)me.Center.Y - 30, 16, 16, ItemID.DirtBlock, rng.Next(1, 20), false, 0);
                if (Main.netMode == 1) NetMessage.SendData(MessageID.SyncItem, number: i, number2: 1f);
                break;
            }
            case 3:
            {
                int x = (int)(me.Center.X / 16) + rng.Next(3, 8), y = Arena.GroundAt(x) - 1;
                if (WorldGen.PlaceTile(x, y, TileID.Dirt, true, false, Main.myPlayer)) NetMessage.SendData(MessageID.TileManipulation, number: 1, number2: x, number3: y, number4: TileID.Dirt);
                break;
            }
            case 4:
            {
                int x = (int)(me.Center.X / 16) + rng.Next(3, 8), y = Arena.GroundAt(x) - 1;
                if (Main.tile[x, y].HasTile && Main.tile[x, y].TileType == TileID.Dirt)
                {
                    WorldGen.KillTile(x, y, false, false, true);
                    NetMessage.SendData(MessageID.TileManipulation, number: 0, number2: x, number3: y);
                }

                break;
            }
            default:
                me.AddBuff(BuffID.Swiftness, 600);
                break;
        }
    }

    public override IEnumerable<Step> Steps()
    {
        var hostRng = new Random(7);
        var clientRng = new Random(11);
        yield return Host("turn the world on", () =>
        {
            Env("spawns", true);
            Arena.ClearItems();
        });
        for (int round = 0; round < Rounds; round++)
        {
            int r = round;
            if (r == 20)
                yield return Host("boss", () =>
                {
                    if (ModContent.TryFind("ExampleMod", "MinionBossBody", out ModNPC boss))
                        NPC.SpawnOnPlayer(Main.myPlayer, boss.Type);
                });
            if (r == 70)
                yield return Host("invasion", () =>
                {
                    var invasion = ModLoader.GetMod("ExampleMod").GetContent<ModInvasion>().FirstOrDefault();
                    if (invasion != null) Log($"invasion {invasion.Name} start: {InvasionLoader.Start(invasion)}");
                });
            yield return Host("host acts", () => Act(hostRng, r));
            yield return Client("client acts", () => Act(clientRng, r));
            yield return Pause(2.2);
            if (r % 25 == 24)
                yield return Host("checkpoint", () =>
                {
                    Check($"round {r + 1}: the client is still connected", ReadyClients > 0);
                    Log($"round {r + 1}: npcs {Npcs()} items {Enumerable.Range(0, Main.maxItems).Count(i => Main.item[i].active)} invasion {InvasionLoader.Active?.Name ?? "none"}");
                });
        }

        yield return Host("calm down", () =>
        {
            Env("spawns", false);
            Arena.ClearNpcs();
            Arena.ClearItems();
            Arena.ClearProjectiles();
        }).Cleanup();
    }
}
