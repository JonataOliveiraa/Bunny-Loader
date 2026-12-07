using System;
using System.Collections.Generic;
using BunnyLoader;
using BunnyLoader.Interop;
using Microsoft.Xna.Framework;
using Terraria.DataStructures;
using Terraria.ID;
using Terraria.ModLoader;
using Terraria.ModLoader.Core;

namespace Terraria;

public readonly partial struct NPC : IEntityWithGlobals<GlobalNPC>
{
    public ModNPC? ModNPC => NPCLoader.InstanceOf(this);

    public IReadOnlyList<GlobalNPC> EntityGlobals => NPCLoader.Globals.Of(this);

    public T GetGlobalNPC<T>() where T : GlobalNPC => NPCLoader.Globals.Get<T>(this);

    public T GetGlobalNPC<T>(T baseInstance) where T : GlobalNPC => NPCLoader.Globals.Get(this, baseInstance);

    public bool TryGetGlobalNPC<T>(out T result) where T : GlobalNPC => NPCLoader.Globals.TryGet(this, out result);

    public bool TryGetGlobalNPC<T>(T baseInstance, out T result) where T : GlobalNPC =>
        NPCLoader.Globals.TryGet(this, baseInstance.StaticIndex, out result);

    public void CloneDefaults(int Type) => NPCDefaultsHooks.CloneDefaults(this, Type);

    public void SetDefaults(int Type) => SetDefaults(Type, default);

    public void SetDefaultsKeepPlayerInteraction(int Type) => SetDefaultsKeepPlayerInteraction(Type, default);

    public void SetDefaultsKeepPlayerInteraction(int Type, NPCSpawnParams spawnParams)
    {
        bool[] saved = playerInteraction.AsSpan().ToArray();
        try { SetDefaults(Type, spawnParams); }
        finally { saved.AsSpan().CopyTo(playerInteraction.AsSpan()); }
    }

    public static NPC NewNPCDirect(IEntitySource source, int x, int y, int type, int start = 0, float ai0 = 0f, float ai1 = 0f, float ai2 = 0f, float ai3 = 0f, int target = 255)
    {
        int index = NewNPC(source, x, y, type, start, ai0, ai1, ai2, ai3, target);
        return Main.npc[index];
    }

    public static NPC NewNPCDirect(IEntitySource source, Vector2 position, int type, int start = 0, float ai0 = 0f, float ai1 = 0f, float ai2 = 0f, float ai3 = 0f, int target = 255) =>
        NewNPCDirect(source, (int)position.X, (int)position.Y, type, start, ai0, ai1, ai2, ai3, target);

    public IEntitySource GetSource_FromThis(string? context = null) => EntitySource_Parent.New(this);

    public IEntitySource GetSource_Loot(string? context = null) => GetItemSource_Loot();

    public IEntitySource GetSource_Death(string? context = null) => EntitySource_Parent.New(this);

    public IEntitySource GetSource_FromAI(string? context = null) => EntitySource_Parent.New(this);

    public IEntitySource GetSource_GiftOrReward(string? context = null) => EntitySource_Parent.New(this);

    public unsafe void VanillaAI()
    {
        if (IsNull) throw new NullReferenceException("NPC.VanillaAI: game object is null");
        Host.Native()->NPCOriginal(Pointer, 0, 0);
    }

    public bool CanBeChasedBy(object? attacker = null, bool ignoreDontTakeDamage = false) =>
        CanBeChasedBy(new GameObject(attacker switch
        {
            ModProjectile p => p.Projectile.Pointer,
            ModNPC n => n.NPC.Pointer,
            ModPlayer m => m.Player.Pointer,
            IGameObject g => g.Pointer,
            _ => IntPtr.Zero,
        }), ignoreDontTakeDamage);

    public void HitEffect(int hitDirection = 0, double dmg = 10, bool? instantKill = null) =>
        HitEffect(NPCEventHooks.LegacyHit(hitDirection, dmg, instantKill));

    public void HitEffect(int hitDirection, double dmg) => HitEffect(hitDirection, dmg, null);

    public void HitEffect(HitInfo hit) => NPCEventHooks.Hit(this, hit);

    public void StrikeInstantKill() => SimpleStrikeNPC(lifeMax + defense * 2 + 1000, 0, false, 0f);

    public int SimpleStrikeNPC(int damage, int hitDirection, bool crit = false, float knockBack = 0f, DamageClass? damageType = null, bool damageVariation = false, float luck = 0f, bool noPlayerInteraction = false)
    {
        if (damageVariation) damage = Main.DamageVar(damage, luck);
        return noPlayerInteraction ? StrikeNPCNoInteraction(damage, knockBack, hitDirection) : StrikeNPC(damage, knockBack, hitDirection, crit);
    }

    public void BecomeImmuneTo(int buffType)
    {
        NPCImmunity.Resize();
        if (buffImmune.Length < BuffLoader.BuffCount) buffImmune = buffImmune.Resized(BuffLoader.BuffCount);
        if ((uint)buffType >= (uint)buffImmune.Length) throw new ArgumentOutOfRangeException(nameof(buffType));
        buffImmune[buffType] = true;

        var inherit = BuffID.Sets.GrantImmunityWith;
        for (int buff = 0; buff < inherit.Length; buff++)
            if (inherit[buff].Contains(buffType)) buffImmune[buff] = true;
    }

    public void ClearImmuneToBuffs(out bool anyBuffsCleared)
    {
        anyBuffsCleared = false;
        for (int index = maxBuffs - 1; index >= 0; index--)
        {
            int buff = buffType[index];
            if (buff > 0 && (uint)buff < (uint)buffImmune.Length && buffImmune[buff])
            {
                DelBuff(index, false);
                anyBuffsCleared = true;
            }
        }

        if ((Main.netMode & 2) != 0) NetMessage.SendData(54, -1, -1, default, whoAmI);
    }

    public ref MultipliableFloat GravityMultiplier => ref NPCGravityHooks.Of(this).Multiplier;

    public ref MultipliableFloat MaxFallSpeedMultiplier => ref NPCGravityHooks.Of(this).MaxFallSpeed;

    public static float[] GravityWetMultipliers { get; } = { 2f / 3f, 2f / 3f, 1f / 3f, 1.5f / 3f };

    public static float[] MaxFallSpeedWetMultipliers { get; } = { 0.7f, 0.7f, 0.4f, 0.55f };

    public ModBossBar? BossBar
    {
        get => BossBarLoader.Get(this);
        set => BossBarLoader.Set(this, value);
    }

    public NPCHappiness Happiness => NPCHappiness.Get(type);

    public string TownNPCName { get => GivenName ?? ""; set => GivenName = value; }

    public int GetPartyHatGore() => GetPartyHatColor() switch
    {
        PartyHatColor.Cyan => 940,
        PartyHatColor.Pink => 939,
        PartyHatColor.Purple => 941,
        PartyHatColor.White => 942,
        PartyHatColor.None => 0,
        _ => 926,
    };

    public struct HitModifiers
    {
        public DamageClass DamageType { get; init; } = DamageClass.Default;

        public int HitDirection { get; init; } = default;

        public bool SuperArmor { get; init; } = false;

        public StatModifier SourceDamage = new();

        public AddableFloat FlatBonusDamage = new();

        public AddableFloat ScalingBonusDamage = new();

        public MultipliableFloat TargetDamageMultiplier = new();

        public StatModifier Defense = new();

        public AddableFloat ArmorPenetration = new();

        public AddableFloat ScalingArmorPenetration = new();

        public MultipliableFloat DefenseEffectiveness = MultipliableFloat.One * 0.5f;

        public StatModifier CritDamage = new(2f, 1f);

        public StatModifier NonCritDamage = new();

        public StatModifier FinalDamage = new();

        public MultipliableFloat DamageVariationScale = new();

        private int _damageLimit = int.MaxValue;
        public void SetMaxDamage(int limit) => _damageLimit = Math.Min(_damageLimit, Math.Max(limit, 1));

        private bool? _critOverride = default;

        public void DisableCrit() => _critOverride = false;

        public void SetCrit() => _critOverride ??= true;

        private bool _knockbackDisabled = false;

        public void DisableKnockback() => _knockbackDisabled = true;

        public StatModifier Knockback = new();

        public int? HitDirectionOverride { private get; set; } = default;

        private bool _instantKill = default;
        public void SetInstantKill() => _instantKill = true;

        private bool _combatTextHidden = default;
        public void HideCombatText() => _combatTextHidden = true;

        public delegate void HitInfoModifier(ref HitInfo info);
        public event HitInfoModifier? ModifyHitInfo = null;

        public HitModifiers() { }

        public readonly int GetDamage(float baseDamage, bool crit, bool damageVariation = false, float luck = 0f)
        {
            crit = _critOverride ?? crit;
            if (SuperArmor)
            {
                float dmg = 1;
                if (crit)
                    dmg *= CritDamage.Additive * CritDamage.Multiplicative;

                return Math.Clamp((int)dmg, 1, Math.Min(_damageLimit, 4));
            }

            float damage = SourceDamage.ApplyTo(baseDamage);
            damage += FlatBonusDamage.Value + ScalingBonusDamage.Value * damage;
            damage *= TargetDamageMultiplier.Value;

            int variationPercent = Math.Clamp((int)Math.Round(15 * DamageVariationScale.Value), 0, 100);
            if (damageVariation && variationPercent > 0)
                damage = variationPercent == 15 ? Main.DamageVar(damage, luck) : damage * (1 + Random.Shared.Next(-variationPercent, variationPercent + 1) / 100f);

            float defense = Math.Max(Defense.ApplyTo(0), 0);
            float armorPenetration = defense * Math.Clamp(ScalingArmorPenetration.Value, 0, 1) + ArmorPenetration.Value;
            defense = Math.Max(defense - armorPenetration, 0);

            float damageReduction = defense * DefenseEffectiveness.Value;
            damage = Math.Max(damage - damageReduction, 1);

            damage = (crit ? CritDamage : NonCritDamage).ApplyTo(damage);

            return Math.Clamp((int)FinalDamage.ApplyTo(damage), 1, _damageLimit);
        }

        public readonly float GetKnockback(float baseKnockback) => _knockbackDisabled ? 0 : Math.Max(Knockback.ApplyTo(baseKnockback), 0);

        public HitInfo ToHitInfo(float baseDamage, bool crit, float baseKnockback, bool damageVariation = false, float luck = 0f)
        {
            var hitInfo = new HitInfo()
            {
                DamageType = DamageType ?? DamageClass.Default,
                SourceDamage = Math.Max((int)SourceDamage.ApplyTo(baseDamage), 1),
                Damage = _instantKill ? 1 : GetDamage(baseDamage, crit, damageVariation, luck),
                Crit = _critOverride ?? crit,
                Knockback = GetKnockback(baseKnockback),
                HitDirection = HitDirectionOverride ?? HitDirection,
                InstantKill = _instantKill,
                HideCombatText = _combatTextHidden
            };

            ModifyHitInfo?.Invoke(ref hitInfo);
            ModifyHitInfo = null;
            return hitInfo;
        }
    }

    public struct HitInfo
    {
        public DamageClass DamageType = DamageClass.Default;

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

        public bool Crit = false;

        public int HitDirection = 0;

        public float Knockback = 0;

        public bool InstantKill = false;

        public bool HideCombatText = false;

        public HitInfo() { }
    }

    public readonly partial struct Spawner
    {
        public int SpawnTileX => NPCSpawnHooks.BaseOf(this).SpawnTileX;
        public int SpawnTileY => NPCSpawnHooks.BaseOf(this).SpawnTileY;
        public int GroundTileY => NPCSpawnHooks.BaseOf(this).GroundTileY;
        public int SpawnTileType => NPCSpawnHooks.BaseOf(this).SpawnTileType;
        public int SpawnWallType => NPCSpawnHooks.BaseOf(this).SpawnWallType;
        public Player Player => NPCSpawnHooks.BaseOf(this).Player;
        public bool SafeRangeX => NPCSpawnHooks.BaseOf(this).SafeRangeX;
    }
}
