#!/usr/bin/env bash
set -euo pipefail
d=$(cd "$(dirname "$0")"&&pwd);r=$(realpath "${1:?exact 26.4 runtime}")
jar=$(realpath "${2:?exact CopiMine release JAR}"); old=$(realpath "${3:?previously authorized test fixture jar}")
printf '%s  %s\n' d0d211bff1b51ce442f050a9b5d467a637348f7a02ddbdff3bf42e2e75312e02 "$jar" | sha256sum --check
mkdir -p "$d/out/classes/me/copimine/fabric/test" "$d/out/asm"
cpbase=$(cat "$r/compile.cp")
"$r/jdk/bin/javac" --release 25 -J-XX:ActiveProcessorCount=2 -proc:none -cp "$cpbase" -d "$d/out/asm" "$d/tools/RouteFixturePatch.java"
unzip -p "$old" me/copimine/fabric/test/ServiceServerFixture.class >"$d/out/original-only-fixture.class"
"$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -cp "$d/out/asm:$cpbase" RouteFixturePatch "$d/out/original-only-fixture.class" "$d/out/classes/me/copimine/fabric/test/ServiceServerFixture.class"
"$r/jdk/bin/javac" --release 25 -J-XX:ActiveProcessorCount=2 -proc:none -cp "$d/out/classes:$jar:$cpbase" -d "$d/out/classes" "$d/src/ArPhysicalFixture.java"
printf '%s\n' '{"schemaVersion":1,"id":"copimine_ar_physical_exact_fixture","version":"0.0.1","environment":"server","entrypoints":{"server":["me.copimine.fabric.test.ArPhysicalFixture"]}}' >"$d/out/classes/fabric.mod.json"
"$r/jdk/bin/jar" cf "$d/out/ar-physical-fixture-only.jar" -C "$d/out/classes" .
