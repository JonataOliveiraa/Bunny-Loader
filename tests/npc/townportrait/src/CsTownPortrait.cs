using System;
using BunnyLoader.Interop;
using log4net;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Terraria;
using Terraria.GameContent;
using Terraria.ID;
using Terraria.Localization;
using Terraria.ModLoader;

namespace CsTownPortrait;

public sealed class CsTownPortraitMod : Mod
{
    static int frame, pass, fail, step, waited, taps, pal = -1, person = -1, held = -1;
    static Vector2 spot;
    static Rectangle house;

    static ILog Log => ModContent.GetInstance<CsTownPortraitMod>().Logger;

    public override void Load()
    {
        On_Player.Update += Update;
        On_GUINPCDialogue.SetupButtonText += SetupButtonText;
    }

    static void SetupButtonText(On_GUINPCDialogue.orig_SetupButtonText orig, GUINPCDialogue self, ref GameString text, ref Texture2D texture,
        ref GameString text2, ref Texture2D texture2, ref int cost, ref bool happy)
    {
        orig(self, ref text, ref texture, ref text2, ref texture2, ref cost, ref happy);
        house = GUITransactionButton.GetRegion(NPCDialogue_Layout.Instance.Happiness);
    }

    static void Report(string name, bool ok, string detail = "")
    {
        if (ok)
            pass++;
        else
            fail++;
        Log.Info($"cstownportrait {name}: {(ok ? "ok" : "FAIL")} {detail}");
    }

    static void Update(On_Player.orig_Update orig, Player self, int i)
    {
        orig(self, i);
        if (Main.gameMenu || i != Main.myPlayer)
            return;
        self.creativeGodMode = true;
        frame++;
        if (held >= 0 && Main.npc[held].active)
        {
            Main.npc[held].Bottom = spot;
            Main.npc[held].velocity = Vector2.Zero;
            Main.npc[held].homeless = true;
        }
        try
        {
            Step(self);
        }
        catch (Exception e)
        {
            Report("frame " + frame, false, e.ToString());
            Finish();
        }
    }

    static int Floor(int x, int fromY)
    {
        for (int y = fromY; y < Main.maxTilesY - 10; y++)
            if (Main.tile[x, y].HasTile && Main.tileSolid[Main.tile[x, y].TileType])
                return y;
        return fromY;
    }

    static Vector2 ScreenFraction(Vector2 world)
    {
        var size = new Vector2(Main.screenWidth, Main.screenHeight);
        Vector2 zoom = Main.GameViewMatrix.Zoom;
        Vector2 screen = (world - Main.screenPosition - size / 2f) * zoom + size / 2f;
        return screen / size;
    }

    static int Spawn(Player self, int type)
    {
        int cx = (int)(self.Center.X / 16) + 4, floor = Floor(cx, (int)(self.Bottom.Y / 16) - 2);
        spot = new Vector2(cx * 16 + 8, floor * 16);
        int n = NPC.NewNPC(self.GetSource_FromThis(), (int)spot.X, (int)spot.Y, type);
        Main.npc[n].homeless = true;
        held = n;
        return n;
    }

    static void TapNPC(int n)
    {
        Vector2 at = ScreenFraction(Main.npc[n].Center);
        Log.Info($"cstownportrait FTAP {++taps} {at.X:0.0000} {at.Y:0.0000} type={Main.npc[n].type}");
        waited = frame;
    }

    static void TapHouse()
    {
        Log.Info($"cstownportrait TAP {++taps} {house.Center.X} {house.Center.Y}");
        waited = frame;
    }

    static void Shot() => Log.Info($"cstownportrait SHOT {++taps}");

    static bool HousingShown() => (Main.npcChatText ?? "").Contains("\n\n");

    static void CloseChat()
    {
        Main.LocalPlayer.SetTalkNPC(-1);
        Main.npcChatText = "";
        Main.npcChatCornerItem = 0;
        waited = frame;
    }

    static string Search(int type) => NPCID.Search.TryGetName(type, out GameString name) ? (string?)name ?? "" : "";

    static string Expected(ModNPC npc, NPC instance)
    {
        string mood = npc.GetLocalizationKey("TownNPCMood") + ".NoHome", housing = npc.GetLocalizationKey("HousingText") + ".HousingRequirements";
        return Language.GetTextValue(mood) + "\n\n" + (Language.GetTextValue(housing) ?? "").Replace("{NPCName}", instance.FullName);
    }

    static Color[] Pixels(Texture2D texture)
    {
        var pixels = new Color[texture.Width * texture.Height];
        texture.GetData(pixels);
        return pixels;
    }

    static int Opaque(Color[] pixels)
    {
        int count = 0;
        foreach (Color c in pixels)
            if (c.A != 0)
                count++;
        return count;
    }

    static int Marker(Color[] pixels)
    {
        for (int k = 0; k < pixels.Length; k++)
            if (pixels[k].R == 255 && pixels[k].G == 0 && pixels[k].B == 255 && pixels[k].A == 255)
                return k;
        return -1;
    }

    static void CheckPortrait(NPC npc)
    {
        bool has = NPCID.Sets.NPCPortraits.TryGetValue(npc.type, out NPCID.Sets.NPCPortraitProvider portrait);
        Report("a mod town NPC without a portrait gets one when the chat opens", has);
        if (!has)
            return;
        portrait.GetDrawData(out Texture2D texture, out Rectangle drawn);
        Texture2D body = TextureAssets.Npc[npc.type].Value;
        Texture2D head = TextureAssets.NpcHead[TownNPCProfiles.GetHeadIndexSafe(npc)].Value;
        Report("the portrait is not the body texture", !texture.IsNull && texture.Pointer != body.Pointer, $"portrait={texture.Width}x{texture.Height} body={body.Width}x{body.Height}");
        Report("the portrait is square and drawn whole", texture.Width == texture.Height && drawn == new Rectangle(0, 0, texture.Width, texture.Height),
            $"size={texture.Width}x{texture.Height} frame={drawn}");
        Color[] own = Pixels(texture), source = Pixels(head);
        int mark = Marker(own), side = texture.Width;
        Report("the portrait holds every pixel of the head", Opaque(own) == Opaque(source) && mark >= 0 && Marker(source) >= 0,
            $"opaque={Opaque(own)}/{Opaque(source)} head={head.Width}x{head.Height}");
        Report("the head sits in the middle of the portrait", side == 24 + 2 * 3 && mark == (3 + 17) * side + 3 + 3 + 8,
            $"side={side} marker=({mark % side},{mark / side})");
    }

    static void Step(Player self)
    {
        switch (step)
        {
            case 0 when frame == 30:
                Main.playerInventory = false;
                int type = ModContent.Find<ModNPC>("CsTownPortrait/PortraitPal").Type;
                Log.Info($"cstownportrait search name of {type} is '{Search(type)}'");
                Report("no portrait is registered before the first chat", !NPCID.Sets.NPCPortraits.ContainsKey(type));
                pal = Spawn(self, type);
                waited = frame;
                step = 1;
                break;
            case 1 when frame == waited + 60:
                TapNPC(pal);
                step = 2;
                break;
            case 2:
                if (Main.LocalPlayer.talkNPC == pal && frame > waited + 40 || frame > waited + 900)
                {
                    Report("a real tap on the Portrait Pal opens its chat", Main.LocalPlayer.talkNPC == pal, $"chat={Main.LocalPlayer.talkNPC}");
                    CheckPortrait(Main.npc[pal]);
                    Shot();
                    waited = frame;
                    step = 3;
                }
                break;
            case 3 when frame == waited + 90:
                Report("the house button is on screen", house.Width > 0 && house.Height > 0, $"region={house}");
                TapHouse();
                step = 4;
                break;
            case 4:
                if (HousingShown() || frame > waited + 600)
                {
                    ModNPC own = ModContent.Find<ModNPC>("CsTownPortrait/PortraitPal");
                    string text = Main.npcChatText ?? "", expected = Expected(own, Main.npc[pal]);
                    Report("the house button shows the mod's NoHome and housing texts", text == expected, $"text='{text.Replace("\n", "|")}' expected='{expected.Replace("\n", "|")}'");
                    Report("no raw TownNPCMood key is left", !text.Contains("TownNPCMood"));
                    waited = frame;
                    step = 5;
                }
                break;
            case 5 when frame == waited + 30:
                Shot();
                Main.npcChatText = "";
                Main.npcChatCornerItem = 0;
                NPCInteractionDatabase.HousingButton.Interact();
                {
                    string text = Main.npcChatText ?? "", expected = Expected(ModContent.Find<ModNPC>("CsTownPortrait/PortraitPal"), Main.npc[pal]);
                    Report("NPCInteractionDatabase.HousingButton shows the same texts", text == expected, $"text='{text.Replace("\n", "|")}'");
                }
                waited = frame;
                step = 6;
                break;
            case 6 when frame == waited + 60:
                CloseChat();
                Main.npc[pal].active = false;
                held = -1;
                if (!ModContent.TryFind("ExampleMod/ExamplePerson", out ModNPC example))
                {
                    Log.Info("cstownportrait the Example Mod is off; its checks are skipped");
                    Finish();
                    break;
                }
                person = Spawn(self, example.Type);
                waited = frame;
                step = 7;
                break;
            case 7 when frame == waited + 60:
                TapNPC(person);
                step = 8;
                break;
            case 8:
                if (Main.LocalPlayer.talkNPC == person && frame > waited + 40 || frame > waited + 900)
                {
                    NPC npc = Main.npc[person];
                    Report("a real tap on the Example Person opens its chat", Main.LocalPlayer.talkNPC == person, $"chat={Main.LocalPlayer.talkNPC}");
                    NPCID.Sets.NPCPortraits[npc.type].GetDrawData(out Texture2D texture, out _);
                    Report("the Example Person keeps its own portrait", texture.Width == 200 && texture.Height == 200, $"size={texture.Width}x{texture.Height}");
                    Shot();
                    waited = frame;
                    step = 9;
                }
                break;
            case 9 when frame == waited + 90:
                TapHouse();
                step = 10;
                break;
            case 10:
                if (HousingShown() || frame > waited + 600)
                {
                    ModNPC examplePerson = ModContent.Find<ModNPC>("ExampleMod/ExamplePerson");
                    string text = Main.npcChatText ?? "", expected = Expected(examplePerson, Main.npc[person]);
                    Report("the Example Person's house button shows its NoHome and housing texts", text == expected,
                        $"text='{text.Replace("\n", "|")}' expected='{expected.Replace("\n", "|")}'");
                    waited = frame;
                    step = 11;
                }
                break;
            case 11 when frame == waited + 30:
                Shot();
                waited = frame;
                step = 12;
                break;
            case 12 when frame == waited + 180:
                CloseChat();
                Main.npc[person].active = false;
                held = -1;
                Finish();
                break;
        }
    }

    static void Finish()
    {
        step = 99;
        Log.Info($"cstownportrait END pass={pass} fail={fail}");
    }
}
