using System;
using System.Collections.Generic;
using BunnyLoader.Interop;
using Microsoft.Xna.Framework;
using Terraria.DataStructures;
using Terraria.Localization;
using Terraria.ModLoader;
using Terraria.ModLoader.Core;

namespace Terraria;

public readonly partial struct Item : IEntityWithGlobals<GlobalItem>
{
    public Item(int setDefaultsToType, int stack = 1, int prefix = 0)
    {
        Item item = New();
        ItemLoader.KeepAlive(item);
        item.SetDefaults(setDefaultsToType, default);
        if (item.type > 0)
        {
            item.stack = stack;
            if (prefix > 0) item.Prefix(prefix);
        }

        Pointer = item.Pointer;
    }

    public ModItem? ModItem => ItemLoader.InstanceOf(this);

    public IReadOnlyList<GlobalItem> EntityGlobals => ItemLoader.Globals.Of(this);

    public T GetGlobalItem<T>() where T : GlobalItem => ItemLoader.Globals.Get<T>(this);

    public T GetGlobalItem<T>(T baseInstance) where T : GlobalItem => ItemLoader.Globals.Get(this, baseInstance);

    public bool TryGetGlobalItem<T>(out T result) where T : GlobalItem => ItemLoader.Globals.TryGet(this, out result);

    public WorldItem GetWorldItem() => ItemPickupHooks.WorldItemOf(this);

    public void CloneDefaults(int TypeToClone) => ItemLoader.CloneDefaults(this, TypeToClone);

    public void DefaultToPlaceableWall(int wallToPlace) => DefaultToPlaceableWall_((ushort)wallToPlace);

    public void DefaultToTorch(int tileIDToPlace, int tileStyleToPlace, bool allowWaterPlacement = false)
    {
        DefaultToTorch(tileStyleToPlace, allowWaterPlacement);
        createTile = tileIDToPlace;
    }

    public void DefaultToMusicBox(int tileIDToPlace, int style = 0)
    {
        DefaultToMusicBox(style);
        createTile = tileIDToPlace;
        placeStyle = style;
    }

    public int ResearchUnlockCount
    {
        get => ItemLoader.ResearchUnlockCount(type);
        set => ItemLoader.SetResearchUnlockCount(type, value);
    }

    public DamageClass DamageType
    {
        get => DamageClassLoader.ItemClass(this);
        set => DamageClassLoader.SetItemClass(this, value);
    }

    public bool attackSpeedOnlyAffectsWeaponAnimation
    {
        get => DamageClassLoader.AnimationOnly(type);
        set => DamageClassLoader.SetAnimationOnly(type, value);
    }

    public bool CountsAsClass<T>() where T : DamageClass => CountsAsClass(ModContent.GetInstance<T>());

    public bool CountsAsClass(DamageClass damageClass) => DamageType.CountsAsClass(damageClass);

    public bool StopAnimationOnHurt
    {
        get => ItemUseState.StopOnHurt(this);
        set => ItemUseState.SetStopOnHurt(this, value);
    }

    public void NetStateChanged()
    {
        if (Main.netMode == 0) return;

        Player player = Main.LocalPlayer;
        if (!player.IsNull)
        {
            var inventory = player.inventory;
            for (int slot = 0; slot < inventory.Length; slot++)
            {
                if (inventory[slot] != this) continue;
                NetMessage.SendData(5, -1, -1, default(NetworkText), player.whoAmI, slot, prefix, 0, 0, 0, 0);
                return;
            }
        }

        WorldItem world = GetWorldItem();
        if (!world.IsNull) NetMessage.SendData(21, -1, -1, default(NetworkText), world.whoAmI, 0, 0, 0, 0, 0, 0);
    }

    public static int NewItem(IEntitySource source, Rectangle rectangle, int type, int stack = 1, int prefix = 0, NewItemOwnership ownership = NewItemOwnership.None) =>
        NewItem(source, new Vector2(rectangle.X + rectangle.Width / 2f, rectangle.Y + rectangle.Height / 2f), type, stack, prefix, ownership);

    public static int NewItem(IEntitySource source, Vector2 position, Vector2 size, int type, int stack = 1, int prefix = 0, NewItemOwnership ownership = NewItemOwnership.None) =>
        NewItem(source, new Vector2(position.X + size.X / 2f, position.Y + size.Y / 2f), type, stack, prefix, ownership);

    public static void RequestNewItem(IEntitySource source, Vector2 center, int type, int stack = 1, int prefix = 0, NewItemOwnership ownership = NewItemOwnership.None) =>
        RequestNewItem(source, center, type, stack, prefix, ownership, default, default(NewItemModifier));

    public readonly partial struct NewItemModifier
    {
        static MethodRef invokeMethod;
        static readonly int[] InvokeLayout = { -1, -1 };
        static VirtualCache? invokeCache;

        public void Invoke(WorldItem item)
        {
            if (IsNull) throw new NullReferenceException("Item.NewItemModifier.Invoke: game delegate is null.");

            ref readonly MethodRef method = ref GameInterop.Method(ref invokeMethod, Class, "void Invoke(WorldItem item)", InvokeLayout);
            var target = GameInterop.Virtual(ref invokeCache, in method, Pointer);
            var call = GameCall.Returning(RetKind.Int);
            call.Arg(Pointer);
            call.Arg(item.Pointer);
            call.Arg(target.Info);
            call.Invoke(target.Fn);
        }
    }
}
