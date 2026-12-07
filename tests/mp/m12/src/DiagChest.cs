using System;
using System.Collections.Generic;
using MpKit;
using Terraria;
using Terraria.ModLoader;

namespace CsMpM12;

public sealed class DiagHostChest : MpTest
{
    public override string Group => "diag";

    static readonly string[] names = { "ExampleChest", "ExampleDresser" };

    static int X(int k) => Arena.SpawnX + 30 + k * 6;

    static bool Place(int x, int y, int item)
    {
        Player me = Main.LocalPlayer;
        Arena.Teleport(x - 2);
        me.inventory[0].SetDefaults(item, default);
        me.inventory[0].stack = 10;
        me.selectedItemState.Select(0);
        Player.tileTargetX = x;
        Player.tileTargetY = y;
        me.itemAnimation = Math.Max(2, me.inventory[0].useAnimation);
        me.itemTime = 0;
        me.controlUseItem = true;
        me.PlaceThing_Tiles(true);
        me.itemAnimation = 0;
        me.controlUseItem = false;
        return Main.tile[x, y].HasTile;
    }

    public override IEnumerable<Step> Steps()
    {
        yield return Host("place as the host player", () =>
        {
            Arena.ClearAbove(Arena.SpawnX + 26, 20, 8);
            for (int k = 0; k < names.Length; k++)
            {
                Expect(ModContent.TryFind("ExampleMod", names[k], out ModTile tile), names[k]);
                Expect(ModContent.TryFind("ExampleMod", names[k], out ModItem item), names[k] + " item");
                bool placed = Place(X(k), Arena.Ground - 1, item.Type);
                Share($"t{k}", tile.Type);
                Share($"ok{k}", placed ? 1 : 0);
                Share($"c{k}", Chest.FindChest(X(k), Arena.Ground - 2) >= 0 ? Chest.FindChest(X(k), Arena.Ground - 2) : Chest.FindChest(X(k) - 1, Arena.Ground - 2));
                Log($"host {names[k]} placed={placed} tile={Main.tile[X(k), Arena.Ground - 1].TileType} chest={Shared($"c{k}")}");
            }

            Arena.Teleport(Arena.SpawnX);
        });
        yield return Pause(3);
        yield return Client("client", () =>
        {
            for (int k = 0; k < names.Length; k++)
            {
                if (SharedInt($"ok{k}") == 0) continue;
                Tile t = Main.tile[X(k), Arena.Ground - 1];
                Check($"{names[k]} has the mod tile on the client", t.HasTile && t.TileType == SharedInt($"t{k}"), $"type {t.TileType} want {SharedInt($"t{k}")}");
                int c = Chest.FindChest(X(k), Arena.Ground - 2) >= 0 ? Chest.FindChest(X(k), Arena.Ground - 2) : Chest.FindChest(X(k) - 1, Arena.Ground - 2);
                Check($"{names[k]} has the same chest index on the client", c == SharedInt($"c{k}"), $"client {c} host {SharedInt($"c{k}")}");
            }
        });
        yield return Host("clear", () =>
        {
            Arena.ClearAbove(Arena.SpawnX + 26, 20, 8);
            Arena.ResetLocalPlayer();
            Arena.ClearItems();
        }).Cleanup();
    }
}
