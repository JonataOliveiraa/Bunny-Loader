using System;
using System.Collections.Generic;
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
///
/// Semântica de toque igual à do inventário nativo mobile: tocar no
/// slot só seleciona e mostra as informações do item — o item fica
/// parado, e tocar de novo não manda ele pra lugar nenhum. O item só
/// sai do slot arrastando (ou com toque longo, que pega metade do
/// stack pra arrastar). Tocar fora do slot limpa a seleção.
///
/// É um slot de inventário comum, não um slot de acessório/equipamento.
/// Um slot de acessório nativo, bonito e junto dos slots normais do jogo,
/// fica para uma etapa futura.
///
/// O gesto é processado na fase de desenho da interface, antes do
/// inventário nativo desenhar: é nessa fase que o jogo resolve o
/// arrastar-e-soltar dele e devolve para a origem um item solto fora de
/// um slot conhecido. Processar só no Update (como na v14) chegava um
/// frame tarde: o slot ficava verde durante o arrasto, mas ao soltar o
/// jogo já tinha devolvido o item pro inventário e o mouseItem estava
/// vazio. Soltando aqui, antes do desenho nativo, o que sobrar na mão
/// (troca ou resto de stack) ainda volta pra origem pelo caminho do
/// próprio jogo.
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
        : this(CheckedItems(items, index), index, true) { }

    static Item[] CheckedItems(Item[] items, int index)
    {
        if (items == null) throw new ArgumentNullException(nameof(items));
        if ((uint)index >= (uint)items.Length)
            throw new ArgumentOutOfRangeException(nameof(index), index, "UIItemSlot index is outside the items array");
        return items;
    }

    // Construtor auxiliar: valida antes de capturar o array, pra erro
    // de uso sair nomeado na criação e não no meio de um arrasto.
    UIItemSlot(Item[] items, int index, bool validated)
        : this(() => items[index], item => items[index] = item) { }

    public Item Item
    {
        get => SafeGet();
        set => TrySet(Normalize(value), SafeGet());
    }

    public bool IsEmpty => Item.IsAir;

    public Func<Item, bool>? CanAcceptItem { get; set; }

    int maxStack;
    public int MaxStack
    {
        get => maxStack;
        set => maxStack = Math.Max(0, value);
    }
    public bool AllowPlace { get; set; } = true;
    public bool AllowTake { get; set; } = true;
    public bool AllowSwap { get; set; } = true;
    public bool ShowTooltip { get; set; } = true;

    /// <summary>
    /// Fundo do slot. Null usa o fundo de inventário do jogo
    /// (Main.inventoryBack), como um slot comum.
    /// </summary>
    public Color? BackgroundColor { get; set; }

    /// <summary>
    /// Tipo de item desenhado apagado quando o slot está vazio, pra
    /// indicar o que ele aceita (ex.: só minério). 0 = sem placeholder.
    /// Não é um item de verdade: não dá pra pegar nem conta como conteúdo.
    /// </summary>
    public int PlaceholderItemType { get; set; }

    /// <summary>
    /// Manda o item do slot pro inventário do jogador; o que não couber
    /// fica no slot. Chamável pelo mod (ex.: botão "guardar tudo" da
    /// janela); nenhum gesto de toque faz isso sozinho.
    /// </summary>
    public bool TryTransferToInventory() => TransferToInventory();

    /// <summary>
    /// Slot selecionado pelo toque: fica destacado e mostrando as
    /// informações do item até tocar fora, arrastar o item ou o slot
    /// sair da tela. Só um slot de mod fica selecionado por vez.
    /// </summary>
    public bool IsSelected => SelectedSlot() == this;

    public void Select()
    {
        if (Item.IsAir) { if (IsSelected) ClearSelection(); return; }
        selectedSlot = new WeakReference<UIItemSlot>(this);
    }

    public static void ClearSelection() => selectedSlot = null;

    static WeakReference<UIItemSlot>? selectedSlot;

    static UIItemSlot? SelectedSlot() =>
        selectedSlot != null && selectedSlot.TryGetTarget(out UIItemSlot? slot) ? slot : null;

    public event Action<Item, Item>? OnItemChanged;
    public event Action<Item>? OnItemPlaced;
    public event Action<Item>? OnItemTaken;

    static Item Normalize(Item item)
    {
        try
        {
            if (item.IsNull) return new Item();
            if (!item.IsAir && item.stack <= 0) item.TurnToAir();
            return item;
        }
        catch (Exception e)
        {
            ItemHooks.Report("UIItemSlot.Normalize", e);
            return new Item();
        }
    }

    // Callback do mod nunca derruba o jogo nem some/duplica item:
    // get que lança lê como vazio (log nomeado), set que lança aborta
    // a transferência e tenta restaurar o valor anterior.
    Item SafeGet()
    {
        try { return Normalize(getItem()); }
        catch (Exception e)
        {
            ItemHooks.Report("UIItemSlot.getItem", e);
            return new Item();
        }
    }

    bool TrySet(Item value, Item rollback)
    {
        try
        {
            setItem(value);
            return true;
        }
        catch (Exception e)
        {
            ItemHooks.Report("UIItemSlot.setItem", e);
            try { setItem(rollback); }
            catch (Exception e2) { ItemHooks.Report("UIItemSlot.setItem (rollback)", e2); }
            return false;
        }
    }

    static Item? SafeClone(Item item)
    {
        try
        {
            Item clone = item.Clone();
            return clone.IsNull ? null : Normalize(clone);
        }
        catch (Exception e)
        {
            ItemHooks.Report("UIItemSlot.Clone", e);
            return null;
        }
    }

    int Limit(Item item)
    {
        int limit = item.maxStack > 0 ? item.maxStack : 1;
        if (MaxStack > 0) limit = Math.Min(limit, MaxStack);
        return Math.Max(1, limit);
    }

    // O desenho pergunta Accepts todo frame com o arrasto por cima;
    // cachear por ponteiro+tipo+stack evita clone+callback a 60/s.
    nint acceptsPointer;
    int acceptsType, acceptsStack;
    bool acceptsResult;

    bool Accepts(Item item)
    {
        if (item.IsAir) return true;
        if (CanAcceptItem == null) return true;
        if (item.Pointer == acceptsPointer && item.type == acceptsType && item.stack == acceptsStack)
            return acceptsResult;
        // Cópia pro callback: ele não pode mutar o item da mão/slot.
        Item? probe = SafeClone(item);
        bool result;
        if (probe == null) result = false;
        else
        {
            try { result = CanAcceptItem(probe.Value); }
            catch (Exception e) { ItemHooks.Report("UIItemSlot.CanAcceptItem", e); result = false; }
        }
        acceptsPointer = item.Pointer;
        acceptsType = item.type;
        acceptsStack = item.stack;
        acceptsResult = result;
        return result;
    }

    void Changed(Item before, Item after)
    {
        // Cada handler isolado e com cópias: callback que lança ou
        // muta o item não afeta a transferência já feita nem os outros.
        Item beforeCopy = SafeClone(before) ?? new Item();
        Item afterCopy = SafeClone(after) ?? new Item();
        try { OnItemChanged?.Invoke(beforeCopy, afterCopy); }
        catch (Exception e) { ItemHooks.Report("UIItemSlot.OnItemChanged", e); }
        try
        {
            if (!after.IsAir && (before.IsAir || before.type != after.type)) OnItemPlaced?.Invoke(afterCopy);
        }
        catch (Exception e) { ItemHooks.Report("UIItemSlot.OnItemPlaced", e); }
        try
        {
            if (!before.IsAir && after.IsAir) OnItemTaken?.Invoke(beforeCopy);
        }
        catch (Exception e) { ItemHooks.Report("UIItemSlot.OnItemTaken", e); }
    }

    // Transferência atômica: valida tudo antes de escrever qualquer coisa.
    // Retorna true se algo mudou.
    internal bool Interact()
    {
        Item slot = Item;
        // Snapshot antes de mutar: eventos recebem o antes de verdade,
        // inclusive em junção de stack (slot.stack muda no mesmo objeto).
        Item before = SafeClone(slot) ?? new Item();
        Item hand = Normalize(Main.mouseItem);
        if (slot.Pointer != 0 && slot.Pointer == hand.Pointer) return false; // aliasing do mod

        if (hand.IsAir)
        {
            if (slot.IsAir || !AllowTake) return false;
            if (!TrySet(new Item(), slot)) return false;
            Main.mouseItem = slot;
            Changed(before, new Item());
            return true;
        }
        if (!AllowPlace || !Accepts(hand)) return false;

        if (slot.IsAir)
        {
            int move = Math.Min(hand.stack, Limit(hand));
            if (move == hand.stack)
            {
                if (!TrySet(hand, slot)) return false;
                Main.mouseItem = new Item();
            }
            else
            {
                Item? placed = SafeClone(hand);
                if (placed == null) return false;
                Item placedItem = placed.Value;
                placedItem.stack = move;
                placedItem.favorited = false;
                if (!TrySet(placedItem, slot)) return false;
                hand.stack -= move;
                Main.mouseItem = hand;
            }
            Changed(before, Item);
            return true;
        }

        if (Item.CanStack(slot, hand))
        {
            int room = Limit(slot) - slot.stack;
            if (room <= 0) return false;
            int move = Math.Min(room, hand.stack);
            int slotBefore = slot.stack;
            slot.stack += move;
            if (!TrySet(slot, slot))
            {
                slot.stack = slotBefore;
                return false;
            }
            hand.stack -= move;
            if (hand.stack <= 0) hand.TurnToAir();
            Main.mouseItem = hand;
            Changed(before, slot);
            return true;
        }

        if (!AllowTake || !AllowSwap) return false;
        if (hand.stack > Limit(hand)) return false;
        if (!TrySet(hand, slot)) return false;
        Main.mouseItem = slot;
        Changed(before, hand);
        return true;
    }

    internal bool TakeHalf()
    {
        Item slot = Item;
        Item before = SafeClone(slot) ?? new Item();
        if (slot.IsAir || slot.stack <= 1 || !AllowTake) return false;
        if (!Normalize(Main.mouseItem).IsAir) return false;
        int half = (slot.stack + 1) / 2;
        Item? taken = SafeClone(slot);
        if (taken == null) return false;
        Item takenItem = taken.Value;
        takenItem.stack = half;
        takenItem.favorited = false;
        int slotBefore = slot.stack;
        slot.stack -= half;
        if (!TrySet(slot, slot))
        {
            slot.stack = slotBefore;
            return false;
        }
        Main.mouseItem = takenItem;
        Changed(before, slot);
        return true;
    }

    // Dois toques: manda o item pro inventário; o que não couber fica.
    internal bool TransferToInventory()
    {
        Item slot = Item;
        Item before = SafeClone(slot) ?? new Item();
        if (slot.IsAir || !AllowTake) return false;
        Player player = Main.LocalPlayer;
        if (player.IsNull) return false;
        Item leftover = Normalize(player.GetItem(slot, GetItemSettings.InventoryEntityToPlayerInventorySettings, false));
        if (!TrySet(leftover, leftover))
        {
            // O jogo já moveu o que coube; o resto fica na mão em vez
            // de voltar pro slot e duplicar.
            if (!leftover.IsAir && Normalize(Main.mouseItem).IsAir) Main.mouseItem = leftover;
            return false;
        }
        Changed(before, Item);
        return true;
    }

    // ---- gesto (fase de desenho da interface, ver resumo da classe) ----

    const float DragThresholdPx = 10f;
    const long LongPressMs = 400;
    const long VisibleValidMs = 250;

    static readonly List<WeakReference<UIItemSlot>> visibleSlots = new();
    static readonly object visibleGate = new();
    static bool nativeWasDown;
    static UIItemSlot? dragOrigin;
    static bool dragReleasePending;

    bool pressInside;
    bool pressConsumed;
    bool draggingFromSlot;
    bool movedOutside;
    float pressX, pressY;
    long pressStartMs;
    long visibleUntilMs;

    long registeredUntilMs;

    void RegisterVisible()
    {
        long now = Environment.TickCount64;
        visibleUntilMs = now + VisibleValidMs;
        UIInput.EnsureHooked();
        // Já registrado e ainda válido: só renova, sem varrer a lista
        // (grade com muitos slots desenhando todo frame).
        if (now < registeredUntilMs) return;
        registeredUntilMs = visibleUntilMs;
        lock (visibleGate)
        {
            foreach (WeakReference<UIItemSlot> weak in visibleSlots)
                if (weak.TryGetTarget(out UIItemSlot? slot) && slot == this)
                    return;
            visibleSlots.Add(new WeakReference<UIItemSlot>(this));
        }
    }

    static List<UIItemSlot> VisibleSlots()
    {
        long now = Environment.TickCount64;
        var slots = new List<UIItemSlot>();
        lock (visibleGate)
        {
            for (int i = visibleSlots.Count - 1; i >= 0; i--)
            {
                if (!visibleSlots[i].TryGetTarget(out UIItemSlot? slot) || now > slot.visibleUntilMs)
                {
                    visibleSlots.RemoveAt(i);
                    // Janela fechou/desativou: seleção não ressuscita
                    // quando o slot voltar a desenhar.
                    if (slot != null && SelectedSlot() == slot) ClearSelection();
                }
                else
                    slots.Add(slot);
            }
        }
        return slots;
    }

    // Chamado pelo UIInput no hook de DrawInterface, ANTES do desenho
    // nativo da interface (que é quem resolve o drop do inventário).
    internal static void ProcessBeforeNativeInterface()
    {
        try
        {
            List<UIItemSlot> slots = VisibleSlots();
            bool down = Main.mouseLeft;
            var point = new Vector2(Main.mouseX, Main.mouseY);
            if (down && !nativeWasDown)
            {
                bool anyInside = false;
                foreach (UIItemSlot slot in slots)
                {
                    slot.Press(point);
                    anyInside |= slot.pressInside;
                }
                // Tocar fora (inventário nativo, outra janela, mundo)
                // limpa a seleção: as informações do outro toque mandam.
                if (!anyInside) ClearSelection();
            }
            else if (down)
            {
                foreach (UIItemSlot slot in slots) slot.Hold(point);
            }
            else if (!down && nativeWasDown)
            {
                Release(point, slots);
            }
            nativeWasDown = down;
        }
        catch (Exception e) { ItemHooks.Report("UIItemSlot (gesture)", e); }
    }

    // Chamado depois do desenho nativo: se o arrasto saiu deste slot e
    // foi solto fora dele, o inventário nativo já colocou/trocou/juntou.
    // O que sobrou na mão (item trocado ou resto de stack) volta pra
    // origem, como num slot comum; se o jogo não colocou em lugar
    // nenhum, o item inteiro volta pra origem em vez de ficar perdido
    // na mão. Nada some e nada duplica: é sempre o mesmo mouseItem.
    internal static void ProcessAfterNativeInterface()
    {
        if (!dragReleasePending) return;
        dragReleasePending = false;
        UIItemSlot? origin = dragOrigin;
        dragOrigin = null;
        if (origin == null) return;
        try { origin.ReturnLeftover(); }
        catch (Exception e) { ItemHooks.Report("UIItemSlot (drop return)", e); }
    }

    void ReturnLeftover()
    {
        Item hand = Normalize(Main.mouseItem);
        if (hand.IsAir) return;
        Item slot = Item;
        if (!slot.IsAir && !Item.CanStack(slot, hand)) return; // fica na mão
        if (Interact()) SoundEngine.PlaySound(12);
    }

    void Press(Vector2 point)
    {
        pressInside = ContainsPoint(point);
        pressConsumed = false;
        draggingFromSlot = false;
        movedOutside = false;
        pressX = point.X;
        pressY = point.Y;
        pressStartMs = Environment.TickCount64;
        // Toque seleciona e mostra as informações, igual ao inventário
        // nativo: o item não sai do slot por tocar. Com item já na mão
        // o toque é pra colocar/trocar/juntar (resolvido ao soltar),
        // então a seleção só muda no fim do gesto.
        if (pressInside && Normalize(Main.mouseItem).IsAir)
        {
            if (Item.IsAir) ClearSelection();
            else Select();
        }
        else if (pressInside)
        {
            ClearSelection();
        }
    }

    void Hold(Vector2 point)
    {
        if (!pressInside) return;
        if (!ContainsPoint(point)) movedOutside = true;
        if (pressConsumed) return;

        long now = Environment.TickCount64;
        if (now - pressStartMs >= LongPressMs && Normalize(Main.mouseItem).IsAir && TakeHalf())
        {
            ClearSelection();
            pressConsumed = true;
            draggingFromSlot = true;
            dragOrigin = this;
            SoundEngine.PlaySound(12);
            return;
        }

        float dx = point.X - pressX, dy = point.Y - pressY;
        bool dragging = movedOutside || dx * dx + dy * dy > DragThresholdPx * DragThresholdPx;
        if (!dragging) return;
        // Arrastar pra fora pega o item na hora, igual ao inventário
        // nativo: soltar sobre um slot do inventário coloca/troca/junta
        // pelo caminho do jogo. Com item já na mão, o arrasto é dele e
        // este slot não interfere.
        if (!Normalize(Main.mouseItem).IsAir || Item.IsAir || !AllowTake) return;
        if (Interact())
        {
            ClearSelection();
            pressConsumed = true;
            draggingFromSlot = true;
            dragOrigin = this;
            SoundEngine.PlaySound(12);
        }
    }

    static void Release(Vector2 point, List<UIItemSlot> slots)
    {
        UIItemSlot? target = null;
        foreach (UIItemSlot slot in slots)
            if (slot.ContainsPoint(point))
                target = slot; // último desenhado fica por cima

        UIItemSlot? origin = dragOrigin;

        if (target != null && target.pressInside && !target.pressConsumed)
        {
            // Toque no slot (sem arrastar pra fora): com a mão vazia só
            // seleciona e mostra as informações — tocar de novo no
            // mesmo slot não manda o item pro inventário. Com item na
            // mão, o toque coloca/troca/junta, como tocar num slot do
            // inventário segurando um item.
            if (Normalize(Main.mouseItem).IsAir)
            {
                if (target.Item.IsAir) ClearSelection();
                else target.Select();
            }
            else if (target.Interact())
            {
                SoundEngine.PlaySound(12);
                // Colocou e a mão esvaziou: o slot fica selecionado
                // mostrando o item que acabou de entrar. Troca/resto
                // na mão limpa, quem manda é o item da mão.
                if (Normalize(Main.mouseItem).IsAir && !target.Item.IsAir) target.Select();
                else ClearSelection();
            }
            dragOrigin = null;
        }
        else if (target != null && !(target.pressInside && target.pressConsumed))
        {
            // Soltou um arrasto (do inventário ou de outro slot) aqui.
            bool changed = target.Interact();
            if (changed)
            {
                SoundEngine.PlaySound(12);
                if (origin != null && origin != target)
                {
                    // Arrastou de um slot de mod pra outro: troca/resto
                    // volta pro slot de origem na hora. Origem
                    // fechou/desativou no meio: resto fica na mão, não
                    // some dentro de mod fechado.
                    if (slots.Contains(origin)) origin.ReturnLeftover();
                    dragOrigin = null;
                }
                if (Normalize(Main.mouseItem).IsAir && !target.Item.IsAir) target.Select();
                else ClearSelection();
            }
            else if (origin != null && origin != target)
            {
                // Não aceitou: o item volta inteiro pra origem.
                if (slots.Contains(origin)) origin.ReturnLeftover();
                dragOrigin = null;
            }
        }
        else if (origin != null && slots.Contains(origin) && (origin.movedOutside || !origin.ContainsPoint(point)))
        {
            // Soltou fora do slot de origem: deixa o inventário nativo
            // resolver neste frame e confere o resto depois do desenho.
            dragReleasePending = true;
        }
        else if (origin != null && !slots.Contains(origin))
        {
            // Janela fechou/desativou no meio do arrasto: o inventário
            // nativo ainda pode colocar; o resto fica na mão.
            dragOrigin = null;
        }
        else
        {
            // Soltou dentro da origem depois de pegar (toque longo ou
            // arrasto curto): o item fica na mão, pra tocar e colocar.
            dragOrigin = null;
        }

        foreach (UIItemSlot slot in slots)
        {
            slot.pressInside = false;
            slot.pressConsumed = false;
            slot.draggingFromSlot = false;
            slot.movedOutside = false;
        }
    }

    public override void Update(GameTime gameTime)
    {
        base.Update(gameTime);
        UIInput.SlotVisible();
        RegisterVisible();
    }

    protected override void DrawSelf(SpriteBatch spriteBatch)
    {
        try { DrawSlot(spriteBatch); }
        catch (Exception e) { ItemHooks.Report("UIItemSlot.Draw", e); }
    }

    Item placeholderItem;
    int placeholderType;

    void DrawSlot(SpriteBatch spriteBatch)
    {
        RegisterVisible();
        // Janela que desenha sem Update (layer próprio) também mantém
        // o botão do inventário liberado enquanto o slot está visível.
        UIInput.SlotVisible();
        CalculatedStyle d = GetDimensions();
        if (!float.IsFinite(d.X) || !float.IsFinite(d.Y) || !float.IsFinite(d.Width) || !float.IsFinite(d.Height)
            || d.Width <= 0f || d.Height <= 0f)
            return;
        var rect = new Rectangle((int)d.X, (int)d.Y, (int)d.Width, (int)d.Height);
        Item item = Item;
        if (item.IsAir && IsSelected) ClearSelection();
        Item hand = Normalize(Main.mouseItem);
        Color color = BackgroundColor ?? Main.inventoryBack;
        // Verde/vermelho só com o arrasto por cima deste slot: é o
        // sinal de "soltar aqui coloca" / "aqui não aceita".
        if (!hand.IsAir && ContainsPoint(new Vector2(Main.mouseX, Main.mouseY)))
            color = AllowPlace && Accepts(hand) ? new Color(90, 200, 90, 200) : new Color(200, 80, 80, 200);
        Texture2D back = TextureAssets.InventoryBack.Value;
        if (!back.IsNull) spriteBatch.Draw(back, rect, color);
        var center = new Vector2(d.X + d.Width / 2f, d.Y + d.Height / 2f);
        if (!item.IsAir)
        {
            ItemSlot.DrawItemIcon(item, 0, spriteBatch, center, d.Width / 52f, 32f, Color.White);
            if (item.stack > 1)
                Utils.DrawBorderString(spriteBatch, item.stack.ToString(),
                    new Vector2(d.X + 6f, d.Y + d.Height - 22f), Color.White, d.Width / 52f);
            // Selecionado pelo toque: destaque na borda e informações
            // do item visíveis até tocar fora ou arrastar — igual ao
            // slot selecionado do inventário nativo. Tooltip só com a
            // mão vazia: arrastando outro item por cima, quem manda no
            // hover é o item da mão.
            if (IsSelected)
            {
                Texture2D pixel = TextureAssets.MagicPixel.Value;
                if (!pixel.IsNull)
                {
                    var border = new Color(255, 220, 90, 255);
                    int t = 3;
                    spriteBatch.Draw(pixel, new Rectangle(rect.X, rect.Y, rect.Width, t), border);
                    spriteBatch.Draw(pixel, new Rectangle(rect.X, rect.Bottom - t, rect.Width, t), border);
                    spriteBatch.Draw(pixel, new Rectangle(rect.X, rect.Y, t, rect.Height), border);
                    spriteBatch.Draw(pixel, new Rectangle(rect.Right - t, rect.Y, t, rect.Height), border);
                }
            }
            if (ShowTooltip && hand.IsAir
                && (IsSelected || ContainsPoint(new Vector2(Main.mouseX, Main.mouseY))))
            {
                Main.HoverItem = item;
                Main.mouseText = true;
            }
        }
        else if (PlaceholderItemType > 0)
        {
            if (placeholderType != PlaceholderItemType || placeholderItem.IsNull)
            {
                placeholderType = PlaceholderItemType;
                placeholderItem = new Item();
                placeholderItem.SetDefaults(PlaceholderItemType, default);
            }
            if (!placeholderItem.IsAir)
                ItemSlot.DrawItemIcon(placeholderItem, 0, spriteBatch, center, d.Width / 52f, 32f,
                    new Color(255, 255, 255, 90));
        }
    }
}
