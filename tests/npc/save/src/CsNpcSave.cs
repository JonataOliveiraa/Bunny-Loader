using Microsoft.Xna.Framework;
using Terraria;
using Terraria.ModLoader;

namespace CsNpcSave;

public sealed class CsNpcSaveMod : Mod
{
    public override void Load() => On_Main.DoUpdate += Update;

    static void Update(On_Main.orig_DoUpdate orig, Main self, GameTime time)
    {
        orig(self, time);
        if (Main.gameMenu) Checks.Reset();
        else Checks.Frame();
    }
}
