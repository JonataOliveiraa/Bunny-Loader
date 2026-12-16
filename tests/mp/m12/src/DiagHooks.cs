using System;
using Terraria;
using Terraria.ModLoader;
using Terraria.ObjectData;

namespace CsMpM12;

public sealed class DiagHooksSystem : ModSystem
{
    public static bool On;

    public override void Load()
    {
        On_WorldGen.PlaceObject += (orig, x, y, type, mute, style, alternate, random, direction) =>
        {
            string before = "";
            if (On && type >= 600)
            {
                bool can = TileObject.CanPlace(x, y, type, style, direction, out _, true, default);
                bool pylonOk = TileLoader.GetTile(type) is ModPylon mp ? mp.CanPlacePylon() : true;
                before = $"canPlace={can} canPlacePylon={pylonOk} pylons={new BunnyLoader.Interop.GameList(Main.PylonSystem.Pylons).Count} entities={ModTileEntity.CountInWorld()}";
            }

            bool r = orig(x, y, type, mute, style, alternate, random, direction);
            if (On && type >= 600) Mod.Logger.Info($"csmp diag PlaceObject {x},{y} type={type} style={style} alt={alternate} random={random} dir={direction} mute={mute} -> {r} net={Main.netMode} {before}");
            return r;
        };
        On_WorldGen.KillTile += (orig, i, j, fail, effectOnly, noItem) =>
        {
            bool watch = On && Main.tile[i, j].HasTile && Main.tile[i, j].TileType >= 600 && !fail && !effectOnly;
            if (watch) Mod.Logger.Info($"csmp diag KillTile {i},{j} type={Main.tile[i, j].TileType} net={Main.netMode} at {Environment.StackTrace.Replace('\n', '|').Substring(0, Math.Min(900, Environment.StackTrace.Length))}");
            orig(i, j, fail, effectOnly, noItem);
        };
    }
}
