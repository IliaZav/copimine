#!/usr/bin/env bash
set -euo pipefail
d=$(cd "$(dirname "$0")/.."&&pwd);r=$(realpath "${COPIMINE_RUNTIME_DIR:-$d/../../waves-0149/runtime}")
jar=$(realpath "${1:?candidate JAR}")
mkdir -p "$d/build/policy-runs";run=$(mktemp -d "$d/build/policy-runs/check.XXXXXXXX")
mkdir "$run"/{bin,data}
cp="$jar:$(cat "$r/compile.cp")"
"$r/jdk/bin/javac" --release 25 -proc:none -cp "$cp" -d "$run/bin" "$d/test/me/copimine/fabric/moderation/PolicyContract.java"
"$r/jdk/bin/java" -XX:ActiveProcessorCount=2 -cp "$run/bin:$cp" me.copimine.fabric.moderation.PolicyContract "$run/data"
