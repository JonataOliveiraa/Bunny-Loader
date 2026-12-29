# Frame time without and with the boost

The boost lives in `app/src/main/cpp/boost`. `ProjectileScan` skips
`Projectile.Damage_PVE` when no active NPC is near the projectile's hitbox. The
game asks a long list of questions about each of the 200 NPC slots before it
compares two rectangles; the boost compares the rectangles first. Projectiles
with a collision of their own (the game's `IsAComplexCollision` table and the
four AI styles it treats apart) always run the original code. So do mod
projectiles that override `Colliding`, because the loader puts them in that table.

It is on for everyone; `bl_boost_set(0)` turns it off, which only this test does.

## Running

```bash
bash tests/build-cs.sh perf/boost
BL_PKG=com.bunnyloader.bench bash tests/run-phone.sh perf/boost
```

Each scene runs in rounds off, on, on, off, so heating weighs the same on both
sides. Without a `scenes.txt` beside `CsBoost.dll`, every scene runs. The file
takes scene names and these words:

| Word | Effect |
|---|---|
| `block=N`, `rounds=N` | frames per round and rounds per scene |
| `wide` | camera at its farthest zoom |
| `verify`, `every=N` | checks behaviour instead of time; one scan in N is run twice |
| `force` | boost on in every round, for a profiler |

`verify` makes two checks. `scan` runs every skipped scan again with the boost
off and expects nothing to change in the projectile or in the NPCs. `hits`
(scene `alltypes`) shoots every projectile type of the game at a crowd with the
same random seed, without and with the boost, and expects the same NPCs hurt by
the same amount.

Scene `bosses` does both with the game's bosses, each running its own AI. Give it
`verify every=1 rounds=1 block=2000`, or the last ones have no time to appear.

`GAIN` compares the average fps and the slowest 1% of the frames. The screen
runs at 60 Hz, so a scene that already holds 60 shows no gain in fps; look at
`draw`, `update` and `worst1` there.

A hot phone lowers its clocks and hides everything else. Wait for the `SKIN`
value of `adb shell dumpsys thermalservice` to fall below 41 before each run.

## Results

Galaxy A15 5G (Mali-G57 MC2, 60 Hz), 2026-12-28, `wide`, cool phone unless noted:

| Scene | fps off | fps on | Slowest 1% off | Slowest 1% on | Update off | Update on |
|---|---|---|---|---|---|---|
| `horde`: 190 NPCs, 500 shots | 36.5 | 60.0 | 51.6 ms | 26.8 ms | 19.0 ms | 6.4 ms |
| `horde`, hot phone | 16.6 | 58.5 | 87.8 ms | 30.7 ms | 49.9 ms | 7.3 ms |
| `homing`: 150 NPCs, 300 homing shots | 53.8 | 60.1 | 48.6 ms | 22.8 ms | 10.3 ms | 7.4 ms |
| `homing`, hot phone | 35.9 | 57.8 | 53.4 ms | 39.6 ms | 18.8 ms | 8.4 ms |
| `storm`: 120 NPCs, 250 shots, dust, rain | 56.6 | 58.1 | 26.9 ms | 31.2 ms | 7.4 ms | 5.6 ms |
| `battle`: 60 NPCs, 200 shots | 58.8 | 59.9 | 40.1 ms | 24.4 ms | 4.5 ms | 3.9 ms |

The scenes without combat already hold about 60 fps and do not change.
