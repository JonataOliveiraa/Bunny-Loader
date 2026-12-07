using System;
using System.Collections.Generic;
using MpKit;
using Terraria;
using Terraria.ID;
using Terraria.ModLoader;

namespace CsMpM12;

public sealed class DiagArenaActions : MpTest
{
    public override string Group => "diag";

    static int Torch => ModContent.TryFind("ExampleMod", "ExampleTorch", out ModItem i) ? i.Type : ItemID.Torch;

    void Look(string when) => Check($"client walls {when}", DiagArenaCycle.ArenaWalls() == SharedInt("hw"), $"client {DiagArenaCycle.ArenaWalls()} host {SharedInt("hw")}");

    public override IEnumerable<Step> Steps()
    {
        yield return Host("litter", () =>
        {
            for (int k = 0; k < 120; k++) Item.NewItem((Arena.SpawnX - 40 + k % 40) * 16, (Arena.Ground - 3) * 16, 16, 16, ItemID.DirtBlock, 1, false, 0);
        });
        yield return Pause(2);
        yield return Host("build", () =>
        {
            Arena.ClearItems();
            DiagArenaCycle.BuildArena();
            Share("hw", DiagArenaCycle.ArenaWalls());
        });
        yield return Pause(2);
        yield return Client("after the build", () => Look("after the build"));
        yield return Client("teleport into the arena", () => Arena.Teleport(DiagArenaCycle.Left + 5));
        yield return Pause(2, Side.Client);
        yield return Client("after the teleport", () => Look("after the teleport"));
        yield return Client("place a torch as a player", () =>
        {
            Player me = Me;
            int x = DiagArenaCycle.Left + 7, y = DiagArenaCycle.GroundY - 1;
            me.inventory[0].SetDefaults(Torch, default);
            me.inventory[0].stack = 99;
            me.selectedItemState.Select(0);
            Player.tileTargetX = x;
            Player.tileTargetY = y;
            me.itemAnimation = Math.Max(2, me.inventory[0].useAnimation);
            me.itemTime = 0;
            me.controlUseItem = true;
            me.PlaceThing_Tiles(true);
            me.itemAnimation = 0;
            me.controlUseItem = false;
            Share("placed", Main.tile[x, y].HasTile ? 1 : 0);
        });
        yield return Pause(2, Side.Client);
        yield return Client("after the placement", () => Look("after the placement"));
        yield return Client("break it", () =>
        {
            int x = DiagArenaCycle.Left + 7, y = DiagArenaCycle.GroundY - 1;
            for (int i = 0; i < 12 && Main.tile[x, y].HasTile; i++) Me.PickTile(x, y, 1000, -1);
        });
        yield return Pause(2, Side.Client);
        yield return Client("after the break", () => Look("after the break"));
        yield return Host("host walls now", () => Check("host still has its walls", DiagArenaCycle.ArenaWalls() == SharedInt("hw"), $"host {DiagArenaCycle.ArenaWalls()} of {SharedInt("hw")}"));
        yield return Client("reset", () =>
        {
            Arena.ResetLocalPlayer();
            Arena.Teleport(Arena.SpawnX + 12);
        }).Cleanup();
        yield return Host("clear", DiagArenaCycle.ClearArena).Cleanup();
    }
}
