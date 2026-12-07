#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/lib.sh"
tests=("$@")
if [ ${#tests[@]} -eq 0 ]; then
    for proj in "$here"/*/*/src/*.csproj; do
        dir="${proj%/src/*}"
        case "$dir" in "$here"/mp/*) continue ;; esac
        tests+=("${dir#"$here"/}")
    done
fi
for t in "${tests[@]}"; do
    proj=$(ls "$(pack_dir "$t")"/src/*.csproj)
    echo "==> $t"
    dotnet build "$proj" -c Release -nologo -v q
done
