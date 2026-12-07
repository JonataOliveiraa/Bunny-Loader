#!/usr/bin/env bash
set -u
source "$(dirname "$0")/lib.sh"
dev="${DEVICE:-127.0.0.1:16384}"

run() {
    local test="$1" name env=()
    name=$(tag "$test")
    [ "${NOENV:-0}" = 1 ] || env=(harness/env)
    [ "${SAMPLE:-0}" = 1 ] && env+=("$root/samples/ExampleMod")
    [ -n "${EXTRA:-}" ] && env+=(${EXTRA})
    prepare "$dev" 1 "$test" "${env[@]}"
    launch "$dev"
    wait_mods "$dev" && enter_single "$dev" && wait_end "$dev" "$name" "${WAIT:-180}"
    results "$dev" "$name"
}

for t in "$@"; do run "$t"; done
