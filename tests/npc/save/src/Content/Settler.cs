using System.Collections.Generic;
using System.Threading;
using Terraria;
using Terraria.ID;
using Terraria.ModLoader;
using Terraria.ModLoader.IO;

namespace CsNpcSave.Content;

[AutoloadHead]
public sealed class Settler : ModNPC
{
    public static volatile int Delay;
    public static int Calls, Exposed;
    public int Mark;

    public override void SetStaticDefaults()
    {
        Main.npcFrameCount[Type] = 25;
        NPCID.Sets.ExtraFramesCount[Type] = NPCID.Sets.ExtraFramesCount[NPCID.Merchant];
        NPCID.Sets.AttackFrameCount[Type] = NPCID.Sets.AttackFrameCount[NPCID.Merchant];
        NPCID.Sets.DangerDetectRange[Type] = 700;
        NPCID.Sets.SavesAndLoads[Type] = true;
        NPCID.Sets.ShimmerTownTransform[Type] = true;
    }

    public override void SetDefaults()
    {
        NPC.townNPC = true;
        NPC.friendly = true;
        NPC.width = 18;
        NPC.height = 40;
        NPC.aiStyle = 7;
        NPC.damage = 10;
        NPC.defense = 15;
        NPC.lifeMax = 250;
    }

    public override List<string> SetNPCNameList() => new() { "Settler" };

    public override void SaveData(TagCompound tag)
    {
        tag["mark"] = Mark;
        Interlocked.Increment(ref Calls);
        for (int i = 0; i < 200; i++)
        {
            NPC n = Main.npc[i];
            if (n.active && n.type == Type && !n.townNPC) Interlocked.Increment(ref Exposed);
        }
        if (Delay > 0) Thread.Sleep(Delay);
    }

    public override void LoadData(TagCompound tag) => Mark = tag.GetInt("mark");
}
