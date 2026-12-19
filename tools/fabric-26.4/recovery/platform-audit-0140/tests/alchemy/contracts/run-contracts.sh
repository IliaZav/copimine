#!/usr/bin/env bash
set -euo pipefail
f="$(cd "$(dirname "$0")" && pwd)"; rt=$(realpath "$3"); old=$(realpath "$1"); new=$(realpath "$2"); out=$(mktemp -d "${TMPDIR:-/tmp}/copimine-alchemy-contracts.XXXXXXXX")
libs=$(find "$rt/libraries" -name '*.jar' -printf '%p:' | sed 's/:$//'); cp="$rt/client.jar:$libs"
mkdir -p "$out/classes"
"$rt/jdk/bin/javac" --release 25 -proc:none -cp "$old:$cp" -d "$out/classes" "$f/AlchemyIngredientContract.java" "$f/AlchemyScreenContract.java"
cd "$out"; printf 'Contracts: %s\n' "$out"
for stage in red green; do
 if [ "$stage" = red ];then game=$old; else game=$new; fi
 sha256sum "$game"
 for class in me.copimine.fabric.narcotics.AlchemyIngredientContract me.copimine.fabric.AlchemyScreenContract; do
  log="$stage.${class##*.}.log"; rc=0
  "$rt/jdk/bin/java" -Djava.io.tmpdir="$out" -XX:ActiveProcessorCount=2 -cp "$out/classes:$game:$cp" "$class" > "$log" 2>&1 || rc=$?
  grep -E 'ALCHEMY_|Rejected .* cases:' "$log" || true
  if [ "$stage" = red ]; then test "$rc" -ne 0 && grep -q 'Rejected .* cases:' "$log"; else test "$rc" -eq 0 && grep -q 'CONTRACT_PASS' "$log"; fi
 done
done
