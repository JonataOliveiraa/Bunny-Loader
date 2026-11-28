using System.Collections.Generic;
using System.Linq;
using MpKit;
using Terraria;
using Terraria.Chat;
using Terraria.ID;

namespace CsMpGame;

public sealed class CritterCatchClient : MpTest
{
    public override string Group => "m6";

    static int Held(Player p, int type) => p.inventory.Take(58).Sum(i => i.type == type ? i.stack : 0);

    public override IEnumerable<Step> Steps()
    {
        yield return Host("a critter next to the client", () =>
        {
            Arena.ClearNpcs();
            Arena.ClearItems();
            int x = Arena.SpawnX + 14;
            int n = NPC.NewNPC(Me.GetSource_FromThis(), x * 16 + 8, (Arena.GroundAt(x) - 1) * 16, Sample.Npc("ExampleCritterNPC"));
            Share("n", n);
            Check("the critter is catchable", Main.npcCatchable[Main.npc[n].type], $"type {Main.npc[n].type}");
        });
        yield return ClientWait("the client sees it", () => Main.npc[SharedInt("n")].active && Main.npc[SharedInt("n")].type == Sample.Npc("ExampleCritterNPC"), 6);
        yield return Client("catch it", () =>
        {
            Arena.ResetLocalPlayer();
            Arena.Teleport(Arena.SpawnX + 13);
            NPC.CatchNPC(SharedInt("n"), Main.myPlayer);
        });
        yield return Settle(Side.Host, "wait", () => !(Main.npc[SharedInt("n")].active && Main.npc[SharedInt("n")].type == Sample.Npc("ExampleCritterNPC")), 6);
        yield return Host("host", () => Check("the server removes the caught critter", !(Main.npc[SharedInt("n")].active && Main.npc[SharedInt("n")].type == Sample.Npc("ExampleCritterNPC"))));
        yield return Settle(Side.Client, "the item arrives", () => Held(Me, Sample.Item("ExampleCritterItem")) > 0 || Arena.FindItem(w => w.type == Sample.Item("ExampleCritterItem")) >= 0, 6);
        yield return Client("client", () => Check("the client gets the critter item", Held(Me, Sample.Item("ExampleCritterItem")) > 0 || Arena.FindItem(w => w.type == Sample.Item("ExampleCritterItem")) >= 0, $"held {Held(Me, Sample.Item("ExampleCritterItem"))}"));
        yield return Client("reset", () =>
        {
            Arena.ResetLocalPlayer();
            Arena.Teleport(Arena.SpawnX + 12);
        }).Cleanup();
        yield return Host("clear", () =>
        {
            Arena.ClearNpcs();
            Arena.ClearItems();
        }).Cleanup();
    }
}

public sealed class ChatCommandFromClient : MpTest
{
    public override string Group => "m7";

    static int Held(Player p, int type) => p.inventory.Take(58).Sum(i => i.type == type ? i.stack : 0);

    public override IEnumerable<Step> Steps()
    {
        yield return Client("type /item", () =>
        {
            Arena.ResetLocalPlayer();
            Share("type", Sample.Item("ExampleItem"));
            ChatHelper.SendChatMessageFromClient(ChatMessage.New($"/item {Sample.Item("ExampleItem")} 7"));
        });
        yield return Settle(Side.Client, "the item arrives", () => Held(Me, SharedInt("type")) >= 7, 6);
        yield return Client("client", () => Check("a Chat command typed on the client runs for the client", Held(Me, SharedInt("type")) >= 7, $"held {Held(Me, SharedInt("type"))}"));
        yield return Settle(Side.Host, "the host sees it", () => Held(Other, SharedInt("type")) >= 7, 6);
        yield return Host("host", () => Check("the host sees the item the command gave", Held(Other, SharedInt("type")) >= 7, $"host sees {Held(Other, SharedInt("type"))}"));
        yield return Client("reset", Arena.ResetLocalPlayer).Cleanup();
    }
}
