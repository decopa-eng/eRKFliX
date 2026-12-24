"""Real debug APK -> isolated Jellyfin server, on a disposable CI emulator only."""
import json
import os
from pathlib import Path
import re
import runpy
import time
import urllib.request

assert os.environ.get("CI") == "true" and os.environ.get("ANDROID_SERIAL") == "emulator-5554"
phone = runpy.run_path(str(Path(__file__).with_name("phone-profile-smoke.py")), run_name="phone_helpers")
adb, tree, until = (phone[k] for k in ("adb", "tree", "until"))
find_target, center, visible = (phone[k] for k in ("find_target", "center", "visible"))
PACKAGE = phone["PACKAGE"]
USERNAME = "contract"
TITLE = "Long Movie (2016)"
SERVER = "http://127.0.0.1:8096"

def tap_any(labels, seconds=60):
    def locate():
        root = tree()
        if root is None:
            return None
        for label in labels:
            pos = find_target(root, label)
            if pos:
                return label, pos
        return None
    label, (x, y) = until(locate, "one of " + ", ".join(labels), seconds)
    adb("shell", "input", "tap", str(x), str(y))
    print("UI action:", label, flush=True)
    return label

def edit(index, value):
    def locate():
        root = tree()
        if root is None:
            return None
        fields = [n for n in root.iter("node") if n.get("package") == PACKAGE
                  and n.get("class") == "android.widget.EditText" and n.get("enabled") == "true"]
        return center(fields[index].get("bounds", "")) if len(fields) > index else None
    x, y = until(locate, "editable field index " + str(index))
    adb("shell", "input", "tap", str(x), str(y))
    adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
    # The fresh fields are expected to be empty; check the actual input after injection.
    adb("shell", "input", "text", value.replace(" ", "%s"))
    until(lambda: visible(value), "entered synthetic value")

def hide_ime_if_visible():
    dump = adb("shell", "dumpsys", "input_method").stdout
    if re.search(r"\bmInputShown=true\b", dump):
        adb("shell", "input", "keyevent", "4")

def api_observer():
    path = Path(os.environ["EPHYRA_TEST_SERVER_DIR"]) / "creds.env"
    creds = dict(line.split("=", 1) for line in path.read_text().splitlines() if "=" in line and not line.startswith("#"))
    assert creds["JF_URL_HOST"] == "http://localhost:8096"
    auth = 'MediaBrowser Client="eRKVision synthetic observer", Device="CI", DeviceId="erkvision-observer", Version="1"'
    body = json.dumps({"Username": creds["JF_ADMIN_USER"], "Pw": creds["JF_ADMIN_PASS"]}).encode()
    request = urllib.request.Request(SERVER + "/Users/AuthenticateByName", data=body, headers={
        "Authorization": auth, "Content-Type": "application/json"})
    with urllib.request.urlopen(request, timeout=15) as response:
        token = json.load(response)["AccessToken"]
    def get(path):
        request = urllib.request.Request(SERVER + path, headers={"Authorization": auth + ', Token="' + token + '"'})
        with urllib.request.urlopen(request, timeout=15) as response:
            return json.load(response)
    return get

def run():
    observer = api_observer()
    users = [u for u in observer("/Users") if u["Name"] == USERNAME]
    assert len(users) == 1
    uid = users[0]["Id"]
    assert not users[0]["Policy"]["IsAdministrator"]
    # Match a concrete synthetic item ID, not just a title on the app screen.
    items = observer("/Items?recursive=true&includeItemTypes=Movie&searchTerm=Long%20Movie")["Items"]
    matches = [i for i in items if i["Name"] == TITLE]
    assert len(matches) == 1
    item_id = matches[0]["Id"]
    runtime = matches[0]["RunTimeTicks"]
    minimum_percent = float(observer("/System/Configuration")["MinResumePct"])
    assert runtime > 0 and 0 <= minimum_percent < 50
    minimum_resume = int(runtime * minimum_percent / 100) + 20_000_000
    assert not any(s.get("UserId") == uid and s.get("NowPlayingItem") for s in observer("/Sessions"))

    adb("shell", "pm", "clear", PACKAGE)
    phone["launch"]()
    tap_any(("Jellyfin modunu aç",))
    tap_any(("Continue", "Devam et"))
    route = tap_any(("Not now", "Şimdi değil", "Add server", "Sunucu ekle"))
    if route in ("Not now", "Şimdi değil"):
        tap_any(("Add server", "Sunucu ekle"))
    edit(0, "http://10.0.2.2:8096")
    hide_ime_if_visible()
    tap_any(("Connect", "Bağlan"))
    tap_any(("Add user", "Kullanıcı ekle"))
    edit(0, USERNAME)
    hide_ime_if_visible()
    tap_any(("Login", "Giriş yap"))
    # The search input is reached only after actual authentication.
    tap_any(("Search movies and TV shows", "Film ve Dizileri ara", "Search", "Ara"), seconds=90)
    edit(0, "Long Movie")
    tap_any((TITLE,), seconds=90)
    tap_any(("Play", "Oynat", "Play the media", "Medyayı oynat"), seconds=90)

    def player_foreground():
        dump = adb("shell", "dumpsys", "activity", "activities").stdout
        return any("PlayerActivity" in line and PACKAGE in line and
                   ("mResumedActivity" in line or "topResumedActivity" in line)
                   for line in dump.splitlines())
    until(player_foreground, "actual Android player activity", 60)

    def playing():
        matches = [s for s in observer("/Sessions") if s.get("UserId") == uid
                   and (s.get("NowPlayingItem") or {}).get("Id") == item_id
                   and not (s.get("PlayState") or {}).get("IsPaused", True)]
        if len(matches) != 1:
            return None
        session = matches[0]
        ticks = (session.get("PlayState") or {}).get("PositionTicks", 0)
        return (session["Id"], ticks) if ticks > 0 else None

    first = until(playing, "Jellyfin actual playing session", 90)
    def advanced():
        session = playing()
        return session if session and session[0] == first[0] and session[1] >= first[1] + 30_000_000 else None
    last = until(advanced, "same server playback session advances at least three seconds", 90)
    assert player_foreground()
    print("PASS Android Jellyfin login, catalog search, actual player and advancing server session",
          (last[1] - first[1]) / 10_000_000, "seconds advanced", flush=True)
    def reached_resume_threshold():
        session = playing()
        return session if session and session[0] == first[0] and session[1] >= minimum_resume else None
    threshold = until(reached_resume_threshold, "actual session reaches configured server resume threshold", 180)
    # Stop through normal player navigation, never directly edit server progress.
    adb("shell", "input", "keyevent", "4")
    until(lambda: not player_foreground(), "exit actual player", 60)
    def saved():
        item = observer("/Items/" + item_id + "?userId=" + uid)
        position = (item.get("UserData") or {}).get("PlaybackPositionTicks", 0)
        return position if position >= minimum_resume - 20_000_000 and position > 0 else None
    # Jellyfin can apply a minimum resume threshold to short viewing; the fixture is 12 minutes.
    # Require actual saved progress, not a fabricated or manually written position.
    until(saved, "server persisted playback position", 90)
    print("PASS server persisted actual playback progress", flush=True)

if __name__ == "__main__":
    run()
