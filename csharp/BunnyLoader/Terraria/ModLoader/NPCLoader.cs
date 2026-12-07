using System;
using System.Collections.Generic;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading;
using BunnyLoader;
using BunnyLoader.Interop;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Terraria.DataStructures;
using Terraria.GameContent;
using Terraria.GameContent.Bestiary;
using Terraria.GameContent.ItemDropRules;
using Terraria.GameContent.UI;
using Terraria.ID;
using Terraria.Localization;
using Terraria.ModLoader.Core;
using Terraria.ModLoader.IO;
using Terraria.ModLoader.Utilities;

namespace Terraria.ModLoader;

public static unsafe class NPCLoader
{
    internal const int VanillaCount = 697;

    internal const NPCMethod NetMethods = NPCMethod.SendExtraAI | NPCMethod.ReceiveExtraAI;
    internal const NPCMethod DrawMethods = NPCMethod.DrawEffects | NPCMethod.PreDraw | NPCMethod.PostDraw;
    internal const NPCMethod OwnDrawMethods = NPCMethod.PreDraw | NPCMethod.PostDraw;
    internal const NPCMethod PlayerContactMethods = NPCMethod.CanHitPlayer | NPCMethod.ModifyHitPlayer | NPCMethod.OnHitPlayer;
    internal const NPCMethod NPCContactMethods = NPCMethod.CanHitNPC | NPCMethod.CanBeHitByNPC | NPCMethod.ModifyHitNPC | NPCMethod.OnHitNPC;
    internal const NPCMethod ItemHitMethods = NPCMethod.CanBeHitByItem | NPCMethod.CanCollideWithPlayerMeleeAttack |
        NPCMethod.ModifyIncomingHit | NPCMethod.ModifyHitByItem | NPCMethod.OnHitByItem;
    internal const NPCMethod ProjectileHitMethods = NPCMethod.CanBeHitByProjectile | NPCMethod.ModifyIncomingHit |
        NPCMethod.ModifyHitByProjectile | NPCMethod.OnHitByProjectile;

    static readonly object Gate = new();
    static readonly EntityInstances<ModNPC> Instances = new();
    static readonly List<GameHandle> TemplatePins = new();
    static ModNPC?[] npcs = Array.Empty<ModNPC?>();
    static bool hooked, cloneHooked;

    internal static readonly GlobalList<NPC, GlobalNPC> Globals = new();

    public static readonly HashSet<int> blockLoot = new();

    public static int NPCCount => Host.Native()->NPCCount();

    internal static void Register(ModNPC npc)
    {
        string texture = ItemLoader.ResolveTexture(npc, npc.Texture, true);
        string displayName = DisplayNames(npc);
        int type;
        byte* mod = Host.Utf8(npc.Mod.Uid), name = Host.Utf8(npc.Name), tex = Host.Utf8(texture), dn = Host.Utf8(displayName);
        try { type = Host.Native()->RegisterNPC(mod, name, tex, dn); }
        finally
        {
            Host.FreeUtf8(mod);
            Host.FreeUtf8(name);
            Host.FreeUtf8(tex);
            Host.FreeUtf8(dn);
        }

        if (type == -1) throw new InvalidOperationException($"{npc.FullName}: the mod already has an NPC named '{npc.Name}'");
        if (type < 0) throw new InvalidOperationException($"{npc.FullName}: registration failed ({type})");

        npc.Type = type;
        npc.Hooks = NPCEventHooks.Install(npc.GetType(), typeof(ModNPC), type);
        npc.Extra = NPCExtraHooks.Install(npc.GetType(), typeof(ModNPC));
        NPCHappinessHooks.Want(npc.GetType(), typeof(ModNPC));
        if (npc.DrawOffsetY != 0) NPCDrawOffsetHooks.Want(type);
        ReserveBossHead(npc);
        NPCHeadLoader.Register(npc);

        lock (Gate)
        {
            int index = type - VanillaCount;
            ModNPC?[] all = npcs;
            if (index >= all.Length)
            {
                var grown = new ModNPC?[index + 1];
                Array.Copy(all, grown, all.Length);
                all = grown;
            }

            all[index] = npc;
            Volatile.Write(ref npcs, all);
            EnsureHooked();
        }
    }

    static string DisplayNames(ModNPC npc)
    {
        if (npc.GetType().GetProperty(nameof(ModNPC.DisplayName))!.DeclaringType == typeof(ModNPC))
        {
            var texts = LocalizationLoader.Texts(npc.Mod, npc.GetLocalizationKey(nameof(ModNPC.DisplayName)));
            if (texts.Count > 0) return LocalizationLoader.Pack(texts);
        }

        return npc.DisplayName.IsNull ? "" : npc.DisplayName.Value ?? "";
    }

    static void ReserveBossHead(ModNPC npc)
    {
        string texture = npc.BossHeadTexture;
        if (string.IsNullOrEmpty(texture)) return;

        string file;
        try { file = ItemLoader.ResolveTexture(npc, texture); }
        catch (FileNotFoundException) { return; }

        Reserve(file, texture, npc.Type);
    }

    internal static int ReserveBossHead(Mod mod, string texture, int npcType)
    {
        string? file = BossHeadFile(mod, texture);
        if (file == null) throw new FileNotFoundException($"{mod.Name}: boss head texture '{texture}' not found", texture);

        int slot = Reserve(file, texture, npcType);
        if (slot < 0) throw new InvalidOperationException($"{mod.Name}: boss head texture '{texture}' must be added during loading");
        return slot;
    }

    internal static int BossHeadSlot(string texture)
    {
        (string modName, string path) = ModContent.SplitName(texture);
        if (Host.FindMod(modName) is not Mod mod || BossHeadFile(mod, path) is not string file) return -1;

        byte* name = Host.Utf8(file);
        try { return Host.Native()->BossHeadSlotOf(name); }
        finally { Host.FreeUtf8(name); }
    }

    static string? BossHeadFile(Mod mod, string texture)
    {
        string clean = texture.Replace('\\', '/');
        if (clean.StartsWith(mod.Name + "/", StringComparison.Ordinal)) clean = clean[(mod.Name.Length + 1)..];
        if (!clean.EndsWith(".png", StringComparison.OrdinalIgnoreCase)) clean += ".png";

        string? file = mod.ResolveFile(clean);
        return file != null && File.Exists(file) ? file : null;
    }

    static int Reserve(string file, string assetName, int npcType)
    {
        byte* path = Host.Utf8(file), asset = Host.Utf8(assetName);
        try { return Host.Native()->ReserveBossHead(path, asset, npcType); }
        finally
        {
            Host.FreeUtf8(path);
            Host.FreeUtf8(asset);
        }
    }

    internal static void RegisterGlobal(GlobalNPC global)
    {
        Globals.Add(global);
        global.Hooks = NPCEventHooks.Install(global.GetType(), typeof(GlobalNPC), -1);
        global.Events = NPCEventHooks.Events(global.Hooks) & NPCEventHooks.PerType;
        global.Extra = NPCExtraHooks.Install(global.GetType(), typeof(GlobalNPC));
        NPCHappinessHooks.Want(global.GetType(), typeof(GlobalNPC));

        NPCEventHooks.Want(-1, 64);
        ItemHooks.Once("NPCDefaultsScaling", () => On_NPC.ScaleStats += NPCDefaultsHooks.BeforeScaling);
        EnsureHooked();
    }

    internal static void WantDefaults() => EnsureHooked(false);

    static void EnsureHooked(bool clones = true)
    {
        lock (Gate)
        {
            if (!hooked)
            {
                On_NPC.SetDefaults += NPCDefaultsHooks.SetDefaults;
                Host.Native()->OnNPCsInstalled(&Installed);
                hooked = true;
            }

            if (clones && !cloneHooked)
            {
                On_NPC.Clone += Clone;
                cloneHooked = true;
            }
        }
    }

    [UnmanagedCallersOnly]
    static void Installed(int first, int last)
    {
        NPCImmunity.Resize();
        for (int type = first; type <= last; type++)
        {
            ModNPC? npc = GetNPC(type);
            if (npc == null) continue;

            try
            {
                if (npc.Entity.IsNull)
                {
                    NPC template = NPC.New();
                    TemplatePins.Add(new GameHandle(template.Pointer));
                    npc.Entity = template;
                    template.SetDefaults(type, default);
                }

                npc.SetupContent();
                int frames = Math.Max(1, Main.npcFrameCount[type]);
                Host.Native()->SetNPCFrames(type, frames);
                var texture = TextureAssets.Npc[type].Value;
                npc.NPC.frame = new Rectangle(0, 0, texture.Width, texture.Height / frames);
            }
            catch (Exception e) { Log.Error($"NPC {npc.FullName}: SetStaticDefaults threw: {e}"); }
        }
    }

    public static ModNPC? GetNPC(int type)
    {
        ModNPC?[] all = Volatile.Read(ref npcs);
        uint index = (uint)(type - VanillaCount);
        return index < (uint)all.Length ? all[index] : null;
    }

    internal static ModNPC? InstanceOf(NPC npc)
    {
        if (npc.IsNull) return null;
        if (NPCEventHooks.Borrowed(npc) is ModNPC borrowed) return borrowed;

        ModNPC? template = GetNPC(npc.type);
        if (template == null) return null;

        ModNPC? current = Instances.Get(npc.Pointer);
        return current != null && current.RegisteredType == template.RegisteredType ? current : Bind(template, npc);
    }

    static ModNPC Bind(ModNPC template, NPC npc)
    {
        ModNPC instance = template.Entity == npc ? template : template.NewInstance(npc);
        instance.Type = template.Type;
        instance.Hooks = template.Hooks;
        instance.Extra = template.Extra;
        Instances.Set(npc.Pointer, instance);
        return instance;
    }

    internal static void Restore(NPC npc, ModNPC? instance, GlobalNPC?[]? globals)
    {
        Instances.Set(npc.Pointer, instance);
        Globals.Restore(npc, globals);
    }

    static GameObject Clone(On_NPC.orig_Clone orig, NPC self)
    {
        GameObject result = orig(self);
        var copy = new NPC(result.Pointer);
        if (copy.IsNull || copy == self) return result;

        ModNPC? source = Instances.Get(self.Pointer);
        if (source != null && source.RegisteredType == copy.type)
        {
            try
            {
                ModNPC cloned = source.Clone(copy);
                cloned.Type = source.Type;
                Instances.Set(copy.Pointer, cloned);
            }
            catch (Exception e) { ItemHooks.Report($"{source.FullName}.Clone", e); }
        }

        Globals.Clone(self, copy);
        return result;
    }

    internal static GlobalNPC?[] Slots(NPC npc) => Globals.Slots(npc) ?? Array.Empty<GlobalNPC?>();

    static bool Has(ModNPC? npc, NPCMethod method) => npc != null && (npc.Hooks & method) != 0;
    static bool Has(GlobalNPC? global, NPCMethod method) => global != null && (global.Hooks & method) != 0;
    static bool Has(ModNPC? npc, NPCHook hook) => npc != null && (npc.Extra & hook) != 0;
    static bool Has(GlobalNPC? global, NPCHook hook) => global != null && (global.Extra & hook) != 0;

    internal static bool HasHooks(NPC npc, NPCMethod methods)
    {
        if (Has(NPCEventHooks.Borrowed(npc) ?? GetNPC(npc.type), methods)) return true;
        foreach (GlobalNPC? global in Slots(npc))
            if (Has(global, methods)) return true;
        return false;
    }

    internal static bool HasHooks(NPC npc, NPCHook hooks)
    {
        if (Has(NPCEventHooks.Borrowed(npc) ?? GetNPC(npc.type), hooks)) return true;
        foreach (GlobalNPC? global in Slots(npc))
            if (Has(global, hooks)) return true;
        return false;
    }

    internal static bool AnyGlobal(NPCMethod method)
    {
        foreach (GlobalNPC global in Globals.Templates)
            if (Has(global, method)) return true;
        return false;
    }

    internal static bool AnyGlobal(NPCHook hook)
    {
        foreach (GlobalNPC global in Globals.Templates)
            if (Has(global, hook)) return true;
        return false;
    }

    internal static bool Any(GlobalNPC?[] globals, NPCMethod methods)
    {
        foreach (GlobalNPC? global in globals)
            if (Has(global, methods)) return true;
        return false;
    }

    internal static IEnumerable<GlobalNPC> GlobalsFor(NPC npc, NPCMethod method)
    {
        GlobalNPC?[] slots = Slots(npc);
        if (slots.Length > 0)
        {
            foreach (GlobalNPC? global in slots)
                if (Has(global, method)) yield return global!;
            yield break;
        }

        foreach (GlobalNPC global in Globals.Templates)
        {
            if (!Has(global, method)) continue;

            bool applies;
            try { applies = global.AppliesToEntity(npc, false); }
            catch (Exception e)
            {
                ItemHooks.Report($"{global.FullName}.AppliesToEntity", e);
                continue;
            }

            if (applies) yield return global;
        }
    }

    internal static void SetDefaults(NPC npc, ModNPC? template)
    {
        ModNPC? instance = null;
        if (template != null) instance = Bind(template, npc);
        else if (Instances.Count > 0) Instances.Set(npc.Pointer, null);
        BossBarLoader.Forget(npc);
        if (npc.type <= 0)
        {
            Globals.Clear(npc);
            return;
        }

        NPCImmunity.Apply(npc);
        GlobalNPC?[]? slots = Globals.Begin(npc);
        bool[] early = slots == null ? Array.Empty<bool>() : new bool[slots.Length];
        for (int i = 0; i < early.Length; i++)
        {
            early[i] = slots![i] != null;
            if (slots[i] is GlobalNPC global)
            {
                global.Hooks = Globals.Templates[i].Hooks;
                global.Extra = Globals.Templates[i].Extra;
            }
        }

        if (instance != null)
        {
            try { instance.SetDefaults(); }
            catch (Exception e) { ItemHooks.Report($"{instance.FullName}.SetDefaults", e); }
            if (instance.Music >= 0) MusicHooks.Install();
        }

        for (int i = 0; i < early.Length; i++)
        {
            if (early[i]) SetGlobalDefaults(npc, slots![i]!);
        }

        Globals.Finish(npc, slots);
        for (int i = 0; i < early.Length; i++)
        {
            if (!early[i] && slots![i] is GlobalNPC global)
            {
                global.Hooks = Globals.Templates[i].Hooks;
                global.Extra = Globals.Templates[i].Extra;
                SetGlobalDefaults(npc, global);
            }
        }

        WantEvents(npc, slots);
        if (instance?.AIType is > 0) NPCEventHooks.Want(npc.type, 1);
        if (instance?.AnimationType is > 0) NPCEventHooks.Want(npc.type, 2);
        NPCUIHooks.Spawned(npc);
    }

    static void SetGlobalDefaults(NPC npc, GlobalNPC global)
    {
        try { global.SetDefaults(npc); }
        catch (Exception e) { ItemHooks.Report($"{global.FullName}.SetDefaults", e); }
    }

    static void WantEvents(NPC npc, GlobalNPC?[]? slots)
    {
        if (slots == null) return;

        GlobalNPC[] templates = Globals.Templates;
        uint events = 0;
        for (int i = 0; i < slots.Length && i < templates.Length; i++)
            if (slots[i] != null) events |= templates[i].Events;
        if (events == 0) return;

        try { NPCEventHooks.Want(npc.type, events); }
        catch (Exception e) { ItemHooks.Report("NPC events", e); }
    }

    internal static void OnSpawn(NPC npc, IEntitySource source)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.OnSpawn))
        {
            try { own!.OnSpawn(source); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.OnSpawn", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.OnSpawn)) continue;
            try { global!.OnSpawn(npc, source); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.OnSpawn", e); }
        }
    }

    public static void ApplyDifficultyAndPlayerScaling(NPC npc, int numPlayers, float balance, float bossAdjustment)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.ApplyDifficultyAndPlayerScaling))
        {
            try { own!.ApplyDifficultyAndPlayerScaling(numPlayers, balance, bossAdjustment); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.ApplyDifficultyAndPlayerScaling", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.ApplyDifficultyAndPlayerScaling)) continue;
            try { global!.ApplyDifficultyAndPlayerScaling(npc, numPlayers, balance, bossAdjustment); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.ApplyDifficultyAndPlayerScaling", e); }
        }
    }

    public static void SetBestiary(NPC npc, BestiaryDatabase database, BestiaryEntry bestiaryEntry) =>
        SetBestiary(npc, npc.IsNull ? null : InstanceOf(npc), database, bestiaryEntry);

    internal static void SetBestiary(NPC npc, ModNPC? own, BestiaryDatabase database, BestiaryEntry bestiaryEntry)
    {
        if (Has(own, NPCMethod.SetBestiary))
        {
            try { own!.SetBestiary(database, bestiaryEntry); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.SetBestiary", e); }
        }

        if (npc.IsNull) return;
        foreach (GlobalNPC global in GlobalsFor(npc, NPCMethod.SetBestiary))
        {
            try { global.SetBestiary(npc, database, bestiaryEntry); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.SetBestiary", e); }
        }
    }

    public static ITownNPCProfile? TownNPCProfile(NPC npc)
    {
        ITownNPCProfile? profile = null;
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCHook.TownNPCProfile))
        {
            try { profile = own!.TownNPCProfile(); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.TownNPCProfile", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCHook.ModifyTownNPCProfile)) continue;
            try { profile = global!.ModifyTownNPCProfile(npc) ?? profile; }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.ModifyTownNPCProfile", e); }
        }

        return profile;
    }

    public static void ResetEffects(NPC npc)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.ResetEffects))
        {
            try { own!.ResetEffects(); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.ResetEffects", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.ResetEffects)) continue;
            try { global!.ResetEffects(npc); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.ResetEffects", e); }
        }
    }

    public static void NPCAI(NPC npc)
    {
        ModNPC? own = InstanceOf(npc);
        GlobalNPC?[] globals = Slots(npc);
        if (PreAI(npc, own, globals))
        {
            if (own?.AIType is > 0)
            {
                int type = npc.type;
                var previous = NPCEventHooks.Borrowing;
                NPCEventHooks.Borrowing = new() { Pointer = npc.Pointer, Instance = own };
                npc.type = own.AIType;
                try { npc.VanillaAI(); }
                finally
                {
                    npc.type = type;
                    NPCEventHooks.Borrowing = previous;
                }
            }
            else npc.VanillaAI();

            AI(npc, own, globals);
        }

        PostAI(npc, own, globals);
    }

    public static bool PreAI(NPC npc) => PreAI(npc, InstanceOf(npc), Slots(npc));

    static bool PreAI(NPC npc, ModNPC? own, GlobalNPC?[] globals)
    {
        bool allowed = true;
        foreach (GlobalNPC? global in globals)
        {
            if (!Has(global, NPCMethod.PreAI)) continue;
            try { allowed &= global!.PreAI(npc); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.PreAI", e); }
        }

        if (allowed && Has(own, NPCMethod.PreAI))
        {
            try { allowed = own!.PreAI(); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.PreAI", e); }
        }

        return allowed;
    }

    public static void AI(NPC npc) => AI(npc, InstanceOf(npc), Slots(npc));

    static void AI(NPC npc, ModNPC? own, GlobalNPC?[] globals)
    {
        if (Has(own, NPCMethod.AI))
        {
            try { own!.AI(); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.AI", e); }
        }

        foreach (GlobalNPC? global in globals)
        {
            if (!Has(global, NPCMethod.AI)) continue;
            try { global!.AI(npc); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.AI", e); }
        }
    }

    public static void PostAI(NPC npc) => PostAI(npc, InstanceOf(npc), Slots(npc));

    static void PostAI(NPC npc, ModNPC? own, GlobalNPC?[] globals)
    {
        if (Has(own, NPCMethod.PostAI))
        {
            try { own!.PostAI(); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.PostAI", e); }
        }

        foreach (GlobalNPC? global in globals)
        {
            if (!Has(global, NPCMethod.PostAI)) continue;
            try { global!.PostAI(npc); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.PostAI", e); }
        }
    }

    public static void SendExtraAI(BinaryWriter writer, byte[] extraAI)
    {
        writer.Write7BitEncodedInt(extraAI.Length);
        if (extraAI.Length > 0) writer.Write(extraAI);
    }

    public static byte[]? WriteExtraAI(NPC npc)
    {
        using var stream = new MemoryStream();
        using var modWriter = new BinaryWriter(stream);
        using var bufferedStream = new MemoryStream();
        using var binaryWriter = new BinaryWriter(bufferedStream);
        var bitWriter = new BitWriter();

        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.SendExtraAI))
        {
            try { own!.SendExtraAI(binaryWriter); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.SendExtraAI", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.SendExtraAI)) continue;
            try { global!.SendExtraAI(npc, bitWriter, binaryWriter); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.SendExtraAI", e); }
        }

        binaryWriter.Flush();
        bitWriter.Flush(modWriter);
        modWriter.Write(bufferedStream.ToArray());
        modWriter.Flush();

        byte[] bytes = stream.ToArray();
        return bytes.Length == 1 ? null : bytes;
    }

    public static byte[] ReadExtraAI(BinaryReader reader) => reader.ReadBytes(reader.Read7BitEncodedInt());

    public static void ReceiveExtraAI(NPC npc, byte[] extraAI)
    {
        using var stream = new MemoryStream(extraAI);
        using var modReader = new BinaryReader(stream);
        ModType? last = null;
        try
        {
            var bitReader = new BitReader(modReader);
            long bitReaderEnd = stream.Position;

            ModNPC? own = InstanceOf(npc);
            if (Has(own, NPCMethod.ReceiveExtraAI))
            {
                last = own;
                own!.ReceiveExtraAI(modReader);
            }

            foreach (GlobalNPC? global in Slots(npc))
            {
                if (!Has(global, NPCMethod.ReceiveExtraAI)) continue;
                last = global;
                global!.ReceiveExtraAI(npc, bitReader, modReader);
            }

            if (bitReader.BitsRead < bitReader.MaxBits)
                throw new IOException($"Read underflow {bitReader.MaxBits - bitReader.BitsRead} of {bitReader.MaxBits} compressed bits in ReceiveExtraAI");
            if (stream.Position < stream.Length)
                throw new IOException($"Read underflow {stream.Length - stream.Position} of {stream.Length - bitReaderEnd} bytes in ReceiveExtraAI");
        }
        catch (Exception e)
        {
            string owner = last?.FullName ?? InstanceOf(npc)?.FullName ?? $"NPC {npc.type}";
            ItemHooks.Report($"{owner}.ReceiveExtraAI", e);
        }
    }

    public static void FindFrame(NPC npc, int frameHeight)
    {
        ModNPC? own = InstanceOf(npc);
        var previous = NPCEventHooks.Borrowing;
        NPCEventHooks.Borrowing = new() { Pointer = npc.Pointer, Instance = own };
        bool actsLike = !npc.townNPC && npc.type >= NPCID.Count && npc.type < NPCID.Sets.ActsLikeTownNPC.Length && NPCID.Sets.ActsLikeTownNPC[npc.type];
        if (actsLike) npc.townNPC = true;
        try { Host.Native()->NPCOriginal(npc.Pointer, 1, own?.AnimationType ?? 0); }
        finally
        {
            if (actsLike) npc.townNPC = false;
            NPCEventHooks.Borrowing = previous;
        }

        if (Has(own, NPCMethod.FindFrame))
        {
            try { own!.FindFrame(frameHeight); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.FindFrame", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.FindFrame)) continue;
            try { global!.FindFrame(npc, frameHeight); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.FindFrame", e); }
        }
    }

    public static void HitEffect(NPC npc, in NPC.HitInfo hit)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.HitEffect))
        {
            try { own!.HitEffect(hit); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.HitEffect", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.HitEffect)) continue;
            try { global!.HitEffect(npc, hit); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.HitEffect", e); }
        }
    }

    public static void UpdateLifeRegen(NPC npc, ref int damage)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.UpdateLifeRegen))
        {
            try { own!.UpdateLifeRegen(ref damage); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.UpdateLifeRegen", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.UpdateLifeRegen)) continue;
            try { global!.UpdateLifeRegen(npc, ref damage); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.UpdateLifeRegen", e); }
        }
    }

    public static bool CheckActive(NPC npc)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.CheckActive))
        {
            try { if (!own!.CheckActive()) return false; }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.CheckActive", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.CheckActive)) continue;
            try { if (!global!.CheckActive(npc)) return false; }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.CheckActive", e); }
        }

        return true;
    }

    public static bool CheckDead(NPC npc)
    {
        bool allowed = true;
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.CheckDead))
        {
            try { allowed = own!.CheckDead(); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.CheckDead", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.CheckDead)) continue;
            try { allowed &= global!.CheckDead(npc); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.CheckDead", e); }
        }

        return allowed;
    }

    public static bool SpecialOnKill(NPC npc)
    {
        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCHook.SpecialOnKill)) continue;
            try
            {
                if (global!.SpecialOnKill(npc)) return true;
            }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.SpecialOnKill", e); }
        }

        ModNPC? own = InstanceOf(npc);
        if (!Has(own, NPCHook.SpecialOnKill)) return false;
        try { return own!.SpecialOnKill(); }
        catch (Exception e)
        {
            ItemHooks.Report($"{own!.FullName}.SpecialOnKill", e);
            return false;
        }
    }

    public static bool PreKill(NPC npc)
    {
        bool allowed = true;
        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.PreKill)) continue;
            try { allowed &= global!.PreKill(npc); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.PreKill", e); }
        }

        if (!allowed) return false;

        ModNPC? own = InstanceOf(npc);
        if (!Has(own, NPCMethod.PreKill)) return true;
        try { return own!.PreKill(); }
        catch (Exception e)
        {
            ItemHooks.Report($"{own!.FullName}.PreKill", e);
            return true;
        }
    }

    public static void OnKill(NPC npc)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.OnKill))
        {
            try { own!.OnKill(); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.OnKill", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.OnKill)) continue;
            try { global!.OnKill(npc); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.OnKill", e); }
        }
    }

    public static void ModifyNPCLoot(NPC npc, NPCLoot npcLoot)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.ModifyNPCLoot))
        {
            try { own!.ModifyNPCLoot(npcLoot); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.ModifyNPCLoot", e); }
        }

        foreach (GlobalNPC global in Globals.Templates)
        {
            if (!Has(global, NPCMethod.ModifyNPCLoot)) continue;
            try
            {
                if (!global.AppliesToEntity(npc, false)) continue;
                GlobalNPC?[] slots = Slots(npc);
                GlobalNPC instance = global.StaticIndex < slots.Length ? slots[global.StaticIndex] ?? global : global;
                instance.ModifyNPCLoot(npc, npcLoot);
            }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.ModifyNPCLoot", e); }
        }
    }

    public static void ModifyGlobalLoot(GlobalLoot globalLoot)
    {
        foreach (GlobalNPC global in Globals.Templates)
        {
            if (!Has(global, NPCMethod.ModifyGlobalLoot)) continue;
            try { global.ModifyGlobalLoot(globalLoot); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.ModifyGlobalLoot", e); }
        }
    }

    public static void BossLoot(NPC npc, ref int potionType, ref int potionStack, ref int heartStack)
    {
        ModNPC? own = InstanceOf(npc);
        if (!Has(own, NPCMethod.BossLoot)) return;
        try { own!.BossLoot(ref potionType, ref potionStack, ref heartStack); }
        catch (Exception e) { ItemHooks.Report($"{own!.FullName}.BossLoot", e); }
    }

    public static void BossLoot(NPC npc, ref int potionType)
    {
        ModNPC? own = InstanceOf(npc);
        if (!Has(own, NPCMethod.BossLoot)) return;
        try { own!.BossLoot(ref potionType); }
        catch (Exception e) { ItemHooks.Report($"{own!.FullName}.BossLoot", e); }
    }

    public static bool? CanFallThroughPlatforms(NPC npc)
    {
        bool? result = null;
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCHook.CanFallThroughPlatforms))
        {
            try
            {
                bool? value = own!.CanFallThroughPlatforms();
                if (value == false) return false;
                if (value == true) result = true;
            }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.CanFallThroughPlatforms", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCHook.CanFallThroughPlatforms)) continue;
            try
            {
                bool? value = global!.CanFallThroughPlatforms(npc);
                if (value == false) return false;
                if (value == true) result = true;
            }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.CanFallThroughPlatforms", e); }
        }

        return result;
    }

    public static bool? CanBeCaughtBy(NPC npc, Item item, Player player)
    {
        bool? result = null;
        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCHook.CanBeCaughtBy)) continue;
            try
            {
                bool? value = global!.CanBeCaughtBy(npc, item, player);
                if (value == false) return false;
                if (value == true) result = true;
            }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.CanBeCaughtBy", e); }
        }

        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCHook.CanBeCaughtBy))
        {
            try
            {
                bool? value = own!.CanBeCaughtBy(item, player);
                if (value == false) return false;
                if (value == true) result = true;
            }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.CanBeCaughtBy", e); }
        }

        return result;
    }

    public static void OnCaughtBy(NPC npc, Player player, Item item, bool failed)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCHook.OnCaughtBy))
        {
            try { own!.OnCaughtBy(player, item, failed); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.OnCaughtBy", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCHook.OnCaughtBy)) continue;
            try { global!.OnCaughtBy(npc, player, item, failed); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.OnCaughtBy", e); }
        }
    }

    public static int? PickEmote(NPC npc, Player closestPlayer, List<int> emoteList, WorldUIAnchor otherAnchor)
    {
        int? result = null;
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.PickEmote))
        {
            try { result = own!.PickEmote(closestPlayer, emoteList, otherAnchor); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.PickEmote", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.PickEmote)) continue;
            try
            {
                if (global!.PickEmote(npc, closestPlayer, emoteList, otherAnchor) is int emote) result = emote;
            }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.PickEmote", e); }
        }

        return result;
    }

    public static bool CanHitPlayer(NPC npc, Player target, ref int cooldownSlot)
    {
        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.CanHitPlayer)) continue;
            try
            {
                if (!global!.CanHitPlayer(npc, target, ref cooldownSlot)) return false;
            }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.CanHitPlayer", e); }
        }

        ModNPC? own = InstanceOf(npc);
        if (!Has(own, NPCMethod.CanHitPlayer)) return true;
        try { return own!.CanHitPlayer(target, ref cooldownSlot); }
        catch (Exception e)
        {
            ItemHooks.Report($"{own!.FullName}.CanHitPlayer", e);
            return true;
        }
    }

    public static void ModifyHitPlayer(NPC npc, Player target, ref Player.HurtModifiers modifiers)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.ModifyHitPlayer))
        {
            try { own!.ModifyHitPlayer(target, ref modifiers); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.ModifyHitPlayer", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.ModifyHitPlayer)) continue;
            try { global!.ModifyHitPlayer(npc, target, ref modifiers); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.ModifyHitPlayer", e); }
        }
    }

    public static void OnHitPlayer(NPC npc, Player target, Player.HurtInfo hurtInfo)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.OnHitPlayer))
        {
            try { own!.OnHitPlayer(target, hurtInfo); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.OnHitPlayer", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.OnHitPlayer)) continue;
            try { global!.OnHitPlayer(npc, target, hurtInfo); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.OnHitPlayer", e); }
        }
    }

    public static bool CanHitNPC(NPC npc, NPC target)
    {
        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.CanHitNPC)) continue;
            try
            {
                if (!global!.CanHitNPC(npc, target)) return false;
            }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.CanHitNPC", e); }
        }

        foreach (GlobalNPC? global in Slots(target))
        {
            if (!Has(global, NPCMethod.CanBeHitByNPC)) continue;
            try
            {
                if (!global!.CanBeHitByNPC(target, npc)) return false;
            }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.CanBeHitByNPC", e); }
        }

        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.CanHitNPC))
        {
            try
            {
                if (!own!.CanHitNPC(target)) return false;
            }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.CanHitNPC", e); }
        }

        ModNPC? victim = InstanceOf(target);
        if (!Has(victim, NPCMethod.CanBeHitByNPC)) return true;
        try { return victim!.CanBeHitByNPC(npc); }
        catch (Exception e)
        {
            ItemHooks.Report($"{victim!.FullName}.CanBeHitByNPC", e);
            return true;
        }
    }

    public static void ModifyHitNPC(NPC npc, NPC target, ref NPC.HitModifiers modifiers)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.ModifyHitNPC))
        {
            try { own!.ModifyHitNPC(target, ref modifiers); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.ModifyHitNPC", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.ModifyHitNPC)) continue;
            try { global!.ModifyHitNPC(npc, target, ref modifiers); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.ModifyHitNPC", e); }
        }
    }

    public static void OnHitNPC(NPC npc, NPC target, in NPC.HitInfo hit)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.OnHitNPC))
        {
            try { own!.OnHitNPC(target, hit); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.OnHitNPC", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.OnHitNPC)) continue;
            try { global!.OnHitNPC(npc, target, hit); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.OnHitNPC", e); }
        }
    }

    public static bool? CanBeHitByItem(NPC npc, Player player, Item item)
    {
        bool? result = null;
        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.CanBeHitByItem)) continue;
            try
            {
                bool? next = global!.CanBeHitByItem(npc, player, item);
                if (next == false) return false;
                result ??= next;
            }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.CanBeHitByItem", e); }
        }

        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.CanBeHitByItem))
        {
            try
            {
                bool? next = own!.CanBeHitByItem(player, item);
                if (next == false) return false;
                result ??= next;
            }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.CanBeHitByItem", e); }
        }

        return result;
    }

    public static bool? CanCollideWithPlayerMeleeAttack(NPC npc, Player player, Item item, Rectangle meleeAttackHitbox)
    {
        bool? result = null;
        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.CanCollideWithPlayerMeleeAttack)) continue;
            try
            {
                bool? next = global!.CanCollideWithPlayerMeleeAttack(npc, player, item, meleeAttackHitbox);
                if (next == false) return false;
                result ??= next;
            }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.CanCollideWithPlayerMeleeAttack", e); }
        }

        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.CanCollideWithPlayerMeleeAttack))
        {
            try
            {
                bool? next = own!.CanCollideWithPlayerMeleeAttack(player, item, meleeAttackHitbox);
                if (next == false) return false;
                result ??= next;
            }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.CanCollideWithPlayerMeleeAttack", e); }
        }

        return result;
    }

    public static void ModifyHitByItem(NPC npc, Player player, Item item, ref NPC.HitModifiers modifiers)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.ModifyHitByItem))
        {
            try { own!.ModifyHitByItem(player, item, ref modifiers); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.ModifyHitByItem", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.ModifyHitByItem)) continue;
            try { global!.ModifyHitByItem(npc, player, item, ref modifiers); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.ModifyHitByItem", e); }
        }
    }

    public static void OnHitByItem(NPC npc, Player player, Item item, in NPC.HitInfo hit, int damageDone)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.OnHitByItem))
        {
            try { own!.OnHitByItem(player, item, hit, damageDone); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.OnHitByItem", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.OnHitByItem)) continue;
            try { global!.OnHitByItem(npc, player, item, hit, damageDone); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.OnHitByItem", e); }
        }
    }

    public static bool? CanBeHitByProjectile(NPC npc, Projectile projectile)
    {
        bool? result = null;
        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.CanBeHitByProjectile)) continue;
            try
            {
                bool? next = global!.CanBeHitByProjectile(npc, projectile);
                if (next == false) return false;
                result ??= next;
            }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.CanBeHitByProjectile", e); }
        }

        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.CanBeHitByProjectile))
        {
            try
            {
                bool? next = own!.CanBeHitByProjectile(projectile);
                if (next == false) return false;
                result ??= next;
            }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.CanBeHitByProjectile", e); }
        }

        return result;
    }

    public static void ModifyHitByProjectile(NPC npc, Projectile projectile, ref NPC.HitModifiers modifiers)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.ModifyHitByProjectile))
        {
            try { own!.ModifyHitByProjectile(projectile, ref modifiers); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.ModifyHitByProjectile", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.ModifyHitByProjectile)) continue;
            try { global!.ModifyHitByProjectile(npc, projectile, ref modifiers); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.ModifyHitByProjectile", e); }
        }
    }

    public static void OnHitByProjectile(NPC npc, Projectile projectile, in NPC.HitInfo hit, int damageDone)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.OnHitByProjectile))
        {
            try { own!.OnHitByProjectile(projectile, hit, damageDone); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.OnHitByProjectile", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.OnHitByProjectile)) continue;
            try { global!.OnHitByProjectile(npc, projectile, hit, damageDone); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.OnHitByProjectile", e); }
        }
    }

    public static void ModifyIncomingHit(NPC npc, ref NPC.HitModifiers modifiers)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.ModifyIncomingHit))
        {
            try { own!.ModifyIncomingHit(ref modifiers); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.ModifyIncomingHit", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.ModifyIncomingHit)) continue;
            try { global!.ModifyIncomingHit(npc, ref modifiers); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.ModifyIncomingHit", e); }
        }
    }

    public static void BossHeadSlot(NPC npc, ref int index)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.BossHeadSlot))
        {
            try { own!.BossHeadSlot(ref index); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.BossHeadSlot", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.BossHeadSlot)) continue;
            try { global!.BossHeadSlot(npc, ref index); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.BossHeadSlot", e); }
        }
    }

    public static void BossHeadRotation(NPC npc, ref float rotation)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.BossHeadRotation))
        {
            try { own!.BossHeadRotation(ref rotation); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.BossHeadRotation", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.BossHeadRotation)) continue;
            try { global!.BossHeadRotation(npc, ref rotation); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.BossHeadRotation", e); }
        }
    }

    public static void BossHeadSpriteEffects(NPC npc, ref SpriteEffects spriteEffects)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.BossHeadSpriteEffects))
        {
            try { own!.BossHeadSpriteEffects(ref spriteEffects); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.BossHeadSpriteEffects", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.BossHeadSpriteEffects)) continue;
            try { global!.BossHeadSpriteEffects(npc, ref spriteEffects); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.BossHeadSpriteEffects", e); }
        }
    }

    public static Color? GetAlpha(NPC npc, Color lightColor)
    {
        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.GetAlpha)) continue;
            try
            {
                if (global!.GetAlpha(npc, lightColor) is Color color) return color;
            }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.GetAlpha", e); }
        }

        ModNPC? own = InstanceOf(npc);
        if (!Has(own, NPCMethod.GetAlpha)) return null;
        try { return own!.GetAlpha(lightColor); }
        catch (Exception e)
        {
            ItemHooks.Report($"{own!.FullName}.GetAlpha", e);
            return null;
        }
    }

    public static void DrawEffects(NPC npc, ref Color drawColor) => DrawEffects(npc, InstanceOf(npc), Slots(npc), ref drawColor);

    internal static void DrawEffects(NPC npc, ModNPC? own, GlobalNPC?[] globals, ref Color drawColor)
    {
        if (Has(own, NPCMethod.DrawEffects))
        {
            try { own!.DrawEffects(ref drawColor); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.DrawEffects", e); }
        }

        foreach (GlobalNPC? global in globals)
        {
            if (!Has(global, NPCMethod.DrawEffects)) continue;
            try { global!.DrawEffects(npc, ref drawColor); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.DrawEffects", e); }
        }
    }

    public static bool PreDraw(NPC npc, SpriteBatch spriteBatch, Vector2 screenPos, Color drawColor) =>
        PreDraw(npc, null, Slots(npc), spriteBatch, screenPos, drawColor, true);

    internal static bool PreDraw(NPC npc, ModNPC? own, GlobalNPC?[] globals, SpriteBatch spriteBatch, Vector2 screenPos, Color drawColor) =>
        PreDraw(npc, own, globals, spriteBatch, screenPos, drawColor, false);

    static bool PreDraw(NPC npc, ModNPC? own, GlobalNPC?[] globals, SpriteBatch spriteBatch, Vector2 screenPos, Color drawColor, bool resolve)
    {
        bool result = true;
        foreach (GlobalNPC? global in globals)
        {
            if (!Has(global, NPCMethod.PreDraw)) continue;
            try { result &= global!.PreDraw(npc, spriteBatch, screenPos, drawColor); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.PreDraw", e); }
        }

        if (resolve) own = InstanceOf(npc);
        if (!result || !Has(own, NPCMethod.PreDraw)) return result;
        try { return own!.PreDraw(spriteBatch, screenPos, drawColor); }
        catch (Exception e)
        {
            ItemHooks.Report($"{own!.FullName}.PreDraw", e);
            return true;
        }
    }

    public static void PostDraw(NPC npc, SpriteBatch spriteBatch, Vector2 screenPos, Color drawColor)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.PostDraw))
        {
            try { own!.PostDraw(spriteBatch, screenPos, drawColor); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.PostDraw", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.PostDraw)) continue;
            try { global!.PostDraw(npc, spriteBatch, screenPos, drawColor); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.PostDraw", e); }
        }
    }

    internal static void DrawBehind(NPC npc, int index)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.DrawBehind))
        {
            try { own!.DrawBehind(index); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.DrawBehind", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.DrawBehind)) continue;
            try { global!.DrawBehind(npc, index); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.DrawBehind", e); }
        }
    }

    public static bool? DrawHealthBar(NPC npc, byte hbPosition, ref float scale, ref Vector2 position)
    {
        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCHook.DrawHealthBar)) continue;
            try
            {
                if (global!.DrawHealthBar(npc, hbPosition, ref scale, ref position) is bool result) return result;
            }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.DrawHealthBar", e); }
        }

        ModNPC? own = InstanceOf(npc);
        if (!Has(own, NPCHook.DrawHealthBar)) return null;
        try { return own!.DrawHealthBar(hbPosition, ref scale, ref position); }
        catch (Exception e)
        {
            ItemHooks.Report($"{own!.FullName}.DrawHealthBar", e);
            return null;
        }
    }

    public static void EditSpawnFlags(NPC.Spawner spawner)
    {
        foreach (GlobalNPC global in Globals.Templates)
        {
            if (!Has(global, NPCMethod.EditSpawnPool)) continue;
            try { global.EditSpawnFlags(spawner); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.EditSpawnFlags", e); }
        }
    }

    public static void EditSpawnRate(Player player, ref int spawnRate, ref int maxSpawns)
    {
        foreach (GlobalNPC global in Globals.Templates)
        {
            if (!Has(global, NPCMethod.EditSpawnRate)) continue;
            try { global.EditSpawnRate(player, ref spawnRate, ref maxSpawns); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.EditSpawnRate", e); }
        }
    }

    public static void EditSpawnRange(Player player, ref int spawnRangeX, ref int spawnRangeY, ref int safeRangeX, ref int safeRangeY)
    {
        foreach (GlobalNPC global in Globals.Templates)
        {
            if (!Has(global, NPCMethod.EditSpawnRange)) continue;
            try { global.EditSpawnRange(player, ref spawnRangeX, ref spawnRangeY, ref safeRangeX, ref safeRangeY); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.EditSpawnRange", e); }
        }
    }

    public static void EditSpawnInfo(NPC.Spawner spawner)
    {
        foreach (GlobalNPC global in Globals.Templates)
        {
            if (!Has(global, NPCMethod.EditSpawnPool)) continue;
            try { global.EditSpawnInfo(spawner); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.EditSpawnInfo", e); }
        }
    }

    public static int? ChooseSpawn(NPC.Spawner spawner)
    {
        if (spawner.SpawnTileX < 0 || spawner.SpawnTileY < 0) return null;

        NPCSpawnHelper.Reset();
        NPCSpawnHelper.DoChecks(spawner);

        IDictionary<int, float> pool = new Dictionary<int, float> { [0] = 1f };
        foreach (ModNPC? own in npcs)
        {
            if (!Has(own, NPCMethod.SpawnChance)) continue;
            try
            {
                float weight = own!.SpawnChance(spawner);
                if (float.IsFinite(weight) && weight > 0) pool[own.RegisteredType] = weight;
            }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.SpawnChance", e); }
        }

        foreach (GlobalNPC global in Globals.Templates)
        {
            if (!Has(global, NPCMethod.EditSpawnPool)) continue;
            try { global.EditSpawnPool(pool, spawner); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.EditSpawnPool", e); }
        }

        double total = 0;
        foreach (var entry in pool)
            if (entry.Key >= -65 && entry.Key < NPCCount && float.IsFinite(entry.Value) && entry.Value > 0) total += entry.Value;
        if (total <= 0) return null;

        double choice = Main.rand.NextDouble() * total;
        foreach (var entry in pool)
        {
            if (entry.Key < -65 || entry.Key >= NPCCount || !float.IsFinite(entry.Value) || entry.Value <= 0) continue;
            if (choice < entry.Value) return entry.Key;
            choice -= entry.Value;
        }

        return null;
    }

    public static int SpawnNPC(int type, int tileX, int tileY)
    {
        int index;
        ModNPC? own = GetNPC(type);
        try { index = own?.SpawnNPC(tileX, tileY) ?? NPC.NewNPC(NPC.GetSpawnSourceForNaturalSpawn(), tileX * 16 + 8, tileY * 16, type); }
        catch (Exception e)
        {
            ItemHooks.Report($"NPC {type}.SpawnNPC", e);
            return Main.maxNPCs;
        }

        if ((uint)index < (uint)Main.maxNPCs && Main.npc[index].active) NotifySpawn(Main.npc[index], tileX, tileY);
        return index;
    }

    internal static void NotifySpawn(NPC npc, int x, int y)
    {
        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.SpawnNPC)) continue;
            try { global!.SpawnNPC(npc.whoAmI, x, y); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.SpawnNPC", e); }
        }
    }

    public static void CanTownNPCSpawn(int numTownNPCs)
    {
        foreach (ModNPC? own in npcs)
        {
            if (own == null || !own.NPC.townNPC || !Has(own, NPCMethod.TownSpawn) || NPCHeadLoader.GetNPCHeadSlot(own.Type) < 0 || NPC.AnyNPCs(own.Type)) continue;
            try
            {
                if (!own.CanTownNPCSpawn(numTownNPCs)) continue;
                Main.townNPCCanSpawn[own.Type] = true;
                if (WorldGen.prioritizedTownNPCType == 0) WorldGen.prioritizedTownNPCType = own.Type;
            }
            catch (Exception e) { ItemHooks.Report($"{own.FullName}.CanTownNPCSpawn", e); }
        }
    }

    public static bool CheckConditions(int type)
    {
        ModNPC? own = GetNPC(type);
        if (!Has(own, NPCMethod.TownRoom)) return true;
        try { return own!.CheckConditions(WorldGen.roomX1, WorldGen.roomX2, WorldGen.roomY1, WorldGen.roomY2); }
        catch (Exception e)
        {
            ItemHooks.Report($"{own!.FullName}.CheckConditions", e);
            return true;
        }
    }

    public static string ModifyTypeName(NPC npc, string typeName)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCHook.ModifyTypeName))
        {
            try { own!.ModifyTypeName(ref typeName); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.ModifyTypeName", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCHook.ModifyTypeName)) continue;
            try { global!.ModifyTypeName(npc, ref typeName); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.ModifyTypeName", e); }
        }

        return typeName;
    }

    public static void ModifyHoverBoundingBox(NPC npc, ref Rectangle boundingBox)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCHook.ModifyHoverBoundingBox))
        {
            try { own!.ModifyHoverBoundingBox(ref boundingBox); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.ModifyHoverBoundingBox", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCHook.ModifyHoverBoundingBox)) continue;
            try { global!.ModifyHoverBoundingBox(npc, ref boundingBox); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.ModifyHoverBoundingBox", e); }
        }
    }

    public static bool PreHoverInteract(NPC npc, bool mouseIntersects)
    {
        bool result = true;
        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCHook.PreHoverInteract)) continue;
            try { result &= global!.PreHoverInteract(npc, mouseIntersects); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.PreHoverInteract", e); }
        }

        ModNPC? own = InstanceOf(npc);
        if (!result || !Has(own, NPCHook.PreHoverInteract)) return result;
        try { return own!.PreHoverInteract(mouseIntersects); }
        catch (Exception e)
        {
            ItemHooks.Report($"{own!.FullName}.PreHoverInteract", e);
            return true;
        }
    }

    public static List<string> ModifyNPCNameList(NPC npc, List<string> nameList)
    {
        foreach (GlobalNPC global in Globals.Templates)
        {
            if (!Has(global, NPCMethod.TownNames)) continue;
            try { if (global.AppliesToEntity(npc, false)) global.ModifyNPCNameList(npc, nameList); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.ModifyNPCNameList", e); }
        }

        return nameList;
    }

    public static bool UsesPartyHat(NPC npc)
    {
        ModNPC? own = InstanceOf(npc);
        if (!Has(own, NPCHook.UsesPartyHat)) return true;
        try { return own!.UsesPartyHat(); }
        catch (Exception e)
        {
            ItemHooks.Report($"{own!.FullName}.UsesPartyHat", e);
            return true;
        }
    }

    public static bool? CanChat(NPC npc)
    {
        bool? result = null;
        ModNPC? own = InstanceOf(npc);
        if (own != null)
        {
            try { result = own.CanChat(); }
            catch (Exception e) { ItemHooks.Report($"{own.FullName}.CanChat", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.TownChat)) continue;
            try
            {
                bool? value = global!.CanChat(npc);
                if (value == false) return false;
                if (value == true) result = true;
            }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.CanChat", e); }
        }

        return result;
    }

    public static void GetChat(NPC npc, ref string chat)
    {
        ModNPC? own = InstanceOf(npc);
        if (own != null)
        {
            try { chat = Lang.FormatChat(npc, own.GetChat()); }
            catch (Exception e) { ItemHooks.Report($"{own.FullName}.GetChat", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.TownChat)) continue;
            try { global!.GetChat(npc, ref chat); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.GetChat", e); }
        }
    }

    public static void RegisterChatButtons(NPC npc, NPCInteractionList interactions)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.TownButtons))
        {
            try { own!.RegisterChatButtons(interactions); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.RegisterChatButtons", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.TownButtons)) continue;
            try { global!.RegisterChatButtons(npc, interactions); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.RegisterChatButtons", e); }
        }
    }

    public static bool PreChatButtonClicked(NPCInteraction interaction)
    {
        if (interaction.TalkNPC is not NPC npc || npc.IsNull) return true;

        bool result = true;
        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.TownButtons)) continue;
            try { result &= global!.PreChatButtonClicked(npc, interaction); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.PreChatButtonClicked", e); }
        }

        return result;
    }

    public static void OnChatButtonClicked(NPCInteraction interaction)
    {
        if (interaction.TalkNPC is not NPC npc || npc.IsNull) return;

        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.TownButtons))
        {
            try { own!.OnChatButtonClicked(interaction); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.OnChatButtonClicked", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.TownButtons)) continue;
            try { global!.OnChatButtonClicked(npc, interaction); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.OnChatButtonClicked", e); }
        }
    }

    public static void AddShops(int type)
    {
        ModNPC? own = GetNPC(type);
        if (!Has(own, NPCMethod.TownShops)) return;
        try { own!.AddShops(); }
        catch (Exception e) { ItemHooks.Report($"{own!.FullName}.AddShops", e); }
    }

    public static void ModifyShop(NPCShop shop)
    {
        NPC sample = GetNPC(shop.NpcType)?.NPC ?? default;
        if (sample.IsNull) NPCLootHooks.TryGetSample(shop.NpcType, out sample);

        foreach (GlobalNPC global in Globals.Templates)
        {
            if (!Has(global, NPCMethod.TownShops)) continue;
            try { if (sample.IsNull || global.AppliesToEntity(sample, false)) global.ModifyShop(shop); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.ModifyShop", e); }
        }
    }

    public static void ModifyActiveShop(NPC npc, string shopName, Item[] items)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.TownShops))
        {
            try { own!.ModifyActiveShop(shopName, items); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.ModifyActiveShop", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.TownShops)) continue;
            try { global!.ModifyActiveShop(npc, shopName, items); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.ModifyActiveShop", e); }
        }
    }

    public static void SetupTravelShop(int[] shop, ref int nextSlot)
    {
        foreach (GlobalNPC global in Globals.Templates)
        {
            if (!Has(global, NPCMethod.TownShops)) continue;
            try { global.SetupTravelShop(shop, ref nextSlot); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.SetupTravelShop", e); }
        }
    }

    public static bool? CanGoToStatue(NPC npc, bool toKingStatue)
    {
        bool? result = null;
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCHook.CanGoToStatue))
        {
            try { result = own!.CanGoToStatue(toKingStatue); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.CanGoToStatue", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCHook.CanGoToStatue)) continue;
            try
            {
                if (global!.CanGoToStatue(npc, toKingStatue) is bool canGo)
                {
                    if (!canGo) return false;
                    result = true;
                }
            }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.CanGoToStatue", e); }
        }

        return result;
    }

    public static void OnGoToStatue(NPC npc, bool toKingStatue)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCHook.OnGoToStatue))
        {
            try { own!.OnGoToStatue(toKingStatue); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.OnGoToStatue", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCHook.OnGoToStatue)) continue;
            try { global!.OnGoToStatue(npc, toKingStatue); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.OnGoToStatue", e); }
        }
    }

    public static void BuffTownNPC(ref float damageMult, ref int defense)
    {
        foreach (GlobalNPC global in Globals.Templates)
        {
            if (!Has(global, NPCHook.BuffTownNPC)) continue;
            try { global.BuffTownNPC(ref damageMult, ref defense); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.BuffTownNPC", e); }
        }
    }

    public static bool ModifyDeathMessage(NPC npc, ref NetworkText customText, ref Color color)
    {
        foreach (GlobalNPC global in Globals.Templates)
        {
            if (!Has(global, NPCHook.ModifyDeathMessage)) continue;
            try
            {
                if (!global.ModifyDeathMessage(npc, ref customText, ref color)) return true;
            }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.ModifyDeathMessage", e); }
        }

        ModNPC? own = InstanceOf(npc);
        if (!Has(own, NPCHook.ModifyDeathMessage)) return false;
        try { return !own!.ModifyDeathMessage(ref customText, ref color); }
        catch (Exception e)
        {
            ItemHooks.Report($"{own!.FullName}.ModifyDeathMessage", e);
            return false;
        }
    }

    public static void TownNPCAttackStrength(NPC npc, ref int damage, ref float knockback)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.TownAttack))
        {
            try { own!.TownNPCAttackStrength(ref damage, ref knockback); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.TownNPCAttackStrength", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.TownAttack)) continue;
            try { global!.TownNPCAttackStrength(npc, ref damage, ref knockback); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.TownNPCAttackStrength", e); }
        }
    }

    public static void TownNPCAttackCooldown(NPC npc, ref int cooldown, ref int randExtraCooldown)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.TownAttack))
        {
            try { own!.TownNPCAttackCooldown(ref cooldown, ref randExtraCooldown); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.TownNPCAttackCooldown", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.TownAttack)) continue;
            try { global!.TownNPCAttackCooldown(npc, ref cooldown, ref randExtraCooldown); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.TownNPCAttackCooldown", e); }
        }
    }

    public static void TownNPCAttackProj(NPC npc, ref int projType, ref int attackDelay)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.TownAttack))
        {
            try { own!.TownNPCAttackProj(ref projType, ref attackDelay); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.TownNPCAttackProj", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.TownAttack)) continue;
            try { global!.TownNPCAttackProj(npc, ref projType, ref attackDelay); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.TownNPCAttackProj", e); }
        }
    }

    public static void TownNPCAttackProjSpeed(NPC npc, ref float multiplier, ref float gravityCorrection, ref float randomOffset)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.TownAttack))
        {
            try { own!.TownNPCAttackProjSpeed(ref multiplier, ref gravityCorrection, ref randomOffset); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.TownNPCAttackProjSpeed", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.TownAttack)) continue;
            try { global!.TownNPCAttackProjSpeed(npc, ref multiplier, ref gravityCorrection, ref randomOffset); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.TownNPCAttackProjSpeed", e); }
        }
    }

    public static void TownNPCAttackShoot(NPC npc, ref bool inBetweenShots)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.TownAttack))
        {
            try { own!.TownNPCAttackShoot(ref inBetweenShots); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.TownNPCAttackShoot", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.TownAttack)) continue;
            try { global!.TownNPCAttackShoot(npc, ref inBetweenShots); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.TownNPCAttackShoot", e); }
        }
    }

    public static void TownNPCAttackMagic(NPC npc, ref float auraLightMultiplier)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.TownAttack))
        {
            try { own!.TownNPCAttackMagic(ref auraLightMultiplier); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.TownNPCAttackMagic", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.TownAttack)) continue;
            try { global!.TownNPCAttackMagic(npc, ref auraLightMultiplier); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.TownNPCAttackMagic", e); }
        }
    }

    public static void TownNPCAttackSwing(NPC npc, ref int itemWidth, ref int itemHeight)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.TownAttack))
        {
            try { own!.TownNPCAttackSwing(ref itemWidth, ref itemHeight); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.TownNPCAttackSwing", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.TownAttack)) continue;
            try { global!.TownNPCAttackSwing(npc, ref itemWidth, ref itemHeight); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.TownNPCAttackSwing", e); }
        }
    }

    public static void DrawTownAttackGun(NPC npc, ref Texture2D item, ref Rectangle itemFrame, ref float scale, ref int horizontalHoldoutOffset)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.TownAttackDraw))
        {
            try { own!.DrawTownAttackGun(ref item, ref itemFrame, ref scale, ref horizontalHoldoutOffset); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.DrawTownAttackGun", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.TownAttackDraw)) continue;
            try { global!.DrawTownAttackGun(npc, ref item, ref itemFrame, ref scale, ref horizontalHoldoutOffset); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.DrawTownAttackGun", e); }
        }
    }

    public static void DrawTownAttackSwing(NPC npc, ref Texture2D item, ref Rectangle itemFrame, ref int itemSize, ref float scale, ref Vector2 offset)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.TownAttackDraw))
        {
            try { own!.DrawTownAttackSwing(ref item, ref itemFrame, ref itemSize, ref scale, ref offset); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.DrawTownAttackSwing", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.TownAttackDraw)) continue;
            try { global!.DrawTownAttackSwing(npc, ref item, ref itemFrame, ref itemSize, ref scale, ref offset); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.DrawTownAttackSwing", e); }
        }
    }

    public static bool ModifyCollisionData(NPC npc, Rectangle victimHitbox, ref int immunityCooldownSlot, ref float damageMultiplier, ref Rectangle npcHitbox)
    {
        MultipliableFloat damageMult = MultipliableFloat.One;
        bool result = true;
        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCHook.ModifyCollisionData)) continue;
            try { result &= global!.ModifyCollisionData(npc, victimHitbox, ref immunityCooldownSlot, ref damageMult, ref npcHitbox); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.ModifyCollisionData", e); }
        }

        ModNPC? own = InstanceOf(npc);
        if (result && Has(own, NPCHook.ModifyCollisionData))
        {
            try { result = own!.ModifyCollisionData(victimHitbox, ref immunityCooldownSlot, ref damageMult, ref npcHitbox); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.ModifyCollisionData", e); }
        }

        damageMultiplier *= damageMult.Value;
        return result;
    }

    public static bool NeedSaving(NPC npc)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCHook.NeedSaving))
        {
            try
            {
                if (own!.NeedSaving()) return true;
            }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.NeedSaving", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCHook.NeedSaving)) continue;
            try
            {
                if (global!.NeedSaving(npc)) return true;
            }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.NeedSaving", e); }
        }

        return false;
    }

    internal static string SaveText(NPC npc)
    {
        var saved = new TagCompound();
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCHook.SaveData))
        {
            var tag = new TagCompound();
            try { own!.SaveData(tag); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.SaveData", e); }
            if (tag.Count > 0) saved["data"] = tag;
        }

        var globals = new List<object>();
        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCHook.SaveData)) continue;
            var tag = new TagCompound();
            try { global!.SaveData(npc, tag); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.SaveData", e); }
            if (tag.Count == 0) continue;
            globals.Add(new TagCompound { ["mod"] = global!.Mod.Name, ["name"] = global.Name, ["data"] = tag });
        }

        if (globals.Count > 0) saved["globalData"] = globals;
        return saved.Count == 0 ? "" : TagJson.Write(saved);
    }

    internal static void LoadText(NPC npc, string text)
    {
        if (text.Length == 0) return;

        TagCompound saved = TagJson.Read(text);
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCHook.LoadData) && saved.TryGet("data", out TagCompound data))
        {
            try { own!.LoadData(data); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.LoadData", e); }
        }

        if (!saved.TryGet("globalData", out List<object> globals)) return;
        foreach (object entry in globals)
        {
            if (entry is not TagCompound tag || !tag.TryGet("data", out TagCompound globalData)) continue;
            string mod = tag.GetString("mod"), name = tag.GetString("name");
            foreach (GlobalNPC? global in Slots(npc))
            {
                if (!Has(global, NPCHook.LoadData) || global!.Mod.Name != mod || global.Name != name) continue;
                try { global.LoadData(npc, globalData); }
                catch (Exception e) { ItemHooks.Report($"{global.FullName}.LoadData", e); }
                break;
            }
        }
    }

    public static void ChatBubblePosition(NPC npc, ref Vector2 position, ref SpriteEffects spriteEffects)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCHook.ChatBubblePosition))
        {
            try { own!.ChatBubblePosition(ref position, ref spriteEffects); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.ChatBubblePosition", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCHook.ChatBubblePosition)) continue;
            try { global!.ChatBubblePosition(npc, ref position, ref spriteEffects); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.ChatBubblePosition", e); }
        }
    }

    public static void PartyHatPosition(NPC npc, ref Vector2 position, ref SpriteEffects spriteEffects)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCHook.PartyHatPosition))
        {
            try { own!.PartyHatPosition(ref position, ref spriteEffects); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.PartyHatPosition", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCHook.PartyHatPosition)) continue;
            try { global!.PartyHatPosition(npc, ref position, ref spriteEffects); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.PartyHatPosition", e); }
        }
    }

    public static void EmoteBubblePosition(NPC npc, ref Vector2 position, ref SpriteEffects spriteEffects)
    {
        ModNPC? own = InstanceOf(npc);
        if (Has(own, NPCMethod.EmoteBubblePosition))
        {
            try { own!.EmoteBubblePosition(ref position, ref spriteEffects); }
            catch (Exception e) { ItemHooks.Report($"{own!.FullName}.EmoteBubblePosition", e); }
        }

        foreach (GlobalNPC? global in Slots(npc))
        {
            if (!Has(global, NPCMethod.EmoteBubblePosition)) continue;
            try { global!.EmoteBubblePosition(npc, ref position, ref spriteEffects); }
            catch (Exception e) { ItemHooks.Report($"{global!.FullName}.EmoteBubblePosition", e); }
        }
    }
}
