#!/usr/bin/env bash
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
BIN="$LOCALAPPDATA/Android/Sdk/ndk/30.0.16248370/toolchains/llvm/prebuilt/windows-x86_64/bin"
SO="$HERE/../../local/refs/libil2cpp.so"
python "$HERE/got.py"
"$BIN/llvm-nm.exe" -D --defined-only "$SO" 2>/dev/null | sort > "$HERE/dynsym.txt"
"$BIN/llvm-readelf.exe" --unwind "$SO" 2>/dev/null \
    | grep -o "initial_location: 0x[0-9a-f]*" | awk '{print $2}' > "$HERE/fstarts.txt"
python "$HERE/da.py" 'Terraria.Main$$StopRain' 5 > /dev/null
echo "pronto: got.pkl dynsym.txt fstarts.txt script.pkl"
