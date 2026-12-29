# Third-party native dependencies

## ShadowHook (hooking)

Comes through Gradle via **prefab**, nothing needed here:

```kotlin
// app/build.gradle.kts
buildFeatures { prefab = true }
dependencies { implementation("com.bytedance.android:shadowhook:1.0.10") }
```

CMake consumes it with `find_package(shadowhook REQUIRED CONFIG)`.

## MojoShader (compiled Direct3D effects)

`mojoshader/` holds the files of [MojoShader](https://github.com/icculus/mojoshader)
that the GLSL ES conversion of `.fxc` effects needs, copied from commit
`ad5dff84830c2863c841f4b1f4e3df78c705b383` (2026-09-03): `mojoshader.c`, `mojoshader.h`,
`mojoshader_internal.h`, `mojoshader_common.c`, `mojoshader_effects.c`, `LICENSE.txt` and,
in `profiles/`, `mojoshader_profile.h`, `mojoshader_profile_common.c` and
`mojoshader_profile_glsl.c`. zlib license (`mojoshader/LICENSE.txt`, keep it).

CMake builds it as the static `mojoshader` library with only the GLSL profiles
(`SUPPORT_PROFILE_*=0` for the others), `MOJOSHADER_EFFECT_SUPPORT` and
`MOJOSHADER_NO_VERSION_INCLUDE`. To update, copy the same files from a newer commit and
record the commit here. Two changes, marked `BL:`; apply them again after an update:

- `mojoshader.c`: `texld` accepts a source swizzle in shader model 2, which vkd3d writes.
- `mojoshader_effects.c`: a shader parameter that is not in the effect is an error, not a crash.

## vkd3d-shader (`.fx` source on the device)

`vkd3d-fxc/` is a trimmed [vkd3d](https://gitlab.winehq.org/wine/vkd3d), commit
`99355ad0` (just after 2.2), that compiles HLSL effects to `fx_2_0`, prepared for Bunny Loader by
Bloa (CoraCora). LGPL 2.1 or later (`COPYING`, `LICENSE`, `AUTHORS`, keep them), so CMake builds it
as its own `libvkd3d-shader.so`.

- `vkd3d-fx2-writer.patch`: the changes that came with the package (`fx_2_0` writer).
- `vkd3d-bunny-fixes.patch`: ours, already applied, on top of the other one. Both together turn
  that commit into this copy. It covers defaults of zero, `[branch]`, loops bounded by an `int`
  uniform, `continue`, `clip` of a constant, early returns, `Texture = <x>` in a `sampler_state`,
  `TRUE` and `FALSE` in pass states, `static const` globals that are not parameters, the file, line
  and column of errors after an `#include` or `#if`, and macros that call themselves, get the wrong
  number of arguments or are redefined during a call. A loop whose end is a uniform is not unrolled
  first, which only made it slow to compile: the output is the same.
- `bl_fx.c`, `bl_fx.h`: the flat C entry point used by `graphics/FxCompiler.cpp`. `#include` goes
  through a callback to `csharp/BunnyLoader.Compiler/FxBuild.cs`, which only opens files of the mod. When
  the output of the compiler changes, change the stamp header there and in `EffectBuild.kt`.
- `src/generated/`: bison and flex output of the `.y` and `.l` files in `src/libs/vkd3d-shader/`,
  with the lexers renamed to `*_yy.c`. After changing a grammar, generate them again. The packaged
  `preproc_yy.c` was made from a `preproc.l` with one more line among its options; the rules match.

Not supported: `Texture2D.Sample` and other shader model 4 syntax, which `fxc /T fx_2_0` refuses too.
