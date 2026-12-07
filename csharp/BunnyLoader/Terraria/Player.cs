using System;
using System.Collections.Generic;
using Microsoft.Xna.Framework;
using Terraria.DataStructures;
using Terraria.Graphics.Effects;
using Terraria.ID;
using Terraria.ModLoader;
using Terraria.ModLoader.Core;

namespace Terraria;

public readonly partial struct Player
{
    public const int LifeCrystalMax = 15;

    public const int LifeFruitMax = 20;

    public const int ManaCrystalMax = 9;

    public ModPlayer[] ModPlayers => PlayerLoader.Of(this);

    public T GetModPlayer<T>() where T : ModPlayer => GetModPlayer(ModContent.GetInstance<T>());

    public T GetModPlayer<T>(T baseInstance) where T : ModPlayer =>
        PlayerLoader.Of(this)[baseInstance.Index] as T ?? throw new KeyNotFoundException($"Instance of '{typeof(T).Name}' does not exist on the current player.");

    public bool TryGetModPlayer<T>(out T result) where T : ModPlayer => TryGetModPlayer(ModContent.GetInstance<T>(), out result);

    public bool TryGetModPlayer<T>(T baseInstance, out T result) where T : ModPlayer
    {
        ModPlayer[] instances = PlayerLoader.Of(this);
        if (baseInstance == null || baseInstance.Index >= instances.Length)
        {
            result = default!;
            return false;
        }

        result = (T)instances[baseInstance.Index];
        return true;
    }

    public IEntitySource GetSource_FromThis(string? context = null) => EntitySource_Parent.New(this);

    public IEntitySource GetSource_Buff(int buffIndex) => GetProjectileSource_Buff(buffIndex);

    public IEntitySource GetSource_Accessory(Item item, string? context = null) => GetProjectileSource_Accessory(item);

    public IEntitySource GetSource_Accessory_OnHurt(Item item, Entity attacker, string? context = null) => GetProjectileSource_Accessory(item);

    public IEntitySource GetSource_Accessory_OnHurt(Item item, PlayerDeathReason damageSource, string? context = null) => GetProjectileSource_Accessory(item);

    public int ConsumedLifeCrystals
    {
        get => Math.Clamp((Math.Min(statLifeMax, 400) - 100) / 20, 0, LifeCrystalMax);
        set => statLifeMax = 100 + 20 * Math.Clamp(value, 0, LifeCrystalMax) + 5 * ConsumedLifeFruit;
    }

    public int ConsumedLifeFruit
    {
        get => Math.Clamp((statLifeMax - 400) / 5, 0, LifeFruitMax);
        set => statLifeMax = 100 + 20 * ConsumedLifeCrystals + 5 * Math.Clamp(value, 0, LifeFruitMax);
    }

    public int ConsumedManaCrystals
    {
        get => Math.Clamp((statManaMax - 20) / 20, 0, ManaCrystalMax);
        set => statManaMax = 20 + 20 * Math.Clamp(value, 0, ManaCrystalMax);
    }

    public void UseHealthMaxIncreasingItem(int increase)
    {
        increase = Math.Max(0, increase);
        statLifeMax2 += increase;
        statLife += increase;
        if (Main.myPlayer == whoAmI) HealEffect(increase);
    }

    public void UseManaMaxIncreasingItem(int increase)
    {
        increase = Math.Max(0, increase);
        statManaMax2 += increase;
        statMana += increase;
        if (Main.myPlayer == whoAmI) ManaEffect(increase);
    }

    public bool HasBuff(int type) => FindBuffIndex(type) != -1;

    public ref StatModifier PotionDelayModifier => ref PlayerPotionDelayHooks.Get(this);

    public void AddImmuneTime(int cooldownCounterId, int immuneTime)
    {
        if (cooldownCounterId < 0) this.immuneTime += immuneTime;
        else hurtCooldowns[cooldownCounterId] += immuneTime;
    }

    public void SetCCed() => PlayerCrowdControlHooks.Set(this);

    public bool MeleeEnchantActive
    {
        get => meleeEnchant > 0;
        set => meleeEnchant = value ? (byte)255 : (byte)0;
    }

    public string setBonus
    {
        get => ItemEquipHooks.GetSetBonus(this);
        set => ItemEquipHooks.SetSetBonus(this, value);
    }

    public ref StatModifier GetDamage<T>() where T : DamageClass => ref GetDamage(ModContent.GetInstance<T>());

    public ref StatModifier GetDamage(DamageClass damageClass) => ref DamageClassLoader.Stats(this, damageClass).damage;

    public ref float GetCritChance<T>() where T : DamageClass => ref GetCritChance(ModContent.GetInstance<T>());

    public ref float GetCritChance(DamageClass damageClass) => ref DamageClassLoader.Stats(this, damageClass).critChance;

    public ref float GetAttackSpeed<T>() where T : DamageClass => ref GetAttackSpeed(ModContent.GetInstance<T>());

    public ref float GetAttackSpeed(DamageClass damageClass) => ref DamageClassLoader.Stats(this, damageClass).attackSpeed;

    public ref float GetArmorPenetration<T>() where T : DamageClass => ref GetArmorPenetration(ModContent.GetInstance<T>());

    public ref float GetArmorPenetration(DamageClass damageClass) => ref DamageClassLoader.Stats(this, damageClass).armorPen;

    public ref StatModifier GetKnockback<T>() where T : DamageClass => ref GetKnockback(ModContent.GetInstance<T>());

    public ref StatModifier GetKnockback(DamageClass damageClass) => ref DamageClassLoader.Stats(this, damageClass).knockback;

    public StatModifier GetTotalDamage<T>() where T : DamageClass => GetTotalDamage(ModContent.GetInstance<T>());

    public StatModifier GetTotalDamage(DamageClass damageClass) => DamageClassLoader.Total(this, damageClass).Damage;

    public float GetTotalCritChance<T>() where T : DamageClass => GetTotalCritChance(ModContent.GetInstance<T>());

    public float GetTotalCritChance(DamageClass damageClass) => DamageClassLoader.Total(this, damageClass).Crit;

    public float GetTotalAttackSpeed<T>() where T : DamageClass => GetTotalAttackSpeed(ModContent.GetInstance<T>());

    public float GetTotalAttackSpeed(DamageClass damageClass) => DamageClassLoader.Total(this, damageClass).Speed;

    public float GetTotalArmorPenetration<T>() where T : DamageClass => GetTotalArmorPenetration(ModContent.GetInstance<T>());

    public float GetTotalArmorPenetration(DamageClass damageClass) => DamageClassLoader.Total(this, damageClass).Pen;

    public StatModifier GetTotalKnockback<T>() where T : DamageClass => GetTotalKnockback(ModContent.GetInstance<T>());

    public StatModifier GetTotalKnockback(DamageClass damageClass) => DamageClassLoader.Total(this, damageClass).Knockback;

    public float GetWeaponAttackSpeed(Item sItem)
    {
        float speed = GetTotalAttackSpeed(sItem.DamageType);
        var multiplier = ItemID.Sets.BonusMeleeSpeedMultiplier;
        int type = sItem.type;
        float bonus = !multiplier.IsNull && (uint)type < (uint)multiplier.Length ? multiplier[type] : 1f;
        return 1 + (speed - 1) * bonus;
    }

    public int GetWeaponArmorPenetration(Item sItem) => (int)(sItem.armorPenetration + GetTotalArmorPenetration(sItem.DamageType));

    public bool ItemAnimationEndingOrEnded => itemAnimation <= 1;

    public int ItemUsesThisAnimation => PlayerItemUseState.Uses(this);

    public bool HasAmmo(Item item) => HasAmmo(item, true);

    public IEntitySource GetSource_ItemUse_WithPotentialAmmo(Item item, int ammoItemId, string? context = null) => GetProjectileSource_Item_WithPotentialAmmo(item, ammoItemId);

    public bool PickAmmo(Item item, out int projectile, out float speed, out int damage, out float knockback, out int usedAmmoItemId, bool dontConsume = false)
    {
        projectile = item.shoot;
        speed = item.shootSpeed;
        damage = GetWeaponDamage(item);
        knockback = GetWeaponKnockback(item, item.knockBack);

        bool canShoot = true;
        PickAmmo(item, ref projectile, ref speed, ref canShoot, ref damage, ref knockback, out usedAmmoItemId, dontConsume);
        return canShoot;
    }

    public ref ExtraJumpState GetJumpState<T>(T baseInstance) where T : ExtraJump => ref ExtraJumpLoader.StateOf(this, baseInstance);

    public ref ExtraJumpState GetJumpState<T>() where T : ExtraJump => ref GetJumpState(ModContent.GetInstance<T>());

    public Span<ExtraJumpState> ExtraJumps => ExtraJumpLoader.StatesOf(this);

    public ref bool blockExtraJumps => ref ExtraJumpLoader.Of(this).Block;

    public bool AnyExtraJumpUsable() => ExtraJumpLoader.AnyUsable(this);

    public void StopExtraJumpInProgress()
    {
        ExtraJumpLoader.StopActiveJump(this, out bool anyJumpCancelled);
        if (anyJumpCancelled) jump = 0;
    }

    public void ConsumeAllExtraJumps() => ExtraJumpLoader.ConsumeAllJumps(this);

    public SceneEffectLoader.SceneEffectInstance CurrentSceneEffect => SceneEffectLoader.Of(this);

    public bool InModBiome(ModBiome baseInstance) => BiomeLoader.InBiome(this, baseInstance);

    public bool InModBiome<T>() where T : ModBiome => InModBiome(ModContent.GetInstance<T>());

    public HashSet<int> NearbyModTorch => TileHooks.ModTorches(whoAmI);

    public void ManageSpecialBiomeVisuals(string biomeName, bool inZone, Vector2 activationSource = default)
    {
        SkyManager skies = SkyManager.Instance;
        CustomSky sky = skies[biomeName];
        if (!sky.IsNull && inZone != sky.IsActive())
        {
            if (inZone) skies.Activate(biomeName, activationSource);
            else skies.Deactivate(biomeName);
        }

        Filter filter = Filters.Scene[biomeName];
        if (!filter.IsNull)
        {
            if (inZone != filter.IsActive())
            {
                if (inZone) Filters.Scene.Activate(biomeName, activationSource);
                else Filters.Scene.Deactivate(biomeName);
            }
            else if (inZone)
            {
                filter.GetShader().UseTargetPosition(activationSource);
            }
        }

        Overlay overlay = Overlays.Scene[biomeName];
        if (!overlay.IsNull && inZone != (overlay.Mode != OverlayMode.Inactive))
        {
            if (inZone) Overlays.Scene.Activate(biomeName, activationSource);
            else Overlays.Scene.Deactivate(biomeName);
        }
    }

    public struct HurtModifiers
    {
        public PlayerDeathReason DamageSource { get; init; } = default;

        public bool PvP { get; init; } = default;

        public int CooldownCounter { get; init; } = -1;

        public bool Dodgeable { get; init; } = true;

        public int HitDirection { get; init; } = default;

        public StatModifier SourceDamage = new();

        public MultipliableFloat IncomingDamageMultiplier = new();

        public StatModifier FinalDamage = new();

        public AddableFloat ArmorPenetration = new();

        public AddableFloat ScalingArmorPenetration = new();

        private int _damageLimit = int.MaxValue;

        public void SetMaxDamage(int limit) => _damageLimit = Math.Min(_damageLimit, Math.Max(limit, 1));

        public StatModifier Knockback = new();

        public int? HitDirectionOverride { private get; set; } = default;

        public MultipliableFloat KnockbackImmunityEffectiveness = new();

        private bool _cancelled = default;

        public void Cancel() => _cancelled = true;

        private bool _dustDisabled = default;

        public void DisableDust() => _dustDisabled = true;

        private bool _soundDisabled = default;

        public void DisableSound() => _soundDisabled = true;

        public delegate void HurtInfoModifier(ref HurtInfo info);

        public event HurtInfoModifier? ModifyHurtInfo = null;

        public HurtModifiers() { }

        internal readonly bool Cancelled => _cancelled;

        internal readonly bool ChangesAfterDefense =>
            ArmorPenetration.Value != 0 || ScalingArmorPenetration.Value != 0 || _damageLimit != int.MaxValue || FinalDamage != StatModifier.Default;

        public float GetDamage(float baseDamage, float defense, float defenseEffectiveness)
        {
            float damage = SourceDamage.ApplyTo(baseDamage) * IncomingDamageMultiplier.Value;
            float armorPenetration = defense * Math.Clamp(ScalingArmorPenetration.Value, 0, 1) + ArmorPenetration.Value;
            defense = Math.Max(defense - armorPenetration, 0);
            float damageReduction = defense * defenseEffectiveness;
            damage = Math.Max(damage - damageReduction, 1);
            return Math.Clamp((int)FinalDamage.ApplyTo(damage), 1, _damageLimit);
        }

        public float GetKnockback(float baseKnockback, bool knockbackImmune)
        {
            float knockback = Math.Max(Knockback.ApplyTo(baseKnockback), 0f);
            if (knockbackImmune)
                knockback *= 1 - Math.Clamp(KnockbackImmunityEffectiveness.Value, 0, 1);
            return knockback;
        }

        public HurtInfo ToHurtInfo(int damage, int defense, float defenseEffectiveness, float knockback, bool knockbackImmune)
        {
            var hurtInfo = new HurtInfo
            {
                DamageSource = DamageSource,
                PvP = PvP,
                CooldownCounter = CooldownCounter,
                Dodgeable = Dodgeable,
                HitDirection = HitDirectionOverride ?? HitDirection,
                SourceDamage = (int)SourceDamage.ApplyTo(damage),
                Damage = (int)GetDamage(damage, defense, defenseEffectiveness),
                Knockback = GetKnockback(knockback, knockbackImmune),
                Cancelled = _cancelled,
                DustDisabled = _dustDisabled,
                SoundDisabled = _soundDisabled,
            };

            ModifyHurtInfo?.Invoke(ref hurtInfo);
            ModifyHurtInfo = null;
            return hurtInfo;
        }
    }

    public struct HurtInfo
    {
        public PlayerDeathReason DamageSource = default;

        public bool PvP = false;

        public int CooldownCounter = -1;

        public bool Dodgeable = true;

        private int _sourceDamage = 1;

        public int SourceDamage
        {
            readonly get => _sourceDamage;
            set => _sourceDamage = Math.Max(value, 1);
        }

        private int _damage = 1;

        public int Damage
        {
            readonly get => _damage;
            set => _damage = Math.Max(value, 1);
        }

        public int HitDirection = 0;

        public float Knockback = 0;

        public bool Cancelled = false;

        public bool DustDisabled = false;

        public bool SoundDisabled = false;

        public HurtInfo() { }
    }
}
