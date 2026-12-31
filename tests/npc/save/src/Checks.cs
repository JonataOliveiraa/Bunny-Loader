using System;
using System.Collections.Generic;
using System.IO;
using System.Threading;
using CsNpcSave.Content;
using log4net;
using Terraria;
using Terraria.ID;
using Terraria.IO;
using Terraria.ModLoader;

namespace CsNpcSave;

public static class Checks
{
    const int Settlers = 20, Far = 400, NpcSection = 5;
    const string Name = "Zoë Ω 𝒁";
    static int pass, fail, frames, saves;
    static bool done, hooked, switchAfter;
    static string? switchTo;

    static ILog Log => ModContent.GetInstance<CsNpcSaveMod>().Logger;
    static int Own => ModContent.NPCType<Settler>();
    static string World => Main.ActiveWorldFileData.Path!;

    public static void Reset()
    {
        pass = fail = frames = saves = 0;
        done = false;
        Settler.Delay = 0;
    }

    public static void Frame()
    {
        if (done) return;
        frames++;
        try
        {
            if (frames == 20 && Count(Own) > 0) Loaded();
            if (frames == 30) Clear();
            if (frames == 90) Bytes();
            if (frames == 100) SlowSave();
            if (frames == 190) AfterSlowSave();
            if (frames > 190 && frames <= 390 && frames % 10 == 0) WorldGen.saveAndPlay();
            if (frames == 450) AfterManySaves();
            if (frames == 460) SwitchedWorld();
        }
        catch (Exception e)
        {
            Report("run", false, e.ToString());
            done = true;
        }
        if (done) Log.Info($"csnpcsave END pass={pass} fail={fail}");
    }

    static void Clear()
    {
        for (int i = 0; i < 200; i++) Main.npc[i].active = false;
        if (hooked) return;
        hooked = true;
        On_WorldFile.SaveNPCs += (orig, writer) =>
        {
            int end = orig(writer);
            Interlocked.Increment(ref saves);
            if (!switchAfter) Switch();
            return end;
        };
        On_WorldFile.SaveTileEntities += (orig, writer) =>
        {
            if (switchAfter) Switch();
            return orig(writer);
        };
    }

    static void Switch()
    {
        if (switchTo != null) Main.ActiveWorldFileData._path = switchTo;
    }

    static void Bytes()
    {
        NPC merchant = Put(NPCID.Merchant, Far);
        merchant.GivenName = Name;
        merchant.townNpcVariationIndex = 1;
        NPC.ShimmeredTownNPCs[NPCID.Merchant] = true;
        NPC nurse = Put(NPCID.Nurse, Far + 2);
        nurse.homeless = true;
        nurse.homelessDespawn = true;
        Put(NPCID.TravellingMerchant, Far + 4);
        Put(NPCID.LunarTowerStardust, Far + 6);
        WorldFile.SaveWorld();
        byte[] game = Section();

        for (int i = 0; i < Settlers; i++)
        {
            NPC settler = Put(Own, Far + 10 + i * 2);
            settler.townNpcVariationIndex = 1;
            ((Settler)settler.ModNPC!).Mark = 100 + i;
        }
        NPC.ShimmeredTownNPCs[Own] = true;
        Settler.Calls = Settler.Exposed = saves = 0;
        WorldFile.SaveWorld();
        byte[] ours = Section();

        int at = 0;
        while (at < game.Length && at < ours.Length && game[at] == ours[at]) at++;
        Report("the .wld NPC section is the one the game writes", game.Length > 60 && at == game.Length && at == ours.Length,
            $"game={game.Length} ours={ours.Length} equal={at}");
        Report("a mod's hook on SaveNPCs runs with mod town NPCs alive", saves == 1, $"calls={saves}");
        Report("SaveData runs once for each mod town NPC", Settler.Calls == Settlers, $"calls={Settler.Calls}");
        Report("a mod town NPC keeps townNPC during the save", Settler.Exposed == 0, $"exposed={Settler.Exposed}");
        Report("the companion file has every mod town NPC", Lines("npc\t") == Settlers && Lines("shimmer\t") == 1,
            $"lines={Lines("npc\t")} shimmer={Lines("shimmer\t")}");
    }

    static void SlowSave()
    {
        Settler.Delay = 10;
        saves = 0;
        WorldGen.saveAndPlay();
    }

    static void AfterSlowSave()
    {
        Settler.Delay = 0;
        Report("a slow SaveData on the save thread loses no town NPC", saves == 1 && Count(Own) == Settlers && Vanilla(),
            $"saves={saves} mod={Count(Own)}/{Settlers} vanilla={Vanilla()}");
        saves = 0;
    }

    static void AfterManySaves()
    {
        Report("repeated saves lose no town NPC", saves >= 15 && Count(Own) == Settlers && Vanilla(),
            $"saves={saves} mod={Count(Own)}/{Settlers} vanilla={Vanilla()}");
    }

    static void SwitchedWorld()
    {
        ReportSwitch("with mod town NPCs");
        var hidden = new List<NPC>();
        for (int i = 0; i < 200; i++)
            if (Main.npc[i].active) hidden.Add(Main.npc[i]);
        foreach (NPC n in hidden) n.active = false;
        NPC.ShimmeredTownNPCs[Own] = false;
        try { ReportSwitch("with nothing to save"); }
        finally
        {
            foreach (NPC n in hidden) n.active = true;
            NPC.ShimmeredTownNPCs[Own] = true;
        }
        WorldFile.SaveWorld();
        Report("the next save writes its own companion file", Lines("npc\t") == Settlers, $"lines={Lines("npc\t")}");
        Log.Info("csnpcsave phase=save (run again with KEEPSAVES=1 to check the load)");
        done = true;
    }

    static void ReportSwitch(string what)
    {
        Report($"a world switch after SaveNPCs keeps the other world's companion file, {what}", KeepsOther(true), "");
        Report($"a world switch inside SaveNPCs keeps the other world's companion file, {what}", KeepsOther(false), "");
    }

    static bool KeepsOther(bool after)
    {
        const string Text = "bunny-npcs 1\nnpc\tOther/Npc\t1\t1\t1\t0\t0\t0\tKeep\n";
        string own = World, other = Path.Combine(Path.GetDirectoryName(own)!, "csnpcsave-other.wld");
        byte[] before = File.ReadAllBytes(own + ".npcs.bl");
        File.WriteAllText(other + ".npcs.bl", Text);
        try
        {
            switchAfter = after;
            switchTo = other;
            WorldFile.SaveWorld();
            return File.Exists(other + ".npcs.bl") && File.ReadAllText(other + ".npcs.bl") == Text
                && File.ReadAllBytes(own + ".npcs.bl").AsSpan().SequenceEqual(before);
        }
        finally
        {
            switchTo = null;
            Main.ActiveWorldFileData._path = own;
            foreach (string file in Directory.GetFiles(Path.GetDirectoryName(own)!, "csnpcsave-other.wld*")) File.Delete(file);
        }
    }

    static void Loaded()
    {
        var marks = new HashSet<int>();
        for (int i = 0; i < 200; i++)
        {
            NPC n = Main.npc[i];
            if (n.active && n.type == Own && n.ModNPC is Settler own) marks.Add(own.Mark);
        }
        Report("every mod town NPC comes back with its data", Count(Own) == Settlers && marks.Count == Settlers && marks.Contains(100) && marks.Contains(99 + Settlers) && NPC.ShimmeredTownNPCs[Own],
            $"mod={Count(Own)} marks={marks.Count} shimmer={NPC.ShimmeredTownNPCs[Own]}");
        int m = NPC.FindFirstNPC(NPCID.Merchant), u = NPC.FindFirstNPC(NPCID.Nurse);
        Report("the vanilla town NPCs come back once", Vanilla(), $"merchant={Count(NPCID.Merchant)} nurse={Count(NPCID.Nurse)}");
        Report("a vanilla town NPC keeps its name, variation and shimmer", m >= 0 && Main.npc[m].GivenName == Name && Main.npc[m].townNpcVariationIndex == 1 && NPC.ShimmeredTownNPCs[NPCID.Merchant],
            m < 0 ? "" : $"name={Main.npc[m].GivenName} variation={Main.npc[m].townNpcVariationIndex}");
        Report("a homeless vanilla town NPC stays homeless", u >= 0 && Main.npc[u].homeless, "");
        Log.Info("csnpcsave phase=load");
        done = true;
    }

    static NPC Put(int type, int tiles)
    {
        int x = Main.spawnTileX + (Main.spawnTileX + tiles + 60 < Main.maxTilesX ? tiles : -tiles);
        NPC n = Main.npc[NPC.NewNPC(NPC.GetSpawnSourceForTownSpawn(), x * 16, Main.spawnTileY * 16, type)];
        n.homeless = false;
        n.homeTileX = x;
        n.homeTileY = Main.spawnTileY;
        return n;
    }

    static bool Vanilla() => Count(NPCID.Merchant) == 1 && Count(NPCID.Nurse) == 1;

    static int Count(int type)
    {
        int count = 0;
        for (int i = 0; i < 200; i++)
            if (Main.npc[i].active && Main.npc[i].type == type) count++;
        return count;
    }

    static int Lines(string prefix)
    {
        int count = 0;
        foreach (string line in File.ReadAllLines(World + ".npcs.bl"))
            if (line.StartsWith(prefix)) count++;
        return count;
    }

    static byte[] Section()
    {
        byte[] file = File.ReadAllBytes(World);
        using var reader = new BinaryReader(new MemoryStream(file));
        reader.BaseStream.Position = 24;
        var ends = new int[reader.ReadInt16()];
        for (int i = 0; i < ends.Length; i++) ends[i] = reader.ReadInt32();
        return file[ends[NpcSection - 1]..ends[NpcSection]];
    }

    static void Report(string name, bool ok, string detail)
    {
        if (ok) pass++;
        else fail++;
        Log.Info($"csnpcsave {name}: {(ok ? "ok" : "FAIL")} {detail}");
    }
}
