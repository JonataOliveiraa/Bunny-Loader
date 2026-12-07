using System;
using System.Collections.Generic;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Terraria.Localization;
using Terraria.ModLoader;

namespace Terraria;

public readonly unsafe partial struct Main
{
    static SceneMetrics currentSceneMetrics;

    [ThreadStatic] static Player currentPlayerOverride;

    public static ref TileData tile => ref *(TileData*)TileMemory.World;

    public static ref SceneMetrics SceneMetrics
    {
        get
        {
            currentSceneMetrics = _usingSeparateCameraSceneMetrics ? _cameraSceneMetrics : _playerSceneMetrics;
            return ref currentSceneMetrics;
        }
    }

    public static Player CurrentPlayer => currentPlayerOverride.IsNull ? LocalPlayer : currentPlayerOverride;

    internal static Player CurrentPlayerOverride
    {
        get => currentPlayerOverride;
        set => currentPlayerOverride = value;
    }

    public static IEnumerable<Player> ActivePlayers
    {
        get
        {
            var players = player;
            for (int i = 0; i < maxPlayers && i < players.Length; i++)
            {
                Player current = players[i];
                if (!current.IsNull && current.active) yield return current;
            }
        }
    }

    public static IEnumerable<NPC> ActiveNPCs
    {
        get
        {
            for (int i = 0; i < maxNPCs; i++)
            {
                NPC n = npc[i];
                if (n.active) yield return n;
            }
        }
    }

    public static IEnumerable<Projectile> ActiveProjectiles
    {
        get
        {
            for (int i = 0; i < maxProjectiles; i++)
            {
                Projectile p = projectile[i];
                if (p.active) yield return p;
            }
        }
    }

    public static IEnumerable<WorldItem> ActiveItems
    {
        get
        {
            var items = item;
            for (int i = 0; i < maxItems && i < items.Length; i++)
            {
                WorldItem current = items[i];
                if (current.IsNull) continue;

                Item inner = current.inner;
                if (!inner.IsNull && inner.type != 0) yield return current;
            }
        }
    }

    public void OpenShop(string shopName) => NPCShopDatabase.OpenShop(shopName);

    public static Color DiscoColor => new(DiscoR, DiscoG, DiscoB);

    public static void NewText(object o, Color? color = null) =>
        NewText(o is LocalizedText text ? text.Value : o?.ToString(), color ?? new Color(255, 255, 255, 255));

    public static void EntitySpriteDraw(Texture2D texture, Vector2 position, Rectangle? sourceRectangle, Color color, float rotation, Vector2 origin, float scale, SpriteEffects effects, float worthless = 0f) =>
        EntitySpriteDraw(texture, position, sourceRectangle ?? new Rectangle(0, 0, texture.Width, texture.Height), color, rotation, origin, scale, effects, worthless);

    public static void EntitySpriteDraw(Texture2D texture, Vector2 position, Rectangle? sourceRectangle, Color color, float rotation, Vector2 origin, Vector2 scale, SpriteEffects effects, float worthless = 0f) =>
        EntitySpriteDraw(texture, position, sourceRectangle ?? new Rectangle(0, 0, texture.Width, texture.Height), color, rotation, origin, scale, effects, worthless);
}
