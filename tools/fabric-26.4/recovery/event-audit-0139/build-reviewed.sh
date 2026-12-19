#!/usr/bin/env bash
set -euo pipefail
if [[ $# != 3 ]]; then echo "Usage: $0 PINNED_RUNTIME EXACT_0.13.8_JAR NEW_OUTPUT" >&2; exit 64; fi
rt=$(realpath "$1"); previous=$(realpath "$2"); out=$(realpath -m "$3")
cd "$(dirname "${BASH_SOURCE[0]}")"
python3 build-audit.py --runtime "$rt" --baseline "$previous" --output "$out" \
  --replace me.copimine.fabric.event.WaveThreePortalEncounter \
  --replace me.copimine.fabric.event.WaveFiveEncounter \
  --replace me.copimine.fabric.event.GuardianStrikes \
  --mixin server:me.copimine.fabric.mixin.ArenaJournalDurabilityMixin \
  --mixin server:me.copimine.fabric.mixin.WaveOneChargeSightMixin \
  --mixin server:me.copimine.fabric.mixin.WaveTwoRuptureClockMixin \
  --mixin server:me.copimine.fabric.guardiansafety.mixin.GuardianBeamEnvelopeMixin \
  --mixin server:me.copimine.fabric.guardiansafety.mixin.GuardianChunkMutationMixin \
  --mixin server:me.copimine.fabric.guardiansafety.mixin.GuardianInfernoTerrainMixin
