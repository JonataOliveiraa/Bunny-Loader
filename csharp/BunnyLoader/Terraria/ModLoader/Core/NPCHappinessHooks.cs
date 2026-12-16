using System;
using BunnyLoader.Interop;
using Terraria.GameContent;
using Terraria.GameContent.Personalities;
using Terraria.ID;
using Terraria.Localization;

namespace Terraria.ModLoader.Core;

internal static class NPCHappinessHooks
{
    internal static void Want(Type type, Type baseType)
    {
        if (baseType == typeof(ModNPC))
        {
            ItemHooks.Once("TownNPCMood", () => On_ShopHelper.AddHappinessReportText += AddHappinessReportText);
            ItemHooks.Once("TownNPCHome", () => On_GUINPCDialogue.HappinessClicked += HappinessClicked);
        }
        if (ItemHooks.Overrides(type, baseType, nameof(ModNPC.ModifyNPCHappiness)))
            ItemHooks.Once("NPCHappiness", () => On_AllPersonalitiesModifier.ModifyShopPrice += ModifyShopPrice);
    }

    static void HappinessClicked(On_GUINPCDialogue.orig_HappinessClicked orig, GUINPCDialogue self)
    {
        orig(self);
        HomelessText();
    }

    internal static void HomelessText()
    {
        NPC npc = TownNPCHooks.TalkingTo();
        if (npc.IsNull || NPCLoader.GetNPC(npc.type) is not ModNPC modNPC || !NPCID.Search.TryGetName(npc.netID, out GameString searchName))
            return;
        string prefix = (Language.GetTextValue("TownNPCMood_" + (string?)searchName + ".NoHome") ?? "") + "\n\n";
        string text = Main.npcChatText ?? "";
        if (!text.StartsWith(prefix, StringComparison.Ordinal))
            return;
        string moodKey = modNPC.GetLocalizationKey("TownNPCMood") + ".NoHome";
        string housingKey = modNPC.GetLocalizationKey("HousingText") + ".HousingRequirements";
        bool mood = Language.Exists(moodKey), housing = Language.Exists(housingKey);
        if (!mood && !housing)
            return;
        Main.npcChatText = (mood ? Language.GetTextValue(moodKey) : prefix[..^2]) + "\n\n"
            + (housing ? (Language.GetTextValue(housingKey) ?? "").Replace("{NPCName}", npc.FullName) : text[prefix.Length..]);
    }

    static void AddHappinessReportText(On_ShopHelper.orig_AddHappinessReportText orig, ShopHelper self, string? textKeyInCategory, GameObject substitutes)
    {
        NPC npc = self._currentNPCBeingTalkedTo;
        if (npc.IsNull || NPCLoader.GetNPC(npc.type) is not ModNPC modNPC)
        {
            orig(self, textKeyInCategory, substitutes);
            return;
        }
        string text = Language.GetTextValueWith(modNPC.GetLocalizationKey("TownNPCMood") + "." + textKeyInCategory, substitutes) ?? "";
        self._currentHappiness = self._currentHappiness + text + " ";
    }

    static void ModifyShopPrice(On_AllPersonalitiesModifier.orig_ModifyShopPrice orig, AllPersonalitiesModifier self, HelperInfo info, ShopHelper shopHelperInstance)
    {
        orig(self, info, shopHelperInstance);
        NPC npc = info.npc;
        if (npc.IsNull)
            return;
        var nearby = new bool[info.nearbyNPCsByType.Length];
        for (int k = 0; k < nearby.Length; k++)
            nearby[k] = info.nearbyNPCsByType[k];
        int biome = 0;
        if (NPCLoader.GetNPC(npc.type) is ModNPC template && NPCLoader.InstanceOf(npc) is ModNPC instance)
        {
            try { instance.ModifyNPCHappiness(biome, shopHelperInstance, nearby); }
            catch (Exception e) { ItemHooks.Report($"{template.FullName}.ModifyNPCHappiness", e); }
        }
        foreach (GlobalNPC? global in NPCLoader.Slots(npc))
        {
            if (global == null)
                continue;
            try { global.ModifyNPCHappiness(npc, biome, shopHelperInstance, nearby); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.ModifyNPCHappiness", e); }
        }
    }
}
