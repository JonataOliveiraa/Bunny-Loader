# Multiplayer test plan

Written 2026-11-05. Goal: test in multiplayer everything that has only been
tested alone, on the user's phone and on MuMu, without subagents. Runs after
[plano-final-examplemod.md](plano-final-examplemod.md), over the finished content.

Status: executed on 2026-11-27 and 2026-11-28 on topology A (two MuMus), as the
user asked. Section 9 has what was built, what ran (47 runs and 2,335 checks, all
passing in the final run), the eight loader bugs found and fixed, and what stays out.

## 1. Where we stand

**Covered by a two-device pack** (last run on two MuMus):

| Pack | Covers |
|---|---|
| `csnet` | `ModPacket`, `HandlePacket` round trip |
| `csnetitem` | `NetSend`/`NetReceive` of `ModItem` and `GlobalItem` in message 5 |
| `csnetplayer` | `SyncPlayer`, `CopyClientState`, `SendClientChanges`, connect and disconnect |
| `csextraai`, `csnpcdraw` | `SendExtraAI`/`ReceiveExtraAI` |
| `cspvp` | PvP hooks and attacker item data |
| `csbiomemp` | Biome flags, `ModSystem` world data |
| `csconfigmp` | `ServerSide` config |
| `cstileentity` | Server placing a tile entity for a client |

**Never in multiplayer:** almost all the content ported since, by the record of
each block ("multiplayer not tested"), including the whole ExampleMod.

**Never on a phone:** no record of a phone and an emulator playing together. Every
run so far shares the emulators' timing and the same PC.

### Suspected bug class: `netMode` 3

On the phone the host plays, so its `Main.netMode` is **3**, the raw game field,
and `NetmodeID.Server` is 2. Code written for tML that tests
`Main.netMode == NetmodeID.Server` is false on the host, so a server-only branch
never runs there. tML's ExampleMod has 36 such tests and our sample 14, for
example in `BasicTileEntity` and `ExampleRiftProjectile`. Some are harmless, such
as skipping visuals on a dedicated server. Others may silently break the feature.
Block A of the final plan adds a compile warning and reviews the sample's cases.
Group M12 measures what still breaks, first, because it decides how the rest of the
failures read.

## 2. Topologies

| Name | Host | Clients | Use |
|---|---|---|---|
| A | MuMu 0 | MuMu 1 | Fast regression on every change |
| B | Phone | MuMu 0 | Real ARM host, real network |
| C | MuMu 0 | Phone | Real ARM client |
| D | Phone | MuMu 0 and 1 | Three players: selected groups only |

MuMu has three instances (0, 1, 2) and all were stopped when this was written. Each
needs the beta APK, `com.and.games505.TerrariaPaid` and a character with its own
name.

Network paths:

- **Phone hosting:** MuMu connects out to the phone's ZeroTier address, port 7777.
- **MuMu hosting, phone on ZeroTier:** `adb forward` only listens on localhost, so
  a relay on the PC listens on `10.147.18.202` and forwards to the forwarded port.
- **Phone on USB:** `adb reverse`, which is much faster than ZeroTier.

ZeroTier measured 0.2 to 2 MB/s today, so a 235 MB APK takes 10 to 20 minutes and a
35 MB DLL under a minute at its best. The tools avoid the APK where they can.

## 3. Part T: tools

Built first and in this order. T1 to T4 make a run possible, T5 to T7 make it
cover everything, and the rest make failures quick to read.

### T1. `tools/tests/mp/env.sh`: find the devices

Finds the phone (USB or ZeroTier) and the MuMus (`MuMuManager info`, `adb connect`),
starts stopped instances, and checks the package, the game and the unlocked screen.
Names devices by role, so tests never hold a port. Today `run-mp.sh` hard-codes
`16384` and `16416`, and the phone's port changes on each reconnect.

### T2. Entering the game without touches

`lib.sh` taps fixed coordinates for 1600x900, which do not work on a 2340x1080
phone, and touches on the user's phone are off limits unless asked for.

`csauto` learns to drive itself from a role passed by `setprop`
(`debug.bl.mp.role=host`, or `client:<ip>:<port>`): the phone's game has
`GUIMultiplayerHost.HostServer`, `Netplay.SetRemoteIP` and
`Netplay.StartTcpClient`, and it also dismisses the controls warning.

This needs a spike. If the game's menus refuse it, fall back to a tap table per
resolution, asking before using it on the phone.

### T3. `tools/tests/mp/relay.py`: network paths and bad networks

A TCP relay on the PC for the paths above, with optional delay, jitter, loss and a
timed cut. It gives latency on demand at home, and reconnect tests for M11.

### T4. `tools/tests/mp/deploy.sh`: fast, safe deployment

- Sends only what changed, by hash: `BunnyLoader.dll`, packs, saves.
- Verifies the hash on the device before installing (see section 7).
- Copies the test character and flat world per device, as the phone has no `su`.
- Takes a lock and a PID file, so two runs can never overlap, and kills leftovers
  by command line.
- Backs up and restores the phone's mods, settings and saves. The `uid` is checked
  before any `rm -rf`.

### T5. `MpTestKit`: writing a test becomes short

A small library that packs compile against:

```csharp
public sealed class MyTest : MpTest
{
    protected override IEnumerable<Step> Steps()
    {
        yield return Host("spawn the NPC", () => npc = NPC.NewNPC(...));
        yield return Barrier("spawned");
        yield return Client("sees it", () => Expect(Main.npc[npc].type == type));
    }
}
```

- `Host`, `Client`, `Everyone` steps; `Barrier` waits for all sides, through
  `ModPacket`, with a timeout.
- Results travel to the host, which writes one summary line per test, so one log
  read is enough over a slow link.
- It builds its own arena near the spawn, in god mode, without saving.
- Ticks identify events, as clocks differ: the phone was 9 minutes off the PC today.

### T6. `csmpdiff`: desync detector

An always-on pack. Every N ticks, each side hashes its view and the host compares:

- active NPCs: type, position with tolerance, life, `ai`, mod data sizes
- projectiles: type, owner, position, `ai`
- world items: type, stack, prefix
- players: life, mana, inventory, armor, buffs, mod player data
- a tile window around each player, chests and tile entities

On a mismatch it logs both values and takes a screenshot. It runs beside every
test and during normal play, so playing with the pack on is also a test.

### T7. `csmpsweep`: every piece of content, automatically

Walks `ModContent` by reflection instead of a hand-written list, for any loaded
mod. From the host and then from a client, and through `csmpdiff`:

| Content | Round trip |
|---|---|
| `ModItem` | Drop, pick up, use, chest, prefix, data |
| `ModProjectile` | Spawn, check on the other side, kill |
| `ModNPC` | Spawn, hit from the other side, kill, loot |
| `ModTile`, `ModWall` | Place, frame, break, drops |
| `ModBuff`, `ModMount`, `ModPrefix` | Apply and see it on the other side |

This covers most of the ExampleMod, and whatever comes later. It only proves the
generic path, so features with their own logic also get a scenario below.

### T8. `tools/tests/mp/suite.sh`: the runner

Takes packs and topologies. It writes `tools/tests/out/mp/<run>/` with each device's
log, screenshots on failure, tombstones and a summary table. A crash stops that run
and is reported with the first tombstone. A retry is allowed once and is marked as
a flake in the summary, never counted as a pass.

### T9. `csnettrace`: seeing the traffic

Optional pack: messages sent and received per second, by id and size, and any
dropped message. For reading a desync, and for the bandwidth in M11. It goes on the
game's send path, so it stays off by default.

## 4. Part M: what gets tested

Each group lists what the sweep cannot prove. All run on topology A first, then B
and C. D runs for M1, M6, M9 and M11.

### M0. Baseline

The existing packs of section 1 on A, B and C, before the new tests. Anything
failing here gets fixed or listed first.

### M1. Joining and leaving

Mod sync accepted and refused, the download of a missing mod, texture rules, cheat
rule, vanilla server refused (`debug.bl.nowelcome`), password, joining late with a
boss alive, rejoining, a client dropping, the host leaving.

### M2. World and tiles

Sections with mod tiles and walls, paint and slopes. From a client: placing and
breaking mod tiles and multitiles, doors, chests and dressers with mod items, signs,
tile entities, music box and other wired tiles, pressure plate, statues, banners,
trees, rubble, conversion, pylons and teleporting.

### M3. Items

Mod prefix across the network, `NetSend` data in drops and chests, stacks, ammo,
consumables, healing, reforging, shop purchases from a client, coins. Check the
fixed limits on item types in network messages.

### M4. Player

Mod data on late join, buffs with mod ids, equipment visuals seen by the other
player (wings, armor, hair, dyes), mod mounts, dash, resources, death and respawn,
PvP damage, teleports.

### M5. Projectiles

Mod type spawned by a client, `ai` and extra data, ownership, hits on NPCs from a
client (the phone's `StrikeNPC` sends raw damage in message 28), minions and
`originalDamage`, sentries, whip tags, hostile projectiles, the projectile limit.

### M6. NPCs and bosses

Mod types in message 23, life sync, a boss summoned by a client (message 61 and
`MPAllowedEnemies`), multipart NPCs, boss bar, instanced loot and treasure bags,
banners, catching critters. Town NPCs: arrival, names, housing, dialogue, shops,
happiness, traveling merchant, attacks, and `DrawTownAttack*` seen by the other
player. Emotes.

### M7. Systems and commands

`ModSystem.NetSend`/`NetReceive`, `ModCommand` of each type (client, server, world),
chat broadcasts, downed flags and `ModSystem` data on join.

### M8. Visuals and sound

Dust, gore, combat text, sounds and mod music heard by each side, and screen effects
staying local. The check is that nothing crashes and nothing is sent twice. What it
looks like is checked by screenshot.

### M9. Events and `ModInvasion`

`csinvasionmp`: start from a client (request) and from the host, spawning around
each player, points from kills by either side, wave change, bar values on both,
late joiner mid-wave, failure, reward, save on the host, block against vanilla
events. Rain, time, biomes and scene effects on each side.

### M10. Saves after a session

World reopened by the host and character reopened by each client, with mod data
intact and nothing duplicated or lost.

### M11. Robustness

- 10-minute play with `csmpdiff` on, including a boss and an invasion.
- With the relay: 150 ms delay, jitter, a little loss, and a cut followed by a rejoin.
- The app sent to the background and the phone locked, as host and as client.
- Three players (D). Bandwidth, and frame time compared with single player.

### M12. `netMode` 3 (first)

The warning, the review of the sample and the guide were done in block A of the
final plan. Here:

1. List every `netMode` test in `BunnyLoader`, by what it means: "I am the server",
   "I am not a client", "I render".
2. Run each sample case on a phone host and record what happens.
3. Fix what still breaks, and revisit D6 if the warning is not enough.

## 5. Order

Starts when the final plan is finished.

1. T1, T2, T4: a run starts by itself on every topology.
2. M0, then M12.
3. T5, T6, T7, T8, T3.
4. Sweep on A, then B and C. Fix what it finds.
5. M1 to M11 by group. T9 when a failure needs it.
6. A full `suite.sh` run on A, B and C before closing, with a table of what was
   covered and what stays out.

## 6. Limits to state in the result

- Three devices is the maximum here, and MuMu's graphics differ from the phone's.
- Crossplay with the iOS or PC game is not covered.
- Screen touches on the phone need the user's go-ahead or the user's hands.
- The phone must be free and unlocked during its runs. Plan these with the user.

## 7. Lessons already paid for

From 2026-11-05, and built into T4:

- On Windows, stopping a background task did not kill the script or its `adb push`.
  Two runs overlapped, truncating the DLL (`BadImageFormatException` in the mod
  compiler) and corrupting an APK push.
- `run-phone.sh restore` with a path instead of the short pack name gets an empty
  `uid` and would run `rm -rf bunny_packs/`.
- `GameActivity` is not exported: return to the game with `monkey`, not `am start`.
- `IsMusicPlaying` reads stored state now: check real audio with `dumpsys audio`.

## 8. Decision

| # | Question | Answer |
|---|---|---|
| D6 | What should `Main.netMode == NetmodeID.Server` mean on a phone host? | Left to the implementer by the user (2026-11-05). Keep the raw field, as hiding it would break visuals on the host, and warn at compile time in `ModCompiler`, suggesting `(Main.netMode & NetmodeID.Server) != 0`. Revisit only if M12 shows this is not enough |

## 9. Execution (2026-11-27 and 2026-11-28)

The user asked for the whole plan on two MuMus, with hundreds of tests, a flat world
and no tombstones, and allowed additions to the plan. Everything ran on topology A:
MuMu 0 (`127.0.0.1:16384`) hosts as `BagTest` in the flat world `QA_B1_Sonda`,
MuMu 1 (`127.0.0.1:16416`) joins as `MPCliente`. Both run the APK built from `main`
at `ae42f450` (versionCode 637), with the runtime fixes below pushed as a new
`BunnyLoader.dll`. Topologies B, C and D need the phone and did not run.

### Tools built (part T)

| Tool | Where | What it does |
|---|---|---|
| T1 env | `tools/tests/mp/mp.py env` | Reads `MuMuManager info`, starts stopped instances, connects adb, checks the beta package and the game, names the devices by role |
| T2 entry without touches | `tools/tests/csauto` | `role.txt` in the pack makes csauto host (`GUIMultiplayerHost.HostServer()` after selecting the player and world) or join (the `SubworldNet.Connect` sequence) by code, with an optional password (the host's goes in `GUIMultiplayerHost._password`, which `HostServer()` reads; `Netplay.ServerPassword` alone is overwritten) and `Main.autoPass`; it hides the touch controls prompt and logs why a connection screen was left. The only tap left is JOGAR in the launcher. The spike in the plan worked on the first try, so no tap table was needed |
| T3 relay | `tools/tests/mp/relay.py` | TCP relay on `127.0.0.1:7777` to the host's forwarded port, with delay, jitter, stalls and timed cuts, and a control port the runner drives (`at=...=>relay:cut+20`) |
| T4 deploy | `mp.py` (`prepare`, `deploy_pack`) | Pushes a pack only when its content hash differs from the one recorded on the device, checks it landed, restores the host's player and flat world and the client's player from `/data/local/tmp`, writes `mods.xml`, `mod_order.xml` and `settings.xml`, clears `ModConfigs`. A lock file stops two runs from overlapping; `mp.py kill` stops leftovers |
| T5 kit | `tools/tests/mp/kit` | `MpTestMod` and `MpTest`: steps on the host, the client or both, `Settle` waits, `Check`/`Skip`, shared values, barriers through `ModPacket`, one result line per check on the host. `select.txt`, `clients.txt` and `hostleave.txt` change a run without rebuilding |
| T6 desync detector | `tools/tests/mp/csmpdiff` | Every 4 s the host asks for the client's view (NPCs near the client, world items, players' life, inventory, armor, dyes, buffs and mount, and a 70x36 tile window hashed per block) and reports what differs on two snapshots in a row (for an NPC, the same type both times, and life apart by more than 2 or 2%), with a screenshot |
| T7 sweep | `tools/tests/mp/csmpsweep` | Walks every `ModItem`, `ModProjectile`, `ModNPC`, `ModTile`, `ModWall`, `ModBuff`, `ModMount` and `ModPrefix` of the loaded mods by reflection and runs the round trips of section 3 from both sides |
| T8 runner | `mp.py suite`, `report.py` | Takes a suite file (one run per line, packs and options), writes `tools/tests/out/mp/<suite>-<time>/<run>/` with both logs, screenshots, tombstones and `result.json`, and a `summary.md`. A crash or timeout retries once and the retry is marked as a flake. `report.py [since]` joins the latest result of every run into one table |
| T9 traffic | `tools/tests/mp/csnettrace` | Messages per id and bytes received every 5 s, totals on unload. Off by default |

### Additions to the plan

- `csmpenv`, loaded in every run: god mode for each local player, no natural spawns,
  noon, no rain, no events and no coins lost on death (csauto already blocks
  tombstones). Tests turn parts off with `Call("time", false)` and the like, and
  `hostcfg.txt` sets the host's sync rules.
- Tiles in the sweep are placed through the player's own path
  (`Player.PlaceThing_Tiles` with the item in hand, `Player.tileTargetX/Y`,
  `itemAnimation` and `controlUseItem`) and broken with `PickTile`. Emulating the
  placement with messages 79 and 17 gave false failures.
- `SKIP` results for content a check does not apply to (a buff that removes itself,
  a projectile only the server may spawn, a worm segment spawned alone).
- M1 also covers refusals by rule (sync off, texture packs, wrong password, a
  vanilla server through `debug.bl.nowelcome`), the cheat rule and the accepted sync,
  with the download of a missing mod from the store.
- M2 gained a wired circuit (switch, lamp and a mod door), a mod music box and a mod
  statue switched by a client, a red, a weighted and a mod pressure plate stepped on
  by a client, vanilla and mod signs read and rewritten by a client, and a client
  teleporting between two mod pylons. M6 gained a critter caught by a client, the
  treasure bag of a vanilla and a mod boss in an expert world, one per player, and a
  mod town NPC that a client moves into a house of mod blocks and walls and evicts.
  M3 checks the traveling merchant's stock with mod items in message 72, M7 a mod
  NPC's shop sent by `ModSystem.NetSend`, M5 the sentry limit of a client, M8 mod
  dust staying local and M7 a Chat command typed on a client.
- Test arenas stand on the natural ground (the first dirt, grass or stone from the
  top, so an arena ceiling or the sand a projectile test piles on the spawn is not
  taken for the floor), get a floor of dirt with grass on top (the game only places
  grass over dirt), and the placing player hovers beside the target row, so objects
  on the floor and under the ceiling are both in reach. A tile that the placer's own
  frame check removes at once (it needs an anchor the arena lacks) is a `SKIP`.
- M12 starts with the inventory below.

### M12: every `netMode` test in the runtime

| Meaning | Tests |
|---|---|
| pure client (`== 1`) | 25 |
| server role (`(netMode & 2) != 0`) | 21 |
| single player only (`== 0`) | 16 |
| authority: single player or host (`!= 1`) | 16 |
| in multiplayer (`!= 0`) | 9 |
| no server role (`(netMode & 2) == 0`) | 8 |
| plays locally (`(netMode & 1) != 0`) | 4 |
| renders, anything but a dedicated server (`!= 2`) | 3 |
| does not play locally (`(netMode & 1) == 0`) | 3 |
| dedicated server only (`== 2`) | 2 |

The two `== 2` tests are right on a phone host (a command from another player, and a
grab bag that only a dedicated server skips). Two were wrong and are fixed:
`EmoteBubble.MakePlayerEmote` used `== NetmodeID.Server`, and `TileDoorHooks` used
`(netMode & 1) == 0` where the game uses `!= 1`. In the sample, `ExampleVine` and
`AdvancedPylonTileEntity` synced only on `== NetmodeID.Server`; they now use the bit
test. The other `== NetmodeID.Server` cases in the sample only skip visuals. D6 stands.

### Bugs found and fixed

| # | Where | What happened | Fix |
|---|---|---|---|
| 1 | `TileObjectHooks.CheckObject`, `PylonHooks.CanPlace` | A mod pylon broke itself on the first `TileFrame` after it was registered, in single player too: the check that keeps a placed object asks `TileObject.CanPlace`, and the pylon hook answered "one of this type already exists" about the pylon itself. The phone's `CanPlace` has no `checkStay` | `TileHooks.CheckingExisting` while the check runs; the pylon rule is skipped then |
| 2 | `PylonHooks` | A mod pylon placed by the host never appeared on clients: the pylon list reached the client before message 79, and the client refused to place a second pylon of the type | The pylon rule is skipped while a client places an object for the server (`WorldGen.PlaceObject` from message 79) |
| 3 | `TileEntityHooks.Place` | On the host, a mod tile entity was sent before the tiles of its object | The entity waits for the next tile message (79, 17 or 20) or the next `TileEntity.PerformUpdates` |
| 4 | `ChestHooks.SendData` | A mod chest or dresser placed by the host showed up on clients as a vanilla dresser: the game's message 34 only knows the vanilla kinds | On the host too, message 34 for a mod chest becomes the Bunny Loader "placed" message with the tile type and chest index |
| 5 | `EmoteBubbleHooks`, `EmoteBubble.TML` | An emote made by the host showed nowhere, through the emote wheel (`MakeLocalPlayerEmote`) or the API (`MakePlayerEmote`): both send message 120, which only a server reads. This is the phone game's own behavior | On the host both create the bubble with `NewBubble`, which the game syncs through `Main.NetHost` |
| 6 | `TileDoorHooks` | A mod door opened by wire on the host did not mark its wires as done | `Main.netMode != 1`, as the game |
| 7 | `samples/ExampleModCSharp` | `ExampleVine` growth and `AdvancedPylonTileEntity.isActive` never reached clients of a phone host | Bit test for the server role |
| 8 | `TileHooks.Wire` | A wire never opened or closed a mod door, in single player too: the game's `HitWireSingle` only knows the vanilla door types | After the game's own handling, a mod tile with an `OpenDoorID` opens (a random side, then the other) and one with a `CloseDoorID` closes, with message 19, as the game does for its doors |

Fixes 1, 4 and 8 also matter outside multiplayer: a mod pylon could not survive a
block placed next to it, and no wire could move a mod door.

### Behaviors found that are the game's, not the loader's

- A client cannot spawn hostile or falling-block projectiles; the server drops them.
- `lifeMax` changed on the server does not reach clients (a full-life NPC is sent as
  "full", and the client uses its own `lifeMax`).
- In 1.4.5 banners are not dropped: every N kills adds a claimable banner
  (`BannerSystem.claimableBanners`), claimed through the server.
- A client only gets a chest's contents when it is in reach of the chest.
- An item a client drops is reserved for the nearest player, and the server only
  looks again every 300 ticks (message 39), so another player can wait 5 s to pick
  it up.
- A chest entry on a client survives a tile square that removes the chest; only the
  kill message (17) runs `KillTile` and `DestroyChest` there. The client then refuses
  to place a new chest on that spot (`FindEmptyChest` finds the old entry) without
  telling the server.
- With the ExampleMod loaded it never rains: `ExampleLuckPlayer.PreModifyLuck` sets
  `LanternNight.GenuineLanterns` on every luck update, and `Main.UpdateTime` stops
  rain during a lantern night. The rain test runs without the sample.
- The same `PreModifyLuck` sets `HasGardenGnomeNearby`, which the game resets from the
  scene on the next update and marks luck for sync, so each player sends message 134
  every tick (about 64 a second, 130 on the host that relays them). Without the
  sample there is none.
- On a phone host the dungeon's Old Man (NPC 37) flips his home between the dungeon
  and (-1, -1) on every update, with or without mods, so message 60 goes out about
  130 times a second. Nothing in the loader touches NPC homes.

### Results

Every suite ran again on 2026-11-28 from 03:31 with the final `BunnyLoader.dll`. Five
runs failed on flaws of the tests, not of the loader, and ran again after the fix:
`m3-items` (the dropped mod item stayed reserved for the client past the 10 s wait),
`m1-sync-off-refused` (the expected log line named the mod's file instead of its
display name), `m12` (the sample pylon flips `isActive` at random, so a fixed 0.7 s
comparison missed one sample in five), `sweep` (a walking Guide drew a position
desync) and `m11-latency-sweep` (loot the host picked up before the client's check
counted as missing). The table has the latest result of each run: 47 runs, 2,335
checks, 2,247 passed, none failed and 88 skipped for a stated reason.

| Run | Suite | Status | Checks | Pass | Fail | Skip |
|---|---|---|---|---|---|---|
| m0-csbiomemp | m0 | pass | 13 | 13 | 0 | 0 |
| m0-csconfigmp | m0 | pass | 12 | 12 | 0 | 0 |
| m0-csexmp | m0 | pass | 12 | 12 | 0 | 0 |
| m0-csextraai | m0 | pass | 2 | 2 | 0 | 0 |
| m0-csinvasionmp | m0 | pass | 15 | 15 | 0 | 0 |
| m0-csissuesmp | m0 | pass | 3 | 3 | 0 | 0 |
| m0-csnet | m0 | pass | 2 | 2 | 0 | 0 |
| m0-csnetitem | m0 | pass | 3 | 3 | 0 | 0 |
| m0-csnetplayer | m0 | pass | 7 | 7 | 0 | 0 |
| m0-csnpcdraw | m0 | pass | 2 | 2 | 0 | 0 |
| m0-cspvp | m0 | pass | 5 | 5 | 0 | 0 |
| m0-cstileentity-1 | m0 | pass | 9 | 9 | 0 | 0 |
| m0-cstileentity-2 | m0 | pass | 10 | 10 | 0 | 0 |
| m1-basics | m1 | pass | 4 | 4 | 0 | 0 |
| m1-cheats-blocked | m1 | pass | 3 | 3 | 0 | 0 |
| m1-client-drop | m1 | pass | 2 | 2 | 0 | 0 |
| m1-client-extra-mod | m1 | pass | 1 | 1 | 0 | 0 |
| m1-host-leaves | m1 | pass | 4 | 4 | 0 | 0 |
| m1-late-join-boss | m1 | pass | 3 | 3 | 0 | 0 |
| m1-password-ok | m1 | pass | 2 | 2 | 0 | 0 |
| m1-password-wrong | m1 | pass | 1 | 1 | 0 | 0 |
| m1-rejoin | m1 | pass | 3 | 3 | 0 | 0 |
| m1-sync-accept | m1b | pass | 4 | 4 | 0 | 0 |
| m1-sync-download | m1b | pass | 4 | 4 | 0 | 0 |
| m1-sync-off-refused | m1 | pass | 1 | 1 | 0 | 0 |
| m1-sync-offer | m1 | pass | 1 | 1 | 0 | 0 |
| m1-textures-allowed | m1 | pass | 2 | 2 | 0 | 0 |
| m1-textures-refused | m1 | pass | 1 | 1 | 0 | 0 |
| m1-vanilla-server | m1 | pass | 1 | 1 | 0 | 0 |
| m10-read | m10 | pass | 8 | 8 | 0 | 0 |
| m10-write | m10 | pass | 3 | 3 | 0 | 0 |
| m11-background-client | m11 | pass | 2 | 2 | 0 | 0 |
| m11-background-host | m11 | pass | 2 | 2 | 0 | 0 |
| m11-cut-rejoin | m11 | pass | 2 | 2 | 0 | 0 |
| m11-latency-game | m11 | pass | 78 | 78 | 0 | 0 |
| m11-latency-sweep | m11 | pass | 585 | 557 | 0 | 28 |
| m11-long-play | m11 | pass | 8 | 8 | 0 | 0 |
| m12 | m12 | pass | 17 | 17 | 0 | 0 |
| m2-world | game | pass | 49 | 49 | 0 | 0 |
| m3-items | game | pass | 31 | 31 | 0 | 0 |
| m4-player | game | pass | 20 | 20 | 0 | 0 |
| m5-projectiles | game | pass | 10 | 10 | 0 | 0 |
| m6-npcs | game | pass | 37 | 37 | 0 | 0 |
| m7-m9-systems | game | pass | 13 | 13 | 0 | 0 |
| m9-weather | game | pass | 3 | 3 | 0 | 0 |
| self | self | pass | 9 | 9 | 0 | 0 |
| sweep | t7 | pass | 1326 | 1266 | 0 | 60 |
| total | | | 2335 | 2247 | 0 | 88 |

### What stays out

- The phone in any role (topologies B, C and D) and three players.
- Crossplay with the iOS or PC game.
- Shop purchases (local to the client; only the inventory sync the M3 tests check
  goes over the network), happiness, the boss bar drawing, sounds and music, gore
  and screen effects staying local.
- Frame time against single player (`csmpperf` is built for the phone as client).
