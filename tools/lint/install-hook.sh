#!/bin/sh
set -e
hooks="$(git rev-parse --git-common-dir)/hooks"
target="$hooks/pre-commit"
source="$(git rev-parse --show-toplevel)/tools/lint/pre-commit"

if [ -e "$target" ] && ! cmp -s "$source" "$target"; then
  echo "install-hook: $target already exists and is not ours; left as is" >&2
  exit 1
fi

mkdir -p "$hooks"
cp "$source" "$target"
chmod +x "$target"
echo "install-hook: pre-commit installed in $target"
