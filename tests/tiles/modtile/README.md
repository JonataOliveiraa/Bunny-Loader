# C# tiles integration test

Run on the reserved device:

```sh
DEVICE=127.0.0.1:16416 bash tests/run-cs.sh tiles/modtile
DEVICE=127.0.0.1:16416 KEEPSAVES=1 bash tests/run-cs.sh tiles/modtile
```

The first run checks 49 cases. A preserved world containing the Block sidecar entry adds a strict reload check, for 50 cases. The persistence marker is at tile 64,64 with frame 18,36. The test also exercises a solid block and a 2x2 object, whole-object destruction, default and explicit drops, vetoes, dust, pick power, wiring, direct mobile right click, cursor icon, animation, native draw-data callbacks, drawing/special drawing, emitted light reaching Lighting.AddLight, nearby effects, danger/spelunker coordinates and global hooks on vanilla dirt. King/queen statues are checked in both actual hook installation orders, including PreHitWire vetoes before teleportation. Crafting station adjacency checks the precomputed aliases. `HookOrder` records the first call of each ModTile and GlobalTile hook, and eleven checks compare that order with tModLoader's `TileLoader`: CanKillTile, CanDrop, KillSound, CreateDust, Drop, CanPlace, Slope, CanReplace, PlaceInWorld, DrawEffects and EmitParticles.

The test runner waits for the complete mod load before opening the world. Opening it as soon as harness/auto first logs the menu can happen before the native save backend is installed. The touch-controls dialog pauses the world; dismiss it on the visible emulator with the normal Later button.

## Recorded validation

On 2026-10-31, MuMu 127.0.0.1:16416:

| Check | Result |
| --- | --- |
| Fresh C# world | 31/31 |
| Reopened C# world | 32/32 |
| items/moditem | 9/9 |
| npc/modnpc | 19/19 |
| npc/loot | 41/41 |
| npc/town, NOENV=1 | 33/33 |
| NativeApi order | 99 entries, pass |
| Debug APK | Build passes; packaged runtime matches the built DLL |
| ExampleMod | Complete sample compiles |

The tile guide and phase-5 plan record the mobile rendering/light/map limitations and the deferred systems. This suite does not validate multiplayer tile synchronization.

## Tile review follow-up

On 2026-10-31, the reformatted runtime passes 38/38 fresh and 39/39 reopened on MuMu 16416. The additional checks cover cached station adjacency, both king/queen statue hook orders and vetoes before NPC teleportation.

## Hook order

On 2026-11-14, MuMu 127.0.0.1:16384 (beta), the runtime that calls each hook in tModLoader's order passes 49/49 fresh. With the runtime before it, the 38 older checks pass and the eleven order checks fail, each one logging the old order.
