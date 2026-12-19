using System;
using log4net;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Terraria;
using Terraria.ModLoader;

namespace CsTexUi;

public sealed class CsTexUiMod : Mod
{
    const int First = 1200, Step = 600;
    static readonly (GUIMap.MinimapFrameStyle Style, bool Large)[] Looks =
    {
        (GUIMap.MinimapFrameStyle.Default, false), (GUIMap.MinimapFrameStyle.Default, true),
        (GUIMap.MinimapFrameStyle.Remix, false), (GUIMap.MinimapFrameStyle.Remix, true),
    };
    static int frame, pass, fail;
    static GUIMap.MinimapFrameStyle style;
    static bool large;

    static ILog Log => ModContent.GetInstance<CsTexUiMod>().Logger;

    public override void Load() => On_Player.Update += Update;

    static void Report(string name, bool ok, string detail)
    {
        if (ok) pass++;
        else fail++;
        Log.Info($"cstexui {name}: {(ok ? "ok" : "FAIL")} {detail}");
    }

    static string Size(Texture2D texture) => texture.IsNull ? "null" : $"{texture.Width}x{texture.Height}";

    static string Panel(Panel_Layout panel) =>
        $"{panel.Backing.TextureId} texture={Size(panel.Backing.Texture)} {Place(panel)}";

    static string Place(Panel_Layout panel)
    {
        Rectangle at = GUIPanel.Region(panel);
        return $"at={at.X},{at.Y} {at.Width}x{at.Height}";
    }

    static void Update(On_Player.orig_Update orig, Player self, int i)
    {
        orig(self, i);
        int end = First + Looks.Length * Step + Step;
        if (Main.gameMenu || i != Main.myPlayer || frame > end) return;
        frame++;
        try { Walk(end); }
        catch (Exception e) { Report($"frame {frame}", false, e.ToString()); }
        if (frame == end) Log.Info($"cstexui END pass={pass} fail={fail}");
    }

    static void Walk(int end)
    {
        GUIMap map = GUIInstance.Active.GUIMap;
        if (frame == 1)
        {
            style = map.ActiveFrameStyle;
            large = Map_Layout.UseLargeMinimap;
            Main.dayTime = true;
            Main.time = 27000;
            Log.Info($"cstexui start style={style} large={large} enabled={map.miniMapEnabled}");
            map.miniMapEnabled = true;
        }
        int at = frame - First;
        if (at >= 0 && at / Step < Looks.Length)
        {
            (GUIMap.MinimapFrameStyle wanted, bool big) = Looks[at / Step];
            string name = $"{wanted.ToString().ToLowerInvariant()}_{(big ? "large" : "small")}";
            if (at % Step == 0)
            {
                map.ActiveFrameStyle = wanted;
                Map_Layout.UseLargeMinimap = big;
            }
            if (at % Step == 60)
            {
                Panel_Layout panel = Map_Layout.Instance.DisplayMinimapFrame;
                Report(name, !panel.Backing.Texture.IsNull, $"{Panel(panel)} map {Place(Map_Layout.Instance.DisplayMinimap)} open={Size(map.miniMapOpen)} closed={Size(map.miniMapClosed)}");
                Log.Info($"cstexui SHOT {name}");
            }
        }
        if (frame == end - Step)
        {
            Main.playerInventory = true;
        }
        if (frame == end - Step + 60) Log.Info("cstexui SHOT inventory");
        if (frame == end - 5)
        {
            Main.playerInventory = false;
            map.ActiveFrameStyle = style;
            Map_Layout.UseLargeMinimap = large;
        }
    }
}
