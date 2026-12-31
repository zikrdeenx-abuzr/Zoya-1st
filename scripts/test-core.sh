#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
mapfile -t sources < <(find core/src -name '*.java' | sort)
javac --release 17 -d "$classes" "${sources[@]}"
for source in core/src/test/java/com/neuropilot/core/*Test.java; do
  java -cp "$classes" "com.neuropilot.core.$(basename "$source" .java)"
done
