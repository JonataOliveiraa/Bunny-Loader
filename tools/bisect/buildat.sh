#!/usr/bin/env bash
set -euo pipefail
C="${1:?uso: buildat.sh <commit>}"
R="$(cd "$(dirname "$0")/../.." && pwd)"
HERE="$(cd "$(dirname "$0")" && pwd)"
W="${TEMP:-/tmp}/bl-bisect-$C"
OUT="$R/out/bisect"
G="${GRADLE:-$(ls -d ~/.gradle/wrapper/dists/gradle-8.9-bin/*/gradle-8.9/bin/gradle | head -1)}"

mkdir -p "$OUT"
cd "$R"
git worktree add -q -f "$W" "$C"
cp local.properties "$W/"
powershell -NoProfile -ExecutionPolicy Bypass -File "$(cygpath -w "$HERE/linkwt.ps1")" -W "$(cygpath -w "$W")" -R "$(cygpath -w "$R")"

status=0
( cd "$W" && "$G" assembleDebug -Dorg.gradle.jvmargs=-Xmx1000m -q > build.log 2>&1 ) || status=$?
( cd "$W" && "$G" --stop -q ) || true
if [ "$status" -eq 0 ]; then
    cp "$W/app/build/outputs/apk/debug/app-debug.apk" "$OUT/app-$C.apk"
    echo "ok: out/bisect/app-$C.apk"
else
    echo "build do $C falhou:"; tail -20 "$W/build.log"
fi

powershell -NoProfile -ExecutionPolicy Bypass -File "$(cygpath -w "$HERE/cleanwt.ps1")" -W "$(cygpath -w "$W")"
git worktree prune
exit "$status"
