"""Actual TV APK, D-pad navigation, disposable Jellyfin; no real account or state injection."""
import os
from pathlib import Path
import re
import runpy
import time

assert os.environ.get("CI") == "true" and os.environ.get("ANDROID_SERIAL") == "emulator-5554"
tv = runpy.run_path(str(Path(__file__).with_name("tv-profile-smoke.py")), run_name="tv_helpers")
phone = runpy.run_path(str(Path(__file__).with_name("jellyfin-phone-smoke.py")), run_name="phone_helpers")
peer_type = runpy.run_path(str(Path(__file__).with_name("jellyfin-cross-device-smoke.py")),
                          run_name="peer_helpers")["Client"]
adb, tree, until, key, focus = (tv[k] for k in ("adb", "tree", "until", "key", "focus"))
PACKAGE = tv["PACKAGE"]
TITLE = phone["TITLE"]
USERNAME = phone["USERNAME"]

def own_label(root, labels):
    if root is None:
        return None
    return next((label for label in labels if any(n.get("package") == PACKAGE and
                label in (n.get("text"), n.get("content-desc")) for n in root.iter("node"))), None)

def select(labels, seconds=90):
    label = until(lambda: own_label(tree(), labels), "TV app-owned control " + repr(labels), seconds=seconds)
    focus(label)
    root = until(tree, "TV focused control before OK")
    assert any(n.get("package") == PACKAGE and n.get("focused") == "true" and
               any(label in (c.get("text"), c.get("content-desc")) for c in n.iter("node"))
               for n in root.iter("node")), "TV focus is not app-owned target"
    key(23)
    print("TV D-pad action:", label, flush=True)
    return label

def enter(labels, value):
    label = until(lambda: own_label(tree(), labels), "TV input label " + repr(labels), seconds=60)
    focus(label)
    root = until(tree, "TV input focus")
    assert any(n.get("package") == PACKAGE and n.get("focused") == "true" and
               any(label in (c.get("text"), c.get("content-desc")) for c in n.iter("node"))
               for n in root.iter("node"))
    # Setup fields deliberately require OK to open their keyboard. For the
    # search field, skip the OK if the keyboard is already open.
    state = tv["stable_ime_state"](tv["ime_state"])
    assert state is not None, "TV input keyboard state unknown"
    if not state:
        key(23)
    def editor():
        root = tree()
        if root is None:
            return None
        nodes = [n for n in root.iter("node") if n.get("package") == PACKAGE and
                 n.get("class") == "android.widget.EditText" and n.get("focused") == "true"
                 and n.get("enabled") == "true"]
        return nodes[0] if len(nodes) == 1 else None
    until(editor, "TV focused editable field")
    for char in value:
        adb("shell", "input", "text", "%s" if char == " " else char)
        time.sleep(0.2)
    def exact():
        root = tree()
        return root is not None and any(n.get("package") == PACKAGE and
            n.get("class") == "android.widget.EditText" and n.get("text") == value
            for n in root.iter("node"))
    until(exact, "TV exact synthetic input", seconds=30)
    state = tv["stable_ime_state"](tv["ime_state"])
    assert state is not None, "TV keyboard state unresolved"
    if state:
        key(4)
        until(lambda: tv["ime_state"]() is False and exact(), "TV keyboard closed, exact input retained", seconds=30)
    assert exact()

def player_view():
    root = tree()
    return root is not None and any(n.get("package") == PACKAGE and
        ("SurfaceView" in n.get("class", "") or "TextureView" in n.get("class", ""))
        for n in root.iter("node"))

def playing_media_session():
    # Android's own media-session service, not the app's stored checkpoint.
    dump = adb("shell", "dumpsys", "media_session").stdout
    blocks = re.split(r"(?m)^\s*Session #\d+:", dump)
    return any(PACKAGE in block and re.search(r"PlaybackState\s*\{[^}]*\bstate=3\b", block)
               for block in blocks if len(block) < 100000)

def run():
    observer = phone["api_observer"]()
    peer = peer_type(USERNAME, "erkvision-tv-runtime-peer-ci")
    item = peer.catalog()
    uid, item_id = peer.uid, item["Id"]
    runtime = item["RunTimeTicks"]
    target = 1_200_000_000
    assert runtime > 2 * target
    assert peer.state(item_id) == (0, False, False)
    peer.write(item_id, PlaybackPositionTicks=target, IsFavorite=True, Played=False)
    assert peer.state(item_id) == (target, True, False)

    adb("shell", "pm", "clear", PACKAGE)
    tv["launch_tv"]()
    select(("Jellyfin modunu aç",))
    select(("Continue", "Devam et"))
    route = select(("Not now", "Şimdi değil", "Add server", "Sunucu ekle"))
    if route in ("Not now", "Şimdi değil"):
        select(("Add server", "Sunucu ekle"))
    enter(("Server address", "Sunucu adresi"), "http://10.0.2.2:8096")
    select(("Connect", "Bağlan"))
    select(("Add user", "Kullanıcı ekle"))
    enter(("Username", "Kullanıcı adı"), USERNAME)
    select(("Login", "Giriş yap"))
    select(("Search", "Ara"))
    enter(("Search movies, shows, episodes…", "Filmleri, dizileri, bölümleri arayın…"), "Long Movie")
    select((TITLE,))
    select(("Resume", "Devam et", "Devam", "Sürdür"))
    def playing():
        rows = [s for s in observer("/Sessions") if s.get("UserId") == uid
            and (s.get("NowPlayingItem") or {}).get("Id") == item_id
            and not (s.get("PlayState") or {}).get("IsPaused", True)]
        if len(rows) != 1:
            return None
        row = rows[0]
        position = (row.get("PlayState") or {}).get("PositionTicks", 0)
        return (row["Id"], position) if position > 0 else None
    first = until(playing, "TV first reported server position", seconds=90)
    assert target - 50_000_000 <= first[1] <= target + 250_000_000, (first[1], target)
    # UI surface is useful evidence, but Android accessibility may omit it.
    # Require the app's actual active playback media session, independently of
    # the server, before claiming a TV playback scenario passed.
    until(playing_media_session, "TV application Android media session playing", seconds=45)
    print("TV player surface exposed to accessibility:", player_view(), flush=True)
    def advanced():
        now = playing()
        return now if now and now[0] == first[0] and now[1] >= first[1] + 30_000_000 else None
    last = until(advanced, "TV same-item playback advances", seconds=90)
    print("PASS TV receives peer checkpoint and actual playback advances",
          first[1] / 10_000_000, last[1] / 10_000_000, flush=True)
    # Back may hide controls first; require the actual selected film page with
    # the resume action before accepting exit. At most two ordinary Back keys.
    def movie():
        root = tree()
        return bool(own_label(root, (TITLE,)) and
                    own_label(root, ("Resume", "Devam et", "Devam", "Sürdür")))
    for _ in range(2):
        if movie() and not playing_media_session():
            break
        key(4)
        time.sleep(2)
    until(movie, "TV returned to selected movie", seconds=45)
    until(lambda: not any(s.get("Id") == first[0] and
            (s.get("NowPlayingItem") or {}).get("Id") == item_id for s in observer("/Sessions")),
          "server observes TV normal playback stop", seconds=60)
    until(lambda: peer.state(item_id)[0] >= first[1] + 10_000_000 and peer.state(item_id)[1:]==(True,False),
          "peer sees updated TV checkpoint and preserved favorite", seconds=60)
    print("PASS TV normal exit and independent peer reads updated checkpoint", flush=True)

if __name__ == "__main__":
    run()
