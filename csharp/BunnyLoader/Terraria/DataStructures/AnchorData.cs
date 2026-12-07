using Terraria.Enums;

namespace Terraria.DataStructures;

public partial struct AnchorData
{
    public static AnchorData Empty => default;

    public AnchorData(AnchorType type, int tileCount, int checkStart)
    {
        this.type = type;
        this.tileCount = tileCount;
        this.checkStart = checkStart;
    }
}
