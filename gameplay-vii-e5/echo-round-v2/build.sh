#!/usr/bin/env bash
# Standalone offline rebuild on the EXACT native R1 owner binary; generates new local output only.
set -euo pipefail
: "${JAVA_HOME:?Java 25 JDK}" "${COPIMINE_CORE:?Original server R1 JAR}" "${COPIMINE_SDK_CLASSPATH:?Minecraft 26.4 official server with bundled deps, Fabric/ASM API, Loader}"
here="$(cd "$(dirname "$0")"&&pwd)"
out="${1:?new output file path}"
[[ ! -e "$out" ]] || { echo "Refusing to overwrite" >&2; exit 1; }
scratch="$(mktemp -d)"; trap 'rm -rf -- "$scratch"' EXIT
mkdir "$scratch"/{classes,tools,tests}
cp="$COPIMINE_CORE:$COPIMINE_SDK_CLASSPATH"
mapfile -d '' sources < <(find "$here/src/main/java" -name '*.java' -print0)
"$JAVA_HOME/bin/javac" --release 25 -proc:none -cp "$cp" -d "$scratch/classes" "${sources[@]}"
"$JAVA_HOME/bin/javac" --release 25 -proc:none -cp "$cp" -d "$scratch/tools" "$here/tools/CoreWeaver.java"
"$JAVA_HOME/bin/java" -Xverify:all -cp "$scratch/classes:$scratch/tools:$cp" me.copimine.waves.build.CoreWeaver "$COPIMINE_CORE" "$scratch/classes" "$out"
mapfile -d '' tests < <(find "$here/src/test/java" -name '*.java' -print0)
"$JAVA_HOME/bin/javac" --release 25 -proc:none -cp "$out:$cp" -d "$scratch/tests" "${tests[@]}"
"$JAVA_HOME/bin/java" -ea -Xverify:all -cp "$scratch/tests:$out:$cp" me.copimine.waves.cycle.EchoTest
"$JAVA_HOME/bin/java" -ea -Xverify:all -cp "$scratch/tests:$out:$cp" me.copimine.fabric.event.NativePersistenceTest
