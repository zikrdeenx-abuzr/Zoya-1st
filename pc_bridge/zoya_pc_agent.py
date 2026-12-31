import base64
import ctypes
import hmac
import io
import json
import os
import platform
import secrets
import shutil
import socket
import subprocess
import threading
import webbrowser
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

PORT = int(os.environ.get("ZOYA_PC_PORT", "8765"))
TOKEN_FILE = Path.home() / ".zoya_pc_bridge_pin.txt"


def load_or_create_pin():
    env_pin = os.environ.get("ZOYA_PC_PIN", "").strip()
    if env_pin:
        return env_pin
    if TOKEN_FILE.is_file():
        saved = TOKEN_FILE.read_text(encoding="utf-8").strip()
        if len(saved) >= 6:
            return saved
    pin = str(100000 + secrets.randbelow(900000))
    TOKEN_FILE.write_text(pin, encoding="utf-8")
    return pin


SECRET_PIN = load_or_create_pin()


def get_lan_ip():
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"


def get_system_stats():
    os_name = f"{platform.system()} {platform.release()}"
    try:
        import psutil
        cpu = psutil.cpu_percent(interval=0.2)
        ram = psutil.virtual_memory().percent
        batt = psutil.sensors_battery()
        b_str = f", Battery {int(batt.percent)}% ({'Charging' if batt.power_plugged else 'On Battery'})" if batt else ""
        return f"PC Online ({os_name}) | CPU: {cpu:.0f}%, RAM: {ram:.0f}%{b_str}"
    except Exception:
        return f"PC Online ({os_name}) | Connected & Ready for Zoya Living-System Control."


def open_windows_app(target):
    t = (target or "").strip().lower()
    if t.startswith("http://") or t.startswith("https://"):
        webbrowser.open(target.strip())
        return f"PC browser mein URL khol diya: {target.strip()}"
    if "youtube" in t:
        webbrowser.open("https://www.youtube.com")
        return "PC par YouTube khol diya hai."
    if "github" in t:
        webbrowser.open("https://github.com")
        return "PC par GitHub khol diya hai."
    if "vscode" in t or "vs code" in t or t == "code":
        subprocess.Popen(["cmd", "/c", "start", "", "code"], shell=False)
        return "PC par VS Code khol diya hai."
    if "chrome" in t:
        subprocess.Popen(["cmd", "/c", "start", "", "chrome"], shell=False)
        return "PC par Google Chrome khol diya hai."
    if "notepad" in t:
        subprocess.Popen(["notepad.exe"])
        return "PC par Notepad khol diya hai."
    if "explorer" in t or "files" in t:
        subprocess.Popen(["explorer.exe"])
        return "PC par File Explorer khol diya hai."
    if "calc" in t:
        subprocess.Popen(["calc.exe"])
        return "PC par Calculator khol diya hai."
    if "cmd" in t or "terminal" in t or "powershell" in t:
        subprocess.Popen(["cmd", "/c", "start", "powershell"], shell=False)
        return "PC par PowerShell terminal khol diya hai."
    if "capcut" in t:
        cap = Path.home() / "AppData/Local/CapCut/Apps/CapCut.exe"
        if cap.is_file():
            subprocess.Popen([str(cap)])
            return "PC par CapCut khol diya hai."
        subprocess.Popen(["cmd", "/c", "start", "", "capcut"], shell=False)
        return "PC par CapCut launch kar diya hai."
    if "spotify" in t:
        subprocess.Popen(["cmd", "/c", "start", "", "spotify:"], shell=False)
        return "PC par Spotify khol diya hai."
    if t:
        subprocess.Popen(["cmd", "/c", "start", "", t], shell=False)
        return f"PC par '{target}' launch kar diya hai."
    return "Kya kholna hai (jaise vscode, chrome, capcut, youtube)?"


def create_desktop_folder(target):
    safe = "".join(ch for ch in (target or "Zoya_Folder").strip() if ch.isalnum() or ch in " _-").strip() or "Zoya_Folder"
    d = Path.home() / "Desktop" / safe
    d.mkdir(parents=True, exist_ok=True)
    items = [p.name for p in list(d.iterdir())[:10]]
    return f"Desktop/{safe} folder ready ({len(items)} items)."


def write_desktop_file(target):
    parts = (target or "").split("|||", 1)
    rel = (parts[0].strip() if parts else "Zoya_Tasks/report.txt").replace("\\", "/")
    content = parts[1] if len(parts) > 1 else ""
    segs = ["".join(ch for ch in seg if ch.isalnum() or ch in "._- ") .strip() for seg in rel.split("/") if seg.strip()]
    if not segs:
        segs = ["Zoya_Tasks", "report.txt"]
    out_file = Path.home() / "Desktop"
    for seg in segs[:-1]:
        out_file = out_file / seg
    out_file.mkdir(parents=True, exist_ok=True)
    final_path = out_file / segs[-1]
    final_path.write_text(content, encoding="utf-8")
    return f"Saved Desktop/{'/'.join(segs)} ({len(content)} chars)."


def organize_pc_folder(target):
    t = (target or "Downloads").strip().lower()
    base = Path.home() / ("Desktop" if "desktop" in t else ("Documents" if "doc" in t else "Downloads"))
    if not base.exists():
        return f"Folder '{base}' nahi mila."
    buckets = {
        "Documents": {".pdf", ".doc", ".docx", ".txt", ".md", ".ppt", ".pptx", ".xls", ".xlsx", ".csv"},
        "Images": {".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp", ".svg"},
        "Videos": {".mp4", ".mkv", ".mov", ".avi", ".webm"},
        "Audio": {".mp3", ".wav", ".m4a", ".flac", ".aac"},
        "Archives": {".zip", ".rar", ".7z", ".tar", ".gz"},
        "Code": {".py", ".java", ".cpp", ".c", ".js", ".ts", ".html", ".css", ".json"},
        "Installers": {".exe", ".msi", ".apk"},
    }
    moved = 0
    for item in list(base.iterdir()):
        if not item.is_file() or item.name.startswith("."):
            continue
        ext = item.suffix.lower()
        dest_cat = None
        for cat, exts in buckets.items():
            if ext in exts:
                dest_cat = cat
                break
        if not dest_cat:
            continue
        dest_dir = base / dest_cat
        dest_dir.mkdir(exist_ok=True)
        try:
            shutil.move(str(item), str(dest_dir / item.name))
            moved += 1
        except Exception:
            pass
    return f"Organized {moved} files inside {base.name} into Documents/Images/Videos/Audio/Archives/Code!"


def mouse_control(target):
    if platform.system() != "Windows":
        return "Mouse control sirf Windows par supported hai."
    raw = (target or "").strip().lower()
    mode = "left"
    if raw.startswith("double:"):
        mode = "double"
        raw = raw[7:]
    elif raw.startswith("right:"):
        mode = "right"
        raw = raw[6:]
    parts = [p.strip() for p in raw.split(",") if p.strip()]
    if len(parts) < 2:
        return "Format: x,y ya double:x,y ya right:x,y"
    x, y = int(float(parts[0])), int(float(parts[1]))
    u32 = ctypes.windll.user32
    u32.SetCursorPos(x, y)
    if mode == "right":
        u32.mouse_event(0x0008, 0, 0, 0, 0)
        u32.mouse_event(0x0010, 0, 0, 0, 0)
    elif mode == "double":
        for _ in range(2):
            u32.mouse_event(0x0002, 0, 0, 0, 0)
            u32.mouse_event(0x0004, 0, 0, 0, 0)
    else:
        u32.mouse_event(0x0002, 0, 0, 0, 0)
        u32.mouse_event(0x0004, 0, 0, 0, 0)
    return f"Mouse {mode}-clicked at ({x},{y})."


def keyboard_control(action, target):
    if platform.system() != "Windows":
        return "Keyboard automation sirf Windows par supported hai."
    txt = target or ""
    if action == "hotkey":
        hk = txt.strip().lower()
        key_map = {
            "ctrl+s": "^s", "ctrl+c": "^c", "ctrl+v": "^v", "ctrl+a": "^a",
            "alt+tab": "%{TAB}", "enter": "{ENTER}", "esc": "{ESC}", "win+d": "^{ESC}",
        }
        seq = key_map.get(hk, hk)
    else:
        seq = txt.replace("+", "{+}").replace("^", "{^}").replace("%", "{%}").replace("~", "{~}").replace("(", "{(}").replace(")", "{)}")
    ps = f"Add-Type -AssemblyName System.Windows.Forms; [System.Windows.Forms.SendKeys]::SendWait('{seq.replace(chr(39), chr(39)*2)}')"
    subprocess.run(["powershell", "-NoProfile", "-Command", ps], check=False, timeout=5)
    return f"Keyboard {action} executed."


def set_pc_brightness(target):
    if platform.system() != "Windows":
        return "Brightness control sirf Windows par supported hai."
    try:
        pct = max(5, min(100, int(float((target or "70").replace("%", "").strip()))))
    except Exception:
        pct = 70
    ps = f"(Get-WmiObject -Namespace root/WMI -Class WmiMonitorBrightnessMethods).WmiSetBrightness(1,{pct})"
    subprocess.run(["powershell", "-NoProfile", "-Command", ps], check=False, timeout=5)
    return f"PC screen brightness {pct}% set kar di hai."


def launch_ambient_hud():
    def _run_hud():
        try:
            import tkinter as tk
            root = tk.Tk()
            root.title("ZOYA SYSTEM CONTROL")
            root.attributes("-topmost", True)
            root.attributes("-alpha", 0.90)
            root.configure(bg="#060B12")
            root.geometry("290x155+28+28")
            hdr = tk.Label(root, text="● ZOYA SYSTEM CONTROL", fg="#38BDF8", bg="#060B12", font=("Segoe UI", 10, "bold"))
            hdr.pack(anchor="w", padx=14, pady=(10, 4))
            sub = tk.Label(root, text="RUNNING AT FULL POWER · FOR BOSS", fg="#34D399", bg="#060B12", font=("Segoe UI", 8, "bold"))
            sub.pack(anchor="w", padx=14)
            stat_lbl = tk.Label(root, text=get_system_stats(), fg="#E2E8F0", bg="#060B12", font=("Consolas", 8), wraplength=260, justify="left")
            stat_lbl.pack(anchor="w", padx=14, pady=(8, 8))

            def _tick():
                stat_lbl.config(text=get_system_stats())
                root.after(2500, _tick)

            root.after(2500, _tick)
            root.mainloop()
        except Exception:
            pass

    threading.Thread(target=_run_hud, daemon=True).start()
    return "PC Desktop par translucent '● ZOYA SYSTEM CONTROL' Live HUD launch kar diya hai!"


def create_and_open_code(target):
    parts = (target or "").split("|||", 1)
    filename = parts[0].strip() if parts else "zoya_generated.html"
    code = parts[1] if len(parts) > 1 else ""
    safe_name = "".join(ch for ch in filename if ch.isalnum() or ch in "._-") or "zoya_generated.html"
    out_dir = Path.home() / "Desktop" / "Zoya_Generated_Code"
    out_dir.mkdir(parents=True, exist_ok=True)
    out_file = out_dir / safe_name
    out_file.write_text(code, encoding="utf-8")
    try:
        if safe_name.lower().endswith((".html", ".htm")):
            webbrowser.open(out_file.as_uri())
        elif platform.system() == "Windows":
            os.startfile(str(out_file))
    except Exception:
        pass
    return f"Code created and opened on PC: Desktop/Zoya_Generated_Code/{safe_name}"


def move_file_or_folder(target):
    parts = (target or "").split("->", 1)
    if len(parts) < 2:
        return "Format use karein: source_name -> destination_folder"
    src_q = parts[0].strip().lower()
    dst_q = parts[1].strip()
    roots = [Path.home() / "Desktop", Path.home() / "Documents", Path.home() / "Downloads"]
    src_path = None
    for r in roots:
        if not r.exists():
            continue
        for item in r.iterdir():
            if src_q in item.name.lower():
                src_path = item
                break
        if src_path:
            break
    if not src_path:
        return f"Desktop/Documents/Downloads mein '{parts[0].strip()}' nahi mila."
    dst_dir = Path.home() / "Desktop" / dst_q
    dst_dir.mkdir(parents=True, exist_ok=True)
    final_dest = dst_dir / src_path.name
    shutil.move(str(src_path), str(final_dest))
    return f"Moved '{src_path.name}' into Desktop/{dst_q} successfully, Sir."


def send_media_key(target):
    t = (target or "").strip().lower()
    vk_map = {
        "play_pause": 0xB3, "play": 0xB3, "pause": 0xB3,
        "next": 0xB0, "prev": 0xB1, "previous": 0xB1,
        "mute": 0xAD, "vol_up": 0xAF, "volume_up": 0xAF,
        "vol_down": 0xAE, "volume_down": 0xAE,
    }
    vk = vk_map.get(t)
    if vk is None:
        return "Supported media commands: play_pause, next, prev, mute, vol_up, vol_down."
    if platform.system() == "Windows":
        steps = 4 if vk in (0xAF, 0xAE) else 1
        for _ in range(steps):
            ctypes.windll.user32.keybd_event(vk, 0, 0, 0)
            ctypes.windll.user32.keybd_event(vk, 0, 2, 0)
        return f"PC media action '{t}' execute kar diya hai."
    return "Media keys Windows par supported hain."


def take_pc_screenshot():
    try:
        from PIL import ImageGrab
        img = ImageGrab.grab().convert("RGB")
        img.thumbnail((960, 540))
        buf = io.BytesIO()
        img.save(buf, format="JPEG", quality=68)
        b64 = base64.b64encode(buf.getvalue()).decode("ascii")
        return True, "PC screenshot capture ho gaya hai.", b64
    except Exception as e:
        return False, f"Screenshot ke liye PC par 'pip install pillow' run karein ({e}).", ""


def find_files_on_pc(query):
    q = (query or "").strip().lower()
    if not q:
        return "File search ke liye naam ya keyword batayein."
    roots = [Path.home() / "Desktop", Path.home() / "Documents", Path.home() / "Downloads"]
    hits = []
    snippet = ""
    for root in roots:
        if not root.exists():
            continue
        for p in root.rglob("*"):
            if len(hits) >= 8:
                break
            if p.is_file() and q in p.name.lower():
                hits.append(str(p.relative_to(Path.home())))
                if not snippet and p.suffix.lower() in (".txt", ".md", ".py", ".java", ".json", ".csv", ".html") and p.stat().st_size < 120000:
                    try:
                        txt = p.read_text(encoding="utf-8", errors="ignore").strip()
                        if txt:
                            snippet = txt[:240].replace("\n", " ")
                    except Exception:
                        pass
    if not hits:
        return f"Desktop/Documents/Downloads mein '{query}' naam ki koi file nahi mili."
    msg = f"PC par {len(hits)} file(s) mili: " + ", ".join(hits)
    if snippet:
        msg += f" | Preview: {snippet}"
    return msg


def handle_command(action, target):
    a = (action or "stats").strip().lower()
    if a in ("wake_hud", "hud", "open_hud"):
        web_file = Path(__file__).resolve().parents[1] / "web" / "index.html"
        if web_file.is_file():
            webbrowser.open(web_file.as_uri() + "?wake=1")
            return True, "PC par Full-Screen 3D Wake HUD open kar diya gaya hai, Boss!", ""
        return False, "web/index.html file nahi mili.", ""
    if a in ("ambient_hud", "system_hud", "control_hud"):
        return True, launch_ambient_hud(), ""
    if a in ("ping", "stats", "status"):
        return True, get_system_stats(), ""
    if a in ("open", "open_app", "launch"):
        return True, open_windows_app(target), ""
    if a in ("create_folder", "mkdir"):
        return True, create_desktop_folder(target), ""
    if a in ("write_file", "save_file"):
        return True, write_desktop_file(target), ""
    if a in ("organize_folder", "organize"):
        return True, organize_pc_folder(target), ""
    if a in ("mouse_click", "click"):
        return True, mouse_control(target), ""
    if a in ("keyboard_type", "type", "hotkey"):
        return True, keyboard_control("hotkey" if a == "hotkey" else "type", target), ""
    if a in ("brightness", "set_brightness"):
        return True, set_pc_brightness(target), ""
    if a in ("create_code", "write_code"):
        return True, create_and_open_code(target), ""
    if a in ("move_file", "move"):
        return True, move_file_or_folder(target), ""
    if a in ("media", "volume", "set_volume"):
        return True, send_media_key(target), ""
    if a in ("screenshot", "screen", "capture"):
        return take_pc_screenshot()
    if a in ("find", "find_file", "search_file"):
        return True, find_files_on_pc(target), ""
    if a == "lock":
        if platform.system() == "Windows":
            ctypes.windll.user32.LockWorkStation()
            return True, "PC screen lock kar di gayi hai, Sir.", ""
        return False, "Lock sirf Windows par supported hai.", ""
    if a == "sleep":
        if platform.system() == "Windows":
            subprocess.Popen(["rundll32.exe", "powrprof.dll,SetSuspendState", "0,1,0"])
            return True, "PC ko Sleep mode mein bhej diya gaya hai, Sir.", ""
        return False, "Sleep sirf Windows par supported hai.", ""
    if a == "shutdown":
        if platform.system() == "Windows":
            subprocess.Popen(["shutdown", "/s", "/t", "10"])
            return True, "PC 10 seconds mein shutdown ho jayega, Sir.", ""
        return False, "Shutdown sirf Windows par supported hai.", ""
    return False, f"Unknown PC command: {a}", ""


class ZoyaPcHandler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        return

    def _send_json(self, code, obj):
        raw = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def do_GET(self):
        if self.path == "/health":
            self._send_json(200, {"ok": True, "message": "NeuroPilot Zoya Living-System PC Agent v15.77 Running"})
            return
        self._send_json(404, {"ok": False, "message": "Not found"})

    def do_POST(self):
        if self.path != "/cmd":
            self._send_json(404, {"ok": False, "message": "Not found"})
            return
        tok = self.headers.get("X-Zoya-Token", "").strip()
        if not hmac.compare_digest(tok, SECRET_PIN):
            self._send_json(403, {"ok": False, "message": "Invalid PC Bridge PIN"})
            return
        try:
            length = int(self.headers.get("Content-Length", "0"))
            raw = self.rfile.read(min(length, 262144)).decode("utf-8")
            data = json.loads(raw) if raw else {}
            ok, msg, shot = handle_command(data.get("action", "stats"), data.get("target", ""))
            self._send_json(200, {"ok": ok, "message": msg, "screenshot_b64": shot})
        except Exception as e:
            self._send_json(500, {"ok": False, "message": str(e), "screenshot_b64": ""})


def main():
    ip = get_lan_ip()
    print("=" * 62)
    print("  NEUROPILOT ZOYA LIVING-SYSTEM PC AGENT v15.77")
    print("=" * 62)
    print(f"  PC Address (Phone PC Mode mein dalein): {ip}:{PORT}")
    print(f"  Secret PIN (Phone PC Mode mein dalein): {SECRET_PIN}")
    print("  Features: Folder/File Write, Auto-Organize, Mouse/Keyboard,")
    print("            Brightness/Volume, Ambient System HUD, Screenshots")
    print("  Press Ctrl+C to stop.")
    print("=" * 62)
    srv = ThreadingHTTPServer(("0.0.0.0", PORT), ZoyaPcHandler)
    try:
        srv.serve_forever()
    except KeyboardInterrupt:
        srv.server_close()


if __name__ == "__main__":
    main()
