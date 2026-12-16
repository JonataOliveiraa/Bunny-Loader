using System;
using System.Collections.Generic;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Terraria.DataStructures;
using Terraria.GameContent;
using Terraria.ID;
using Terraria.ModLoader;
using Terraria.ModLoader.Core;

namespace Terraria;

public readonly partial struct Projectile : IEntityWithGlobals<GlobalProjectile>
{
    public ModProjectile ModProjectile => ProjectileLoader.InstanceOf(this)!;

    public IReadOnlyList<GlobalProjectile> EntityGlobals => ProjectileLoader.Globals.Of(this);

    public T GetGlobalProjectile<T>() where T : GlobalProjectile => ProjectileLoader.Globals.Get<T>(this);

    public T GetGlobalProjectile<T>(T baseInstance) where T : GlobalProjectile => ProjectileLoader.Globals.Get(this, baseInstance);

    public bool TryGetGlobalProjectile<T>(out T result) where T : GlobalProjectile => ProjectileLoader.Globals.TryGet(this, out result);

    public void CloneDefaults(int TypeToClone) => ProjectileLoader.CloneDefaults(this, TypeToClone);

    public DamageClass DamageType
    {
        get => DamageClassLoader.ProjectileClass(this);
        set => DamageClassLoader.SetProjectileClass(this, value);
    }

    public bool CountsAsClass<T>() where T : DamageClass => CountsAsClass(ModContent.GetInstance<T>());

    public bool CountsAsClass(DamageClass damageClass) => DamageType.CountsAsClass(damageClass);

    public bool IsMinionOrSentryRelated => minion || sentry || ProjectileID.Sets.MinionShot[type] || ProjectileID.Sets.SentryShot[type];

    public bool TryGetOwner(out Player player)
    {
        player = default;
        if (npcProj || trap || (uint)owner > 255u) return false;

        player = Main.player[owner];
        return !player.IsNull && player.active;
    }

    public static int NewProjectile(IEntitySource spawnSource, Vector2 position, Vector2 velocity, int Type, int Damage, float KnockBack, int Owner = -1, float ai0 = 0f, float ai1 = 0f, float ai2 = 0f) =>
        NewProjectile(spawnSource, position.X, position.Y, velocity.X, velocity.Y, Type, Damage, KnockBack, Owner, ai0, ai1, ai2);

    public static int NewProjectile(IEntitySource spawnSource, float X, float Y, float SpeedX, float SpeedY, int Type, int Damage, float KnockBack, int Owner = -1, float ai0 = 0f, float ai1 = 0f, float ai2 = 0f) =>
        NewProjectile(spawnSource, X, Y, SpeedX, SpeedY, Type, Damage, KnockBack, Owner == -1 ? Main.myPlayer : Owner, ai0, ai1, ai2, default(NewProjectileModifier));

    public static Projectile NewProjectileDirect(IEntitySource spawnSource, Vector2 position, Vector2 velocity, int type, int damage, float knockback, int owner = -1, float ai0 = 0f, float ai1 = 0f, float ai2 = 0f) =>
        Main.projectile[NewProjectile(spawnSource, position, velocity, type, damage, knockback, owner, ai0, ai1, ai2)];

    public IEntitySource GetSource_FromThis(string? context = null) => EntitySource_Parent.New(this);

    public IEntitySource GetSource_DropAsItem(string? context = null) => GetItemSource_DropAsItem();

    public IEntitySource GetSource_Death(string? context = null) => GetItemSource_FromThis();

    public static void KillOldestJavelin(int protectedProjectileIndex, int projectileType, int targetNPCIndex, Point[] bufferForScan)
    {
        ArgumentNullException.ThrowIfNull(bufferForScan);
        if (bufferForScan.Length == 0) return;

        int count = 0;
        for (int index = 0; index < Main.maxProjectiles; index++)
        {
            Projectile projectile = Main.projectile[index];
            if (index == protectedProjectileIndex || !projectile.active || projectile.owner != Main.myPlayer || projectile.type != projectileType || projectile.ai[0] != 1f || projectile.ai[1] != targetNPCIndex) continue;
            bufferForScan[count++] = new Point(index, projectile.timeLeft);
            if (count >= bufferForScan.Length) break;
        }

        if (count < bufferForScan.Length) return;

        int oldest = 0;
        for (int i = 1; i < count; i++)
            if (bufferForScan[i].Y < bufferForScan[oldest].Y) oldest = i;
        Main.projectile[bufferForScan[oldest].X].Kill();
    }

    public ref WhipSettings WhipSettings => ref WhipHooks.Of(this).Value;

    public static void FillWhipControlPoints(Projectile proj, List<Vector2> controlPoints, Player owner = default, bool getActualCollisionPoints = false, int frameOffset = 0) =>
        WhipHooks.Fill(proj, controlPoints, owner, getActualCollisionPoints, frameOffset);

    public DrawData GetDefaultDrawData(Player player, Color lightColor)
    {
        Texture2D texture = TextureAssets.Projectile[type].Value;
        int drawOffsetX = 0;
        int originOffsetY = 0;
        float originX = (texture.Width - width) * 0.5f + width * 0.5f;
        if (ModProjectile is ModProjectile m)
        {
            drawOffsetX = m.DrawOffsetX;
            originOffsetY = -m.DrawOriginOffsetY;
            originX += m.DrawOriginOffsetX;
        }

        var effects = spriteDirection == -1 ? SpriteEffects.FlipHorizontally : SpriteEffects.None;
        Rectangle sourceRectangle;
        int frames = Main.projFrames[type];
        if (frames > 1)
        {
            int frameHeight = texture.Height / frames;
            sourceRectangle = new Rectangle(0, frameHeight * frame, texture.Width, frameHeight - 1);
        }
        else
        {
            sourceRectangle = new Rectangle(0, 0, texture.Width, texture.Height);
            if (ownerHitCheck && player.gravDir == -1f)
            {
                if (player.direction == 1) effects = SpriteEffects.FlipHorizontally;
                else if (player.direction == -1) effects = SpriteEffects.None;
            }
        }

        return new DrawData(texture,
            new Vector2(position.X - Main.screenPosition.X + originX + drawOffsetX, position.Y - Main.screenPosition.Y + height / 2 + gfxOffY),
            sourceRectangle, GetAlpha(lightColor), rotation, new Vector2(originX, height / 2 + originOffsetY), scale, effects);
    }
}
