# tools/abi: binary compatibility check

Mods are compiled against `BunnyLoader.dll` and keep working only while every
member they call still exists with the same signature. The assembly version
stays at 2.0.0.0, so nothing at load time says that a DLL changed; a removed or
changed member shows up only as a `MissingMethodException` when a mod reaches
it. This tool finds those before a release.

It has two checks, and fails (exit code 1) when either finds something missing.

## Old against new

Lists the public and protected surface of the last released `BunnyLoader.dll`
and reports everything the new one no longer has:

- types, by full name (nested types as `Outer/Inner`, generic arity kept as `` `1 ``);
- methods, including property and event accessors, operators and constructors;
- fields.

A member matches only with the exact signature: name, generic arity,
parameter types, return type (with `&`, `modreq` and `modopt`) and `static`.
A property that turns into `ref readonly` therefore counts as a missing
`get_X`, because its getter now returns `T& modreq(InAttribute)`.

Rules that follow how the runtime resolves a reference:

- a member that moved to a base type in `BunnyLoader.dll` is still found;
  constructors are not looked up in base types;
- a member that became `internal` or `private` counts as missing;
- constants and enum values are skipped, since mods have their values compiled in;
- a removed override whose base chain leaves `BunnyLoader.dll` (for example
  `ToString()` resolving in `System.Object`) is listed under "not checked"
  and does not fail the run.

Under each missing member, `now:` lists what the new DLL has under the same
name, which usually shows what changed.

## Mods against new

`--mods` reads mod DLLs and checks every type and member reference whose
assembly is `BunnyLoader` against the new DLL, walking up base types the same
way. Members of generic types are matched on the generic definition. It takes
DLL files, folders (all `*.dll` inside, recursively) and archives such as `.bl`
packages (every `.dll` entry).

## Usage

From the repository root:

```bash
dotnet run -c Release --project tools/abi
dotnet run -c Release --project tools/abi -- --mods build/aot/dlls
dotnet run -c Release --project tools/abi -- --old out/bunny-loader-beta.apk --mods build/aot/dlls
dotnet run -c Release --project tools/abi -- --old old/BunnyLoader.dll --new some/BunnyLoader.dll --no-hints
```

| Option | Default |
|---|---|
| `--old <apk\|aab\|dll>` | `out/bunny-loader-beta.apk`, unless only `--mods` is given |
| `--new <apk\|dll>` | `app/src/main/csharp/BunnyLoader/bin/Release/net10.0/BunnyLoader.dll` |
| `--mods <path>...` | none |
| `--no-hints` | `now:` lines are shown |

An APK or AAB is read in place: the tool opens its `assets/dotnet/BunnyLoader.dll`.

Exit codes: 0 nothing missing, 1 something missing, 2 bad arguments or unreadable input.

## When to run it

Run it before every beta, after the C# build and before the new APK is copied
over `out/bunny-loader-beta.apk`: once it is replaced, the default `--old` is
the new build itself. The tool refuses to compare two copies of the same build
(same MVID), so a stale reference fails instead of passing.

A member that has to change gets a compatibility copy with the old signature
next to the new one. For the bridge's `ref readonly` getters, ProxyGen does
this already: it writes `__BinaryCompat_get_X()` by value, and
`ProxyGen --binary-compat` renames it to `get_X` after compiling.
