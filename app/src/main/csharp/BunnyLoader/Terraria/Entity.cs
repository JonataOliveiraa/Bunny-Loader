using Terraria.DataStructures;

namespace Terraria;

public readonly partial struct Entity
{
    public static IEntitySource GetSource_TownSpawn() => EntitySource_SpawnNPC.New();

    public static IEntitySource GetSource_NaturalSpawn() => EntitySource_SpawnNPC.New();
}
