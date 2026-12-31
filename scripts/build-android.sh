#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

mkdir -p ci-reports
{
    python3 scripts/build_doctor.py --require-android
    bash scripts/fetch-hand-model.sh
    bash scripts/fetch-face-model.sh
    python3 scripts/check-integration.py
    python3 scripts/check-v13.py
    python3 scripts/check-hologram.py
    gradle :core:check :app:assembleDebug --no-daemon --console=plain
    apk=app/build/outputs/apk/debug/app-debug.apk
    test -s "$apk"
    apksigner="$(python3 - <<'PY'
import sys, os
sys.path.insert(0, 'scripts')
from build_doctor import sdk_location
from pathlib import Path
print(Path(sdk_location()) / 'build-tools' / '35.0.0' / ('apksigner.bat' if os.name == 'nt' else 'apksigner'))
PY
)"
    "$apksigner" verify "$apk"
    sha256sum "$apk"
} 2>&1 | tee ci-reports/android-build.log
