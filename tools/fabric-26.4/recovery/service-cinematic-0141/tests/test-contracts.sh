#!/usr/bin/env bash
set -euo pipefail
D=$(cd "$(dirname "$0")"&&pwd); R=$(realpath "$1"); J=$(realpath "$2")
echo "${EXPECTED_SHA256:?Pass the exact game JAR digest}  $J" | sha256sum --check
CP="$J:$R/client.jar:$(find "$R/libraries" -name '*.jar' -printf '%p:'|sed 's/:$//')"
out=$(mktemp -d "$D/contracts.XXXXXXXX")
mkdir -p "$out/classes"
"$R/jdk/bin/javac" --release 25 -proc:none -encoding UTF-8 -cp "$CP" -d "$out/classes" "$D/contracts/"*.java
for t in me.copimine.client.ArenaRiftGlowContract me.copimine.client.ArenaRiftContract me.copimine.client.ArenaDressingContract me.copimine.client.SealVictoryTest me.copimine.fabric.CatalogRulesTest me.copimine.fabric.CatalogWireTest me.copimine.client.StoneToolPanelContract me.copimine.fabric.dungeon.BuilderToolContract me.copimine.client.AdminRules; do
  args=()
  if [[ "$t" == me.copimine.client.ArenaRiftContract ]]; then args=(me.copimine.client.SealCeilingRift); fi
  "$R/jdk/bin/java" -XX:ActiveProcessorCount=2 -cp "$out/classes:$CP" "$t" "${args[@]}"
done
M="$out/client-wire"; mkdir -p "$M/mods"
cp "$J" "$M/mods/CopiMine.jar"
(
cd "$M"
"$R/jdk/bin/java" -XX:ActiveProcessorCount=2 -cp "$out/classes:$CP" ArenaRiftWireCheck --gameDir "$M"
) > "$out/client-wire.log" 2>&1 || { tail -60 "$out/client-wire.log"; exit 1; }
grep -F 'ARENA_IV_FABRIC_CLIENT_REDIRECT_PASS' "$out/client-wire.log"
echo "COPIMINE_0141_CONTRACTS_PASS"
