from pathlib import Path
import shutil
import subprocess
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
a = root / "app/src/main/assets"
assert (a / "zoya_hair_mask.png").is_file() and (a / "zoya_hair_mask.png").stat().st_size > 4000
assert (a / "custom_intro_videos").is_dir()
for spf in ["index.html", "style.css", "payment.js"]:
    assert (a / "securepay" / spf).is_file(), f"Missing securepay asset: {spf}"
for ivf in ["index.html", "vault.css", "vault.js"]:
    assert (a / "intruder_vault" / ivf).is_file(), f"Missing intruder_vault asset: {ivf}"
for name in [
    "zoya_hq_front.jpg", "zoya_launch_splash.jpg",
    "friday_hair_wave1.jpg", "friday_hair_wave2.jpg",
    "holo_friday.jpg", "holo_friday_wall.jpg",
    "holo_jarvis.jpg", "holo_monday.jpg", "holo_ultron.jpg"
]:
    p = a / name
    assert p.is_file() and p.stat().st_size > 15000, f"Missing image: {name}"
    assert p.read_bytes()[:3] == b"\xff\xd8\xff", f"Invalid JPEG: {name}"
assert not list(a.glob("*.webm")), "Legacy background WebM files should be removed"
assert not (a / "zoya_clips").exists(), "Legacy background zoya_clips folder should be removed"
assert (a / "zoya_wake_hud.html").is_file()
assert (a / "globe_hud" / "index.html").is_file(), "Missing globe_hud/index.html"
assert (a / "jarvis_beats.pcm").is_file() and (a / "jarvis_beats.pcm").stat().st_size > 200000, "Missing jarvis_beats.pcm"
assert (a / "jarvis_beats.json").is_file(), "Missing jarvis_beats.json"
jarvis_mp4 = a / "jarvis_friendly.mp4"
assert jarvis_mp4.is_file() and jarvis_mp4.stat().st_size > 100000 and b"ftyp" in jarvis_mp4.read_bytes()[:32], "Invalid jarvis_friendly.mp4"
assert (a / "zoya_live_waves.html").is_file()
for hqf in ["index.html", "neuropilot.css", "app.js", "hologram.js"]:
    assert (a / "hq_hud" / hqf).is_file(), f"Missing hq_hud asset: {hqf}"
if shutil.which("node"):
    subprocess.run(["node", "--check", str(a / "securepay/payment.js")], check=True)
    subprocess.run(["node", "--check", str(a / "hq_hud/app.js")], check=True)
    subprocess.run(["node", "--check", str(a / "hq_hud/hologram.js")], check=True)
    subprocess.run(["node", "--check", str(a / "intruder_vault/vault.js")], check=True)
    sp_test = root / "tests/securepay/payment.test.js"
    if sp_test.is_file():
        subprocess.run(["node", "--test", str(sp_test)], check=True)
res = root / "app/src/main/res"
thumb = ET.parse(res / "xml/zoya_wallpaper.xml").getroot().attrib["{http://schemas.android.com/apk/res/android}thumbnail"]
assert thumb.startswith("@drawable/") and any(res.glob("drawable*/" + thumb.split("/")[1] + ".*"))
print("v16.4 Slim GPU Core + SecurePay + HQ HUD + Intruder Vault Assets PASS")
