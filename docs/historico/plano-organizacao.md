# Repository organization plan

Written 2026-12-06 over `master` at `d3708401`. Goal: answer the criticism that
the repository is badly organized with a map of what it holds today, a comparison
with fourteen projects that do the same kind of work (IL2CPP, inline hooks, Unity
mod loaders, tModLoader), a set of rules, and the order in which to apply them.

Status: phases 0 to 7 are done.

## 1. What the repository holds today

4,237 tracked files. The working folder takes about 16 GB on disk, almost all of
it ignored build output and local data.

| Area | Tracked files | What is in it |
|---|---:|---|
| `samples/` | 1,620 | `ExampleModCSharp` (1,032), the JavaScript `ExampleMod` (530), five small JavaScript samples (40), the `FonteComicNeue` font pack (17) |
| `tools/` | 1,350 | `tools/tests` (1,249: 195 flat `cs*` folders, `mp/` with 98), 10 loose scripts at `tools/`, the rest in 11 subfolders |
| `app/` | 1,058 | C# 639 (`BunnyLoader` 625, `ProxyGen` 9, `BunnyLoader.Compiler` 5), C++ 224, Kotlin 69, Java 2, resources 69, unit tests 35 |
| `docs/` | 134 | `historico/` 119 (of which about 60 are raw `.txt`/logcat measurement files), `imagens/` 15 |
| `catalog/` | 26 | the BL Catálogo app, a Gradle module |
| `changelogs/` | 23 | one file per version |
| root | 27 | build files, seven policy documents, one loose PNG |

| On disk, ignored | Size |
|---|---:|
| `.claude/worktrees` (4 worktrees, 3 on a detached HEAD) | 6.5 GB |
| `app/build` | 3.1 GB |
| `out/` | 2.8 GB |
| `build/` | 2.0 GB |
| `exmod_tmod/` | about 1 GB |
| `refs/` | 541 MB |
| `.devcycle/` | 222 MB |
| `terraria1456_assets/` | 160 MB |
| `play_assets/` | 113 MB |

### What a visitor sees on GitHub

The root listing has 30 entries. Four of them are folders that hold only a README
or one leftover file: `_icons/`, `_sprites/`, `refs/` and `terraria1456_assets/`
(a `build.gradle.kts` for an asset pack that `settings.gradle.kts` no longer
includes, named after game version 1.4.5.6 while the game is on 1.4.5.8.6). Folder
names mix three styles (`play_assets`, `play-store-texts`, `_icons`). There is
`gradle/wrapper/gradle-wrapper.properties` but no `gradlew`, so nobody can build
with the usual command, and `.github/` has a PR template and no workflow.

## 2. Problems found

### 2.1 Split files

Only C# has them; C++, Kotlin, Java, Python and shell have none.

- **21 types written across 76 files.** The largest:

  | Type | Files | Lines |
  |---|---:|---:|
  | `Terraria/ModLoader/NPCLoader` | 16 | 2,172 |
  | `Terraria/Player` | 9 | 404 |
  | `Terraria/NPC` | 5 | 315 |
  | `Terraria/Item` | 4 | 145 |
  | `Terraria/Projectile` | 4 | 138 |
  | `Terraria/Main` | 4 | 111 |
  | `UtilsExtensions`, `ModSystem`, `ItemLoader`, `ID/NPCID` | 3 each | |
  | `WorldGen`, `Utils`, `Tile`, `Mount`, `TileLoader`, `LocalizedText`, `Language`, `Lang`, `ID/TileID`, `ID/ItemID`, `ID/BuffID` | 2 each | |

- A second scan, by declaration instead of file name, found more: `TileHooks` in 7
  files, `TileLoader` and `WallLoader` parts inside `BiomeConversionLoader.cs`, `ItemID`,
  `TileID` and `ProjectileID` parts inside `ContentTables.TML.cs`, `ItemUseStyleID`
  inside `ConstantSearch.cs`, `Point16` inside `TilePlacement.TML.cs`, `Player`, `NPC`
  and `Projectile` inside `EntitySources.TML.cs`, the XNA types spread over
  `XnaConstructors.cs` and the FNA `*.Math.cs` files, and `Checks` in the `cstile` test.
- **73 types in a single file with a suffix** (`Cursor.TML.cs`,
  `NetworkText.TML.cs`, ...). They are not split, but the name implies a second half.
  That half is the ProxyGen proxy, generated as `app/build/generated/csharp/<Type>.g.cs`.
- The suffixes do not follow one pattern: `Player.TML.Hurt.cs` next to
  `Player.ItemUse.TML.cs`, `NPC.TML.Hit.cs` next to `NPC.Gravity.TML.cs`.
- Names like `NPCLoader.Extra.cs` (23 methods, 424 lines) do not tell where a hook lives.
- tModLoader, the model for the API, keeps `NPCLoader.cs` (1,587 lines, 107 methods)
  and `ItemLoader.cs` each in a single file. The split is ours; it was not inherited from tML.
- `samples/ExampleModCSharp` has `ExampleMod.ModCalls.cs` and `ExampleMod.Networking.cs`,
  copied from tML's ExampleMod.

### 2.2 Dead JavaScript

JavaScript left the project at `abf48278` (tag `js-final`), but the tree still has:

- `samples/ExampleMod` (232 `.js`, 530 files) and `HelloMod`, `VidaCheia`, `SemQueda`,
  `DobroDeDano`, `TemploPiramide` (JavaScript samples with Portuguese names);
- `app/src/main/cpp/script/`, a folder name from the JavaScript engine that now holds
  the Mono host (`script/dotnet/`) and `script/api/Console`;
- a `.gitignore` line for QuickJS, and test manifests that still mention it.

### 2.3 Tests

- 1,249 files in 195 flat `tools/tests/cs*` folders. The `cs` prefix stopped telling
  anything once everything became C#.
- Related tests sit far apart in alphabetical order: `csnpc`, `csnpcai`, `csnpcdraw`,
  `csnpcloot`, ... and `cssubworld`, `cssubworld2`, `cssubwld`, `cssubtrans`, `cssubmp`, `cssubmap`.
- Tests live under `tools/`, next to dump and publishing scripts. In tML, scotland2,
  ShadowHook and ByteHook, tests have their own top-level folder or module.

### 2.4 Native code (`app/src/main/cpp`)

Already split by subsystem (`boot`, `core`, `hook`, `il2cpp`, `graphics`,
`content/<entity>`, `menu`, `mods`, `script`, `third_party`). This is close to what
ShadowHook and LSPosed do. The remaining problems are:

- `menu/CheatBridgeDex.h`: 10,855 generated lines kept next to hand-written code;
- `menu/` mixes the Mod Menu with the cheats (`Powers.cpp` 1,617 lines, `Cheats.cpp` 1,090);
- `script/` (see 2.2);
- families like `content/npcs/NpcEvents`, `NpcLootHooks`, `NpcTownHooks` need a check
  against the one-type-one-file rule. They are separate modules, not split types, so
  the check comes before any merge.

### 2.5 C# projects

`BunnyLoader`, `BunnyLoader.Compiler` and `ProxyGen` live inside the Android source
set (`app/src/main/csharp`). `ProxyGen` is a build tool, not app code. In MelonLoader,
BepInEx and Il2CppInterop, every project, generators included, is a top-level folder.
The namespace mirror (`Terraria/ModLoader/...`) is right and matches tML.

### 2.6 Kotlin and Java

`dev/bunnyloader/{game,mods,ui,compile,nativebridge}` is fine. Two Java files sit in
another package (`app/src/main/java/bunny/`). `ui/Screens.kt` (1,130 lines) and
`ui/Markdown.kt` (1,001) are the largest.

### 2.7 Documentation

Guides are in the wiki, a separate repository cloned into `/wiki`. `docs/historico`
mixes decision records, plans and raw data: about 60 `.txt` files from optimization
rounds, logcats, an `.xlsx`, and the JavaScript references (`mods-js/`,
`referencia-js/`). Names use three styles (`AVALIACAO-PONTE-E-CRASH.md`,
`plano-csharp.md`, `examplemod-codex-report.md`).

### 2.8 Hygiene

- 6.5 GB of Claude worktrees, three of them on a detached HEAD; 11 local branches.
- `.gitignore` repeats lines (`*.keystore` twice, `out/` and `/out/`), keeps
  JavaScript-era entries, and has grown by appending instead of by grouping.
- No CI: every change is checked only by hand.

### 2.9 Secrets inside the repository folder

Ignored, so they are not on GitHub, but they sit beside the sources:
`bunny-official.keystore`, `bunny-release.jks`, `bunny-upload.keystore`,
`bunnyloadermodstoken.txt`, `tokenmodscsharp.txt`,
`bunnyloaderdiscordwebhook.txt`, `keystore.properties`, `keystore-play.properties`.
A `git add -f`, a zip of the folder or a copy into a worktree is enough to leak them.

## 3. How comparable projects are organized

Trees read from the GitHub API on 2026-12-06.

| Project | What it is | Top level | Tests | Docs | CI | Split files |
|---|---|---|---|---|---|---:|
| [ShadowHook](https://github.com/bytedance/android-inline-hook) | inline hook (ARM/ARM64) | `shadowhook/` (library), `app/` (sample), `systest/`, `doc/` | `systest/` module | `doc/` | no | 0 |
| [ByteHook](https://github.com/bytedance/bhook) | PLT hook | `bytehook/`, `bytehook_sample/`, `bytehook_systest/`, `doc/` | `_systest` module | `doc/` | no | 0 |
| [LSPosed](https://github.com/LSPosed/LSPosed) | Xposed framework | one module per process: `app/` (manager), `core/`, `daemon/`, `magisk-loader/`, `services/*` (AIDL), `hiddenapi/`, `dex2oat/`, `external/` | none in the tree | wiki | yes | 0 |
| [LSPlant](https://github.com/LSPosed/LSPlant) | ART hook | `lsplant/`, `test/`, `docs/` | `test/` | `docs/` | yes | 0 |
| [MelonLoader](https://github.com/LavaGang/MelonLoader) | Unity loader (Mono + IL2CPP) | `MelonLoader/` (core, folders by feature), `MelonLoader.Bootstrap/` (`Proxy/`, `RuntimeHandlers/{Il2Cpp,Mono,Dotnet}`), `MelonLoader.NativeHost/`, `Dependencies/`, `BaseLibs/`, `tests/` | `tests/` | separate site | yes | 6 |
| [LemonLoader](https://github.com/orgs/LemonLoader/repositories) | MelonLoader on Android | 19 repositories: the fork, installer, native libraries, forks of Il2CppInterop, HarmonyX and MonoMod | | | | |
| [BepInEx](https://github.com/BepInEx/BepInEx) | Unity loader | `BepInEx.Core/`, `BepInEx.Preloader.Core/`, `Runtimes/{Unity,NET}/<runtime>`, `build/` | none | `docs/` | yes | 3 |
| [Il2CppInterop](https://github.com/BepInEx/Il2CppInterop) | IL2CPP proxy generator | `.Common/`, `.Generator/` (`Passes/`), `.Runtime/` (`Injection/`, `InteropTypes/`), `.StructGenerator/`, `.CLI/`, `Documentation/` | none | `Documentation/` | yes | 1 |
| [tModLoader](https://github.com/tModLoader/tModLoader) | Terraria mod loader | `patches/{Terraria,TerrariaNetCore,tModLoader}`, `ExampleMod/`, `ExampleLibraryMod/`, `tModPorter/`, `tModCodeAssist/`, `setup/`, `solutions/`, `test/` | `test/`, `*.Tests` | wiki | yes | 212, 100 of them `.TML.cs` |
| [BNM-Android](https://github.com/ByNameModding/BNM-Android) | IL2CPP by name (works with ShadowHook, Dobby) | `include/BNM/{Il2CppHeaders/<unity version>,UnityStructures,UserSettings}`, `src/`, `external/` | none | README | no | 0 |
| [beatsaber-hook](https://github.com/QuestPackageManager/beatsaber-hook) | IL2CPP hooks on Quest | `shared/` (public headers), `src/`, `src/tests`, `cmake/` | `src/tests` | README | yes | 0 |
| [scotland2](https://github.com/sc2ad/scotland2) | Quest mod loader | `include/`, `src/`, `shared/`, `test/{mods,early_mods,libs}` | `test/` | README | yes | 0 |
| [AndroidModLoader](https://github.com/RusJJ/AndroidModLoader) | Android mod loader | `main.cpp` and `ndkpath.txt` at the root, `include/`, `src/`, `mod/`, `il2cpp/`, `template_of_mod/` | none | `docs/` | yes | 0 |
| [Zygisk-Il2CppDumper](https://github.com/Perfare/Zygisk-Il2CppDumper) | IL2CPP dumper | `module/`, `template/magisk_module` | none | README | yes | 0 |

What they share:

1. **One folder per product or process at the top level.** LSPosed: manager, core,
   daemon, loader. MelonLoader: core, bootstrap, native host. ShadowHook: library,
   sample, system test. In Bunny Loader, `app/` holds the launcher, the native core,
   the C# API, the C# compiler and ProxyGen.
2. **Generators are projects of their own**: `Il2CppInterop.Generator`, tML's
   `setup/` and `tModPorter`. Ours sits inside the app's source set.
3. **Native code by subsystem**, with `arch/`, `common/` and `third_party/`
   (ShadowHook), or `include/`/`src/`/`shared/` when there is a public ABI (Quest).
   Ours already follows the first model.
4. **Tests in their own folder or module** (`test/`, `tests/`, `systest/`).
5. **A small root**: build entry points (`gradlew`, `.sln`, `CMakeLists.txt`) and the
   documents GitHub recognizes (README, LICENSE, CONTRIBUTING, SECURITY). Nothing
   personal and no loose images. AndroidModLoader, with `main.cpp` and `ndkpath.txt`
   at the root, is the exception that looks disorganized.
6. **Split files are rare**: 0 in the C++ and Java projects, 1 to 6 in MelonLoader,
   BepInEx and Il2CppInterop. tML is the one that splits a lot (212 files): its
   `X.TML.cs` is the hand-written half of a vanilla type whose other half is the
   patched decompiled source. Even so, `NPCLoader` and `ItemLoader` are single files.
7. **CI on almost all of them**, even small ones.

## 4. Rules

These go into `CONTRIBUTING.md`, under "Project layout", and are enforced by a check
script (phase 0).

- **R1. One type, one file, in every language.** The file has the type's name:
  `NPCLoader.cs`, never `NPCLoader.Draw.cs`. A type that is too big is split into
  other types with their own names, not into parts. Two second halves are allowed:
  generated code outside the source tree (`app/build/generated/csharp/*.g.cs`), and
  third-party code under another license, which keeps its own file next to ours (the
  FNA math in `Microsoft/Xna/Framework/FNA/<Type>.cs`, Bunny Loader's constructors in
  `Microsoft/Xna/Framework/<Type>.cs`). A type hidden in a file that goes away gets its
  own file.
- **R2. A file is laid out in blocks**, in a fixed order, with a blank line between
  blocks: state and registration, setup, then hooks in the order the game calls them.
  For loaders, the order is the one in the tML file of the same name, so comparing
  them is direct. No markers (`#region`, banner comments): the order alone has to
  read naturally, as in tML's `NPCLoader.cs`, which has none.
- **R3. The root holds only** build entry points, `README`, `LICENSE`, `CONTRIBUTING`,
  `SECURITY`, `THIRD_PARTY_NOTICES` and the top-level folders.
- **R4. Local data** (dumps, tML source, game assets, test audio) lives under one
  ignored folder, `local/`, never at the root.
- **R5. Secrets never live inside the repository folder.** Use `%USERPROFILE%\.bunnyloader\`
  or environment variables (`publish.py` already reads `BL_GITHUB_TOKEN`).
- **R6. Generated code never sits next to hand-written code.** It is generated in the
  build, or kept in a folder named `generated/`.
- **R7. Code that left the project leaves the tree.** A tag keeps it (`js-final`).
- **R8. Names** are in English. C# folders follow namespaces and Kotlin folders
  follow packages; every other folder is lowercase-kebab. A C# or Kotlin file has
  its type's name, a Python module is snake_case, and scripts and documents are
  lowercase-kebab.

## 5. Phases

Each phase is one commit or a short series. Moves use `git mv`, so `git log --follow`
keeps the history. No phase runs while another session works in the same checkout.

### Phase 0: rules and the guard

- Write R1 to R8 in `CONTRIBUTING.md` and a "Project layout" page on the wiki.
- `tools/lint/layout.py`: fails on `Type.Part.ext`, on files at the root that R3 does
  not list, and on tracked files that look like secrets. Run it in a pre-commit hook
  and, from phase 7, in CI.
- Size: 2 to 3 files.

### Phase 1: absorb the split files

The order is by weight: `NPCLoader`, `Player`, `NPC`, `Item`, `Projectile`, `Main`,
then the 15 small groups. For each type:

1. **Map.** List every member and the file it comes from.
2. **Order.** Put the members in R2's block order. For `NPCLoader`, following tML:

   | Block | Today in |
   |---|---|
   | State and registration (`Register`, `ResizeArrays`, `FinishSetup`, `Unload`) | `NPCLoader.cs`, `Lifecycle` |
   | Defaults and spawn-in (`SetDefaults`, `OnSpawn`, scaling, bestiary, town profile) | `Lifecycle`, `Bestiary` |
   | AI and sync (`PreAI`/`AI`/`PostAI`, `SendExtraAI`/`ReceiveExtraAI`, `FindFrame`) | `Lifecycle`, `Net`, `Extra` |
   | Life and death (`HitEffect`, `UpdateLifeRegen`, `CheckDead`, `PreKill`/`OnKill`) | `Lifecycle`, `Extra` |
   | Loot (`ModifyNPCLoot`, global loot, `BossLoot`, blocked loot) | `Loot`, `BlockLoot` |
   | Interaction (platforms, catching, emotes) | `Extra`, `Emotes` |
   | Combat (player and NPC contact, item hits, projectile hits, `ModifyIncomingHit`) | `Contact`, `ItemHits`, `ProjectileHits` |
   | Drawing (boss head, `GetAlpha`, `PreDraw`/`PostDraw`, `DrawBehind`, health bar) | `Draw`, `BossHeads` |
   | Spawning (rate, range, `ChooseSpawn`, `SpawnNPC`) | `Spawn` |
   | Town NPCs (spawn, happiness, names, chat, shops, statue, attack) | `Town`, `TownAttack` |
   | Positions and saving (collision data, `SavesAndLoads`, bubble and hat positions) | `Extra` |

3. **Merge** into `NPCLoader.cs`, with one set of `using` directives and fields declared once.
4. **Make the code natural.** Helpers duplicated between parts become one, and names
   that only made sense inside a part (`Extra`) disappear. Hook behavior does not
   change in this step.
5. **Check.** Build, then the reference generator (`tools/docs/ApiReference`) must give
   the same public API before and after. Merging `partial` declarations does not
   change names or signatures, so compiled mods keep working. Run the C# tests of the
   area (for `NPCLoader`: `csnpc*`, `cstownnpc`, `cstownattack`, `csemote`, `csbanner`,
   `csnpcbestiary`), then the full suite at the end of the phase.
6. **Commit**, one type per commit.

After that, the 73 suffixed files become `Type.cs` (decision D2), and
`ExampleModCSharp` follows the same rule (decision D3).

Size: 76 files (6,702 lines) become 21, plus 73 renames. No hook changes behavior.

### Phase 2: root

- Move secrets out of the folder (R5) and point `keystore.properties`, `publish.py`,
  the catalog and the Discord script at the new place.
- Move `refs/`, `exmod_tmod/`, `exmod_tl/`, `ports/`, `sounds/`, `_icons/`, `_sprites/`,
  `licensing-classes/` and the assets in `terraria1456_assets/` into `local/` (R4).
  `terraria1456_assets` loses the version number (`local/game-assets/`). Update the
  scripts that read these paths (`dump.sh`, `dumpgrep.sh`, `tools/disasm`, the asset
  `srcDir` in `app/build.gradle.kts`).
- Loose images go to `docs/imagens/` or are deleted. `play-store-texts/` goes
  next to the Play module, which becomes `play/`. `PRIVACY.md` stays at the
  root, because the Play Console links to its address on GitHub.
  `LICENSING.md` and `TRADEMARKS.md` go to `docs/legal/`, linked from the README.
- Add `gradlew` and `gradlew.bat`.
- Rewrite `.gitignore` by group, without repeated lines.
- Result: about 23 entries at the root instead of 30, the size of ShadowHook's
  root (22), and no folder that looks empty on GitHub.

Done: secrets in `~/.bunnyloader` (or `BL_SECRETS_DIR`), local data in `local/`,
and 23 entries at the root.

### Phase 3: dead JavaScript

Delete `samples/ExampleMod`, the five JavaScript samples, the QuickJS `.gitignore`
line and the QuickJS mentions in test manifests (`js-final` keeps everything).
`docs/historico/mods-js` and `referencia-js` stay, because the history folder keeps
records as written. Size: about 570 files fewer.

Done: the six JavaScript samples went, along with the JavaScript tools that no
longer ran (`tools/temple`, `tools/editor`, the JavaScript API catalog in
`tools/docs`, `tools/mod-art.py` and the texture pack test mods), and
`samples/ExampleModCSharp` became `samples/ExampleMod`.

### Phase 4: tests

`tools/tests` becomes `tests/` at the top level, grouped by area, without the `cs` prefix:

```
tests/
  run-cs.sh  run-mp.sh  run-suite.sh  run-phone.sh  run-taps.sh  lib.sh  build-cs.sh
  npc/        ai  bestiary  contact  draw  extra  hit  loot  proj  spawn  town  townattack
  player/     draw  hurt  items  jump  update  world  ...
  items/  tiles/  projectiles/  ui/  graphics/  audio/  world/  subworld/  net/  config/
  examplemod/ (the ex* checks)
  perf/       (the *perf tests and benchmarks)
  mp/
```

`run-*.sh` resolve paths by area. The memories and the wiki that cite
`tools/tests/<name>` are updated in the same change.

Done: 205 folders moved into 15 areas, plus `harness/` for `env`, `auto`, the
shared stubs and `wldmake`, and `loader/` for loading, the API and its gaps.
The multiplayer packs lost the `csmp` prefix too. The log tag stays the
manifest `id` in lowercase, so no check changed its lines (only `cstprim` and
`cstprimperf` became `csprim` and `csprimperf`, the ids they already had). The
runners take a path (`npc/ai`), an id (`CsNpcAi`) or the tag (`csnpcai`).
`build-cs.sh` with no argument builds every package with a `src/`.

### Phase 5: native names

- `cpp/script/` becomes `cpp/dotnet/` (Mono host, calls, hook gates).
- `menu/CheatBridgeDex.h` is generated in the build from `tools/bin2header.py`, or moves
  to `cpp/generated/` (R6).
- Split `menu/` into `menu/` (Mod Menu) and `cheats/` (powers and cheats).
- Check the `content/npcs`, `content/items` and `content/tiles` families against R1.

Done: `cpp/script/` is `cpp/dotnet/`, with the in-game console in it (its
namespace went from `bl::script` to `bl::dotnet`). `menu/` keeps the Mod Menu
(`CheatButton`, `ModMenu`, `MenuCatalog`); `Cheats`, `Powers`, `MapReveal`,
`DevTools` and `NetRequests` went to `cheats/`. Nothing generated is left in
the source tree: the build compiles the menu's Java (now in
`app/src/cheatbridge/java/`, out of `tools/`) to dex with the newest d8 in the
SDK, and turns it and the PNGs in `app/src/main/embed/` into headers under
`app/build/generated/nativeEmbed/embed/`. That also took the five PNG headers
(`EmptyTexture.h`, `UnloadedIcon.h`, `BunnyHeadIcon.h`, `PlanetIcon.h`,
`UnloadedWallTexture.h`) out of `content/`, and `build-cheatbridge-dex.sh`,
`bin2header.py` and the dead `tools/proxygen/js_types.py` out of `tools/`. The
dex built this way has the same 1,188 classes and members as the one that was
committed. The R1 check found no class with methods in more than one `.cpp`:
`NpcEvents`, `NpcLootHooks`, `NpcTownHooks` and their kin are modules with
their own headers and stay apart. What it did find is small file-local copies
of the game's value types (`Vec2` in five files, `NullableRect` in three), a
candidate for a shared header later.

### Phase 6: C# projects at the top level (optional)

`app/src/main/csharp/{BunnyLoader,BunnyLoader.Compiler,ProxyGen}` moves to
`managed/` (or `csharp/`) with a `.sln`, like MelonLoader, BepInEx and Il2CppInterop.
It touches `RepoRoot` in the `.csproj` files, the Gradle tasks that call `dotnet`, the
paths of `types.txt` and the scripts in `tools/`. This is the most expensive phase,
and it can wait until the others have settled.

Done: the three projects are in `csharp/`, with `csharp/BunnyLoader.sln`.
`ProxyGen` is in the solution but not built by it: `BunnyLoader.csproj` already
builds it before generating the proxies, and building it twice at once broke
on the locked `ProxyGen.dll`. The proxies are generated into
`csharp/BunnyLoader/obj/generated/` instead of `app/build/generated/csharp/`, so
the C# build no longer writes into the app module. `types.txt` and
`generic-instances.txt` kept their place next to `ProxyGen`. The test packs,
the runners, `csbuild`, the documentation tools, Gradle and the license
notices point to the new folder.

### Phase 7: hygiene and CI

- A GitHub workflow: build the C# projects, run the Kotlin unit tests and the layout
  check. The APK needs the game files and stays local.
- Remove the old worktrees and the merged branches (6.5 GB, only with OK).
- `docs/historico`: raw data goes into `dados/` subfolders by subject, and file names
  become lowercase-kebab, with redirects in the README table.

Done: `.github/workflows/ci.yml` runs three jobs on pushes to `main` and on pull
requests. `csharp` builds `ProxyGen`, `BunnyLoader.Compiler` and `csbuild`
(`BunnyLoader` needs the game dump in `local/refs` and stays local). `android` runs
the Kotlin unit tests with `-Pbl.nativeBuild=false -Pbl.csharp=false`. `python` runs
the layout check and the `tools/mods` tests. Along the way:

- `tests/Directory.Build.props` turns off transitive project references, so the
  test packs no longer copy `BunnyLoader.Compiler.dll` next to their own DLL.
- The C# projects no longer embed the commit hash: `csharp/Directory.Build.props`
  turns off the revision in `InformationalVersion` and SourceLink for all three.
  Before, every commit changed `BunnyLoader.Compiler`'s reference assembly, which
  forced the full compile of the API (7.6 GB of memory, many minutes) and a new
  AOT key with no code change.
- Two phase 6 leftovers spelled the old path in pieces: `tests/mp/mp.py` and
  `tools/mods/csharp_build.py`. `tools/mods/test_publish.py` was failing before
  this phase because `publish()` now prepares the C# build before packing.
- `tools/mods/tmod.py` refused anything but Windows before reading its
  arguments, so two of its tests failed on the CI's Linux. The check moved to
  where the Windows tools (SteamCMD, tModUnpacker) are prepared, which the tests
  replace; on Linux the script still stops with the same message.
- `docs/historico`: the eight uppercase names are lowercase, `dados/` has one
  folder per subject, and the README lists every document plus a table of old
  names. Links to code removed with JavaScript point at the `js-final` tag on
  GitHub.
- With the OK, four worktrees went away (7 GB): the three detached Claude worktrees,
  whose commits are on `master`, and `Bunny Loader-codex`, whose 83 uncommitted
  changes from 2026-11-03 are kept as a patch and a tarball in
  `local/codex-examplemod-tml-wip`. The merged local branches (`codex/examplemod-tml`,
  `cpp-cleanup`, the stale local `main`, `fase4-*`, `fase5-*`), the `pr/9` ref and
  the remote `ccr-0c41cb5a-xqslqo` went too. `fun/cheat-menu-skin` with its
  worktree, `release-js` and `mods-index` stay.

## 6. Open decisions

- **D1. How blocks are marked inside a file.** Decided on 2026-12-06: no markers.
  The fixed order and blank lines are enough, as in tML.
- **D2. Suffixed files that are not split** (`Cursor.TML.cs`): rename to `Cursor.cs`.
  The generated half is already `Cursor.g.cs` in the build folder. Decided on 2026-12-06: rename.
- **D3. `ExampleModCSharp`** (`ExampleMod.ModCalls.cs`, `ExampleMod.Networking.cs`):
  R1 says merge, which diverges from tML's ExampleMod. Decided on 2026-12-06: merge.
- **D4. Phase 6** now or after the others. Recommendation: after.
- **D5. Worktrees and branches**: list them for review before deleting anything.

## 7. Sources

- Trees of the repositories in section 3, from `api.github.com/repos/<repo>/git/trees/HEAD`.
- tML's `NPCLoader.cs`: [patches/tModLoader/Terraria/ModLoader/NPCLoader.cs](https://github.com/tModLoader/tModLoader/blob/HEAD/patches/tModLoader/Terraria/ModLoader/NPCLoader.cs).
- [BNM-Android README](https://raw.githubusercontent.com/ByNameModding/BNM-Android/master/README.md):
  ShadowHook, Dobby and Substrate as hook back ends.
- [Partial classes and methods](https://learn.microsoft.com/dotnet/csharp/programming-guide/classes-and-structs/partial-classes-and-methods)
  (Microsoft): partial types are meant for generated code and for very large teams.
- [Refactoring C# code using partial classes](https://dev.to/tyrrrz/refactoring-c-code-using-partial-classes-1pla):
  the opposing view.
