using System;
using Terraria;

namespace CsBoost;

public sealed record Scene(string Name, Action<Player> Setup, Action<Player, int> Keep, Action Cleanup);
