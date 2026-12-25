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

SEARCH_LABELS = ("Search", "Ara")


def catalog_drawer_state(root):
    # MainScreenLayout exposes labels only when the navigation drawer expands.
    # Never issue a Back key on an unidentified screen or an open drawer.
    if own_label(root, SEARCH_LABELS):
        return "open"
    # Home rows are lazy and may restore focus below Suggestions after Back.
    # Exact run 51717931337 showed the source-defined latest_library row
    # "Latest Movies" and several known fixture cards, but no Suggestions.
    # Require a genuine app-owned home row and known item; never a title alone.
    if not own_label(root, ("Suggestions", "Öneriler", "Latest Movies")):
        return None
    if any(n.get("package")==PACKAGE and n.get("resource-id","") in
           ("ce_favorites_screen", PACKAGE+":id/ce_favorites_screen") for n in root.iter("node")):
        return None
    if not own_label(root, (TITLE, "Resume Show", "Short Movie (2021)", "Hevc Movie (2023)",
                            "One Episode Show", "Tracks Movie (2022)", "Test Show",
                            "Broken Movie (2017)", "Plain Movie (2020)",
                            "A Movie With A Really Long Title That Goes On And On To Test How Rows And Pages Wrap It (2019)")):
        return None
    if any(n.get("package") == PACKAGE and n.get("class") == "android.widget.EditText"
           for n in root.iter("node")):
        return None
    return "closed-home"


def open_search():
    state = until(lambda: catalog_drawer_state(tree()), "actual TV catalog home or expanded drawer", seconds=90)
    print("PASS actual authenticated TV catalog visible", flush=True)
    if state == "closed-home":
        # MainScreenLayout BackHandler: Home + closed drawer -> open drawer
        # and focus Home. Exactly one normal remote Back; never a second blind
        # Back, which could finish the activity.
        key(4)
        until(lambda: catalog_drawer_state(tree()) == "open", "TV drawer expanded by ordinary Back", seconds=30)
    select(SEARCH_LABELS)


def tv_favorite_membership(root, item_id, favorite):
    """Exact app-owned favorites card identity, not a row header or drawer label."""
    if root is None:
        return False
    nodes = [n for n in root.iter("node") if n.get("package") == PACKAGE
             and phone["center"](n.get("bounds", "")) is not None]
    def tagged(tag):
        return any(n.get("resource-id", "") in (tag, PACKAGE + ":id/" + tag)
                   for n in nodes)
    # Android/Jellyfin IDs can use either compact or canonical UUID notation.
    import uuid
    canonical = str(uuid.UUID(item_id))
    compact = canonical.replace("-", "")
    item = tagged("ce_favorites_card_" + canonical) or tagged("ce_favorites_card_" + compact)
    empty = tagged("ce_favorites_empty")
    if not tagged("ce_favorites_screen"):
        return False
    return item and not empty if favorite else empty and not item


def verify_tv_favorite_membership_parser():
    import xml.etree.ElementTree as ET
    uid = "0123456789abcdef0123456789abcdef"
    root = ET.Element("hierarchy")
    def add(tag, package=PACKAGE):
        return ET.SubElement(root, "node", {"package": package, "resource-id": tag,
                                             "bounds": "[100,100][300,300]"})
    add("ce_favorites_screen")
    add("ce_favorites_card_" + uid, "other.app")
    add("Movies")
    assert not tv_favorite_membership(root, uid, True)
    empty = add("ce_favorites_empty")
    assert tv_favorite_membership(root, uid, False)
    root.remove(empty)
    add("ce_favorites_card_01234567-89ab-cdef-0123-456789abcdef")
    assert tv_favorite_membership(root, uid, True)
    assert not tv_favorite_membership(root, uid, False)


def verify_drawer_guard():
    import xml.etree.ElementTree as ET
    def make(*labels):
        return ET.fromstring("<hierarchy>" + "".join(
            f'<node package="{PACKAGE}" text="{label}"/>' for label in labels
        ) + "</hierarchy>")
    assert catalog_drawer_state(make("Suggestions", TITLE)) == "closed-home"
    assert catalog_drawer_state(make("Suggestions", TITLE, "Search")) == "open"
    assert catalog_drawer_state(make("Suggestions", "One Episode Show", "Tracks Movie (2022)", "Test Show")) == "closed-home"
    assert catalog_drawer_state(make("Öneriler", "One Episode Show")) == "closed-home"
    assert catalog_drawer_state(make("Suggestions", "Unknown movie")) is None
    assert catalog_drawer_state(make("Latest Movies", "Hevc Movie (2023)", "Plain Movie (2020)")) == "closed-home"
    assert catalog_drawer_state(make("Latest Movies")) is None
    assert catalog_drawer_state(make("Latest Movies", "Unknown movie")) is None
    root = make("Latest Movies", "Hevc Movie (2023)")
    root[0].set("package","other.app")
    assert catalog_drawer_state(root) is None
    root = make("Latest Movies", "Hevc Movie (2023)")
    ET.SubElement(root,"node",{"package":PACKAGE,"resource-id":"ce_favorites_screen"})
    assert catalog_drawer_state(root) is None
    assert catalog_drawer_state(make("One Episode Show")) is None
    root = make("Suggestions", "One Episode Show")
    root[1].set("package", "other.app")
    assert catalog_drawer_state(root) is None
    assert catalog_drawer_state(make("Suggestions")) is None
    assert catalog_drawer_state(make(TITLE)) is None
    assert catalog_drawer_state(None) is None
    root = make("Suggestions", TITLE)
    for node in root.iter("node"):
        node.set("package", "other.app")
    assert catalog_drawer_state(root) is None
    root = make("Suggestions", TITLE)
    ET.SubElement(root, "node", {"package": PACKAGE, "class": "android.widget.EditText"})
    assert catalog_drawer_state(root) is None


def player_view():
    root = tree()
    return root is not None and any(n.get("package") == PACKAGE and
        ("SurfaceView" in n.get("class", "") or "TextureView" in n.get("class", ""))
        for n in root.iter("node"))

def has_playing_owned_session(dump):
    # Android session dumps can use record headers rather than "Session #N:".
    # Associate state with the exact package field in the same record.
    owner = None
    owner_indent = None
    for line in dump.splitlines():
        package = re.fullmatch(r"(\s*)package\s*=\s*([A-Za-z0-9_.]+)\s*", line)
        if package:
            owner, owner_indent = package.group(2), len(package.group(1))
            continue
        if not line.strip():
            continue
        indent = len(line) - len(line.lstrip())
        if owner_indent is not None and indent < owner_indent:
            owner, owner_indent = None, None
        if owner == PACKAGE and re.search(r"\bPlaybackState\s*\{[^}]*\bstate=(?:3|PLAYING\(3\))(?=\s*[,}])", line):
            return True
    return False


def verify_media_session_parser():
    def record(package, state):
        return f"  SessionRecord\n    package={package}\n    state=PlaybackState {{state={state}, position=42}}\n"
    assert has_playing_owned_session(record(PACKAGE, 3))
    # Observed in the actual Android 35 TV artifact, not just a guessed format.
    assert has_playing_owned_session(record(PACKAGE, "PLAYING(3)"))
    assert not has_playing_owned_session(record(PACKAGE, "PAUSED(2)"))
    assert not has_playing_owned_session(record(PACKAGE, "PLAYING(30)"))
    assert not has_playing_owned_session(record(PACKAGE + ".other", "PLAYING(3)"))
    assert not has_playing_owned_session(record(PACKAGE, "PAUSED(2)") + record("other.app", "PLAYING(3)"))
    assert not has_playing_owned_session(record(PACKAGE, 2))
    assert not has_playing_owned_session(record(PACKAGE + ".other", 3))
    assert not has_playing_owned_session(record(PACKAGE, 2) + record("other.app", 3))
    assert not has_playing_owned_session(record("other.app", 3) + record(PACKAGE, 2))
    assert not has_playing_owned_session("  package=" + PACKAGE + "\nOther section\n  state=PlaybackState {state=3}")
    assert not has_playing_owned_session("unrelated " + PACKAGE + " PlaybackState {state=3}")


def playing_media_session():
    # Preserve the raw independent system evidence on this disposable device.
    dump = adb("shell", "dumpsys", "media_session").stdout
    evidence = Path("evidence")
    evidence.mkdir(exist_ok=True)
    first = evidence / "media-session-first.txt"
    if not first.exists():
        first.write_text(dump)
    (evidence / "media-session-last.txt").write_text(dump)
    return has_playing_owned_session(dump)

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
    if os.environ.get("EXPECT_VISIBLE_USER_DATA_SYNC") == "1":
        drawer = until(lambda: catalog_drawer_state(tree()), "actual TV catalog home or drawer", seconds=90)
        if drawer == "closed-home":
            key(4)
            until(lambda: catalog_drawer_state(tree()) == "open", "TV drawer expanded", seconds=30)
        select(("Favorites", "Favoriler"))
        # The TV APK has the same package and the shared account-specific loader.
        # While checking membership, do not send any remote input.
        # Older APKs retain the title-based gate; the corrected candidate
        # exposes exact Compose test tags as accessibility resource IDs.
        if os.environ.get("EXPECT_TV_FAVORITE_CARD_TAGS") == "1":
            phone["verify_live_favorite_changes"](peer, item_id, True, membership=tv_favorite_membership)
        else:
            phone["verify_live_favorite_changes"](peer, item_id, True)
        key(4)  # The actual CE MainScreen returns other destinations to Home.
        until(lambda: catalog_drawer_state(tree()), "TV returns to authenticated home", seconds=90)
    open_search()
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
    print("PASS TV first server position matches peer checkpoint:", first[1] / 10_000_000, flush=True)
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
    verify_drawer_guard()
    verify_tv_favorite_membership_parser()
    verify_media_session_parser()
    run()
