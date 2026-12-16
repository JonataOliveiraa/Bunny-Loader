using System;
using System.Collections.Generic;
using BunnyLoader.Interop;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using ReLogic.Content;
using Terraria.GameContent;
using Terraria.ID;

namespace Terraria.ModLoader.Core;

internal static class NPCPortraitHooks
{
    static readonly Dictionary<int, NPCID.Sets.BasicNPCPortrait> Owned = new();
    static readonly Dictionary<int, Asset<Texture2D>> Heads = new();

    internal static void Want() => ItemHooks.Once("TownPortrait", () => On_Player.SetTalkNPC += SetTalkNPC);

    static void SetTalkNPC(On_Player.orig_SetTalkNPC orig, Player self, int npcIndex)
    {
        if ((uint)npcIndex < 200u && self.whoAmI == Main.myPlayer)
        {
            try { Prepare(Main.npc[npcIndex]); }
            catch (Exception e) { ItemHooks.Report("town NPC portrait", e); }
        }
        orig(self, npcIndex);
    }

    static void Prepare(NPC npc)
    {
        if (npc.IsNull || !npc.active || NPCLoader.GetNPC(npc.type) == null)
            return;
        bool owned = Owned.TryGetValue(npc.type, out NPCID.Sets.BasicNPCPortrait portrait);
        if (NPCID.Sets.NPCPortraits.TryGetValue(npc.type, out NPCID.Sets.NPCPortraitProvider current) && (!owned || current.Pointer != portrait.Pointer))
            return;
        int slot = TownNPCProfiles.GetHeadIndexSafe(npc);
        if (slot <= 0 || slot >= TextureAssets.NpcHead.Length)
            return;
        Asset<Texture2D> image = Head(slot);
        if (owned)
        {
            portrait._image = image;
            return;
        }
        portrait = NPCID.Sets.BasicPortrait_(image.Name);
        using var pin = new GameHandle(portrait.Pointer);
        portrait._image = image;
        NPCID.Sets.NPCPortraits[npc.type] = portrait;
        Owned[npc.type] = portrait;
    }

    static Asset<Texture2D> Head(int slot)
    {
        if (Heads.TryGetValue(slot, out Asset<Texture2D>? known))
            return known;
        Asset<Texture2D> head = TextureAssets.NpcHead[slot];
        Asset<Texture2D> image;
        try { image = Square(head); }
        catch (Exception e)
        {
            ItemHooks.Report($"town NPC portrait from {head.Name}", e);
            image = head;
        }
        Heads[slot] = image;
        return image;
    }

    static Asset<Texture2D> Square(Asset<Texture2D> head)
    {
        Texture2D texture = head.Value;
        int width = texture.Width, height = texture.Height;
        var pixels = new Color[width * height];
        texture.GetData(pixels);

        int left = width, top = height, right = -1, bottom = -1;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
            {
                if (pixels[y * width + x].A == 0)
                    continue;
                left = Math.Min(left, x);
                right = Math.Max(right, x);
                top = Math.Min(top, y);
                bottom = Math.Max(bottom, y);
            }
        if (right < 0)
            (left, top, right, bottom) = (0, 0, width - 1, height - 1);

        int shownWidth = right - left + 1, shownHeight = bottom - top + 1;
        int content = Math.Max(shownWidth, shownHeight);
        int margin = Math.Max(1, content / 8);
        int side = content + 2 * margin;
        int startX = margin + (content - shownWidth) / 2, startY = margin + (content - shownHeight) / 2;

        var square = new Color[side * side];
        for (int y = 0; y < shownHeight; y++)
            Array.Copy(pixels, (top + y) * width + left, square, (startY + y) * side + startX, shownWidth);

        var result = new Texture2D(Main.instance.GraphicsDevice, side, side);
        result.SetData(square);
        return Asset<Texture2D>.Holding(head, result, head.Name + "_Portrait");
    }
}
