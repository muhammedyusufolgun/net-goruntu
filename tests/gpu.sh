#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
D="$(mktemp -d)"; trap 'rm -rf "$D"' EXIT
S=app/src/main/java/com/olgunteknoloji/netgoruntu
SOURCES=(tests/android/graphics/RectF.java tests/host-stubs/org/json/*.java "$S/Recipe.java" "$S/Perspective.java" "$S/TargetTrack.java" "$S/PlaybackTiming.java" "$S/TemporalFusion.java" "$S/Restoration.java" "$S/ComputeBackend.java" "$S/SuperResolution.java" "$S/DetailMode.java" tests/com/olgunteknoloji/netgoruntu/ComputeBackendTest.java)
if command -v javac >/dev/null; then javac -d "$D" "${SOURCES[@]}"
else java -m jdk.compiler/com.sun.tools.javac.Main -d "$D" "${SOURCES[@]}"; fi
java -cp "$D" com.olgunteknoloji.netgoruntu.ComputeBackendTest
java -cp "$D" com.olgunteknoloji.netgoruntu.ComputeBackendTest --shader > "$D/kernel.glsl"
python3 tests/gpu-shader.py "$D/kernel.glsl"
