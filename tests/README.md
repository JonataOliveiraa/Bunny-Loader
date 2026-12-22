# tests/

The tests are **C# mods**: each folder installs into the game, does what it tests
for real (uses the item, summons the boss, saves and reloads the world) and writes
one log line per check, ending in `<tag> END pass=N fail=M`. The tag is the
manifest `id` in lowercase: `npc/ai` has the id `CsNpcAi` and logs `csnpcai`.

| Folder | What is in it |
|---|---|
| [`harness/`](harness) | `env` (god mode, no enemies) and `auto` (the autopilot state log), installed with every test; `shared` (stubs compiled into several tests); `wldmake` (builds the Example Mod arena world) |
| [`loader/`](loader) | Loading, assets, localization, saves, mods that use each other, source-only mods, API gaps, generics, FNA, `On_` hooks, world entry, load order |
| [`items/`](items), [`player/`](player), [`projectiles/`](projectiles), [`npc/`](npc), [`tiles/`](tiles), [`world/`](world), [`subworld/`](subworld), [`net/`](net), [`config/`](config), [`ui/`](ui), [`graphics/`](graphics), [`audio/`](audio) | One area of the API each |
| [`examplemod/`](examplemod) | Checks that run with the Example Mod; `check` compiles it on the PC |
| [`perf/`](perf) | Measurements: hook and frame cost, the compiler, the launcher, the sound queue |
| [`mp/`](mp) | The multiplayer battery: `mp.py`, the suites and their packs ([README](mp/README.md)) |

## Running

A test is named by its path here (`npc/ai`), by its manifest id (`CsNpcAi`) or by
its tag (`csnpcai`).

[`run-cs.sh`](run-cs.sh) builds nothing: it installs the test (with `harness/env`
and `harness/auto`), opens the game, enters the test world, waits for `END` and
prints the result lines; `SAMPLE=1` adds the Example Mod. [`run-mp.sh`](run-mp.sh)
does the same on two emulators, host and client. [`run-taps.sh`](run-taps.sh) also
performs the taps and swipes a test asks for in its log. [`run-suite.sh`](run-suite.sh)
runs a list and writes a table to `out/`. [`run-phone.sh`](run-phone.sh) runs one
test on a phone, keeping a copy of its saves and settings to restore.
[`build-cs.sh`](build-cs.sh) compiles the given packages, or all of them.

```bash
bash tests/build-cs.sh config/modconfig
bash tests/run-cs.sh config/modconfig
SAMPLE=1 bash tests/run-cs.sh examplemod/items
CLIENT=127.0.0.1:16417 bash tests/run-mp.sh config/mp
```

## Tests outside the game

| Test | What it checks | Needs the Example Mod |
|---|---|---|
| [`tiles/settled`](tiles/settled) | Mod tile readiness, including zero registered tiles: keeps quick start from waiting forever without the Example Mod. A standalone binary (`run.sh`), without opening the game or touching saves. | no |
| [`loader/ordersort`](loader/ordersort) | Sorting by `dependencies` (`mods/LoadOrder.cpp`) and reading the field from the manifest (`mods/ManifestText.cpp`): a dependency before whoever asks for it, the launcher's order for the rest, missing/cycle/ambiguous id disables the mod, an already sorted list does not change (the sync's). Runs on the PC: `wsl bash tests/loader/ordersort/run.sh`. | no |
| [`graphics/texpacknative`](graphics/texpacknative) | The production `content/textures/TexturePacks.cpp` and `MinimapFrame.cpp` against IL2CPP/Unity simulations, built with g++ on Linux/WSL: `python3 tests/graphics/texpacknative/run.py`. | no |
| [`perf/soundasync`](perf/soundasync) | A bounded SFX queue off the game thread: states/failures, cancellation, concurrent pause, retention and an Android A/B with normal and extreme load and bursts; see the [README](perf/soundasync/README.md). | save copies only |
| [`perf/launcher`](perf/launcher) | Launcher loading: cache/concurrency, GIFs and per-uid invalidation, with an A/B comparison of Explore, Settings and the page on Android. See the [README](perf/launcher/README.md) and the [results](perf/launcher/RESULTADOS.md). | restores preferences/cache; does not start the game |
