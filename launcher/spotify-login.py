"""
Connects Ambient to your Spotify account (Web API). Run it ONCE on the PC.

    python spotify-login.py --device <stick-ip>:5555 --client-id <client-id>

First create an app at https://developer.spotify.com/dashboard and add this Redirect URI:
http://127.0.0.1:8888/callback. The client id is public; the client secret is not needed and never read.

What it does:
  1. takes the client id you pass (or asks for it);
  2. opens the browser on Spotify's consent page (PKCE);
  3. exchanges the code for a refresh token;
  4. sends it to the Fire TV over adb (ConfigReceiver only accepts it from the adb shell).
The token is never printed or written to disk.

Scopes: read what is playing and control playback (skip and pause need Premium).
To disconnect: adb shell am broadcast -a dev.ambient.CONFIG -n dev.ambient.launcher/.ConfigReceiver --es spotify_logout 1
"""
import argparse
import base64
import hashlib
import http.server
import json
import os
import secrets
import subprocess
import sys
import threading
import urllib.parse
import urllib.request
import webbrowser

DEFAULT_ADB = "adb"  # adb in the PATH; otherwise --adb C:/path/to/adb.exe
REDIRECT = "http://127.0.0.1:8888/callback"
SCOPES = "user-read-currently-playing user-read-playback-state user-modify-playback-state"


def main():
    ap = argparse.ArgumentParser(description="Connect Ambient to Spotify")
    ap.add_argument("--device", required=True, help="address of the stick, e.g. 192.168.1.50:5555")
    ap.add_argument("--client-id", help="client id of your Spotify app (asked if missing)")
    ap.add_argument("--adb", default=DEFAULT_ADB)
    a = ap.parse_args()

    client_id = a.client_id or input("Client ID of your Spotify app: ").strip()
    if not client_id:
        sys.exit("Missing client ID")

    verifier = base64.urlsafe_b64encode(secrets.token_bytes(64)).rstrip(b"=").decode()
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b"=").decode()
    state = secrets.token_urlsafe(16)
    url = "https://accounts.spotify.com/authorize?" + urllib.parse.urlencode({
        "client_id": client_id,
        "response_type": "code",
        "redirect_uri": REDIRECT,
        "code_challenge_method": "S256",
        "code_challenge": challenge,
        "scope": SCOPES,
        "state": state,
    })

    got = {}

    class Handler(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            q = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)
            if urllib.parse.urlparse(self.path).path != "/callback":
                self.send_response(404); self.end_headers(); return
            if q.get("state", [""])[0] != state:
                got["error"] = "invalid state"
            elif "error" in q:
                got["error"] = q["error"][0]
            else:
                got["code"] = q.get("code", [""])[0]
            ok = "code" in got
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.end_headers()
            msg = "Done: you can close this tab." if ok else "Error: " + got.get("error", "")
            self.wfile.write(f"<body style='font-family:sans-serif;background:#130e26;color:#ece9f7;"
                             f"display:grid;place-items:center;height:100vh'><h2>Ambient &middot; {msg}</h2></body>".encode())
            threading.Thread(target=self.server.shutdown, daemon=True).start()

        def log_message(self, *args):
            pass

    srv = http.server.HTTPServer(("127.0.0.1", 8888), Handler)
    print("Opening the browser: log in to Spotify and accept.")
    webbrowser.open(url)
    srv.serve_forever()
    if "code" not in got:
        sys.exit("Login failed: " + got.get("error", "no code"))

    body = urllib.parse.urlencode({
        "grant_type": "authorization_code",
        "code": got["code"],
        "redirect_uri": REDIRECT,
        "client_id": client_id,
        "code_verifier": verifier,
    }).encode()
    req = urllib.request.Request("https://accounts.spotify.com/api/token", data=body,
                                 headers={"Content-Type": "application/x-www-form-urlencoded"})
    with urllib.request.urlopen(req, timeout=15) as r:
        tok = json.load(r)
    refresh = tok["refresh_token"]

    # quick check: which account is this
    me = urllib.request.Request("https://api.spotify.com/v1/me",
                                headers={"Authorization": "Bearer " + tok["access_token"]})
    try:
        with urllib.request.urlopen(me, timeout=15) as r:
            user = json.load(r)
        print(f"Account: {user.get('display_name')} ({user.get('product')})")
    except Exception:
        pass

    cmd = [a.adb, "-s", a.device, "shell", "am", "broadcast", "-a", "dev.ambient.CONFIG",
           "-n", "dev.ambient.launcher/.ConfigReceiver",
           "--es", "spotify_client", client_id, "--es", "spotify_refresh", refresh]
    out = subprocess.run(cmd, capture_output=True, text=True)
    if out.returncode != 0 or "result=0" not in out.stdout:
        sys.exit("Could not send it to the Fire TV:\n" + out.stdout + out.stderr)
    print("Ambient is connected to Spotify. The banner updates within 5 seconds.")


if __name__ == "__main__":
    main()
