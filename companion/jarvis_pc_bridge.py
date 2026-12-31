#!/usr/bin/env python3
"""
Jarvis PC / Laptop Companion Bridge (Local Wi-Fi Remote Control — Zero Internet Needed)
Run on Windows / Linux / macOS:
    python3 jarvis_pc_bridge.py

Then enter the printed URL (e.g. http://192.168.1.50:5055) inside:
    Jarvis App -> Settings -> PC Remote Bridge
"""
import json
import os
import platform
import socket
import subprocess
import sys
from http.server import BaseHTTPRequestHandler, HTTPServer

PORT = int(os.environ.get("JARVIS_PORT", "5055"))
PIN = os.environ.get("JARVIS_PIN", "").strip()
OS_NAME = platform.system().lower()


def run_action(action: str, arg: str = "") -> str:
    action = action.lower().strip()
    if action == "lock":
        if "windows" in OS_NAME:
            subprocess.Popen(["rundll32.exe", "user32.dll,LockWorkStation"])
        elif "darwin" in OS_NAME:
            subprocess.Popen(["pmset", "displaysleepnow"])
        else:
            subprocess.Popen(["loginctl", "lock-session"])
        return "Laptop locked."
    if action == "sleep":
        if "windows" in OS_NAME:
            subprocess.Popen(["rundll32.exe", "powrprof.dll,SetSuspendState", "0,1,0"])
        elif "darwin" in OS_NAME:
            subprocess.Popen(["pmset", "sleepnow"])
        else:
            subprocess.Popen(["systemctl", "suspend"])
        return "Putting laptop to sleep."
    if action == "shutdown":
        if "windows" in OS_NAME:
            subprocess.Popen(["shutdown", "/s", "/t", "10"])
        else:
            subprocess.Popen(["shutdown", "-h", "+1"])
        return "Shutdown scheduled."
    if action == "mute":
        if "linux" in OS_NAME:
            subprocess.Popen(["pactl", "set-sink-mute", "@DEFAULT_SINK@", "toggle"])
        elif "darwin" in OS_NAME:
            subprocess.Popen(["osascript", "-e", "set volume output muted true"])
        elif "windows" in OS_NAME:
            subprocess.Popen(["powershell", "-c", "(New-Object -ComObject WScript.Shell).SendKeys([char]173)"])
        return "Toggled PC mute."
    if action == "pause":
        if "linux" in OS_NAME:
            subprocess.Popen(["playerctl", "play-pause"])
        elif "windows" in OS_NAME:
            subprocess.Popen(["powershell", "-c", "(New-Object -ComObject WScript.Shell).SendKeys([char]179)"])
        elif "darwin" in OS_NAME:
            subprocess.Popen(["osascript", "-e", 'tell application "System Events" to key code 49'])
        return "Toggled PC media playback."
    if action == "open_app" and arg:
        target = arg.strip()
        if "windows" in OS_NAME:
            subprocess.Popen(["cmd", "/c", "start", "", target], shell=False)
        elif "darwin" in OS_NAME:
            subprocess.Popen(["open", "-a", target])
        else:
            subprocess.Popen([target.lower()])
        return f"Opening {target} on PC."
    if action == "ping":
        return "PC Bridge online and ready."
    return f"Unknown action: {action}"


class Handler(BaseHTTPRequestHandler):
    def _send(self, code: int, payload: dict):
        data = json.dumps(payload).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_POST(self):
        if self.path != "/command":
            self._send(404, {"message": "Not found"})
            return
        if PIN and self.headers.get("X-Jarvis-Pin", "").strip() != PIN:
            self._send(403, {"message": "Invalid Jarvis PIN"})
            return
        length = int(self.headers.get("Content-Length", "0"))
        raw = self.rfile.read(length).decode("utf-8", errors="ignore")
        try:
            body = json.loads(raw)
            msg = run_action(body.get("action", ""), body.get("arg", ""))
            self._send(200, {"message": msg})
        except Exception as e:
            self._send(500, {"message": str(e)})

    def log_message(self, fmt, *args):
        print(f"[Jarvis PC Bridge] {fmt % args}")


def local_ip() -> str:
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"


if __name__ == "__main__":
    ip = local_ip()
    print(f"Jarvis PC Bridge running on http://{ip}:{PORT}")
    if PIN:
        print("PIN protection: ENABLED")
    try:
        HTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
    except KeyboardInterrupt:
        sys.exit(0)
