# Texture loader tests

The native test compiles the production `TexturePacks.cpp` against IL2CPP/Unity simulations:

```bash
python3 tests/graphics/texpacknative/run.py
```

Requires Linux/WSL and g++. It checks the tables, priority, fallback for an invalid file, full paths and uppercase extensions, symlink isolation, restoring value/source/state and that the GC handles are released. It also simulates a future load, a repeated request and a call outside the game thread.

The validation of the local ports (2026-10-04, 2,091 checks on the device) is in the mods repository: `ports/textures/VALIDATION.md` in
[Bunny-Loader-Mods](https://github.com/JonataOliveiraa/Bunny-Loader-Mods).
