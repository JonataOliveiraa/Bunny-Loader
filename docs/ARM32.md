# ARM32 support

The goal of the `arm32` branch is to run Bunny Loader on 32-bit Android, the
`armeabi-v7a` ABI. The work is split into three stages, from the easiest to the
hardest, and each one ends with something you can see running.

## Where things stand

What already helps:

- The Terraria 1.4.5.6.4 APK has `armeabi-v7a` libraries next to the
  `arm64-v8a` ones, with a single `global-metadata.dat` for both. Check the
  same in the version you target.
- Mono 10.0.14, the version the loader uses, has an
  [`android-arm` package](https://www.nuget.org/packages/Microsoft.NETCore.App.Runtime.Mono.android-arm/10.0.14).
- ShadowHook 1.0.10 and NDK 30 support `armeabi-v7a`.
- Compiled one by one for `armv7a-linux-androideabi24`, 104 of the 110 native
  source files build as they are, and so do MojoShader and vkd3d. The other six
  are listed in step 1.1.

Compiling is not the same as working: much of that code builds and then reads
the wrong offset at run time. That is what stages 2 and 3 are about.

## What changes from ARM64

- **Pointers have 4 bytes.** An IL2CPP object header goes from 16 to 8 bytes.
  The length of an array moves from `0x18` to `0xC` and its data from `0x20` to
  `0x10`. The characters of a string move from `0x14` to `0xC`.
- **Fewer argument registers.** Calls use `r0` to `r3` and then the stack,
  instead of `x0` to `x7`.
- **Floats travel in integer registers.** Android uses `softfp` on this ABI. A
  `double` or a `long` takes two registers and starts at an even one.
- **Small structs return through memory.** Anything larger than 4 bytes, such as
  a `Vector2`, is written to an address the caller passes in `r0`.
- **Two instruction sets.** ARM and Thumb code can be mixed, and the address of
  a Thumb function is odd. The game's `libil2cpp.so` is ARM code in 1.4.5.6.4,
  but system libraries are often Thumb.
- **Exceptions unwind differently.** ARM32 has its own tables (`.ARM.exidx`) and
  its own personality routine, called EHABI.

## Stage 1: the game opens

![Roadmap of stage 1: build, game files and boot](imagens/arm32-1-boot.png)

No ARM knowledge is needed here. Build with `-Pbl.csharp=false`, which leaves
Mono and the C# mods out.

**1.1 Build**

- [ ] Add `app/src/main/jniLibs/armeabi-v7a/*.so` to `.gitignore`. Only the
  `arm64-v8a` folder is ignored today, and game files must never be committed.
- [ ] Add `armeabi-v7a` to `abiFilters` in `app/build.gradle.kts`.
- [ ] Put the ARM64 assembly behind `#if defined(__aarch64__)`, the way
  `SystemStages.cpp` does, in `NpcEvents.cpp`, `NpcLootHooks.cpp`,
  `NpcTownHooks.cpp`, `EmoteMenuIcon.cpp` and `ModTileSave.cpp`.
- [ ] Do the same with the `static_assert` lines of `HookGate.cpp`. The file
  already falls back to hooks without gates on other architectures.

**1.2 Game files**

- [ ] Put the 32-bit `libil2cpp.so`, `libunity.so` and `libmain.so` in
  `app/src/main/jniLibs/armeabi-v7a/`. The
  [README of the ARM64 folder](../app/src/main/jniLibs/arm64-v8a/README.md)
  has the requirements.
- [ ] Make sure the libraries and `global-metadata.dat` come from the same build.

**1.3 Boot**

- [ ] Load Unity and IL2CPP in a 32-bit process.
- [ ] Resolve the `il2cpp_*` exports.
- [ ] Hook one simple game method with ShadowHook and log the call.

Done when the title screen opens and the test hook shows up in the log.

## Stage 2: C# talks to the game

![Roadmap of stage 2: Mono, memory layout and calls](imagens/arm32-2-bridge.png)

Mostly C# and C++. The calling convention is the part worth reading about first.

**2.1 Mono**

- [ ] Fetch the `android-arm` package in `app/build.gradle.kts`, with its own
  SHA-256.
- [ ] Replace the fixed `android-arm64` in `DotnetHost.cpp` and in both
  `CompilerHost.cpp` files (`app` and `catalog`).
- [ ] Ship one `assets/dotnet` per ABI. Every managed DLL differs between the
  two packages, and Android does not split assets by ABI.

**2.2 Memory layout**

- [ ] Run `ABI=armeabi-v7a tools/dump.sh`. It overwrites `local/refs/`, so keep
  a copy of the ARM64 dump.
- [ ] Replace the fixed offsets (`0x10`, `0x14`, `0x18`, `0x20`) in
  `csharp/BunnyLoader`. `GameTypes.cs` is the place to start. It also reads the
  array length as a `long`, which has to become a 4-byte read.
- [ ] Use 4-byte references in `TypeMap.cs`, where strings and game objects have
  `Size = 8, Align = 8`. `long` and `double` stay at 8.
- [ ] Find the offset of `static_fields` in the 32-bit `Il2CppClass`. Four C++
  files use `0xB8`: `ProjectileScan.cpp`, `ModTileSave.cpp`, `TileAccess.cpp`
  and `NativeApi.cpp`.

**2.3 Calls**

- [ ] Write the ARM32 rules in `AbiPlan.cs`. It now passes every integer as a
  `long`, which would take two registers.
- [ ] Do the same for the call frame in `DotnetCall.cpp` and `CallFrame.cs`.
- [ ] Write the ARM32 version of `GuardedCall.S`. Until then an exception in the
  game is not caught. Keep the rule of
  [no C++ exceptions](https://github.com/JonataOliveiraa/Bunny-Loader/wiki/Native-Core#general-rules)
  in the core.

Done when ExampleMod loads and one of its items works in a world.

## Stage 3: content, tests and release

![Roadmap of stage 3: hooks, game code and release](imagens/arm32-3-content.png)

This stage needs ARM32 assembly and a disassembler.

**3.1 Hooks**

- [ ] Write the ARM32 counterpart of `Arm64Frame.h`, which saves and restores the
  registers around a hook in the middle of a method.
- [ ] Port `HookGate.S`. Mods run without it, but every hook enters C# even when
  it has nothing to do.

**3.2 Game code**

- [ ] Find the hook stages again. Each one is an offset inside a game method plus
  four instructions to check, and none of them match the 32-bit binary.
- [ ] Rewrite `CodePatch.cpp`, which raises the limits compiled into the game. On
  ARM64 a limit such as 1454 fits inside `cmp`. On ARM32 it does not, and clang
  loads it with `movw` first.
- [ ] Redo the tile save patch in `ModTileSave.cpp`.

**3.3 Release**

- [ ] Run the [test suite](../tests/README.md) on an ARM32 process.
- [ ] Measure memory and fps. A 32-bit process has at most 4 GB of addresses for
  Unity, the game, Mono and the textures together.
- [ ] Build the precompiled mod code for `android-arm` in
  `tools/mods/aot_build.py`.
- [ ] Package both ABIs. Google Play requires the 64-bit version to stay.

Done when the suite passes on ARM32 and ARM64 still behaves the same.

## Testing

A 64-bit phone can run the 32-bit app if it still supports the ABI. This prints
the supported 32-bit ABIs, or nothing if there are none:

```bash
adb shell getprop ro.product.cpu.abilist32
```

With both ABIs in the APK, Android picks the 64-bit one. Force the other with:

```bash
adb install -r --abi armeabi-v7a app.apk
```

## Useful links

Start here:

- [Android ABIs](https://developer.android.com/ndk/guides/abis): what
  `armeabi-v7a` guarantees, and the `softfp` note.
- [What is the difference between the ARM, Thumb and Thumb 2 instruction encodings?](https://stackoverflow.com/questions/28669905/what-is-the-difference-between-the-arm-thumb-and-thumb-2-instruction-encodings)
- [Writing ARM assembly](https://azeria-labs.com/writing-arm-assembly-part-1/),
  by Azeria Labs: an introduction from zero.
- [Native Core](https://github.com/JonataOliveiraa/Bunny-Loader/wiki/Native-Core) and
  [Native Hooks](https://github.com/JonataOliveiraa/Bunny-Loader/wiki/Native-Hooks)
  in our wiki: how the ARM64 version works.

Build and packaging:

- [Support 64-bit architectures](https://developer.android.com/games/optimize/64-bit):
  how the two ABIs live in one app.
- [Build multiple APKs](https://developer.android.com/build/configure-apk-splits):
  one APK per ABI.
- [Use 32-bit jni libraries on 64-bit android](https://stackoverflow.com/questions/27186243/use-32-bit-jni-libraries-on-64-bit-android) and
  [How to use 32-bit native libraries on 64-bit Android device](https://stackoverflow.com/questions/30782848/how-to-use-32-bit-native-libraries-on-64-bit-android-device):
  what happens when only one ABI folder has a library.
- [32-bit ABI bugs](https://android.googlesource.com/platform/bionic/+/main/docs/32-bit-abi.md)
  in Android's libc, such as the 32-bit `off_t`.

Calls and exceptions:

- [AAPCS32](https://github.com/ARM-software/abi-aa/blob/main/aapcs32/aapcs32.rst):
  the calling convention. Sections 6.4 and 6.5 cover returns and arguments.
- [EHABI32](https://github.com/ARM-software/abi-aa/blob/main/ehabi32/ehabi32.rst)
  and [LLVM's implementation](https://github.com/llvm/llvm-project/blob/main/libunwind/src/Unwind-EHABI.cpp).
- [How to (cross-)compile to both ARM hard- and soft-float (softfp) with a single GCC (cross-)compiler?](https://stackoverflow.com/questions/22561929/how-to-cross-compile-to-both-arm-hard-and-soft-float-softfp-with-a-single-g)

Hooks and machine code:

- [ShadowHook manual](https://github.com/bytedance/android-inline-hook/blob/main/doc/manual.md):
  Thumb addresses and the known limits on 32-bit.
- [Indirect function call uses odd address](https://stackoverflow.com/questions/15764833/indirect-function-call-uses-odd-address)
- [Invalid constant after fixup?](https://stackoverflow.com/questions/10261300/invalid-constant-after-fixup) and
  [How to encode immediate value in arm?](https://stackoverflow.com/questions/17763582/how-to-encode-immediate-value-in-arm):
  why some constants do not fit in one instruction.
- [Il2CppDumper](https://github.com/Perfare/Il2CppDumper), used by
  `tools/dump.sh`, and [Capstone](https://github.com/capstone-engine/capstone), a
  disassembler library for ARM and ARM64.

The images are drawn with [roadmapper](https://github.com/csgoh/roadmapper). To
change them, see [the documentation generators](../tools/docs/README.md#arm32-roadmap).
