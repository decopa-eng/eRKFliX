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

def pixel_launcher_anr_close(root):
    if root is None or not any(n.get("package") == "android" and
            n.get("text") == "Pixel Launcher isn't responding" for n in root.iter("node")):
        return None
    buttons = [n for n in root.iter("node") if n.get("package") == "android"
               and n.get("text") == "Close app" and n.get("class") == "android.widget.Button"
               and n.get("enabled") == "true" and n.get("clickable") == "true"]
    return center(buttons[0].get("bounds", "")) if len(buttons) == 1 else None


def launch_jellyfin_household():
    # One recovery only for the exact external launcher ANR on this disposable
    # emulator. Never close the tested application or accept a system dialog as home.
    for attempt in (1, 2):
        result = adb("shell", "am", "start", "-W", "-n", phone["ACTIVITY"], timeout=45, check=False)
        print("Jellyfin launch", attempt, result.returncode, result.stdout.strip(), flush=True)
        if result.returncode != 0 or re.search(r"(?im)^\s*(?:Error|Exception):", result.stdout + result.stderr):
            raise AssertionError("Explicit activity start failed")
        deadline = time.monotonic() + 90
        while time.monotonic() < deadline:
            root = tree()
            if root is not None and any(n.get("package") == PACKAGE and n.get("text") == "Aile profilleri"
                    for n in root.iter("node")) and pixel_launcher_anr_close(root) is None:
                return
            close = pixel_launcher_anr_close(root)
            if attempt == 1 and close is not None:
                crash = adb("logcat", "-b", "crash", "-d", check=False).stdout
                if re.search(r"Process: " + re.escape(PACKAGE) + r"(?:,|\s|:)", crash):
                    raise AssertionError("Tested app crash recorded; refusing launcher recovery")
                # Only the explicitly identified Android-owned launcher ANR button.
                print("External Pixel Launcher ANR: one synthetic emulator recovery", flush=True)
                adb("shell", "input", "tap", str(close[0]), str(close[1]))
                time.sleep(2)
                break
            time.sleep(1)
        else:
            break
    phone["diagnose_timeout"]("Jellyfin own household after explicit launch")
    raise AssertionError("Jellyfin app did not reach its own household screen")


def immersive_education_ack(root):
    # Android's first immersive-mode education overlay, not an app dialog.
    if root is None:
        return None
    for package in ("com.android.systemui", "android"):
        nodes = [n for n in root.iter("node") if n.get("package") == package]
        if not any(n.get("text") == "Viewing full screen" for n in nodes):
            continue
        if not any(n.get("text") == "To exit, swipe down from the top of your screen" for n in nodes):
            continue
        buttons = [n for n in nodes if n.get("text") == "Got it"
                   and n.get("class") == "android.widget.Button"
                   and n.get("clickable") == "true" and n.get("enabled") == "true"]
        if len(buttons) == 1:
            return center(buttons[0].get("bounds", ""))
    return None


def verify_launcher_guard():
    import xml.etree.ElementTree as ET
    xml = """<hierarchy><node package="android" text="Pixel Launcher isn't responding"/>
    <node package="android" text="Close app" class="android.widget.Button" enabled="true" clickable="true" bounds="[10,10][100,100]"/></hierarchy>"""
    assert pixel_launcher_anr_close(ET.fromstring(xml)) == (55, 55)
    for changed in (xml.replace("Pixel Launcher", "eRKVISION"),
                    xml.replace('package="android"', 'package="other.app"'),
                    xml.replace('clickable="true"', 'clickable="false"')):
        assert pixel_launcher_anr_close(ET.fromstring(changed)) is None


def verify_immersive_guard():
    import xml.etree.ElementTree as ET
    xml = """<hierarchy><node package="com.android.systemui" text="Viewing full screen"/>
    <node package="com.android.systemui" text="To exit, swipe down from the top of your screen"/>
    <node package="com.android.systemui" text="Got it" class="android.widget.Button" clickable="true" enabled="true" bounds="[10,10][100,100]"/></hierarchy>"""
    assert immersive_education_ack(ET.fromstring(xml)) == (55, 55)
    for changed in (xml.replace("Viewing full screen", "Other message"),
                    xml.replace("To exit, swipe down from the top of your screen", "Other guidance"),
                    xml.replace("com.android.systemui", PACKAGE),
                    xml.replace('enabled="true"', 'enabled="false"')):
        assert immersive_education_ack(ET.fromstring(changed)) is None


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

def own_favorite_label(root, labels):
    if root is None:
        return False
    return any(n.get("package") == PACKAGE and
               n.get("text") in labels and center(n.get("bounds", "")) is not None
               for n in root.iter("node"))


EMPTY_FAVORITES = ("You have no favorites", "Hiç favoriniz yok")


def verify_live_favorite_changes(peer, item_id, baseline, membership=None):
    """No navigation, refresh gesture or app restart between peer write and UI assertion."""
    def state_matches(favorite):
        root = tree()
        if membership is not None:
            return membership(root, item_id, favorite)
        has_item = own_favorite_label(root, (TITLE,))
        empty = own_favorite_label(root, EMPTY_FAVORITES)
        return has_item and not empty if favorite else empty and not has_item

    assert peer.state(item_id)[1] == baseline
    until(lambda: state_matches(baseline), "initial app-owned favorites membership", 60)
    time.sleep(3)
    assert state_matches(baseline)
    for desired in (not baseline, baseline):
        position, _, played = peer.state(item_id)
        peer.write(item_id, IsFavorite=desired)
        until(lambda: peer.state(item_id) == (position, desired, played),
              "peer favorite-only update persisted without changing playback", 30)
        until(lambda: state_matches(desired), "visible favorites changes without user refresh", 45)
        print("PASS actual visible favorite membership follows authenticated peer:", desired, flush=True)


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
    launch_jellyfin_household()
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
    if os.environ.get("EXPECT_VISIBLE_USER_DATA_SYNC") == "1":
        peer_type = runpy.run_path(str(Path(__file__).with_name("jellyfin-cross-device-smoke.py")),
                                   run_name="peer_helpers")["Client"]
        live_peer = peer_type(USERNAME, "erkvision-phone-visible-favorites-peer-ci")
        assert live_peer.uid == uid and live_peer.catalog()["Id"] == item_id
        tap_any(("Favorites", "Favoriler"), seconds=90)
        verify_live_favorite_changes(live_peer, item_id, False)
        tap_any(("Home", "Ana Sayfa"), seconds=60)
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
    # Dismiss only the observed Android immersive education overlay, if present.
    # No global setting change, force-stop or direct server mutation.
    ack = immersive_education_ack(tree())
    if ack is not None:
        adb("shell", "input", "tap", str(ack[0]), str(ack[1]))
        until(lambda: immersive_education_ack(tree()) is None, "immersive education dismissed", 15)
        print("PASS Android immersive education acknowledged", flush=True)
    assert player_foreground()
    print("Reached resume threshold, actual position seconds:", threshold[1] / 10_000_000, flush=True)
    adb("shell", "input", "keyevent", "4")
    def returned_to_catalog():
        if player_foreground():
            return False
        root = tree()
        return root is not None and any(n.get("package") == PACKAGE and n.get("text") == TITLE
                                        for n in root.iter("node"))
    until(returned_to_catalog, "exit actual player and return to selected film", 60)
    def stopped():
        return not any(s.get("Id") == first[0] and
                       (s.get("NowPlayingItem") or {}).get("Id") == item_id
                       for s in observer("/Sessions"))
    until(stopped, "server observes playback stop", 60)
    def saved():
        item = observer("/Items/" + item_id + "?userId=" + uid)
        position = (item.get("UserData") or {}).get("PlaybackPositionTicks", 0)
        return position if position >= minimum_resume - 20_000_000 and position > 0 else None
    # Jellyfin can apply a minimum resume threshold to short viewing; the fixture is 12 minutes.
    # Require actual saved progress, not a fabricated or manually written position.
    until(saved, "server persisted playback position", 90)
    print("PASS server persisted actual playback progress", flush=True)

    # Independently authenticated synthetic peer; this is not an Android TV
    # client and does not simulate a remote-control command.
    peer_type = runpy.run_path(str(Path(__file__).with_name("jellyfin-cross-device-smoke.py")),
                               run_name="peer_helpers")["Client"]
    peer = peer_type(USERNAME, "erkvision-phone-runtime-peer-ci")
    assert peer.uid == uid
    assert peer.catalog()["Id"] == item_id
    saved_position = peer.state(item_id)[0]
    assert saved_position >= minimum_resume - 20_000_000
    print("PASS independent peer reads real phone playback checkpoint", flush=True)

    # Stop only the disposable Android app after normal playback stop. Apply
    # a later checkpoint through the peer's normal authenticated user-data API.
    # No direct client database writes and no fabricated app playback reports.
    adb("shell", "am", "force-stop", PACKAGE)
    remote_position = max(1_200_000_000, saved_position + 600_000_000)
    assert remote_position < runtime // 2
    _, favorite, played = peer.state(item_id)
    assert not played
    peer.write(item_id, PlaybackPositionTicks=remote_position, IsFavorite=favorite, Played=False)
    until(lambda: peer.state(item_id) == (remote_position, favorite, False),
          "independent peer checkpoint saved", 30)

    # Reuse the already configured account; no pm clear, token injection or
    # login helper. A normal fresh catalog request must see the new position.
    launch_jellyfin_household()
    tap_any(("Jellyfin modunu aç",))
    tap_any(("Search movies and TV shows", "Film ve Dizileri ara", "Search", "Ara"), seconds=90)
    edit(0, "Long Movie")
    tap_any((TITLE,), seconds=90)
    # PlayButton keeps the accessible icon description when its text changes
    # to remaining minutes for a resumed item.
    tap_any(("Play the media", "Medyayı oynat"), seconds=90)
    until(player_foreground, "actual player opened for peer checkpoint", 60)
    resumed = until(playing, "first reported playback after peer checkpoint", 90)
    # Inspect the first observed active session, not a later position reached
    # by waiting for playback from zero. Allow normal reporting latency.
    assert remote_position - 50_000_000 <= resumed[1] <= remote_position + 250_000_000, (
        "first observed position does not match peer checkpoint", resumed[1], remote_position)
    print("PASS Android phone resumes from independent peer checkpoint",
          remote_position / 10_000_000, "first observed", resumed[1] / 10_000_000, flush=True)
    adb("shell", "input", "keyevent", "4")
    until(returned_to_catalog, "return after peer resume", 60)
    until(lambda: not any(session.get("Id") == resumed[0] and
                         (session.get("NowPlayingItem") or {}).get("Id") == item_id
                         for session in observer("/Sessions")),
          "server observes peer-resume playback stop", 60)
    until(lambda: peer.state(item_id)[0] >= remote_position - 50_000_000,
          "peer observes phone's resumed checkpoint", 60)
    print("PASS resumed phone playback remains visible to independent peer", flush=True)


if __name__ == "__main__":
    verify_launcher_guard()
    verify_immersive_guard()
    run()
