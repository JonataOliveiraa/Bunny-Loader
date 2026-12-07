using System;
using System.IO;
using MpKit;
using Terraria;
using Terraria.ModLoader;
using Terraria.ModLoader.IO;

namespace CsMpGame;

public sealed class CsMpGameMod : MpTestMod
{
    public const byte KindSystem = 201;

    public override object? Call(params object?[] args) => null;
}

public static class Sample
{
    public static bool Loaded => ModLoader.HasMod("ExampleMod");

    static T Get<T>(string name) where T : class, IModType =>
        ModContent.TryFind("ExampleMod", name, out T value) ? value : throw new MpFail($"ExampleMod has no {typeof(T).Name} named {name}");

    public static int Item(string name) => Get<ModItem>(name).Type;

    public static int Tile(string name) => Get<ModTile>(name).Type;

    public static int Wall(string name) => Get<ModWall>(name).Type;

    public static int Npc(string name) => Get<ModNPC>(name).Type;

    public static int Projectile(string name) => Get<ModProjectile>(name).Type;

    public static int Buff(string name) => Get<ModBuff>(name).Type;

    public static object? Env(string what, bool on) => ModLoader.TryGetMod("CsMpEnv", out Mod env) ? env.Call(what, on) : null;
}

public sealed class DataItem : ModItem
{
    public int Value;

    public override void SetDefaults()
    {
        Item.width = 16;
        Item.height = 16;
        Item.maxStack = 1;
        Item.value = 100;
    }

    public override void SaveData(TagCompound tag) => tag["value"] = Value;

    public override void LoadData(TagCompound tag) => Value = tag.ContainsKey("value") ? tag.GetInt("value") : 0;

    public override void NetSend(BinaryWriter writer) => writer.Write(Value);

    public override void NetReceive(BinaryReader reader) => Value = reader.ReadInt32();
}
