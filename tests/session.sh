#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
D="$(mktemp -d)"; trap 'rm -rf "$D"' EXIT
SRC=app/src/main/java/com/olgunteknoloji/netgoruntu
SOURCES=("$SRC/SessionCheckpoint.java" tests/com/olgunteknoloji/netgoruntu/SessionCheckpointTest.java)
mkdir -p "$D/classes"
if command -v javac >/dev/null; then javac -d "$D/classes" "${SOURCES[@]}"
else java -m jdk.compiler/com.sun.tools.javac.Main -d "$D/classes" "${SOURCES[@]}"; fi
java -cp "$D/classes" com.olgunteknoloji.netgoruntu.SessionCheckpointTest "$D"
