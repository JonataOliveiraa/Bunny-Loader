using Terraria;
using Terraria.ID;
using Terraria.ModLoader;

namespace CsTownPortrait.Content;

[AutoloadHead]
public sealed class PortraitPal : ModNPC
{
    public override string Texture => "CsTownPortrait/Content/PortraitPal";

    public override void SetStaticDefaults()
    {
        Main.npcFrameCount[Type] = 25;
        NPCID.Sets.ExtraFramesCount[Type] = 9;
        NPCID.Sets.AttackFrameCount[Type] = 4;
    }

    public override void SetDefaults()
    {
        NPC.townNPC = NPC.friendly = true;
        NPC.width = 18;
        NPC.height = 40;
        NPC.lifeMax = 250;
        NPC.aiStyle = 7;
        AnimationType = NPCID.Guide;
    }

    public override bool PreAI() => false;

    public override bool CanTownNPCSpawn(int numTownNPCs) => false;

    public override bool CanChat() => true;

    public override string GetChat() => "portrait-chat";
}
