# Contributing

Thanks for helping. Bug reports, mods, documentation fixes and code are all
welcome.

## Before you start

- Read [LICENSING.md](docs/legal/LICENSING.md). Bunny Loader is source-available under the
  PolyForm Noncommercial License 1.0.0, not under an OSI license.
- The game binaries and data are not in the repository, and never will be.
  Do not commit Terraria files (`.so`, `global-metadata.dat`, `data.unity3d`,
  dumps from `local/refs/`), the Unity classes, the Andy font, keystores or tokens.
  `.gitignore` already blocks the usual paths.
- The guides live in the [wiki](https://github.com/JonataOliveiraa/Bunny-Loader/wiki), in English: making mods, the API
  reference, and, under [Contributing](https://github.com/JonataOliveiraa/Bunny-Loader/wiki/Contributing), how the native
  core, the C# runtime and the tests work. Only collaborators edit the wiki;
  to fix a page, open an issue with the page and the change.
- Mods do not go in this repository, apart from the samples in `samples/`.
  Share yours as a package
  ([Sharing your mod](https://github.com/JonataOliveiraa/Bunny-Loader/wiki/Sharing-Your-Mod)).
- Code style: identifiers, logs and messages shown to modders in English;
  app text through the translation files in `app/src/main/assets/localization/`
  ([Translating the app](https://github.com/JonataOliveiraa/Bunny-Loader/wiki/Translating-the-App)). Commit messages in English.
- No comments in the code, in any language: the why goes in the wiki and in
  the commit message. Two exceptions: the license headers of third-party code
  (FNA), and `samples/ExampleMod`, which teaches the way tModLoader's
  ExampleMod does.

## Project layout

These rules say where a file goes and how it reads. `tools/lint/layout.py`
checks rules 1, 3 and 5: run `python tools/lint/layout.py` to check the whole
tree, or `sh tools/lint/install-hook.sh` once to check what each commit adds
before it is made. The [Project layout](https://github.com/JonataOliveiraa/Bunny-Loader/wiki/Project-Layout) page in the wiki
shows what each folder holds.

1. **One type, one file, in every language.** The file has the type's name:
   `NPCLoader.cs`, never `NPCLoader.Draw.cs` or `Player.TML.cs`. A type that
   grows too big is split into other types with names of their own, not into
   parts. Two second halves are allowed: generated code in the build output
   (`csharp/BunnyLoader/obj/generated/*.g.cs`), and third-party code under
   another license, which keeps its own file next to ours (FNA's math in
   `Microsoft/Xna/Framework/FNA/<Type>.cs`, Bunny Loader's constructors and
   operators in `Microsoft/Xna/Framework/<Type>.cs`).
2. **A file reads in blocks**, in a fixed order, with a blank line between
   them: state and registration, setup, then hooks in the order the game calls
   them. A loader keeps the order of tModLoader's file of the same name, so the
   two compare side by side. No `#region` and no banner comments.
3. **The root holds only** the build entry points (the Gradle files and
   `global.json`), `README`, `LICENSE`, `CONTRIBUTING`, `SECURITY`,
   `THIRD_PARTY_NOTICES`, `PRIVACY` (Google Play links to its address), the
   Git files and the top-level folders.
4. **Local data** (game dumps, tModLoader's source, game assets, test audio)
   lives under one ignored folder, `local/`.
5. **Secrets never live inside the repository folder.** Keystores, tokens and
   webhooks go in `%USERPROFILE%\.bunnyloader\` or in environment variables
   (`publish.py` reads `BL_GITHUB_TOKEN`).
6. **Generated code never sits next to hand-written code.** It is generated in
   the build, or kept in a folder named `generated/`.
7. **Code that leaves the project leaves the tree.** A tag keeps it, as
   `js-final` keeps the JavaScript runtime.
8. **Names are in English.** C# folders follow namespaces and Kotlin folders
   follow packages; every other folder is lowercase-kebab. A C# or Kotlin file
   has its type's name, a Python module is snake_case, and scripts and
   documents are lowercase-kebab.

## Contributor License Agreement (CLA)

By opening a pull request, you agree to the terms below for everything you
submit to this project (code, documentation, art and anything else, together
"your contribution").

1. **You can grant it.** Your contribution is your own original work, or you
   have the right to submit it under these terms. If your employer has rights
   over your work, you have their permission.
2. **License to the project.** You grant JonataOliveiraa, the maintainer of
   Bunny Loader, and anyone who receives the project from them, a perpetual,
   worldwide, non-exclusive, royalty-free, irrevocable license to use,
   reproduce, modify, distribute, sublicense and relicense your contribution,
   under the project's current license or any other license, including
   commercial licenses granted to third parties.
3. **Patents.** You grant the same parties a perpetual, worldwide,
   non-exclusive, royalty-free, irrevocable patent license for any of your
   patent claims that your contribution would infringe, to make, use, sell and
   distribute it as part of the project.
4. **You keep your copyright.** This agreement does not transfer ownership.
   You may use your own contribution in any way you like.
5. **Third-party material.** If part of your contribution comes from someone
   else, say so in the pull request, with its source and license. MIT, BSD and
   Apache-2.0 code is fine when the notice comes along; GPL code cannot be
   accepted.
6. **No warranty.** Your contribution is provided "as is".

Why a CLA: the project's license may change in the future (for example, to a
more permissive one), and the maintainer may grant commercial exceptions. Without
the agreement, every such change would need the consent of every contributor.

The pull request template has a checkbox for this. A pull request without it
checked will not be merged.

## Pull requests

- One topic per pull request.
- Say what you tested and where: MuMu, a real phone (model and Android
  version), and the game version.
- Keep generated files out unless the change is about them.
- `python tools/lint/layout.py` passes.
- The CI checks pass: the C# build, the Kotlin unit tests, the layout check and
  the `tools/mods` tests (`.github/workflows/ci.yml`).
