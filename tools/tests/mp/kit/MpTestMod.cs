using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using Microsoft.Xna.Framework;
using Terraria;
using Terraria.ModLoader;

namespace MpKit;

public abstract class MpTestMod : Mod
{
    public MpRunner Runner = null!;

    public virtual int ClientsAtStart
    {
        get
        {
            string path = Path.Combine(Folder, "clients.txt");
            return File.Exists(path) && int.TryParse(File.ReadAllText(path).Trim(), out int n) ? n : 1;
        }
    }

    public override void Load()
    {
        Runner = new MpRunner(this);
        On_Main.DoUpdate += DoUpdate;
    }

    void DoUpdate(On_Main.orig_DoUpdate orig, Main self, GameTime gameTime)
    {
        orig(self, gameTime);
        try { Runner.Tick(); }
        catch (Exception e) { Logger.Info($"csmp runner threw {e}"); }
    }

    public override void HandlePacket(BinaryReader reader, int whoAmI) => Runner.Handle(reader, whoAmI);

    public virtual void HandleOwn(byte kind, BinaryReader reader, int whoAmI) { }

    public virtual IEnumerable<MpTest> CreateTests() =>
        Code.GetTypes()
            .Where(t => typeof(MpTest).IsAssignableFrom(t) && !t.IsAbstract && t.GetConstructor(Type.EmptyTypes) != null)
            .Select(t => (MpTest)Activator.CreateInstance(t)!);
}
