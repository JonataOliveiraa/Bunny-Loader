using System;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Terraria.Audio;
using Terraria.ModLoader.Core;
using Terraria.UI;

namespace Terraria.GameContent.UI.Elements;

/// <summary>
/// Slot de UI ligado ao inventário: arrastar do inventário pra ele e dele
/// pro inventário, trocar, juntar stack. O item mora onde o mod mandar
/// (get/set); o slot só desenha e transfere usando o Main.mouseItem do
/// jogo como fonte única — nunca existe cópia na mão e no slot ao mesmo
/// tempo. Enquanto um slot está visível numa janela com
/// BlockGameTouchControls, o botão do inventário é liberado (andar,
/// mirar e pular continuam bloqueados).
/// </summary>
public class UIItemSlot : UIElement
{
    readonly Func<Item> getItem;
    readonly Action<Item> setItem;

    public UIItemSlot(Func<Item> getItem, Action<Item> setItem)
    {
        this.getItem = getItem ?? throw new ArgumentNullException(nameof(getItem));
        this.setItem = setItem ?? throw new ArgumentNullException(nameof(setItem));
        Width.Set(52f, 0f);
        Height.Set(52f, 0f);
        MinWidth.Set(52f, 0f);
        MinHeight.Set(52f, 0f);
    }

    public UIItemSlot(Item[] items, int index)
        : this(() => items[index], item => items[index] = item) { }

    public Item Item
    {
        get => Normalize(getItem());
        set => setItem(Normalize(value));
    }

    public bool IsEmpty => Item.IsAir;

    public Func<Item, bool>? CanAcceptItem { get; set; }
    public int MaxStack { get; set; }
    public bool AllowPlace { get; set; } = true;
    public bool AllowTake { get; set; } = true;
    public bool AllowSwap { get; set; } = true;
    public bool ShowTooltip { get; set; } = true;

    public event Action<Item, Item>? OnItemChanged;
    public event Action<Item>? OnItemPlaced;
    public event Action<Item>? OnItemTaken;

    static Item Normalize(Item item)
    {
        if (item.IsNull) return new Item();
        if (!item.IsAir && item.stack <= 0) item.TurnToAir();
        return item;
    }

    int Limit(Item item)
    {
        int limit = item.maxStack > 0 ? item.maxStack : 1;
        if (MaxStack > 0) limit = Math.Min(limit, MaxStack);
        return Math.Max(1, limit);
    }

    bool Accepts(Item item)
    {
        if (item.IsAir) return true;
        if (CanAcceptItem == null) return true;
        try { return CanAcceptItem(item); }
        catch (Exception e) { ItemHooks.Report("UIItemSlot.CanAcceptItem", e); return false; }
    }

    void Changed(Item before, Item after)
    {
        try
        {
            OnItemChanged?.Invoke(before, after);
            if (!after.IsAir && (before.IsAir || before.type != after.type)) OnItemPlaced?.Invoke(after);
            if (before.IsAir == false && after.IsAir) OnItemTaken?.Invoke(before);
        }
        catch (Exception e) { ItemHooks.Report("UIItemSlot.OnItemChanged", e); }
    }

    // Transferência atômica: valida tudo antes de escrever qualquer coisa.
    // Retorna true se algo mudou.
    internal bool Interact()
    {
        Item slot = Item;
        Item hand = Normalize(Main.mouseItem);
        if (slot.Pointer != 0 && slot.Pointer == hand.Pointer) return false; // aliasing do mod

        if (hand.IsAir)
        {
            if (slot.IsAir || !AllowTake) return false;
            setItem(new Item());
            Main.mouseItem = slot;
            Changed(slot, new Item());
            return true;
        }
        if (!AllowPlace || !Accepts(hand)) return false;

        if (slot.IsAir)
        {
            int move = Math.Min(hand.stack, Limit(hand));
            if (move == hand.stack)
            {
                setItem(hand);
                Main.mouseItem = new Item();
            }
            else
            {
                Item placed = hand.Clone();
                placed.stack = move;
                placed.favorited = false;
                hand.stack -= move;
                setItem(placed);
                Main.mouseItem = hand;
            }
            Changed(slot, Item);
            return true;
        }

        if (Item.CanStack(slot, hand))
        {
            int room = Limit(slot) - slot.stack;
            if (room <= 0) return false;
            int move = Math.Min(room, hand.stack);
            slot.stack += move;
            hand.stack -= move;
            setItem(slot);
            if (hand.stack <= 0) hand.TurnToAir();
            Main.mouseItem = hand;
            Changed(slot, slot);
            return true;
        }

        if (!AllowTake || !AllowSwap) return false;
        if (hand.stack > Limit(hand)) return false;
        setItem(hand);
        Main.mouseItem = slot;
        Changed(slot, hand);
        return true;
    }

    internal bool TakeHalf()
    {
        Item slot = Item;
        if (slot.IsAir || slot.stack <= 1 || !AllowTake) return false;
        if (!Normalize(Main.mouseItem).IsAir) return false;
        int half = (slot.stack + 1) / 2;
        Item taken = slot.Clone();
        taken.stack = half;
        taken.favorited = false;
        slot.stack -= half;
        setItem(slot);
        Main.mouseItem = taken;
        Changed(slot, slot);
        return true;
    }

    // Dois toques: manda o item pro inventário; o que não couber fica.
    internal bool TransferToInventory()
    {
        Item slot = Item;
        if (slot.IsAir || !AllowTake) return false;
        Player player = Main.LocalPlayer;
        if (player.IsNull) return false;
        Item leftover = player.GetItem(slot, GetItemSettings.InventoryEntityToPlayerInventorySettings, false);
        setItem(Normalize(leftover));
        Changed(slot, Item);
        return true;
    }

    bool pressInside;
    bool pressConsumed;
    long pressStartMs;
    long lastTapMs;

    public override void Update(GameTime gameTime)
    {
        base.Update(gameTime);
        UIInput.SlotVisible();
        try { Gesture(); }
        catch (Exception e) { ItemHooks.Report("UIItemSlot (gesture)", e); }
    }

    void Gesture()
    {
        bool down = Main.mouseLeft;
        bool over = ContainsPoint(new Vector2(Main.mouseX, Main.mouseY));
        long now = Environment.TickCount64;

        if (down && !pressInside && over && !wasDown)
        {
            pressInside = true;
            pressConsumed = false;
            pressStartMs = now;
        }
        if (down && pressInside && !pressConsumed && now - pressStartMs >= 400)
        {
            if (TakeHalf()) { pressConsumed = true; SoundEngine.PlaySound(12); }
        }
        if (!down && wasDown)
        {
            if (over && !pressConsumed)
            {
                bool doubleTap = now - lastTapMs <= 500;
                lastTapMs = now;
                if (doubleTap && Normalize(Main.mouseItem).IsAir && TransferToInventory())
                    SoundEngine.PlaySound(12);
                else if (Interact())
                    SoundEngine.PlaySound(12);
            }
            pressInside = false;
            pressConsumed = false;
        }
        wasDown = down;
    }

    bool wasDown;

    protected override void DrawSelf(SpriteBatch spriteBatch)
    {
        CalculatedStyle d = GetDimensions();
        var rect = new Rectangle((int)d.X, (int)d.Y, (int)d.Width, (int)d.Height);
        Item item = Item;
        Item hand = Normalize(Main.mouseItem);
        Color color = Main.inventoryBack;
        if (!hand.IsAir)
            color = AllowPlace && Accepts(hand) ? new Color(90, 200, 90, 200) : new Color(200, 80, 80, 200);
        Texture2D back = TextureAssets.InventoryBack.Value;
        if (!back.IsNull) spriteBatch.Draw(back, rect, color);
        if (!item.IsAir)
        {
            var center = new Vector2(d.X + d.Width / 2f, d.Y + d.Height / 2f);
            ItemSlot.DrawItemIcon(item, 0, spriteBatch, center, d.Width / 52f, 32f, Color.White);
            if (item.stack > 1)
                Utils.DrawBorderString(spriteBatch, item.stack.ToString(),
                    new Vector2(d.X + 6f, d.Y + d.Height - 22f), Color.White, d.Width / 52f);
            if (ShowTooltip && ContainsPoint(new Vector2(Main.mouseX, Main.mouseY)))
            {
                Main.HoverItem = item;
                Main.mouseText = true;
            }
        }
    }
}
