#!/usr/bin/env bash
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
packs=("$@")
[ ${#packs[@]} -gt 0 ] || packs=($(cd "$here" && ls -d */src | cut -d/ -f1))
for p in "${packs[@]}"; do
    echo "==> $p"
    dotnet build "$(ls "$here/$p/src/"*.csproj)" -c Release -nologo -v q -clp:ErrorsOnly
done
