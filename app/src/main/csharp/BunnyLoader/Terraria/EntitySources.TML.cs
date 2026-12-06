using Terraria.DataStructures;

namespace Terraria.DataStructures
{
    public readonly partial struct EntitySource_ShakeTree
    {
        public EntitySource_ShakeTree(int x, int y) : this(New(x, y).Pointer)
        {
        }
    }

    public readonly partial struct EntitySource_TileBreak
    {
        public EntitySource_TileBreak(int tileCoordsX, int tileCoordsY, string? context = null) : this(New(tileCoordsX, tileCoordsY).Pointer) { }
    }
}

namespace Terraria
{
    public readonly partial struct Entity
    {
        public static IEntitySource GetSource_TownSpawn() => EntitySource_SpawnNPC.New();

        public static IEntitySource GetSource_NaturalSpawn() => EntitySource_SpawnNPC.New();
    }

    public readonly partial struct Projectile
    {
        public IEntitySource GetSource_FromThis(string? context = null) => EntitySource_Parent.New(this);
    }
}
