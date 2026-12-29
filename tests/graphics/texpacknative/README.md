# Texture loader tests

The native test compiles the production `TexturePacks.cpp` and `MinimapFrame.cpp` against IL2CPP/Unity simulations:

```bash
python3 tests/graphics/texpacknative/run.py
```

Requires Linux/WSL and g++ (or `CXX`). Each check prints `ok` or `FAIL`, and the run fails if any check fails.

- **Tables** (`Item_1.png`, `Armor/Armor_1.png`...): how file names map to tables and indexes, including a table asset under another name. Also pack priority, fallback for a corrupt file, out-of-range indexes, symlink isolation and mods that are not texture packs. Nothing loads before the game has loaded its content. The sweep puts a replacement back when the game swaps the original in again. Disabling the packs restores value, source and state, destroys every replacement and releases every GC handle.
- **Named assets**: full paths and uppercase extensions. It also simulates a texture the game loads later, a repeated load and a load outside the game thread. The game's own texture load inside an asset load is not mistaken for an interface texture.
- **HUD hearts and stars**: a pack with only the classic or only the fancy file has it used in both styles. The horizontal bars, whose textures have another size, are left out.
- **Interface textures** (`ContentManager.LoadTexture2D`): the pack's texture is swapped into the same object on the game thread and keeps its draw order. The PC minimap frame is fitted to the mobile size, with its pixels in place and rows bottom-up, and the large frame falls back to the normal one. 1x1 placeholders and names outside `Images/` are left alone. The swap is undone and redone when the packs change. A pack with the minimap frame of one border style has it used in the styles it lacks, and the upper pack wins in all of them.

`host/` holds the simulations, one file for each production unit they replace (`ContentAssets.cpp`, `PngDecode.cpp`, `BatchOrder.cpp`...). Pack files hold `width height` as text rather than PNG data. The test therefore does not check PNG decoding, the Unity upload or how Terraria draws; those need the APK on a device.

The validation of the local ports (2026-10-04, 2,091 checks on the device) is in the mods repository: `ports/textures/VALIDATION.md` in
[Bunny-Loader-Mods](https://github.com/JonataOliveiraa/Bunny-Loader-Mods).
