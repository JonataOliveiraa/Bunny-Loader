# Multiplayer test battery

Runs the tests of `docs/historico/plano-multijogador.md` on two MuMu instances:
MuMu 0 (`127.0.0.1:16384`) hosts as `BagTest` in the flat world `QA_B1_Sonda`, MuMu 1
(`127.0.0.1:16416`) joins as `MPCliente`. Entry is by code through `tests/harness/auto`;
the only tap is JOGAR in the launcher.

Build a pack with `bash build.sh <pack>`. Run a suite with
`python -u mp.py suite suites/<name>.txt [--dll] [--only <regex>...]`; `--dll` pushes
`app/src/main/csharp/BunnyLoader/bin/Release/net10.0/BunnyLoader.dll` to both devices
first. `python mp.py env` starts and connects the instances, `python mp.py kill` stops
leftovers, and `python report.py [yyyymmdd-hhmmss]` joins the latest result of every
run into one table. Output goes to `tests/out/mp/<suite>-<time>/<run>/`.

Packs: `kit` (shared `MpTest` steps, compiled into every pack), `env` (god mode,
no spawns, noon, no rain or events), `self`, `join` (M1, M11), `game`
(M2 to M9), `sweep` (every piece of loaded content, both ways), `diff`
(desync detector), `save` (M10), `play` (ten minutes of play), `m12`
(M12 and diagnostics), `nettrace` (traffic per message), `extra` (an extra mod
for the sync refusals). `relay.py` adds delay, jitter, stalls and cuts.

Suite lines take the run name, the packs (a folder here, a path under `tests/` such
as `net/packets`, or a manifest id) and options such as `sample=1`,
`select=<regex>`, `env=`, `kit=0`, `relay=delay:150,jitter:40`,
`at=<regex>=>kill-client|bg-host:15|relay:cut+20`, `password=`, `keepsaves=1`,
`refusal=<regex>`, `expecthost=`/`expectclient=` and `wait=<seconds>`.

Arenas stand on the natural ground and get a dirt floor with grass on top; a player
who places or breaks a tile hovers beside the target row. With the ExampleMod loaded
it never rains (its luck player keeps a lantern night going), so the rain test runs
without the sample. `hellomod` is a copy of the store's Minishark Turbo package: the
host loads it and the client downloads it from the store in `m1-sync-download`, so
it has to match the store's version.
