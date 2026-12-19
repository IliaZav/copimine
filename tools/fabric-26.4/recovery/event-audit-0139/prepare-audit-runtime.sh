#!/usr/bin/env bash
# Pinned runtime and exact previous artifact; never starts the game.
set -euo pipefail
if [[ $# != 2 ]]; then echo "Usage: $0 RUNTIME_DIR NEW_BASELINE_JAR" >&2; exit 64; fi
here=$(cd "$(dirname "$0")" && pwd)
rt=$(realpath -m "$1")
out=$(realpath -m "$2")
want=e15d669488ace7365c52a24194713074903137f049683d0819799cc40c93443b
zipsha=fabd76df3777ad269f2cede33c2d1ed51a82b761da7ebded4d14ae30e8b066fb
mkdir -p "$rt" "$(dirname "$out")"
bash "$here/../guardian-0137/prepare-runtime.sh" "$rt"
if [[ -f "$out" ]]; then printf '%s  %s\n' "$want" "$out" | sha256sum --check; exit; fi
[[ ! -e "$out" && ! -L "$out" ]] || { echo "Target not a new regular file" >&2; exit 64; }
temp=$(mktemp -d "$(dirname "$out")/.old-copimine.XXXXXX")
trap 'rm -rf -- "$temp"' EXIT
curl -fsSL --retry 2 --connect-timeout 12 \
  https://copimine.ru/assets/downloads/copimine-fabric-0.13.8-mc26.4-e15d669488ac.zip -o "$temp/client.zip"
printf '%s  %s\n' "$zipsha" "$temp/client.zip" | sha256sum --check
unzip -p "$temp/client.zip" 'mods/CopiMine-0.13.8+26.4.jar' > "$temp/old.jar"
printf '%s  %s\n' "$want" "$temp/old.jar" | sha256sum --check
mv --no-clobber "$temp/old.jar" "$out"
printf '%s  %s\n' "$want" "$out" | sha256sum --check
