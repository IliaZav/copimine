#!/usr/bin/env bash
set -euo pipefail
if [[ $# != 3 ]]; then echo "Usage: $0 PINNED_RUNTIME EXACT_0.13.9_JAR NEW_OUTPUT" >&2; exit 64; fi
rt=$(realpath "$1"); previous=$(realpath "$2"); out=$(realpath -m "$3")
cd "$(dirname "${BASH_SOURCE[0]}")"
python3 build-platform.py --runtime "$rt" --baseline "$previous" --output "$out" \
  --replace me.copimine.fabric.LabScreen \
  --replace me.copimine.fabric.narcotics.Laboratory \
  --replace me.copimine.fabric.election.ElectionModule \
  --replace me.copimine.fabric.admin.AdminModule \
  --replace me.copimine.fabric.world.WorldModule
