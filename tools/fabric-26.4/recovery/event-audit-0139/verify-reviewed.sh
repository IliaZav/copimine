#!/usr/bin/env bash
set -euo pipefail
if [[ $# < 2 || $# > 3 ]]; then echo "Usage: $0 PINNED_RUNTIME EXACT_0.13.9_JAR [all|waves123|waves456|w7|guardian|lifecycle]" >&2; exit 64; fi
export COPIMINE_RUNTIME_DIR=$(realpath "$1")
export EXPECTED_SHA256=468d4d34e4d1c651ac5736b96fac2b61ad771852c3d786582d0da8880cb4c6ac
jar=$(realpath "$2")
suite=${3:-all}
cd "$(dirname "${BASH_SOURCE[0]}")"
printf '%s  %s\n' "$EXPECTED_SHA256" "$jar" | sha256sum --check
case "$suite" in all|waves123|waves456|w7|guardian|lifecycle) ;; *) exit 64;; esac
do_group(){ [[ "$suite" == all || "$suite" == "$1" ]]; }
if do_group waves123; then
  bash native/waves123/tests/run-native.sh "$jar"
  for mode in normal blocked abort; do bash native/waves123/historical/run.sh "$jar" two "$mode"; done
  bash native/waves123/historical/run.sh "$jar" three normal
  bash native/waves123/live-terrain/run.sh "$jar" three terrain-loss
fi
if do_group waves456; then
  bash native/waves456/w4/run-native.sh "$jar"
  bash native/waves456/w5/run-native.sh "$jar"
  for mode in terrain stairs artillery cannon; do bash native/waves456/w6/run-native.sh "$jar" "$mode"; done
fi
if do_group w7; then
  for mode in duo footfall five cold-handoff cold-echo; do bash native/w7/run-pinned.sh "$jar" "$mode"; done
fi
if do_group guardian; then
  bash native/guardian/run-native.sh "$jar"
  for mode in forms ring beam bait grab tempo; do bash ../guardian-0137/native/run-native.sh "$jar" "$mode"; done
  for mode in scheduler deck transition; do bash ../geyser-0138/native/run-native.sh "$jar" "$mode"; done
fi
if do_group lifecycle; then
  for mode in journal wipe; do
    python3 native/lifecycle/run-native.py --runtime "$COPIMINE_RUNTIME_DIR" --jar "$jar" --mode "$mode"
  done
  tmp=$(mktemp -d)
  trap 'rm -rf -- "$tmp"' EXIT
  "$COPIMINE_RUNTIME_DIR/jdk/bin/javac" --release 25 -proc:none -cp "$jar" -d "$tmp" native/rewards/RecoveryRewardsTest.java
  "$COPIMINE_RUNTIME_DIR/jdk/bin/java" -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -cp "$tmp:$jar" me.copimine.fabric.event.RecoveryRewardsTest
fi
