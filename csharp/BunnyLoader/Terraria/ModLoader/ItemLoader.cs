using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Threading;
using BunnyLoader;
using BunnyLoader.Interop;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Terraria.DataStructures;
using Terraria.GameContent.Creative;
using Terraria.GameContent.Items;
using Terraria.Graphics.Shaders;
using Terraria.ID;
using Terraria.Localization;
using Terraria.ModLoader.Core;
using Terraria.ModLoader.IO;

namespace Terraria.ModLoader;

public static unsafe class ItemLoader
{
    static readonly object Gate = new();

    static ModItem?[] items = Array.Empty<ModItem?>();

    static int itemCount = ItemID.Count, registeredItemCount = ItemID.Count;

    public static int ItemCount => Volatile.Read(ref itemCount);

    internal static int RegisteredItemCount => Volatile.Read(ref registeredItemCount);

    static bool hooked;

    static readonly EntityInstances<ModItem> Instances = new();

    internal static readonly GlobalList<Item, GlobalItem> Globals = new();

    static readonly List<GameHandle> TemplatePins = new();

    static readonly Queue<(long Time, GameHandle Pin)> Kept = new();

    static readonly Dictionary<int, int> Research = new();

    static readonly Dictionary<string, int> UseStyles = new();

    public static int UseStyleCount { get; private set; } = ItemUseStyleID.Count;

    public static ModItem? GetItem(int type) => Get(type);

    internal static ModItem? Get(int type)
    {
        ModItem?[] all = Volatile.Read(ref items);
        uint index = (uint)(type - ItemID.Count);
        return index < (uint)all.Length ? all[index] : null;
    }

    internal static void Register(ModItem item)
    {
        string texture = ResolveTextureOrMissing(item, item.Texture);
        int type = Native(item, texture, DisplayNames(item), Tooltips(item));
        if (type == -1) throw new InvalidOperationException($"{item.FullName}: the mod already has an item named '{item.Name}'");
        if (type < 0) throw new InvalidOperationException($"{item.FullName}: registration failed ({type})");
        item.Type = type;
        if (type + 1 > Volatile.Read(ref itemCount)) Volatile.Write(ref itemCount, type + 1);
        if (type + 1 > Volatile.Read(ref registeredItemCount)) Volatile.Write(ref registeredItemCount, type + 1);

        EnsureHooked();
        EquipLoader.Autoload(item);
        ItemHooks.Install(item.GetType(), typeof(ModItem));
        PrefixLoader.WantRollable();
        lock (Gate)
        {
            int index = type - ItemID.Count;
            ModItem?[] all = items;
            if (index >= all.Length)
            {
                var grown = new ModItem?[Math.Max(index + 1, all.Length * 2)];
                Array.Copy(all, grown, all.Length);
                all = grown;
            }
            all[index] = item;
            Volatile.Write(ref items, all);
        }
    }

    internal static void RegisterGlobal(GlobalItem global)
    {
        Globals.Add(global);
        EnsureHooked();
        ItemHooks.Install(global.GetType(), typeof(GlobalItem));
    }

    public static int RegisterUseStyle(Mod mod, string useStyleName)
    {
        ArgumentException.ThrowIfNullOrEmpty(useStyleName);
        string key = mod.Name + "/" + useStyleName;
        lock (Gate)
        {
            if (UseStyles.ContainsKey(key)) throw new ArgumentException($"Item use style '{key}' is already registered.");
            if (UseStyleCount > byte.MaxValue) throw new InvalidOperationException("The mobile item use-style limit has been reached.");

            int style = UseStyleCount++;
            UseStyles.Add(key, style);
            return style;
        }
    }

    static void EnsureHooked()
    {
        lock (Gate)
        {
            if (hooked) return;

            On_Item.SetDefaults += SetDefaults;
            On_Item.Clone += Clone;
            On_Item.DeepClone += DeepClone;
            On_Item.DefaultToWhip += DefaultToWhip;
            On_ContentSamples.RefreshItemsOnWorldLoad += RefreshSamplesOnWorldLoad;
            Host.Native()->OnItemsInstalled(&ItemsInstalled);
            Host.Native()->OnItemData(&SaveItemData, &LoadItemData);
            Host.Native()->OnVisualItemCopy(&VisualItemCopied);
            hooked = true;
        }
    }

    [UnmanagedCallersOnly]
    static void ItemsInstalled(int first, int last)
    {
        if (last + 1 > Volatile.Read(ref itemCount)) Volatile.Write(ref itemCount, last + 1);
        EquipLoader.Install();
        for (int type = first; type <= last; type++)
        {
            ModItem? item = Get(type);
            if (item == null) continue;
            try
            {
                if (item.Entity.IsNull)
                {
                    Item template = Item.New();
                    TemplatePins.Add(new GameHandle(template.Pointer));
                    template.SetDefaults(type, default);
                    item.Entity = template;
                }
                item.SetupContent();
            }
            catch (Exception e)
            {
                Log.Error($"item {item.FullName}: SetStaticDefaults threw: {e}");
            }
        }
    }

    internal static void RefreshTooltips(IReadOnlySet<string> changedKeys)
    {
        foreach (ModItem? item in Volatile.Read(ref items))
        {
            if (item == null || !changedKeys.Contains(item.GetLocalizationKey(nameof(ModItem.Tooltip)))) continue;
            byte* tooltip = Host.Utf8(Tooltips(item));
            try { Host.Native()->SetItemTooltip(item.Type, tooltip); }
            finally { Host.FreeUtf8(tooltip); }
        }
    }

    static string DisplayNames(ModItem item) => Localized(item, item.DisplayName, nameof(ModItem.DisplayName));

    static string Tooltips(ModItem item) => Localized(item, item.Tooltip, nameof(ModItem.Tooltip));

    static string Localized(ModItem item, LocalizedText text, string property)
    {
        if (item.GetType().GetProperty(property)!.DeclaringType == typeof(ModItem))
        {
            var texts = LocalizationLoader.Texts(item.Mod, item.GetLocalizationKey(property));
            if (texts.Count > 0) return LocalizationLoader.Pack(texts);
        }

        return text.IsNull ? "" : text.Value ?? "";
    }

    static int Native(ModItem item, string texture, string displayName, string tooltip)
    {
        byte* mod = Host.Utf8(item.Mod.Uid), name = Host.Utf8(item.Name), tex = Host.Utf8(texture);
        byte* dn = Host.Utf8(displayName), tip = Host.Utf8(tooltip);
        try { return Host.Native()->RegisterItem(mod, name, tex, dn, tip); }
        finally
        {
            Host.FreeUtf8(mod);
            Host.FreeUtf8(name);
            Host.FreeUtf8(tex);
            Host.FreeUtf8(dn);
            Host.FreeUtf8(tip);
        }
    }

    internal static string ResolveTextureOrMissing(ModType content, string path)
    {
        try { return ResolveTexture(content, path, true); }
        catch (FileNotFoundException e)
        {
            Log.Error($"{e.Message}; drawing a placeholder instead");
            return "";
        }
    }

    internal static string ResolveTexture(ModType content, string path, bool vanilla = false)
    {
        string texture = path.Replace('\\', '/');
        if (vanilla && texture.StartsWith("Terraria/", StringComparison.Ordinal)) return texture;
        if (!texture.EndsWith(".png", StringComparison.OrdinalIgnoreCase)) texture += ".png";
        if (Path.IsPathRooted(texture))
        {
            if (File.Exists(texture)) return texture;
        }
        else
        {
            string direct = Path.Combine(content.Mod.Folder, texture);
            if (File.Exists(direct)) return direct;
            int slash = texture.IndexOf('/');
            if (slash > 0)
            {
                string withoutMod = Path.Combine(content.Mod.Folder, texture.Substring(slash + 1));
                if (File.Exists(withoutMod)) return withoutMod;
            }
        }

        throw new FileNotFoundException($"{content.FullName}: texture '{path}' not found in {content.Mod.Folder}");
    }

    internal static ModItem? InstanceOf(Item item)
    {
        if (item.IsNull) return null;
        int type = item.type;
        ModItem? template = Get(type);
        if (template == null) return null;
        ModItem? current = Instances.Get(item.Pointer);
        return current != null && current.Type == type ? current : Bind(template, item);
    }

    static ModItem Bind(ModItem template, Item item)
    {
        ModItem instance = template.NewInstance(item);
        instance.Type = template.Type;
        Instances.Set(item.Pointer, instance);
        return instance;
    }

    internal static void KeepAlive(Item item)
    {
        long now = Environment.TickCount64;
        lock (Kept)
        {
            while (Kept.Count > 0 && now - Kept.Peek().Time > 10000) Kept.Dequeue().Pin.Dispose();
            Kept.Enqueue((now, new GameHandle(item.Pointer)));
        }
    }

    static Item Clone(On_Item.orig_Clone orig, Item self) => CopyInstances(self, orig(self));

    static Item DeepClone(On_Item.orig_DeepClone orig, Item self) => CopyInstances(self, orig(self));

    [UnmanagedCallersOnly]
    static void VisualItemCopied(IntPtr source, IntPtr destination)
    {
        try { CopyInstances(new Item(source), new Item(destination)); }
        catch (Exception e) { Log.Error($"visual item copy threw: {e}"); }
    }

    internal static void KeepInstances(Item original, Item copy) => CopyInstances(original, copy);

    static Item CopyInstances(Item self, Item copy)
    {
        if (copy.IsNull || copy == self) return copy;

        ModItem? source = Instances.Get(self.Pointer);
        if (source != null && source.Type == copy.type)
        {
            try
            {
                ModItem cloned = source.Clone(copy);
                cloned.Type = source.Type;
                Instances.Set(copy.Pointer, cloned);
            }
            catch (Exception e)
            {
                Log.Error($"item {source.FullName}: Clone threw: {e}");
            }
        }

        Globals.Clone(self, copy);
        return copy;
    }

    static void SetDefaults(On_Item.orig_SetDefaults orig, Item self, int type, ItemVariant variant)
    {
        ModItem? template = Get(type);
        if (template == null)
        {
            orig(self, type, variant);
            if (Instances.Count > 0) Instances.Set(self.Pointer, null);
            if (Globals.Count == 0) return;
            if (self.type == 0)
            {
                Globals.Clear(self);
                return;
            }
            Globals.Finish(self, Globals.Begin(self));
            IntPtr previous = DamageClassLoader.Defaulting;
            DamageClassLoader.Defaulting = self.Pointer;
            try { GlobalSetDefaults(self); }
            finally { DamageClassLoader.Defaulting = previous; }
            return;
        }

        NativeApi* api = Host.Native();
        api->PrepareItem(self.Pointer, type);
        self.maxStack = 1;
        var materials = ItemID.Sets.IsAMaterial;
        self.material = (uint)type < (uint)materials.Length && materials[type];
        EquipLoader.Install();
        EquipLoader.Apply(self, type);
        ModItem instance = Bind(template, self);
        GlobalItem?[]? slots = Globals.Begin(self);
        IntPtr outer = DamageClassLoader.Defaulting;
        DamageClassLoader.Defaulting = self.Pointer;
        try
        {
            try
            {
                self.dye = (byte)GameShaders.Armor.GetShaderIdFromItemId(type);
                self.hairDye = GameShaders.Hair.GetShaderIdFromItemId(type);
                instance.AutoDefaults();
                instance.SetDefaults();
            }
            catch (Exception e)
            {
                Log.Error($"item {template.FullName}: SetDefaults threw: {e}");
            }
            Globals.Finish(self, slots);
            api->FinishItem(self.Pointer, type);
            GlobalSetDefaults(self);
        }
        finally { DamageClassLoader.Defaulting = outer; }
    }

    static void GlobalSetDefaults(Item item)
    {
        GlobalItem?[]? slots = Globals.Slots(item);
        if (slots == null) return;

        foreach (GlobalItem? global in slots)
        {
            if (global == null) continue;
            try
            {
                global.SetDefaults(item);
            }
            catch (Exception e)
            {
                Log.Error($"{global.FullName}: SetDefaults threw: {e}");
            }
        }
    }

    internal static void CloneDefaults(Item item, int typeToClone)
    {
        int type = item.type;
        bool material = item.material;
        ModItem? instance = Instances.Get(item.Pointer);
        GlobalItem?[]? slots = Globals.Slots(item);
        item.SetDefaults(typeToClone, default);
        item.type = type;
        item.material = material;
        Instances.Set(item.Pointer, instance);
        Globals.Restore(item, slots);
    }

    static void DefaultToWhip(On_Item.orig_DefaultToWhip orig, Item self, int projectileId, int dmg, float kb, float shootspeed, int animationTotalTime)
    {
        orig(self, projectileId, dmg, kb, shootspeed, animationTotalTime);
        if (self.type >= ItemID.Count) self.DamageType = DamageClass.SummonMeleeSpeed;
    }

    static void RefreshSamplesOnWorldLoad(On_ContentSamples.orig_RefreshItemsOnWorldLoad orig)
    {
        if (ItemCount <= ItemID.Count)
        {
            orig();
            return;
        }

        var samples = new GameDictionary(ContentSamples.ItemsByType_);
        if (samples.IsNull)
        {
            orig();
            return;
        }

        for (int type = 0; type < ItemID.Count; type++)
        {
            if (!samples.TryGetValue(type, out Item sample) || sample.IsNull) continue;
            sample.ToolTip = default;
            sample.SetDefaults(type, default(ItemVariant));
        }
    }

    internal static void OnCreated(Item item, ItemCreationContext context)
    {
        if (item.IsNull) return;

        if (ItemHooks.ModItemOf(item) is ModItem modItem)
        {
            try { modItem.OnCreated(context); }
            catch (Exception e) { ItemHooks.Report($"{modItem.FullName}.OnCreated", e); }
        }

        foreach (GlobalItem? global in ItemHooks.GlobalsOf(item))
        {
            if (global == null) continue;
            try { global.OnCreated(item, context); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.OnCreated", e); }
        }
    }

    internal static int ResearchUnlockCount(int type)
    {
        IntPtr table = Sacrifices();
        if (table == IntPtr.Zero) return 0;

        IntPtr fn = DictionaryMethod(table, "bool TryGetValue(int key, out int value)", out IntPtr info);
        int value = 0;
        var call = GameCall.Returning(RetKind.Int);
        call.Arg(table);
        call.Arg(type);
        call.Arg((IntPtr)(&value));
        call.Arg(info);
        return (call.Invoke(fn) & 0xFF) != 0 ? value : 0;
    }

    internal static void SetResearchUnlockCount(int type, int count)
    {
        lock (Research) Research[type] = count;
        ApplyResearch(type, count);
        ItemHooks.Once("Research", () => On_CreativeItemSacrificesCatalog.Initialize += SacrificesInitialize);
    }

    static void SacrificesInitialize(On_CreativeItemSacrificesCatalog.orig_Initialize orig, CreativeItemSacrificesCatalog self)
    {
        orig(self);
        KeyValuePair<int, int>[] all;
        lock (Research) all = Research.ToArray();
        foreach ((int type, int count) in all)
        {
            try { ApplyResearch(type, count); }
            catch (Exception e) { Log.Error($"ResearchUnlockCount {type}: {e.Message}"); }
        }
    }

    static void ApplyResearch(int type, int count)
    {
        IntPtr table = Sacrifices();
        if (table == IntPtr.Zero) return;

        IntPtr fn = DictionaryMethod(table, count < 1 ? "bool Remove(int key)" : "void set_Item(int key, int value)", out IntPtr info);
        var call = GameCall.Returning(RetKind.Int);
        call.Arg(table);
        call.Arg(type);
        if (count >= 1) call.Arg(count);
        call.Arg(info);
        call.Invoke(fn);
    }

    static IntPtr Sacrifices() => CreativeItemSacrificesCatalog.Instance.SacrificeCountNeededByItemId.Pointer;

    static IntPtr DictionaryMethod(IntPtr dictionary, string signature, out IntPtr info)
    {
        IntPtr klass = *(IntPtr*)dictionary;
        byte* s = Host.Utf8(signature);
        try { info = Host.Native()->FindMethodBySignature(klass, s); }
        finally { Host.FreeUtf8(s); }
        if (info == IntPtr.Zero) throw new MissingMethodException($"Dictionary<int, int>: '{signature}' not found");

        return Host.Native()->MethodPointer(info);
    }

    public static void HoldoutOrigin(Player player, ref Vector2 origin) => HoldoutOrigin(player.HeldItem, player, ref origin);

    internal static void HoldoutOrigin(Item item, Player player, ref Vector2 origin)
    {
        Vector2 modOrigin = default;
        if (ItemHooks.ModItemOf(item) is ModItem modItem)
        {
            try { modOrigin = modItem.HoldoutOrigin() ?? modOrigin; }
            catch (Exception e) { ItemHooks.Report($"{modItem.FullName}.HoldoutOrigin", e); }
        }

        foreach (GlobalItem? global in ItemHooks.GlobalsOf(item))
        {
            if (global == null) continue;
            try { modOrigin = global.HoldoutOrigin(item.type) ?? modOrigin; }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.HoldoutOrigin", e); }
        }

        modOrigin.X *= player.direction;
        modOrigin.Y *= -player.gravDir;
        origin += modOrigin;
    }

    public static bool CanStack(Item destination, Item source)
    {
        if (destination.IsNull || source.IsNull || destination == source || destination.type != source.type || destination.prefix != source.prefix) return false;

        short[] overriding = Globals.Overriding(nameof(GlobalItem.CanStack));
        if (overriding.Length > 0)
        {
            GlobalItem?[]? slots = Globals.Slots(destination);
            foreach (short index in overriding)
            {
                if (ItemHooks.Applied(slots, index) is not GlobalItem global) continue;
                try { if (!global.CanStack(destination, source)) return false; }
                catch (Exception e)
                {
                    ItemHooks.Report($"{global.FullName}.CanStack", e);
                    return false;
                }
            }
        }

        try { return ItemHooks.Overrider(destination, destination.type, nameof(ModItem.CanStack))?.CanStack(source) ?? true; }
        catch (Exception e)
        {
            ItemHooks.Report("ModItem.CanStack", e);
            return false;
        }
    }

    public static bool CanStackInWorld(WorldItem destination, WorldItem source)
    {
        Item item = destination.inner;
        short[] overriding = Globals.Overriding(nameof(GlobalItem.CanStackInWorld));
        if (overriding.Length > 0)
        {
            GlobalItem?[]? slots = Globals.Slots(item);
            foreach (short index in overriding)
            {
                if (ItemHooks.Applied(slots, index) is not GlobalItem global) continue;
                try { if (!global.CanStackInWorld(destination, source)) return false; }
                catch (Exception e)
                {
                    ItemHooks.Report($"{global.FullName}.CanStackInWorld", e);
                    return false;
                }
            }
        }

        try { return item.IsNull || (ItemHooks.Overrider(item, item.type, nameof(ModItem.CanStackInWorld))?.CanStackInWorld(destination, source) ?? true); }
        catch (Exception e)
        {
            ItemHooks.Report("ModItem.CanStackInWorld", e);
            return false;
        }
    }

    public static void OnStack(Item destination, Item source, int numToTransfer) => Notify(destination, source, numToTransfer, false);

    internal static void NotifySplit(Item destination, Item source, int count) => Notify(destination, source, count, true);

    static void Notify(Item destination, Item source, int count, bool split)
    {
        string method = split ? nameof(GlobalItem.SplitStack) : nameof(GlobalItem.OnStack);
        short[] overriding = Globals.Overriding(method);
        if (overriding.Length > 0)
        {
            GlobalItem?[]? slots = Globals.Slots(destination);
            foreach (short index in overriding)
            {
                if (ItemHooks.Applied(slots, index) is not GlobalItem global) continue;
                try { if (split) global.SplitStack(destination, source, count); else global.OnStack(destination, source, count); }
                catch (Exception e) { ItemHooks.Report($"{global.FullName}.Stack", e); }
            }
        }

        try
        {
            ModItem? mod = destination.IsNull ? null : ItemHooks.Overrider(destination, destination.type, method);
            if (split) mod?.SplitStack(source, count); else mod?.OnStack(source, count);
        }
        catch (Exception e) { ItemHooks.Report("ModItem.Stack", e); }
    }

    public static bool TryStackItems(Item destination, Item source, out int numTransferred, bool infiniteSource = false)
    {
        numTransferred = 0;
        if (!CanStack(destination, source)) return false;

        StackItems(destination, source, out numTransferred, infiniteSource);
        return true;
    }

    public static void StackItems(Item destination, Item source, out int numTransferred, bool infiniteSource = false, int numToTransfer = -1)
    {
        numTransferred = Math.Min(Math.Max(0, destination.maxStack - destination.stack), source.stack);
        if (numToTransfer >= 0) numTransferred = Math.Min(numTransferred, numToTransfer);
        if (numTransferred <= 0) return;

        OnStack(destination, source, numTransferred);
        destination.stack += numTransferred;
        if (!infiniteSource) source.stack -= numTransferred;
    }

    public static void SplitStack(Item destination, Item source, int numToTransfer)
    {
        if (numToTransfer <= 0 || numToTransfer >= source.stack) throw new ArgumentOutOfRangeException(nameof(numToTransfer));

        destination.stack = 0;
        destination.favorited = false;
        NotifySplit(destination, source, numToTransfer);
        destination.stack += numToTransfer;
        source.stack -= numToTransfer;
    }

    public static Item TransferWithLimit(Item source, int limit)
    {
        if (limit <= 0) throw new ArgumentOutOfRangeException(nameof(limit));

        Item destination = source.Clone();
        if (source.stack <= limit) source.TurnToAir();
        else SplitStack(destination, source, limit);
        return destination;
    }

    public static bool ReforgePrice(Item item, ref long reforgePrice, ref bool canApplyDiscount)
    {
        bool apply = true;
        if (ItemHooks.ModItemOf(item) is ModItem modItem)
        {
            try { apply &= modItem.ReforgePrice(ref reforgePrice, ref canApplyDiscount); }
            catch (Exception e) { ItemHooks.Report($"{modItem.FullName}.ReforgePrice", e); }
        }

        foreach (GlobalItem? global in ItemHooks.GlobalsOf(item))
        {
            if (global == null) continue;
            try { apply &= global.ReforgePrice(item, ref reforgePrice, ref canApplyDiscount); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.ReforgePrice", e); }
        }

        return apply;
    }

    public static bool CanReforge(Item item)
    {
        bool can = true;
        if (ItemHooks.ModItemOf(item) is ModItem modItem)
        {
            try { can &= modItem.CanReforge(); }
            catch (Exception e) { ItemHooks.Report($"{modItem.FullName}.CanReforge", e); }
        }

        foreach (GlobalItem? global in ItemHooks.GlobalsOf(item))
        {
            if (global == null) continue;
            try { can &= global.CanReforge(item); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.CanReforge", e); }
        }

        return can;
    }

    public static void PreReforge(Item item)
    {
        if (item.IsNull) return;

        if (ItemHooks.ModItemOf(item) is ModItem modItem)
        {
            try { modItem.PreReforge(); }
            catch (Exception e) { ItemHooks.Report($"{modItem.FullName}.PreReforge", e); }
        }

        foreach (GlobalItem? global in ItemHooks.GlobalsOf(item))
        {
            if (global == null) continue;
            try { global.PreReforge(item); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.PreReforge", e); }
        }
    }

    public static void PostReforge(Item item)
    {
        if (item.IsNull) return;

        if (ItemHooks.ModItemOf(item) is ModItem modItem)
        {
            try { modItem.PostReforge(); }
            catch (Exception e) { ItemHooks.Report($"{modItem.FullName}.PostReforge", e); }
        }

        foreach (GlobalItem? global in ItemHooks.GlobalsOf(item))
        {
            if (global == null) continue;
            try { global.PostReforge(item); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.PostReforge", e); }
        }
    }

    public static void ApplyPrefix(Item item, int pre)
    {
        if (ItemHooks.ModItemOf(item) is ModItem modItem)
        {
            try { modItem.ApplyPrefix(pre); }
            catch (Exception e) { ItemHooks.Report($"{modItem.FullName}.ApplyPrefix", e); }
        }

        foreach (GlobalItem? global in ItemHooks.GlobalsOf(item))
        {
            if (global == null) continue;
            try { global.ApplyPrefix(item, pre); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.ApplyPrefix", e); }
        }
    }

    public static void CaughtFishStack(Item item)
    {
        int stack = item.stack;
        if (ItemHooks.ModItemOf(item) is ModItem modItem)
        {
            try { modItem.CaughtFishStack(ref stack); }
            catch (Exception e) { ItemHooks.Report($"{modItem.FullName}.CaughtFishStack", e); }
        }

        foreach (GlobalItem? global in ItemHooks.GlobalsOf(item))
        {
            if (global == null) continue;
            try { global.CaughtFishStack(item.type, ref stack); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.CaughtFishStack", e); }
        }

        item.stack = stack;
    }

    public static void IsAnglerQuestAvailable(int itemID, ref bool notAvailable)
    {
        if (Get(itemID) is ModItem modItem)
            notAvailable |= !modItem.IsAnglerQuestAvailable();
        foreach (GlobalItem g in Globals.Templates)
            notAvailable |= !g.IsAnglerQuestAvailable(itemID);
    }

    public static string? AnglerChat(int type)
    {
        string chat = "";
        string catchLocation = "";
        Get(type)?.AnglerQuestChat(ref chat, ref catchLocation);
        foreach (GlobalItem g in Globals.Templates)
            g.AnglerChat(type, ref chat, ref catchLocation);
        if (string.IsNullOrEmpty(chat) || string.IsNullOrEmpty(catchLocation))
            return null;

        return chat + "\n\n(" + catchLocation + ")";
    }

    internal static void ModifyFishingLine(Projectile projectile, Player player, ref float polePosX, ref float polePosY, ref Color lineColor)
    {
        Item item = player.inventory[player.selectedItem];
        if (ItemHooks.ModItemOf(item) is not ModItem m) return;

        Vector2 lineOriginOffset = Vector2.Zero;
        try { m.ModifyFishingLine(projectile, ref lineOriginOffset, ref lineColor); }
        catch (Exception e) { ItemHooks.Report($"{m.FullName}.ModifyFishingLine", e); }
        polePosX += lineOriginOffset.X * player.direction;
        if (player.direction < 0) polePosX -= 13f;
        polePosY += lineOriginOffset.Y * player.gravDir;
    }

    public static void ModifyItemDraw(Item item, PlayerDrawSet drawInfo, DrawData drawData, DrawData? coloredDrawData, DrawData? glowmaskDrawData)
    {
        foreach (GlobalItem? global in ItemHooks.GlobalsOf(item))
        {
            if (global == null) continue;
            try { global.PreModifyItemDraw(item, ref drawInfo, ref drawData, ref coloredDrawData, ref glowmaskDrawData); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.PreModifyItemDraw", e); }
        }

        bool draw = true;
        if (ItemHooks.ModItemOf(item) is ModItem modItem)
        {
            try { draw = modItem.ModifyItemDraw(ref drawInfo, ref drawData, ref coloredDrawData, ref glowmaskDrawData); }
            catch (Exception e) { ItemHooks.Report($"{modItem.FullName}.ModifyItemDraw", e); }
        }

        if (draw)
        {
            drawInfo.DrawDataCache.Add(drawData);
            if (coloredDrawData.HasValue)
                drawInfo.DrawDataCache.Add(coloredDrawData.Value);
            if (glowmaskDrawData.HasValue)
                drawInfo.DrawDataCache.Add(glowmaskDrawData.Value);
        }

        foreach (GlobalItem? global in ItemHooks.GlobalsOf(item))
        {
            if (global == null) continue;
            try { global.PostModifyItemDraw(item, ref drawInfo, drawData, coloredDrawData, glowmaskDrawData); }
            catch (Exception e) { ItemHooks.Report($"{global.FullName}.PostModifyItemDraw", e); }
        }
    }

    [UnmanagedCallersOnly]
    static int SaveItemData(IntPtr itemPointer, byte* current, IntPtr sink)
    {
        ModItem? instance = null;
        try
        {
            instance = InstanceOf(new Item(itemPointer));
            if (instance == null) return 1;
            string text = SavedText(instance) ?? Marshal.PtrToStringUTF8((IntPtr)current) ?? "";
            byte* utf8 = Host.Utf8(text);
            try { Host.Native()->WriteString(sink, utf8); }
            finally { Host.FreeUtf8(utf8); }
            return 1;
        }
        catch (Exception e)
        {
            Log.Error($"item {instance?.FullName ?? "?"}: SaveData threw: {e}");
            return 0;
        }
    }

    [UnmanagedCallersOnly]
    static int LoadItemData(IntPtr itemPointer, byte* data)
    {
        ModItem? instance = null;
        try
        {
            instance = InstanceOf(new Item(itemPointer));
            if (instance == null) return 1;
            LoadText(instance, Marshal.PtrToStringUTF8((IntPtr)data) ?? "");
            return 1;
        }
        catch (Exception e)
        {
            Log.Error($"item {instance?.FullName ?? "?"}: LoadData threw (its saved data is kept as it was): {e}");
            return 0;
        }
    }

    internal static string? SavedText(ModItem instance)
    {
        if (instance.LoadFailed) return instance.SavedData;

        var tag = new TagCompound();
        if (Overrides(instance, nameof(ModItem.SaveData))) instance.SaveData(tag);
        var globalData = new TagCompound();
        foreach (GlobalItem? global in ItemHooks.GlobalsOf(instance.Item))
        {
            if (global == null || !ItemHooks.Wants(global, nameof(GlobalItem.SaveData))) continue;
            var saved = new TagCompound();
            global.SaveData(instance.Item, saved);
            if (saved.Count > 0) globalData[global.FullName] = saved;
        }

        if (globalData.Count > 0) tag["BunnyLoader:GlobalItems"] = globalData;
        string text = tag.Count == 0 ? "" : TagJson.Write(tag);
        instance.SavedData = text;
        return text;
    }

    internal static void LoadText(ModItem instance, string text)
    {
        instance.SavedData = text;
        instance.LoadFailed = true;
        TagCompound tag = text.Length == 0 ? new TagCompound() : TagJson.Read(text);
        if (Overrides(instance, nameof(ModItem.LoadData))) instance.LoadData(tag);
        if (tag.TryGet<TagCompound>("BunnyLoader:GlobalItems", out var globalData))
        {
            foreach (GlobalItem? global in ItemHooks.GlobalsOf(instance.Item))
            {
                if (global == null || !ItemHooks.Wants(global, nameof(GlobalItem.LoadData))) continue;
                global.LoadData(instance.Item, globalData.Get<TagCompound>(global.FullName) ?? new TagCompound());
            }
        }

        instance.LoadFailed = false;
    }

    internal static bool Overrides(ModItem item, string method) =>
        item.GetType().GetMethod(method, new[] { typeof(TagCompound) })!.DeclaringType != typeof(ModItem);
}
