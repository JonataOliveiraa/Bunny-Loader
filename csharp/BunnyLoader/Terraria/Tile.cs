namespace Terraria;

public unsafe partial struct Tile
{
    public ushort type
    {
        get
        {
            long e = TileMemory.Entry(_tileOffset);
            return e < 0 ? type_ : ((ushort*)*TileMemory.Type)[e];
        }
        set => type_ = value;
    }

    public short sTileHeader
    {
        get
        {
            long e = TileMemory.Entry(_tileOffset);
            return e < 0 ? sTileHeader_ : ((short*)*TileMemory.SHeader)[e];
        }
        set => sTileHeader_ = value;
    }

    public short frameX
    {
        get
        {
            long e = TileMemory.Entry(_tileOffset);
            return e < 0 ? frameX_ : ((short*)*TileMemory.FrameX)[e];
        }
        set => frameX_ = value;
    }

    public short frameY
    {
        get
        {
            long e = TileMemory.Entry(_tileOffset);
            return e < 0 ? frameY_ : ((short*)*TileMemory.FrameY)[e];
        }
        set => frameY_ = value;
    }

    public byte bTileHeader
    {
        get
        {
            long e = TileMemory.Entry(_tileOffset);
            return e < 0 ? bTileHeader_ : ((byte*)*TileMemory.BHeader)[e];
        }
        set => bTileHeader_ = value;
    }

    public byte bTileHeader2
    {
        get
        {
            long e = TileMemory.Entry(_tileOffset);
            return e < 0 ? bTileHeader2_ : ((byte*)*TileMemory.BHeader2)[e];
        }
        set => bTileHeader2_ = value;
    }

    public byte bTileHeader3
    {
        get
        {
            long e = TileMemory.Entry(_tileOffset);
            return e < 0 ? bTileHeader3_ : ((byte*)*TileMemory.BHeader3)[e];
        }
        set => bTileHeader3_ = value;
    }

    public ushort wall
    {
        get
        {
            ushort* walls = (ushort*)TileMemory.At(TileMemory.Wall, _tileOffset);
            return walls == null ? wall_ : walls[_tileOffset];
        }
        set => wall_ = value;
    }

    public byte liquid
    {
        get
        {
            byte* liquids = (byte*)TileMemory.At(TileMemory.Liquid, _tileOffset);
            return liquids == null ? liquid_ : liquids[_tileOffset];
        }
        set => liquid_ = value;
    }

    public ushort TileSeachUID
    {
        get
        {
            ushort* search = (ushort*)TileMemory.At(TileMemory.SearchUID, _tileOffset);
            return search == null ? TileSeachUID_ : (ushort)(search[_tileOffset] & 0x1FFF);
        }
    }

    public bool active()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? active_() : (((short*)*TileMemory.SHeader)[e] & 0x20) != 0;
    }

    public bool nactive()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? nactive_() : (((short*)*TileMemory.SHeader)[e] & 0x60) == 0x20;
    }

    public bool inActive()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? inActive_() : (((short*)*TileMemory.SHeader)[e] & 0x40) != 0;
    }

    public bool wire()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? wire_() : (((short*)*TileMemory.SHeader)[e] & 0x80) != 0;
    }

    public bool wire2()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? wire2_() : (((short*)*TileMemory.SHeader)[e] & 0x100) != 0;
    }

    public bool wire3()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? wire3_() : (((short*)*TileMemory.SHeader)[e] & 0x200) != 0;
    }

    public bool halfBrick()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? halfBrick_() : (((short*)*TileMemory.SHeader)[e] & 0x400) != 0;
    }

    public bool actuator()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? actuator_() : (((short*)*TileMemory.SHeader)[e] & 0x800) != 0;
    }

    public bool wire4()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? wire4_() : ((short*)*TileMemory.SHeader)[e] < 0;
    }

    public bool anyWire()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? anyWire_() : (((short*)*TileMemory.SHeader)[e] & 0x8380) != 0;
    }

    public byte color()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? color_() : (byte)(((short*)*TileMemory.SHeader)[e] & 0x1F);
    }

    public byte slope()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? slope_() : (byte)((((ushort*)*TileMemory.SHeader)[e] >> 12) & 7);
    }

    public bool topSlope()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? topSlope_() : (uint)(((((ushort*)*TileMemory.SHeader)[e] >> 12) & 7) - 1) < 2;
    }

    public bool bottomSlope()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? bottomSlope_() : (uint)(((((ushort*)*TileMemory.SHeader)[e] >> 12) & 7) - 3) < 2;
    }

    public bool leftSlope()
    {
        long e = TileMemory.Entry(_tileOffset);
        if (e < 0) return leftSlope_();

        int s = (((ushort*)*TileMemory.SHeader)[e] >> 12) & 7;
        return s == 2 || s == 4;
    }

    public bool rightSlope()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? rightSlope_() : (((((ushort*)*TileMemory.SHeader)[e] >> 12) & 7) | 2) == 3;
    }

    public int blockType()
    {
        long e = TileMemory.Entry(_tileOffset);
        if (e < 0) return blockType_();

        int header = ((ushort*)*TileMemory.SHeader)[e];
        if ((header & 0x400) != 0) return 1;

        int s = (header >> 12) & 7;
        return s == 0 ? 0 : s + 1;
    }

    public byte wallColor()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? wallColor_() : (byte)(((byte*)*TileMemory.BHeader)[e] & 0x1F);
    }

    public byte liquidType()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? liquidType_() : (byte)((((byte*)*TileMemory.BHeader)[e] >> 5) & 3);
    }

    public bool water()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? water_() : (((byte*)*TileMemory.BHeader)[e] & 0x60) == 0;
    }

    public bool lava()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? lava_() : (((byte*)*TileMemory.BHeader)[e] & 0x60) == 0x20;
    }

    public bool honey()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? honey_() : (((byte*)*TileMemory.BHeader)[e] & 0x60) == 0x40;
    }

    public bool shimmer()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? shimmer_() : (((byte*)*TileMemory.BHeader)[e] & 0x60) == 0x60;
    }

    public bool anyWater()
    {
        long e = TileMemory.Entry(_tileOffset);
        if (e < 0) return anyWater_();

        return ((byte*)*TileMemory.Liquid)[_tileOffset] != 0 && (((byte*)*TileMemory.BHeader)[e] & 0x60) == 0;
    }

    public bool anyLava()
    {
        long e = TileMemory.Entry(_tileOffset);
        if (e < 0) return anyLava_();

        return ((byte*)*TileMemory.Liquid)[_tileOffset] != 0 && (((byte*)*TileMemory.BHeader)[e] & 0x60) == 0x20;
    }

    public bool anyHoney()
    {
        long e = TileMemory.Entry(_tileOffset);
        if (e < 0) return anyHoney_();

        return ((byte*)*TileMemory.Liquid)[_tileOffset] != 0 && (((byte*)*TileMemory.BHeader)[e] & 0x60) == 0x40;
    }

    public bool anyShimmer()
    {
        long e = TileMemory.Entry(_tileOffset);
        if (e < 0) return anyShimmer_();

        return ((byte*)*TileMemory.Liquid)[_tileOffset] != 0 && (((byte*)*TileMemory.BHeader)[e] & 0x60) == 0x60;
    }

    public int wallFrameX()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? wallFrameX_() : (((byte*)*TileMemory.BHeader2)[e] & 0xF) * 36;
    }

    public byte frameNumber()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? frameNumber_() : (byte)((((byte*)*TileMemory.BHeader2)[e] >> 4) & 3);
    }

    public byte wallFrameNumber()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? wallFrameNumber_() : (byte)(((byte*)*TileMemory.BHeader2)[e] >> 6);
    }

    public int wallFrameY()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? wallFrameY_() : (((byte*)*TileMemory.BHeader3)[e] & 7) * 36;
    }

    public bool invisibleBlock()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? invisibleBlock_() : (((byte*)*TileMemory.BHeader3)[e] & 0x10) != 0;
    }

    public bool invisibleWall()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? invisibleWall_() : (((byte*)*TileMemory.BHeader3)[e] & 0x20) != 0;
    }

    public bool fullbrightBlock()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? fullbrightBlock_() : (((byte*)*TileMemory.BHeader3)[e] & 0x40) != 0;
    }

    public bool fullbrightWall()
    {
        long e = TileMemory.Entry(_tileOffset);
        return e < 0 ? fullbrightWall_() : (((byte*)*TileMemory.BHeader3)[e] & 0x80) != 0;
    }

    public bool TileFramed()
    {
        ushort* search = (ushort*)TileMemory.At(TileMemory.SearchUID, _tileOffset);
        return search == null ? TileFramed_() : (search[_tileOffset] & 0x2000) != 0;
    }

    public bool skipLiquid()
    {
        ushort* search = (ushort*)TileMemory.At(TileMemory.SearchUID, _tileOffset);
        return search == null ? skipLiquid_() : (search[_tileOffset] & 0x4000) != 0;
    }

    public bool checkingLiquid()
    {
        ushort* search = (ushort*)TileMemory.At(TileMemory.SearchUID, _tileOffset);
        return search == null ? checkingLiquid_() : (search[_tileOffset] & 0x8000) != 0;
    }

    public SlopeType Slope
    {
        get => (SlopeType)slope();
        set => slope((byte)value);
    }

    public BlockType BlockType
    {
        get => IsHalfBlock ? BlockType.HalfBlock : Slope == SlopeType.Solid ? BlockType.Solid : (BlockType)((int)Slope + 1);
        set
        {
            IsHalfBlock = value == BlockType.HalfBlock;
            Slope = value > BlockType.HalfBlock ? (SlopeType)((int)value - 1) : SlopeType.Solid;
        }
    }

    public bool IsHalfBlock
    {
        get => halfBrick();
        set => halfBrick(value);
    }

    public byte TileColor
    {
        get => color();
        set => color(value);
    }

    public byte WallColor
    {
        get => wallColor();
        set => wallColor(value);
    }

    public int TileFrameNumber
    {
        get => frameNumber();
        set => frameNumber((byte)value);
    }

    public bool SkipLiquid
    {
        get => skipLiquid();
        set => skipLiquid(value);
    }

    public bool CheckingLiquid
    {
        get => checkingLiquid();
        set => checkingLiquid(value);
    }

    public bool RedWire
    {
        get => wire();
        set => wire(value);
    }

    public bool BlueWire
    {
        get => wire2();
        set => wire2(value);
    }

    public bool GreenWire
    {
        get => wire3();
        set => wire3(value);
    }

    public bool YellowWire
    {
        get => wire4();
        set => wire4(value);
    }

    public bool HasWire => anyWire();

    public bool IsTileInvisible
    {
        get => invisibleBlock();
        set => invisibleBlock(value);
    }

    public bool IsWallInvisible
    {
        get => invisibleWall();
        set => invisibleWall(value);
    }

    public bool IsTileFullbright
    {
        get => fullbrightBlock();
        set => fullbrightBlock(value);
    }

    public bool IsWallFullbright
    {
        get => fullbrightWall();
        set => fullbrightWall(value);
    }

    public byte LiquidAmount
    {
        get => liquid;
        set => liquid = value;
    }

    public int LiquidType
    {
        get => liquidType();
        set => liquidType(value);
    }

    public ushort TileType
    {
        get => type;
        set => type = value;
    }

    public short TileFrameX
    {
        get => frameX;
        set => frameX = value;
    }

    public short TileFrameY
    {
        get => frameY;
        set => frameY = value;
    }

    public ushort WallType
    {
        get => wall;
        set => wall = value;
    }

    public int WallFrameX
    {
        get => wallFrameX();
        set => wallFrameX(value);
    }

    public int WallFrameY
    {
        get => wallFrameY();
        set => wallFrameY(value);
    }

    public int WallFrameNumber
    {
        get => wallFrameNumber();
        set => wallFrameNumber((byte)value);
    }

    public bool HasTile
    {
        get => active();
        set => active(value);
    }

    public bool TopSlope => topSlope();

    public bool BottomSlope => bottomSlope();

    public bool LeftSlope => leftSlope();

    public bool RightSlope => rightSlope();

    public bool HasUnactuatedTile => nactive();

    public bool HasActuator
    {
        get => actuator();
        set => actuator(value);
    }

    public bool IsActuated
    {
        get => inActive();
        set => inActive(value);
    }
}
