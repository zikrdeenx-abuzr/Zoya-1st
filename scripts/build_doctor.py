"""Offline build prerequisites. No downloads, credentials, or device access."""
import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]

def java_major(output):
    match = re.search(r'\bjavac\s+(\d+)(?:\.(\d+))?', output)
    if not match:
        return None
    return int(match[2]) if match[1] == '1' and match[2] else int(match[1])

def gradle_version(output):
    match = re.search(r'^Gradle\s+(\d+\.\d+(?:\.\d+)?)\s*$', output, re.M)
    return match[1] if match else None

def sdk_status(sdk):
    if not sdk:
        return False, False
    root = Path(sdk)
    return ((root/'platforms/android-35/android.jar').is_file(),
            (root/'build-tools/35.0.0'/('aapt2.exe' if os.name == 'nt' else 'aapt2')).is_file())

def run_version(tool, arg):
    path = shutil.which(tool)
    if not path:
        return ''
    try:
        # Gradle is a batch script on Windows; arguments are fixed constants.
        result = subprocess.run([path, arg], capture_output=True, text=True, timeout=30)
        return result.stdout+'\n'+result.stderr if result.returncode == 0 else ''
    except (OSError, subprocess.TimeoutExpired):
        return ''

def sdk_location():
    for var in ('ANDROID_HOME','ANDROID_SDK_ROOT'):
        if os.environ.get(var):
            return os.environ[var]
    # Android Studio's default SDK location, without parsing arbitrary local.properties escapes.
    candidates = [Path.home()/'Android/Sdk', Path.home()/'Library/Android/sdk']
    if os.environ.get('LOCALAPPDATA'):
        candidates.append(Path(os.environ['LOCALAPPDATA'])/'Android/Sdk')
    return next((str(p) for p in candidates if p.is_dir()), None)

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--require-android', action='store_true', help='Exit nonzero if any Android build prerequisite is missing')
    args = parser.parse_args()
    java = java_major(run_version('javac','-version'))
    gradle = gradle_version(run_version('gradle','--version'))
    platform, tools = sdk_status(sdk_location())
    checks = [('JDK 17/21 (javac)', java in (17, 21), str(java or 'not detected')),
              ('Gradle 8.9', gradle == '8.9', gradle or 'not detected'),
              ('Android SDK 35', platform, 'android.jar'),
              ('Android build tools 35.0.0', tools, 'aapt2')]
    for name, ok, detail in checks:
        print(f"{'PASS' if ok else 'MISSING / MISMATCH'}: {name} ({detail})")
    for model in ('hand_landmarker.task','face_landmarker.task'):
        present = (ROOT/'app/src/main/assets'/model).is_file()
        print(f"{'PRESENT' if present else 'MISSING'}: {model} (presence only, not inference verification)")
    ready = all(ok for _,ok,_ in checks)
    print('Android toolchain: '+('prerequisites present; build not yet verified' if ready else 'NOT READY'))
    return int(args.require_android and not ready)

if __name__ == '__main__':
    sys.exit(main())
