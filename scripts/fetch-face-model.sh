#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p app/src/main/assets
file=app/src/main/assets/face_landmarker.task
tmp=$(mktemp)
trap 'rm -f "$tmp"' EXIT
curl --fail --location --retry 2 --connect-timeout 15 --max-time 180 'https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task' -o "$tmp"
python3 - "$tmp" <<'PY'
import sys,zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
    if z.testzip() is not None or not any(n.endswith('.tflite') for n in z.namelist()): raise SystemExit('Invalid task model bundle')
PY
mv "$tmp" "$file"
sha256sum "$file"
