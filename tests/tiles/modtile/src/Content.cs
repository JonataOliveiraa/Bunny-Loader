using System.Collections.Generic;
using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Terraria;
using Terraria.DataStructures;
using Terraria.Enums;
using Terraria.ID;
using Terraria.ModLoader;
using Terraria.ObjectData;

namespace CsTile;

public sealed class Block : ModTile
{
    public override string Texture => "CsTile/Block";

    public override void SetStaticDefaults()
    {
        Main.tileSolid[Type] = true;
        Main.tileLighted[Type] = true;
        MineResist = 2;
        MinPick = 50;
        DustType = DustID.Stone;
        AddMapEntry(new Color(30, 160, 240), this.GetLocalization("MapEntry", () => "C# tile test"));
    }

    public override void KillTile(int i, int j, ref bool fail, ref bool effects, ref bool noItem) => Checks.Kills++;

    public override bool CanKillTile(int i, int j, ref bool damaged)
    {
        HookOrder.Mark("mod.CanKillTile");
        return !Checks.Veto;
    }

    public override bool KillSound(int i, int j, bool fail)
    {
        HookOrder.Mark("mod.KillSound");
        return true;
    }

    public override void NumDust(int i, int j, bool fail, ref int num)
    {
        Checks.NumDust++;
        num = 1;
    }

    public override bool CreateDust(int i, int j, ref int type)
    {
        Checks.Dust++;
        HookOrder.Mark("mod.CreateDust");
        return true;
    }

    public override bool CanPlace(int i, int j)
    {
        HookOrder.Mark("mod.CanPlace");
        return true;
    }

    public override bool Slope(int i, int j)
    {
        HookOrder.Mark("mod.Slope");
        return false;
    }

    public override bool CanReplace(int i, int j, int tileTypeBeingPlaced)
    {
        HookOrder.Mark("mod.CanReplace");
        return false;
    }

    public override void RandomUpdate(int i, int j, bool underground) => Checks.Random++;

    public override void ModifyLight(int i, int j, ref float r, ref float g, ref float b)
    {
        Checks.Light++;
        r = 0.4f;
        g = 0.6f;
        b = 0.8f;
    }

    public override bool IsTileDangerous(int i, int j, Player player)
    {
        Checks.Danger++;
        Checks.HighlightCoordinatesValid &= Main.tile[i, j].type == Type;
        return true;
    }

    public override bool IsTileSpelunkable(int i, int j)
    {
        Checks.Spelunk++;
        Checks.HighlightCoordinatesValid &= Main.tile[i, j].type == Type;
        return true;
    }

    public override bool CanDrop(int i, int j)
    {
        HookOrder.Mark("mod.CanDrop");
        return !Checks.DropVeto;
    }

    public override IEnumerable<Item> GetItemDrops(int i, int j)
    {
        HookOrder.Mark("mod.GetItemDrops");
        return base.GetItemDrops(i, j);
    }

    public override void SetSpriteEffects(int i, int j, ref SpriteEffects effects)
    {
        Checks.Sprite++;
        effects = SpriteEffects.FlipHorizontally;
    }

    public override void AnimateIndividualTile(int type, int i, int j, ref int x, ref int y) => Checks.Individual++;

    public override bool RightClick(int i, int j)
    {
        Checks.Clicks++;
        return true;
    }

    public override void MouseOver(int i, int j) => Checks.Mouse++;

    public override void HitWire(int i, int j) => Checks.Wires++;

    public override void NearbyEffects(int i, int j, bool closer) => Checks.Near++;

    public override void AnimateTile(ref int frame, ref int counter)
    {
        Checks.Anim++;
        if (++counter >= 4)
        {
            counter = 0;
            frame = (frame + 1) % 2;
        }
    }

    public override bool PreDraw(int i, int j, SpriteBatch batch)
    {
        Checks.Pre++;
        return true;
    }

    public override void DrawEffects(int i, int j, SpriteBatch batch, ref TileDrawInfo data)
    {
        Checks.Effects++;
        HookOrder.Mark("mod.DrawEffects");
        Main.instance.TilesRenderer.AddSpecialLegacyPoint(i, j);
    }

    public override void EmitParticles(int i, int j, Tile tile, short tileFrameX, short tileFrameY, Color tileLight, bool visible) => HookOrder.Mark("mod.EmitParticles");

    public override void PostDraw(int i, int j, SpriteBatch batch) => Checks.Post++;

    public override void SpecialDraw(int i, int j, SpriteBatch batch) => Checks.Special++;
}

public sealed class ObjectTile : ModTile
{
    public override string Texture => "CsTile/ObjectTile";

    public override void SetStaticDefaults()
    {
        Main.tileFrameImportant[Type] = true;
        Main.tileNoAttach[Type] = true;
        TileObjectData.newTile.CopyFrom(TileObjectData.Style2x2);
        TileObjectData.newTile.Origin = new Point16(0, 1);
        TileObjectData.newTile.CoordinateHeights = new[]
        {
            16,
            18
        };
        TileObjectData.newTile.AnchorBottom = new AnchorData(AnchorType.SolidTile, 2, 0);
        TileObjectData.newTile.StyleHorizontal = true;
        TileObjectData.addTile(Type);
        AdjTiles = new[]
        {
            (int)TileID.WorkBenches
        };
        RegisterItemDrop(ItemID.DirtBlock);
        AddMapEntry(new Color(180, 90, 40));
    }

    public override void PlaceInWorld(int i, int j, Item item)
    {
        Checks.Placed++;
        HookOrder.Mark("mod.PlaceInWorld");
    }

    public override void KillMultiTile(int i, int j, int x, int y) => Checks.Multi++;
}

public sealed class BlockItem : ModItem
{
    public override string Texture => "CsTile/BlockItem";

    public override void SetDefaults() => Item.DefaultToPlaceableTile(ModContent.TileType<Block>());
}

public sealed class TileGlobal : GlobalTile
{
    static void Mark(int type, string hook)
    {
        if (TileLoader.GetTile(type) is Block or ObjectTile)
            HookOrder.Mark(hook);
    }

    public override bool PreHitWire(int i, int j, int type)
    {
        if (type != TileID.Statues) return true;
        Checks.StatuePre++;
        return !Checks.WireVeto;
    }

    public override void HitWire(int i, int j, int type)
    {
        if (type == TileID.Statues) Checks.StatuePost++;
    }

    public override void PostDraw(int i, int j, int type, SpriteBatch batch)
    {
        if (type == TileID.Dirt)
            Checks.GlobalDraw++;
    }

    public override bool CanKillTile(int i, int j, int type, ref bool damaged)
    {
        if (type == TileID.Dirt)
            Checks.GlobalCan++;
        Mark(type, "global.CanKillTile");
        return !Checks.GlobalVeto;
    }

    public override void KillTile(int i, int j, int type, ref bool fail, ref bool effects, ref bool noItem)
    {
        if (type == TileID.Dirt)
            Checks.GlobalKill++;
    }

    public override bool KillSound(int i, int j, int type, bool fail)
    {
        Mark(type, "global.KillSound");
        return true;
    }

    public override bool CreateDust(int i, int j, int type, ref int dustType)
    {
        Mark(type, "global.CreateDust");
        return true;
    }

    public override bool CanDrop(int i, int j, int type)
    {
        Mark(type, "global.CanDrop");
        return true;
    }

    public override void Drop(int i, int j, int type)
    {
        if (type == TileID.Dirt)
            Checks.GlobalDrop++;
        Mark(type, "global.Drop");
    }

    public override bool CanPlace(int i, int j, int type)
    {
        Mark(type, "global.CanPlace");
        return true;
    }

    public override void PlaceInWorld(int i, int j, int type, Item item) => Mark(type, "global.PlaceInWorld");

    public override bool Slope(int i, int j, int type)
    {
        Mark(type, "global.Slope");
        return true;
    }

    public override bool CanReplace(int i, int j, int type, int tileTypeBeingPlaced)
    {
        Mark(type, "global.CanReplace");
        return true;
    }

    public override void DrawEffects(int i, int j, int type, SpriteBatch spriteBatch, ref TileDrawInfo drawData) => Mark(type, "global.DrawEffects");

    public override void EmitParticles(int i, int j, Tile tileCache, ushort typeCache, short tileFrameX, short tileFrameY, Color tileLight, bool visible) => Mark(typeCache, "global.EmitParticles");

    public override void ModifyLight(int i, int j, int type, ref float r, ref float g, ref float b)
    {
        if (type == ModContent.TileType<Block>())
            Checks.GlobalLight++;
    }

    public override bool TileFrame(int i, int j, int type, ref bool reset, ref bool keep)
    {
        if (type == TileID.Dirt)
            Checks.GlobalFrame++;
        return true;
    }
}

public sealed class StatueGlobal : GlobalNPC
{
    public override bool? CanGoToStatue(NPC npc, bool toKingStatue) => npc.whoAmI == Checks.StatueNpc;

    public override void OnGoToStatue(NPC npc, bool toKingStatue)
    {
        if (npc.whoAmI == Checks.StatueNpc) Checks.StatueTeleports++;
    }
}
