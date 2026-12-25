"""Fresh-install household profile smoke test on a disposable Android emulator."""
import json
import os
from pathlib import Path
import re
import subprocess
import time
import unittest
import xml.etree.ElementTree as ET

PACKAGE = "com.decopa.erkvision.debug"
ACTIVITY = PACKAGE + "/dev.jdtech.jellyfin.MainActivity"
SNAPSHOT = "no_backup/household/profiles.json"
NAMES = ("SmokeOne", "SmokeTwo", "SmokeThree", "SmokeFour")


def adb(*args, timeout=25, check=True):
    p = subprocess.run(
        ["adb", *args], text=True, stdout=subprocess.PIPE,
        stderr=subprocess.PIPE, timeout=timeout, check=False,
    )
    if check and p.returncode != 0:
        raise RuntimeError(f"adb {args[0]} failed: {p.stderr[:300]}")
    return p


def until(predicate, description, seconds=60):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        result = predicate()
        if result:
            return result
        time.sleep(1)
    diagnose_timeout(description)
    raise AssertionError("Timed out: " + description)


def center(bounds):
    match = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
    if not match:
        return None
    x1, y1, x2, y2 = map(int, match.groups())
    if x2 <= x1 or y2 <= y1:
        return None
    return (x1 + x2) // 2, (y1 + y2) // 2


def find_target(root, label):
    parents = {child: parent for parent in root.iter() for child in parent}
    matches = [n for n in root.iter("node") if
               label in (n.get("text"), n.get("content-desc"))]
    for node in matches:
        current = node
        while current is not None:
            # A disabled control must never be treated as an enabled ancestor action.
            if current.get("enabled") == "false":
                break
            if current.get("clickable") == "true" and current.get("enabled") == "true":
                pos = center(current.get("bounds", ""))
                if pos:
                    return pos
            current = parents.get(current)
    return None


def tree():
    try:
        adb("shell", "uiautomator", "dump", "/sdcard/erkvision-smoke.xml")
        raw = adb("exec-out", "cat", "/sdcard/erkvision-smoke.xml").stdout
        return ET.fromstring(raw)
    except (ET.ParseError, RuntimeError, subprocess.TimeoutExpired):
        return None


def diagnose_timeout(description):
    # Never change app state or count a timeout as success. Synthetic CI only.
    print("Timeout diagnostic:", description, flush=True)
    try:
        root = tree()
        if root is not None:
            for node in root.iter("node"):
                if node.get("text") or node.get("content-desc") or node.get("focused") == "true":
                    print({k: node.get(k) for k in
                           ("text", "content-desc", "class", "focused", "enabled", "bounds")}, flush=True)
        print(adb("shell", "dumpsys", "activity", "activities", check=False).stdout[-12000:], flush=True)
        print(adb("logcat", "-b", "crash", "-d", "-t", "100", check=False).stdout, flush=True)
    except Exception as error:
        print("Diagnostic collection failed:", type(error).__name__, flush=True)


def visible(label):
    root = tree()
    return root is not None and any(
        label in (n.get("text"), n.get("content-desc")) for n in root.iter("node")
    )


def own_visible_text(root, label):
    return root is not None and any(
        n.get("package") == PACKAGE and n.get("text") == label
        and center(n.get("bounds", "")) is not None for n in root.iter("node")
    )


def reveal_household_text(label, description):
    # The expanded household library can exceed the viewport (including the
    # optional voice search action). Inspect actual app-owned text after each
    # bounded scroll, never accept persisted state alone as a visible label.
    for direction in ("down", "up"):
        for _ in range(5):
            root = tree()
            if own_visible_text(root, label):
                return
            if root is None or not own_visible_text(root, "Video kayıtlarını gizle") and not any(
                n.get("package") == PACKAGE and n.get("scrollable") == "true" for n in root.iter("node")
            ):
                break
            start, end = ("1510", "530") if direction == "down" else ("530", "1510")
            adb("shell", "input", "swipe", "540", start, "540", end, "400")
            time.sleep(0.6)
    until(lambda: own_visible_text(tree(), label), description, seconds=15)


def tap(label, scroll=True):
    # The test emulator is configured at 1080x1920/240 dpi in CI.
    def locate():
        root = tree()
        return find_target(root, label) if root is not None else None

    for direction in (["down"] * 4 + ["up"] * 5 if scroll else []):
        pos = locate()
        if pos:
            adb("shell", "input", "tap", str(pos[0]), str(pos[1]))
            return
        start, end = ("1510", "530") if direction == "down" else ("530", "1510")
        adb("shell", "input", "swipe", "540", start, "540", end, "400")
        time.sleep(0.6)
    pos = until(locate, "clickable " + label, seconds=40)
    adb("shell", "input", "tap", str(pos[0]), str(pos[1]))


def enter_profile_name(name):
    def locate():
        root = tree()
        if root is None:
            return None
        fields = [n for n in root.iter("node") if
                  n.get("class") == "android.widget.EditText" and
                  n.get("enabled") == "true"]
        if len(fields) == 1:
            return center(fields[0].get("bounds", ""))
        return find_target(root, "Profil adı")

    pos = until(locate, "editable profile name", seconds=40)
    adb("shell", "input", "tap", str(pos[0]), str(pos[1]))
    adb("shell", "input", "text", name)
    # Do not press Back blindly: it could exit the activity if no IME is shown.
    ime = adb("shell", "dumpsys", "input_method").stdout
    if re.search(r"(?:mInputShown|mIsInputViewShown)=true", ime):
        adb("shell", "input", "keyevent", "4")


def snapshot():
    p = adb("shell", "run-as", PACKAGE, "cat", SNAPSHOT, check=False)
    if p.returncode:
        return None
    return json.loads(p.stdout)


def names(state):
    return {p["name"] for p in state.get("profiles", [])}


def expect_state(predicate, description):
    def read():
        state = snapshot()
        return state if state is not None and predicate(state) else None
    return until(read, description)


def launch():
    adb("shell", "am", "start", "-W", "-n", ACTIVITY, timeout=45)
    until(lambda: visible("Aile profilleri"), "household home", seconds=90)


def run():
    # Only a clean, dedicated CI emulator; never point this at a personal phone.
    adb("shell", "pm", "clear", PACKAGE)
    launch()
    expected = set()
    for name in NAMES:
        enter_profile_name(name)
        tap("Profil ekle")
        expected.add(name)
        expect_state(lambda s: names(s) == expected, "persist " + name)
        print("PASS create " + name, flush=True)
    before = snapshot()
    assert before and len(before["profiles"]) == 4
    assert len({p["id"] for p in before["profiles"]}) == 4
    adb("shell", "am", "force-stop", PACKAGE)
    launch()
    after = expect_state(lambda s: names(s) == set(NAMES), "restart persistence")
    assert after == before
    print("PASS four profiles persist across force-stop/restart", flush=True)

    tap("SmokeTwo")
    selected = expect_state(lambda s: any(
        p["id"] == s.get("activeId") and p["name"] == "SmokeTwo"
        for p in s["profiles"]), "select second profile")
    second_id = selected["activeId"]
    print("PASS select independent profile", flush=True)

    tap("Profili sil")
    # The dialog title is non-clickable; find_target selects the clickable action.
    tap("Profili sil", scroll=False)
    final = expect_state(lambda s: names(s) == set(NAMES) - {"SmokeTwo"}, "confirmed deletion")
    assert second_id not in {p["id"] for p in final["profiles"]}
    assert final["activeId"] in {p["id"] for p in final["profiles"]}
    print("PASS confirmed deletion preserves other three profiles", flush=True)
    adb("shell", "am", "force-stop", PACKAGE)
    launch()
    assert expect_state(lambda s: names(s) == set(NAMES) - {"SmokeTwo"}, "deleted profile remains deleted") == final
    print("PASS final state persists", flush=True)
    if os.environ.get("EXPECT_LOCAL_VIDEO") == "1":
        run_local_video(Path(os.environ["SMOKE_VIDEO"]))
    else:
        print("NOT APPLICABLE: local video not present in source revision", flush=True)
    if os.environ.get("EXPECT_HOUSEHOLD_BACKUP") == "1":
        # The complete flow has real viewing records from the preceding playback.
        assert snapshot().get("viewing"), "Expected viewing metadata before full backup"
        run_household_backup()
    # Independent profile-only backup remains available if the full flow fails.



def local_record(profile_id):
    state = snapshot()
    if state is None:
        return None
    records = [v for v in state.get("viewing", [])
               if v["profileId"] == profile_id and v["media"]["provider"] == "local-document"]
    if len(records) > 1:
        raise AssertionError("Unexpected duplicate local video records")
    return records[0] if records else None


def document_downloads_root(root):
    """Resolve only the visible system DocumentsUI Downloads drawer row.

    Some Android builds expose a ListView row without a clickable ancestor in
    the accessibility dump; use its exact enabled label's bounds only within
    the same package's visible roots drawer. Never fall back to coordinates.
    """
    if root is None:
        return None
    packages = ("com.android.documentsui", "com.google.android.documentsui")
    for package in packages:
        if not any(n.get("package") == package and n.get("text") == "Open from"
                   and center(n.get("bounds", "")) for n in root.iter("node")):
            continue
        for drawer in root.iter("node"):
            if (drawer.get("package") != package or drawer.get("class") != "android.widget.ListView"
                    or drawer.get("enabled") != "true" or center(drawer.get("bounds", "")) is None):
                continue
            matches = [n for n in drawer.iter("node")
                       if n.get("package") == package and n.get("text") == "Downloads"
                       and n.get("enabled") == "true" and center(n.get("bounds", ""))]
            if len(matches) == 1:
                return center(matches[0].get("bounds", ""))
    return None


def choose_video(filename):
    tap("Video dosyası aç")
    # Android DocumentsUI may open Recent or remember Downloads.
    def picker_visible():
        root = tree()
        return root is not None and any(
            "documentsui" in (n.get("package") or "").lower() for n in root.iter("node")
        )

    until(picker_visible, "Android document picker", seconds=45)
    if not visible(filename):
        root = tree()
        if document_downloads_root(root) is None:
            tap("Show roots", scroll=False)
        pos = until(lambda: document_downloads_root(tree()), "exact DocumentsUI Downloads root", seconds=30)
        adb("shell", "input", "tap", str(pos[0]), str(pos[1]))
    tap(filename, scroll=False)
    until(lambda: visible("Kapat ve konumu kaydet"), "local playback view", seconds=45)


def run_local_video(path):
    assert path.is_file()
    filename = "erkvision-smoke-fixture.mp4"
    remote = "/sdcard/Download/" + filename
    adb("shell", "mkdir", "-p", "/sdcard/Download")
    adb("push", str(path), remote, timeout=60)
    # The Downloads document provider can enumerate the file without a media permission grant.
    adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
        "-d", "file://" + remote, check=False)
    original = snapshot()
    profile_id = original["activeId"]
    assert local_record(profile_id) is None
    choose_video(filename)
    advanced = os.environ.get("EXPECT_FIRST_FRAME_AND_FAVORITES") == "1"
    diagnostics = os.environ.get("EXPECT_AUDIO_DIAGNOSTICS") == "1"
    if advanced:
        until(lambda: visible("İlk görüntü alındı · Video boyutu: 640 × 360"),
              "real player first-frame event and fixture video size", seconds=35)
        print("PASS reported first rendered frame and 640x360 video size", flush=True)
    first = until(lambda: (r if (r := local_record(profile_id)) and
                           r.get("positionMs", 0) >= 3000 else None),
                  "first advancing playback checkpoint", seconds=55)
    if advanced:
        tap("Favorilere ekle", scroll=False)
        favored = until(lambda: (r if (r := local_record(profile_id)) and
                                  r.get("favorite") is True else None),
                        "favorite persisted", seconds=15)
        assert favored["media"] == first["media"]
        assert favored["positionMs"] >= first["positionMs"]
        print("PASS profile favorite preserves checkpoint", flush=True)
    if diagnostics:
        tap("Ses tanılamasını aç", scroll=False)
        until(lambda: visible("Ses tanılamasını kapat"), "audio diagnostics opened")
        root = until(tree, "audio diagnostics hierarchy")
        labels = [n.get("text", "") for n in root.iter("node")]
        assert any("Seçili ses parçası:" in label for label in labels)
        assert any("AVR bitstream kanıtı değildir" in label for label in labels)
        tap("Ses tanılamasını kapat", scroll=False)
        print("PASS audio diagnostics distinguishes track and unverified output", flush=True)
    tap("Kapat ve konumu kaydet", scroll=False)
    until(lambda: visible("Aile profilleri"), "return from local playback")
    saved = local_record(profile_id)
    assert saved and saved["positionMs"] >= first["positionMs"]
    assert saved["positionMs"] < int(os.environ.get("SMOKE_VIDEO_DURATION_MS", "60000"))
    assert re.fullmatch(r"[0-9a-f]{64}", saved["media"]["item"])
    print("PASS local video playback checkpoint persisted for selected profile", flush=True)

    choose_video(filename)
    if advanced:
        until(lambda: visible("Favorilerden çıkar"), "persisted favorite after reopen")
    def changed_checkpoint():
        r = local_record(profile_id)
        if not r or r == saved:
            return None
        assert r["media"] == saved["media"]
        assert r.get("positionMs", 0) > saved["positionMs"] + 1000, "resume did not advance from saved position"
        return r
    resumed = until(changed_checkpoint, "resume advances from previous checkpoint", seconds=45)
    if advanced:
        tap("Favorilerden çıkar", scroll=False)
        unfavored = until(lambda: (r if (r := local_record(profile_id)) and
                                    not r.get("favorite", False) else None),
                          "favorite removal persisted", seconds=15)
        assert unfavored["media"] == saved["media"]
        assert unfavored["positionMs"] >= resumed["positionMs"]
        print("PASS favorite removal preserves resumed checkpoint", flush=True)
    tap("Kapat ve konumu kaydet", scroll=False)
    until(lambda: visible("Aile profilleri"), "return from resumed playback")
    final = snapshot()
    assert all(v["profileId"] == profile_id for v in final.get("viewing", []))
    print("PASS local video resume and profile-scoped history", flush=True)
    if os.environ.get("EXPECT_VIEWING_RECORDS") == "1":
        tap("Video kayıtlarını göster")
        assert local_record(profile_id).get("displayTitle") == filename
        reveal_household_text(filename, "document display name in viewing records")
        print("PASS viewing records display selected document name", flush=True)
        tap("Video kayıtlarını gizle")
    if os.environ.get("EXPECT_REOPEN_ACCESS") == "1":
        run_reopen_access(profile_id, filename)



def run_reopen_access(profile_id, filename):
    choose_video(filename)
    until(lambda: visible("İlk görüntü alındı · Video boyutu: 640 × 360"),
          "frame before explicit persistent access", seconds=35)
    assert not local_record(profile_id).get("reopenAllowed", False)
    tap("Bu videonun erişimini hatırla", scroll=False)
    opted = until(lambda: (r if (r := local_record(profile_id)) and
                              r.get("reopenAllowed") is True else None),
                  "explicit profile opt-in persisted", seconds=20)
    until(lambda: visible("Bu profil için yeniden oynatma erişimi kaydedildi."),
          "access confirmation")
    tap("Kapat ve konumu kaydet", scroll=False)
    until(lambda: visible("Aile profilleri"), "return from access opt-in")
    before = local_record(profile_id)
    assert before["media"] == opted["media"]
    assert before["reopenAllowed"] is True

    # Actual process restart: the grant must be recoverable without a new picker selection.
    adb("shell", "am", "force-stop", PACKAGE)
    launch()
    tap("Video kayıtlarını göster")
    assert local_record(profile_id).get("displayTitle") == filename
    reveal_household_text(filename, "stored document title")
    tap("Yeniden oynat")
    until(lambda: visible("Kapat ve konumu kaydet"), "direct reopen without document picker")
    until(lambda: visible("İlk görüntü alındı · Video boyutu: 640 × 360"),
          "direct reopen rendered frame", seconds=35)

    def advanced():
        r = local_record(profile_id)
        if r and r.get("positionMs", 0) > before["positionMs"] + 1000:
            assert r["media"] == before["media"]
            assert r["reopenAllowed"] is True
            return r
        return None

    until(advanced, "direct reopen advances from saved checkpoint", seconds=45)
    tap("Kapat ve konumu kaydet", scroll=False)
    until(lambda: visible("Aile profilleri"), "return from direct reopen")
    print("PASS direct video reopen after process restart and resume", flush=True)

    tap("Video kayıtlarını göster")
    tap("Erişimi unut")
    forgotten = until(lambda: (r if (r := local_record(profile_id)) and
                                   not r.get("reopenAllowed", False) else None),
                      "reopen access flag cleared", seconds=20)
    assert forgotten["media"] == before["media"]
    assert forgotten.get("displayTitle") == filename
    assert not visible("Yeniden oynat")
    adb("shell", "am", "force-stop", PACKAGE)
    launch()
    tap("Video kayıtlarını göster")
    reveal_household_text(filename, "history survives forgetting access")
    assert not visible("Yeniden oynat")
    assert local_record(profile_id) == forgotten
    print("PASS forget access persists and history remains", flush=True)



def fresh_two_profiles():
    assert os.environ.get("CI") == "true" and os.environ.get("ANDROID_SERIAL", "").startswith("emulator-")
    adb("shell", "pm", "clear", PACKAGE)
    launch()
    expected = set()
    for name in NAMES[:2]:
        enter_profile_name(name)
        tap("Profil ekle")
        expected.add(name)
        expect_state(lambda s: names(s) == expected, "independent case profile " + name)
    return snapshot()


def track_label(root, kind, selected):
    if root is None:
        return None
    # Audio/text ordinals are scoped to their own group. Only fixture MIME labels match.
    for node in root.iter("node"):
        label = node.get("text", "")
        active = label.startswith("Seçili: ")
        plain = label.removeprefix("Seçili: ")
        if active != selected or not re.match(r"^\d+ · ", plain):
            continue
        if kind == "audio" and "audio/" in plain:
            return label
        if kind == "subtitle" and ("application/" in plain or "text/" in plain):
            return label
    return None


def presentation_selected(root, label):
    if os.environ.get("EXPECT_PRESENTATION_SUMMARY") == "1":
        prefix = "Seçili görüntü oranı: " if label in (
            "Oranı koru", "Yakınlaştır (kenarları kırp)", "Ekranı doldur (oranı değiştir)"
        ) else "Seçili altyazı boyutu: "
        return label if any(n.get("text") == prefix + label for n in root.iter("node")) else None
    # Require a disabled node on the label's own path, not merely absence of a tap target.
    parents = {child: parent for parent in root.iter() for child in parent}
    for node in root.iter("node"):
        if node.get("text") != label:
            continue
        current = node
        while current is not None and current.tag == "node":
            if current.get("enabled") == "false":
                return label
            if current.get("clickable") == "true" or current.get("scrollable") == "true":
                break
            current = parents.get(current)
    return None


def dialog_find(label_fn):
    # Scroll inside the actual dialog viewport; never tap arbitrary fallback coordinates.
    for direction in (1, -1):
        for _ in range(6):
            root = until(tree, "track dialog hierarchy")
            label = label_fn(root)
            if label:
                return label
            areas = [n for n in root.iter("node") if n.get("scrollable") == "true"]
            for area in areas:
                match = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", area.get("bounds", ""))
                if not match:
                    continue
                x1, y1, x2, y2 = map(int, match.groups())
                if y2 - y1 < 80:
                    continue
                x = (x1 + x2) // 2
                upper, lower = y1 + (y2 - y1) // 5, y2 - (y2 - y1) // 5
                start, end = (lower, upper) if direction == 1 else (upper, lower)
                adb("shell", "input", "swipe", str(x), str(start), str(x), str(end), "400")
                break
            else:
                break
    diagnose_timeout("track dialog target")
    raise AssertionError("Track dialog target not found")


def dialog_tap(label_fn):
    label = dialog_find(label_fn)
    tap(label, scroll=False)
    return label


def prepare_track_fixture():
    fresh_two_profiles()
    path = Path(os.environ["SMOKE_TRACK_VIDEO"])
    assert path.is_file()
    filename = "erkvision-track-fixture.mp4"
    remote = "/sdcard/Download/" + filename
    adb("shell", "mkdir", "-p", "/sdcard/Download")
    adb("push", str(path), remote, timeout=60)
    adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
        "-d", "file://" + remote, check=False)
    return filename


def open_track_fixture(filename):
    choose_video(filename)
    until(lambda: visible("İlk görüntü alındı · Video boyutu: 640 × 360"),
          "track fixture first frame", seconds=35)


def run_tracks_only():
    open_track_fixture(prepare_track_fixture())
    tap("Ses ve altyazı seçimi", scroll=False)
    until(lambda: visible("Ses parçaları"), "native track dialog")
    if os.environ.get("EXPECT_TURKISH_SUBTITLE_PREFERENCE") == "1":
        def selected_turkish(root):
            label = track_label(root, "subtitle", True)
            if label and any(part.strip().lower() in ("tr", "tur") for part in label.split(" · ")[1:]):
                return label
            return None
        dialog_find(selected_turkish)
        print("PASS automatic Turkish tagged subtitle preferred over default English track", flush=True)
    old = dialog_find(lambda root: track_label(root, "audio", True))
    alternate = dialog_tap(lambda root: track_label(root, "audio", False))
    assert old.removeprefix("Seçili: ") != alternate
    until(lambda: visible("Seçili: " + alternate), "actual alternative audio selected")
    print("PASS native alternate audio track selected", flush=True)
    if os.environ.get("EXPECT_TURKISH_AUDIO_SHORTCUT") == "1":
        def language_track(root, selected, turkish):
            for node in root.iter("node"):
                label = node.get("text", "")
                if label.startswith("Seçili: ") != selected:
                    continue
                plain = label.removeprefix("Seçili: ")
                if not re.match(r"^\d+ · ", plain) or "audio/" not in plain:
                    continue
                parts = plain.split(" · ")
                tag = parts[1].strip().lower().split("-")[0]
                if tag in (("tr", "tur") if turkish else ("en", "eng")):
                    return label
            return None
        if not language_track(tree(), True, False):
            english = dialog_tap(lambda root: language_track(root, False, False))
            dialog_find(lambda root: language_track(root, True, False))
        dialog_tap(lambda root: "Türkçe ses seç" if find_target(root, "Türkçe ses seç") else None)
        dialog_find(lambda root: language_track(root, True, True))
        print("PASS Turkish audio shortcut selected actual tagged track after English", flush=True)

    # Ensure an embedded text track becomes selected even when automatic policy chose one.
    dialog_tap(lambda root: "Altyazıyı kapat" if find_target(root, "Altyazıyı kapat") else None)
    subtitle = dialog_tap(lambda root: track_label(root, "subtitle", False))
    until(lambda: visible("Seçili: " + subtitle), "actual embedded subtitle selected")
    print("PASS native embedded subtitle selected", flush=True)
    dialog_tap(lambda root: "Altyazıyı kapat" if find_target(root, "Altyazıyı kapat") else None)
    dialog_find(lambda root: subtitle if find_target(root, subtitle) else None)
    assert not visible("Seçili: " + subtitle)
    print("PASS embedded subtitle disabled", flush=True)
    if os.environ.get("EXPECT_LOCAL_SUBTITLE_TIMING") == "1":
        def delay_label(value):
            label = f"Altyazı gecikmesi: {value} ms"
            return lambda root: label if any(n.get("text") == label for n in root.iter("node")) else None
        dialog_find(delay_label(0))
        for action, value in (("250 ms geciktir", 250), ("250 ms erkene al", 0),
                              ("250 ms erkene al", -250), ("Gecikmeyi sıfırla", 0)):
            dialog_tap(lambda root: action if find_target(root, action) else None)
            dialog_find(delay_label(value))
        print("PASS manual subtitle delay controls report signed steps and reset", flush=True)
    tap("Tamam", scroll=False)
    tap("Kapat ve konumu kaydet", scroll=False)
    until(lambda: visible("Aile profilleri"), "return after track selection")


def home_cinema_display_label(root, kind):
    """Match app-owned, valid reported values; never confuse source dimensions or unknown with a mode."""
    for node in root.iter("node"):
        if node.get("package") != PACKAGE or center(node.get("bounds", "")) is None:
            continue
        label = node.get("text", "")
        if kind == "mode":
            match = re.fullmatch(r"(?:Android tarafından bildirilen ekran modu|Android-reported display mode|Reported display mode): ([1-9][0-9]*) × ([1-9][0-9]*) · ([0-9]+(?:\.[0-9]+)?) Hz", label)
            if match and float(match.group(3)) > 0:
                return label
        elif kind == "hdr":
            prefix = next((p for p in ("Bildirilen ekran HDR türleri: ", "Advertised display HDR types: ", "Reported HDR capabilities: ") if label.startswith(p)), None)
            if prefix is not None:
                values = label[len(prefix):].split(", ")
                if values in (["Bildirilmedi"], ["None reported"], ["No HDR capability reported"]) or (values and all(
                    value in ("Dolby Vision", "HDR10", "HLG", "HDR10+") or
                    re.fullmatch(r"#[0-9]+", value) for value in values
                )):
                    return label
    return None


def run_video_diagnostics_only():
    open_track_fixture(prepare_track_fixture())
    tap("Video tanılaması", scroll=False)
    for label in (
        "Seçili video türü: video/avc",
        "Seçili parça çözünürlüğü: 640 × 360",
        "Oynatıcının bildirdiği video boyutu: 640 × 360",
    ):
        dialog_find(lambda root: label if any(n.get("text") == label for n in root.iter("node")) else None)
    dialog_find(lambda root: "Kaynak bilgisi fiziksel HDR, Dolby Vision, ekran çözünürlüğü, donanım kod çözücü veya gerçek kare hızı kanıtı değildir." if any(
        n.get("text") == "Kaynak bilgisi fiziksel HDR, Dolby Vision, ekran çözünürlüğü, donanım kod çözücü veya gerçek kare hızı kanıtı değildir."
        for n in root.iter("node")) else None)
    print("PASS selected native AVC track and separately reported video dimensions", flush=True)
    if os.environ.get("EXPECT_HOME_CINEMA_DISPLAY") == "1":
        mode = dialog_find(lambda root: home_cinema_display_label(root, "mode"))
        hdr = dialog_find(lambda root: home_cinema_display_label(root, "hdr"))
        print("PASS Android-reported display mode and advertised HDR:", mode, hdr, flush=True)
    tap("Tamam", scroll=False)
    tap("Kapat ve konumu kaydet", scroll=False)
    until(lambda: visible("Aile profilleri"), "return after video diagnostics")


def run_codec_matrix():
    assert os.environ.get("CI") == "true" and os.environ.get("ANDROID_SERIAL") == "emulator-5554"
    # Each case starts with a fresh synthetic profile state. Failures are collected
    # independently, then propagated to the workflow; no unsupported codec is a pass.
    cases = (
        ("avc-mkv", "mkv", "libx264", "h264", "video/avc", ["-preset", "veryfast"]),
        ("hevc-mp4", "mp4", "libx265", "hevc", "video/hevc", ["-preset", "ultrafast", "-x265-params", "pools=2:frame-threads=2"]),
        ("vp9-webm", "webm", "libvpx-vp9", "vp9", "video/x-vnd.on2.vp9", ["-deadline", "realtime", "-cpu-used", "6"]),
        ("av1-mp4", "mp4", "libaom-av1", "av1", "video/av01", ["-cpu-used", "8", "-row-mt", "1"]),
    )
    failures = []
    for case, ext, encoder, expected_codec, expected_mime, options in cases:
        filename = f"erkvision-codec-{case}.{ext}"
        local = Path(os.environ["RUNNER_TEMP"]) / filename
        remote = "/sdcard/Download/" + filename
        print("CODEC CASE", case, flush=True)
        try:
            subprocess.run([
                "ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
                "-f", "lavfi", "-i", "testsrc2=size=640x360:rate=24", "-t", "30",
                "-an", "-pix_fmt", "yuv420p", "-c:v", encoder, "-threads", "2",
                *options, str(local),
            ], check=True, timeout=180)
            probe = subprocess.run([
                "ffprobe", "-v", "error", "-select_streams", "v:0",
                "-show_entries", "stream=codec_name,width,height,pix_fmt:format=format_name",
                "-of", "json", str(local),
            ], check=True, capture_output=True, text=True, timeout=20)
            metadata = json.loads(probe.stdout)
            stream = metadata["streams"][0]
            assert stream["codec_name"] == expected_codec
            assert (stream["width"], stream["height"], stream["pix_fmt"]) == (640, 360, "yuv420p")
            container = "matroska" if ext == "mkv" else ext
            assert container in metadata["format"]["format_name"].split(",")
            print("FIXTURE", case, metadata, flush=True)
            baseline = fresh_two_profiles()
            target = baseline["activeId"]
            adb("shell", "mkdir", "-p", "/sdcard/Download")
            adb("push", str(local), remote, timeout=60)
            adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
                "-d", "file://" + remote, check=False)
            choose_video(filename)
            until(lambda: visible("İlk görüntü alındı · Video boyutu: 640 × 360"),
                  case + " actual first frame", seconds=45)
            def checkpoint():
                record = local_record(target)
                return record["positionMs"] if record and record["positionMs"] >= 3000 else None
            position = until(checkpoint, case + " persisted playback position", seconds=30)
            tap("Video tanılaması", scroll=False)
            for label in ("Seçili video türü: " + expected_mime,
                          "Seçili parça çözünürlüğü: 640 × 360",
                          "Oynatıcının bildirdiği video boyutu: 640 × 360"):
                dialog_find(lambda root: label if any(n.get("text") == label for n in root.iter("node")) else None)
            tap("Tamam", scroll=False)
            tap("Kapat ve konumu kaydet", scroll=False)
            until(lambda: visible("Aile profilleri"), case + " clean close")
            assert snapshot()["profiles"] == baseline["profiles"]
            final_record = local_record(target)
            assert final_record and (final_record["positionMs"] >= position or final_record.get("watched") is True)
            print("PASS codec/container", case, "first frame, MIME, dimensions, checkpoint", flush=True)
        except Exception as error:
            failures.append(case)
            print("FAIL codec/container", case, type(error).__name__, str(error), flush=True)
        finally:
            # Collect evidence before resetting the next synthetic test state.
            evidence = Path("evidence")
            evidence.mkdir(exist_ok=True)
            try:
                with (evidence / ("codec-" + case + ".png")).open("wb") as out:
                    subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=out, timeout=15, check=False)
            except (OSError, subprocess.TimeoutExpired):
                pass
            adb("shell", "am", "force-stop", PACKAGE, check=False)
            adb("shell", "rm", "-f", remote, check=False)
    assert not failures, "Codec matrix failures: " + ", ".join(failures)


def run_presentation_only():
    open_track_fixture(prepare_track_fixture())
    run_presentation_controls()
    tap("Kapat ve konumu kaydet", scroll=False)
    until(lambda: visible("Aile profilleri"), "return after presentation controls")


def run_caption_appearance_only():
    filename = prepare_track_fixture()
    before = snapshot()
    target = before["activeId"]
    expected = json.loads(json.dumps(before["profiles"]))
    chosen = next(p for p in expected if p["id"] == target)
    chosen["presentation"] = {"captionPreset": "YELLOW_OUTLINE", "captionHeight": "RAISED"}

    def open_appearance():
        tap("Görüntü ve oynatma ayarları", scroll=False)
        dialog_tap(lambda root: "Altyazı görünümü" if find_target(root, "Altyazı görünümü") else None)

    def expect_text(label):
        dialog_find(lambda root: label if any(n.get("text") == label for n in root.iter("node")) else None)

    def close_video():
        tap("Kapat ve konumu kaydet", scroll=False)
        until(lambda: visible("Aile profilleri"), "close caption fixture")

    open_track_fixture(filename)
    open_appearance()
    expect_text("Seçili altyazı stili: Sistem stili")
    expect_text("Seçili altyazı yüksekliği: Alt konum")
    for label in ("Sarı, siyah kenarlı", "Yukarı al"):
        dialog_tap(lambda root: label if find_target(root, label) else None)
    expect_text("Seçili altyazı stili: Sarı, siyah kenarlı")
    expect_text("Seçili altyazı yüksekliği: Yukarı al")
    tap("Tamam", scroll=False)
    # Session edits are not persisted until the existing explicit profile save action.
    assert snapshot()["profiles"] == before["profiles"]
    dialog_tap(lambda root: "Bu profil için kaydet" if find_target(root, "Bu profil için kaydet") else None)
    expect_state(lambda state: state["profiles"] == expected, "exact profile appearance persisted")
    tap("Tamam", scroll=False)
    close_video()

    adb("shell", "am", "force-stop", PACKAGE)
    launch()
    assert snapshot()["profiles"] == expected
    open_track_fixture(filename)
    open_appearance()
    expect_text("Seçili altyazı stili: Sarı, siyah kenarlı")
    expect_text("Seçili altyazı yüksekliği: Yukarı al")
    tap("Tamam", scroll=False)
    tap("Tamam", scroll=False)
    close_video()
    assert snapshot()["profiles"] == expected
    print("PASS explicit profile appearance save and restart; other profile unchanged", flush=True)


def run_profile_presentation_only():
    run_profile_presentation(prepare_track_fixture())


def run_presentation_controls():
    tap("Görüntü ve oynatma ayarları", scroll=False)
    until(lambda: visible("Motorun bildirdiği hız: 1×"), "default native playback speed")
    dialog_tap(lambda root: "1,5×" if find_target(root, "1,5×") else None)
    dialog_find(lambda root: "Motorun bildirdiği hız: 1,5×" if any(
        n.get("text") == "Motorun bildirdiği hız: 1,5×" for n in root.iter("node")) else None)
    dialog_tap(lambda root: "1×" if find_target(root, "1×") else None)
    dialog_find(lambda root: "Motorun bildirdiği hız: 1×" if any(
        n.get("text") == "Motorun bildirdiği hız: 1×" for n in root.iter("node")) else None)
    print("PASS native playback speed changes and returns to normal", flush=True)

    for label in ("Yakınlaştır (kenarları kırp)", "Büyük", "Oranı koru", "Normal"):
        print("Presentation choice requested:", label, flush=True)
        dialog_tap(lambda root: label if find_target(root, label) else None)
        dialog_find(lambda root: presentation_selected(root, label))
        print("Presentation choice verified:", label, flush=True)
    print("PASS aspect and text subtitle size controls update their selected state", flush=True)
    tap("Tamam", scroll=False)


def run_profile_presentation(filename):
    before = snapshot()
    target = before["activeId"]
    expected = json.loads(json.dumps(before["profiles"]))
    chosen = next(p for p in expected if p["id"] == target)
    chosen["presentation"] = {"aspect": "ZOOM", "subtitleSize": "LARGE"}

    choose_video(filename)
    until(lambda: visible("İlk görüntü alındı · Video boyutu: 640 × 360"),
          "presentation fixture rendered", seconds=35)
    tap("Görüntü ve oynatma ayarları", scroll=False)
    for label in ("Yakınlaştır (kenarları kırp)", "Büyük"):
        dialog_tap(lambda root: label if find_target(root, label) else None)
    dialog_tap(lambda root: "Bu profil için kaydet" if find_target(root, "Bu profil için kaydet") else None)
    updated = expect_state(lambda state: state["profiles"] == expected,
                           "only captured profile presentation persisted")
    assert updated["activeId"] == target
    dialog_find(lambda root: "Profil tercihleriyle aynı" if any(
        n.get("text") == "Profil tercihleriyle aynı" for n in root.iter("node")) else None)
    dialog_tap(lambda root: "1,5×" if find_target(root, "1,5×") else None)
    dialog_find(lambda root: "Motorun bildirdiği hız: 1,5×" if any(
        n.get("text") == "Motorun bildirdiği hız: 1,5×" for n in root.iter("node")) else None)
    tap("Tamam", scroll=False)
    tap("Kapat ve konumu kaydet", scroll=False)
    until(lambda: visible("Aile profilleri"), "close after saving profile presentation")
    adb("shell", "am", "force-stop", PACKAGE)
    launch()
    assert snapshot()["profiles"] == expected
    choose_video(filename)
    until(lambda: visible("İlk görüntü alındı · Video boyutu: 640 × 360"),
          "reopened presentation fixture rendered", seconds=35)
    tap("Görüntü ve oynatma ayarları", scroll=False)
    until(lambda: visible("Motorun bildirdiği hız: 1×"), "new session returns to normal speed")
    for label in ("Yakınlaştır (kenarları kırp)", "Büyük"):
        dialog_find(lambda root: presentation_selected(root, label))
    tap("Tamam", scroll=False)
    tap("Kapat ve konumu kaydet", scroll=False)
    until(lambda: visible("Aile profilleri"), "close restored presentation")
    assert snapshot()["profiles"] == expected
    print("PASS profile presentation persists across restart, other profile unchanged and speed resets", flush=True)


def run_sidecar_only():
    fresh_two_profiles()
    video = "erkvision-sidecar-video.mp4"
    valid = "erkvision-valid-tr.srt"
    invalid = "erkvision-invalid.srt"
    remote = "/sdcard/Download/"
    adb("shell", "mkdir", "-p", remote)
    adb("push", os.environ["SMOKE_VIDEO"], remote + video, timeout=60)
    fixture_dir = Path(os.environ["RUNNER_TEMP"])
    for filename, content in (
        (valid, "1\n00:00:00,000 --> 00:02:50,000\nİstanbul, ışık, şğüöç\n"),
        (invalid, "not a subtitle\n"),
    ):
        path = fixture_dir / filename
        path.write_text(content, encoding="utf-8")
        adb("push", str(path), remote + filename)
    for filename in (video, valid, invalid):
        adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
            "-d", "file://" + remote + filename, check=False)

    def pick(filename):
        until(document_picker_visible, "sidecar document picker")
        if not visible(filename):
            open_downloads()
        tap(filename, scroll=False)

    def open_with_subtitle(filename, action="Video ve altyazı dosyası aç"):
        tap(action)
        pick(video)
        pick(filename)
        until(lambda: visible("İlk görüntü alındı · Video boyutu: 640 × 360"),
              "sidecar video first frame", seconds=45)

    open_with_subtitle(valid)
    tap("Ses ve altyazı seçimi", scroll=False)
    def sidecar_label(root):
        return next((n.get("text") for n in root.iter("node")
                     if "Harici altyazı" in n.get("text", "") and " · " in n.get("text", "")), None)
    label = dialog_find(sidecar_label)
    if not label.startswith("Seçili: "):
        tap(label, scroll=False)
        until(lambda: visible("Seçili: " + label), "external subtitle actually selected")
    print("PASS valid UTF-8 sidecar is an actual selected native text track", flush=True)
    tap("Tamam", scroll=False)
    tap("Kapat ve konumu kaydet", scroll=False)
    until(lambda: visible("Aile profilleri"), "close sidecar video")
    open_with_subtitle(invalid)
    until(lambda: visible("Altyazı okunamadı veya desteklenmiyor. Video altyazısız açılıyor."),
          "invalid sidecar is reported without stopping video")
    print("PASS invalid sidecar rejected and video renders", flush=True)
    tap("Kapat ve konumu kaydet", scroll=False)
    until(lambda: visible("Aile profilleri"), "close invalid-sidecar video")
    def cache_empty():
        result = adb("shell", "run-as", PACKAGE, "ls", "cache/erkvision-local-subtitles", check=False)
        return not result.stdout.strip() and (result.returncode == 0 or "No such file" in result.stderr)
    until(cache_empty, "temporary subtitle session copies removed", seconds=30)
    print("PASS temporary sidecar copies cleaned on normal close", flush=True)

    if os.environ.get("EXPECT_TURKISH_LEGACY_SIDECAR") == "1":
        legacy = "erkvision-windows1254-tr.srt"
        text = "1\n00:00:00,000 --> 00:02:50,000\nİstanbul, ışık, şğüöç, ĞŞ\n"
        path = fixture_dir / legacy
        path.write_bytes(text.encode("cp1254"))
        adb("push", str(path), remote + legacy)
        adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
            "-d", "file://" + remote + legacy, check=False)
        open_with_subtitle(legacy, "Video ve eski Türkçe altyazı aç (Windows-1254)")
        def cached_text():
            result = adb("shell", "run-as", PACKAGE, "find",
                         "cache/erkvision-local-subtitles", "-type", "f", check=False)
            paths = [line for line in result.stdout.splitlines()
                     if re.fullmatch(r"cache/erkvision-local-subtitles/[0-9a-f-]{36}/[0-9a-f]{16}~\.srt", line)]
            if result.returncode != 0 or len(paths) != 1:
                return None
            copy = adb("shell", "run-as", PACKAGE, "cat", paths[0], check=False)
            return copy.stdout if copy.returncode == 0 and copy.stdout == text else None
        until(cached_text, "Windows-1254 source copied to exact UTF-8 text")
        tap("Ses ve altyazı seçimi", scroll=False)
        label = dialog_find(sidecar_label)
        if not label.startswith("Seçili: "):
            tap(label, scroll=False)
            until(lambda: visible("Seçili: " + label), "legacy native subtitle selected")
        print("PASS explicit Windows-1254 fallback preserves Turkish UTF-8 text and selected native subtitle", flush=True)
        tap("Tamam", scroll=False)
        tap("Kapat ve konumu kaydet", scroll=False)
        until(lambda: visible("Aile profilleri"), "close legacy sidecar")
        until(cache_empty, "legacy subtitle cache removed", seconds=30)
        print("PASS explicit legacy sidecar cache cleaned", flush=True)


def run_sidecar_formats_only():
    assert os.environ.get("CI") == "true" and os.environ.get("ANDROID_SERIAL") == "emulator-5554"
    remote = "/sdcard/Download/"
    video = "erkvision-format-fixture.mp4"
    ass = ("[Script Info]\nScriptType: v4.00+\nPlayResX: 640\nPlayResY: 360\n"
           "[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n"
           "Dialogue: 0,0:00:00.00,0:02:50.00,Default,,0,0,0,,İstanbul, ışık\n")
    ssa = (ass.replace("v4.00+", "v4.00").replace("Layer, Start", "Marked, Start")
           .replace("Dialogue: 0,", "Dialogue: Marked=0,"))
    cases = (
        ("vtt", "WEBVTT\n\n00:00:00.000 --> 00:02:50.000\nİstanbul, ışık\n", True),
        ("ass", ass, True),
        ("ssa", ssa, True),
        ("ass", "[Script Info]\nScriptType: v4.00+\n[Events]\nFormat: Text\nDialogue: Invalid\n", False),
    )
    if os.environ.get("EXPECT_LOCAL_TTML") == "1":
        ttml = ('<tt xmlns="http://www.w3.org/ns/ttml"><body><div>'
                '<p begin="0s" end="170s">İstanbul, ışık</p></div></body></tt>\n')
        cases += (
            ("ttml", ttml, True),
            ("ttml", '<!DOCTYPE tt [<!ENTITY payload SYSTEM "file:///nonexistent-ci-fixture">]>'
             + ttml.replace("İstanbul, ışık", "&payload;"), False),
        )
    failures = []
    for index, (ext, content, valid) in enumerate(cases):
        filename = f"erkvision-format-{index}.{ext}"
        try:
            baseline = fresh_two_profiles()
            adb("shell", "mkdir", "-p", remote)
            adb("push", os.environ["SMOKE_VIDEO"], remote + video, timeout=60)
            fixture = Path(os.environ["RUNNER_TEMP"]) / filename
            fixture.write_bytes(content.encode("utf-8"))
            adb("push", str(fixture), remote + filename)
            for name in (video, filename):
                adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
                    "-d", "file://" + remote + name, check=False)
            tap("Video ve altyazı dosyası aç")
            for name in (video, filename):
                until(document_picker_visible, "format fixture document picker")
                if not visible(name):
                    open_downloads()
                tap(name, scroll=False)
            until(lambda: visible("İlk görüntü alındı · Video boyutu: 640 × 360"),
                  filename + " video first frame", seconds=45)
            if valid:
                def cached():
                    result = adb("shell", "run-as", PACKAGE, "find", "cache/erkvision-local-subtitles",
                                 "-type", "f", check=False)
                    paths = [line for line in result.stdout.splitlines()
                             if re.fullmatch(r"cache/erkvision-local-subtitles/[0-9a-f-]{36}/[0-9a-f]{16}~\." + ext, line)]
                    if result.returncode != 0 or len(paths) != 1:
                        return None
                    copied = adb("shell", "run-as", PACKAGE, "cat", paths[0], check=False)
                    return copied.stdout if copied.returncode == 0 and copied.stdout == content else None
                until(cached, filename + " exact UTF-8 cache")
                tap("Ses ve altyazı seçimi", scroll=False)
                def external_label(root):
                    return next((n.get("text") for n in root.iter("node")
                                 if "Harici altyazı" in n.get("text", "") and " · " in n.get("text", "")), None)
                label = dialog_find(external_label)
                if not label.startswith("Seçili: "):
                    dialog_tap(external_label)
                    dialog_find(lambda root: "Seçili: " + label if any(
                        n.get("text") == "Seçili: " + label for n in root.iter("node")) else None)
                tap("Tamam", scroll=False)
            else:
                until(lambda: visible("Altyazı okunamadı veya desteklenmiyor. Video altyazısız açılıyor."),
                      filename + " malformed subtitle rejected without interrupting video")
            tap("Kapat ve konumu kaydet", scroll=False)
            until(lambda: visible("Aile profilleri"), "format fixture closed")
            def no_copies():
                result = adb("shell", "run-as", PACKAGE, "ls", "cache/erkvision-local-subtitles", check=False)
                return not result.stdout.strip() and (result.returncode == 0 or "No such file" in result.stderr)
            until(no_copies, filename + " cache cleanup", seconds=30)
            assert snapshot()["profiles"] == baseline["profiles"]
            print("PASS sidecar format", filename, "native track and exact cache" if valid else "rejected safely",
                  "clean close", flush=True)
        except Exception as error:
            failures.append(filename)
            print("FAIL sidecar format", filename, type(error).__name__, str(error), flush=True)
        finally:
            adb("shell", "am", "force-stop", PACKAGE, check=False)
            adb("shell", "rm", "-f", remote + filename, check=False)
    assert not failures, "Subtitle format failures: " + ", ".join(failures)


def enter_synthetic_pin(values):
    """Only called by the disposable emulator test; never uses a household's actual PIN."""
    for index, value in enumerate(values):
        def editable():
            root = tree()
            if root is None:
                return None
            fields = [n for n in root.iter("node") if n.get("class") == "android.widget.EditText"
                      and n.get("enabled") == "true"]
            return center(fields[index].get("bounds", "")) if len(fields) == len(values) else None
        pos = until(editable, "synthetic PIN field")
        adb("shell", "input", "tap", str(pos[0]), str(pos[1]))
        adb("shell", "input", "text", value)
        ime = adb("shell", "dumpsys", "input_method").stdout
        if re.search(r"(?:mInputShown|mIsInputViewShown)=true", ime):
            adb("shell", "input", "keyevent", "4")
    tap("Tamam", scroll=False)


def run_pin_only():
    before = fresh_two_profiles()
    target = before["activeId"]
    other = next(p for p in before["profiles"] if p["id"] != target)
    protected = next(p for p in before["profiles"] if p["id"] == target)
    tap("PIN ayarla veya değiştir")
    enter_synthetic_pin(["123456", "123456"])
    def pin_saved(state):
        return any(p["id"] == target and p.get("pin") for p in state["profiles"])
    updated = expect_state(pin_saved, "protected profile credential stored")
    credential = next(p["pin"] for p in updated["profiles"] if p["id"] == target)
    assert len(credential["salt"]) == 24 and len(credential["hash"]) == 44
    assert "123456" not in credential.values()
    assert next(p for p in updated["profiles"] if p["id"] == other["id"]) == other
    root = until(tree, "backup restriction")
    assert find_target(root, "Profil yedeği al") is None
    until(lambda: visible("PIN korumalı profil varken şifrelenmemiş ev yedeği alınamaz."), "plaintext backup prohibited")
    print("PASS optional profile PIN stored as salted credential and plaintext backup blocked", flush=True)

    tap(other["name"])
    expect_state(lambda state: state["activeId"] == other["id"], "unprotected profile selected")
    tap(protected["name"])
    enter_synthetic_pin(["000000"])
    until(lambda: visible("Profil işlemi başarısız. Mevcut kayıtlar otomatik silinmedi."), "wrong PIN rejected")
    assert snapshot()["activeId"] == other["id"]
    tap(protected["name"])
    enter_synthetic_pin(["123456"])
    expect_state(lambda state: state["activeId"] == target, "correct PIN switches profile")
    print("PASS wrong PIN cannot switch profile and correct PIN unlocks", flush=True)

    adb("shell", "am", "force-stop", PACKAGE)
    launch()
    until(lambda: visible("Bu profil kilitli. İzleme kayıtlarını açmak için PIN girin."), "process restart re-locks profile")
    root = until(tree, "locked controls")
    assert find_target(root, "Profili sil") is None
    assert find_target(root, "Video kayıtlarını göster") is None
    tap("Profil kilidini aç")
    enter_synthetic_pin(["123456"])
    until(lambda: visible("Profili kilitle"), "profile unlocked after restart")
    tap("Profili kilitle")
    until(lambda: visible("Bu profil kilitli. İzleme kayıtlarını açmak için PIN girin."), "manual lock")
    tap("Profil kilidini aç")
    enter_synthetic_pin(["123456"])
    tap("PIN korumasını kaldır")
    enter_synthetic_pin(["123456"])
    final = expect_state(lambda state: all(not p.get("pin") for p in state["profiles"]), "PIN removed with current credential")
    assert final["profiles"] == before["profiles"]
    assert final["activeId"] == target
    print("PASS process and manual relock, authenticated PIN removal and profile preservation", flush=True)


def own_pinned_task(activity_dump):
    # Require the actual app task and pinned windowing mode on the same task line.
    # Never accept a globally pinned unrelated task or an application UI label.
    for line in activity_dump.splitlines():
        if "Task{" not in line:
            continue
        if not re.search(r"\b(?:mode|windowingMode)=pinned\b", line):
            continue
        if not re.search(r"\bA=(?:\d+:)?" + re.escape(PACKAGE) + r"(?=[\s}/])", line):
            continue
        match = re.search(r"Task\{[^#\n]+#(\d+)\b", line)
        if match:
            return int(match.group(1))
    return None


def run_pip_only():
    baseline = fresh_two_profiles()
    target = baseline["activeId"]
    filename = "erkvision-pip-fixture.mp4"
    remote = "/sdcard/Download/" + filename
    adb("shell", "mkdir", "-p", "/sdcard/Download")
    adb("push", os.environ["SMOKE_VIDEO"], remote, timeout=60)
    adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
        "-d", "file://" + remote, check=False)
    choose_video(filename)
    until(lambda: visible("İlk görüntü alındı · Video boyutu: 640 × 360"),
          "PiP fixture first frame", seconds=45)

    def position():
        state = snapshot() or {}
        records = [v for v in state.get("viewing", []) if v.get("profileId") == target
                   and v.get("media", {}).get("provider") == "local-document"]
        return records[0].get("positionMs", 0) if len(records) == 1 else 0

    before = until(lambda: position() or None, "pre-PiP actual playback checkpoint", seconds=30)
    def pinned_task():
        dump = adb("shell", "dumpsys", "activity", "activities").stdout
        return own_pinned_task(dump)

    assert pinned_task() is None
    tap("Küçük pencerede oynat (PiP)", scroll=False)
    task = until(pinned_task, "Android app task in pinned window mode", seconds=25)
    after = until(lambda: position() if position() >= before + 3000 else None,
                  "actual playback checkpoint advances while PiP is active", seconds=35)
    assert pinned_task() == task
    print("PASS actual Android PiP window and advancing playback checkpoint", flush=True)

    # Relaunch the existing task through launcher semantics; do not force-stop or
    # recreate the fixture. A lost player/session is a failed return assertion.
    result = adb("shell", "am", "start", "-W", "-a", "android.intent.action.MAIN", "-c",
        "android.intent.category.LAUNCHER", "-f", "0x10000000", "-n", ACTIVITY, timeout=45)
    print("PiP launcher return:", result.stdout.strip(), flush=True)
    until(lambda: pinned_task() is None and visible("Kapat ve konumu kaydet")
          and visible(filename), "return from PiP to the same local video", seconds=40)
    tap("Kapat ve konumu kaydet", scroll=False)
    until(lambda: visible("Aile profilleri"), "return to profile hub after PiP")
    assert snapshot()["profiles"] == baseline["profiles"]
    assert position() >= after
    print("PASS PiP return and close preserve profile and playback checkpoint", flush=True)


def run_avatar_only():
    before = fresh_two_profiles()
    target = before["activeId"]
    tap("Profil simgesini değiştir")
    tap("Altın", scroll=False)
    def changed(state):
        return any(p["id"] == target and p.get("avatar") == "gold" for p in state["profiles"])
    updated = expect_state(changed, "avatar selected for active profile")
    expected = json.loads(json.dumps(before))
    next(p for p in expected["profiles"] if p["id"] == target)["avatar"] = "gold"
    assert normalize_backup(updated) == normalize_backup(expected)
    adb("shell", "am", "force-stop", PACKAGE)
    launch()
    assert normalize_backup(snapshot()) == normalize_backup(updated)
    print("PASS selected profile avatar persists and other profile is unchanged", flush=True)


def run_backup_only():
    fresh_two_profiles()
    print("SCOPE: independent profile-only backup; viewing metadata round trip covered by unit tests", flush=True)
    run_household_backup()


def document_picker_visible():
    root = tree()
    return root is not None and any(
        "documentsui" in (n.get("package") or "").lower() for n in root.iter("node")
    )


def picker_save_target(root):
    """Resolve the real Android DocumentsUI SAVE action, independent of capitalization."""
    if root is None:
        return None
    candidates = set()
    for node in root.iter("node"):
        if "documentsui" not in (node.get("package") or "").lower():
            continue
        if node.get("class") != "android.widget.Button":
            continue
        if node.get("clickable") != "true" or node.get("enabled") != "true":
            continue
        if (node.get("text") or "").strip().casefold() != "save":
            continue
        pos = center(node.get("bounds", ""))
        if pos:
            candidates.add(pos)
    return next(iter(candidates)) if len(candidates) == 1 else None


def open_downloads():
    # The stock English-language CI picker may already be in Downloads.
    if visible("Downloads"):
        return
    tap("Show roots", scroll=False)
    tap("Downloads", scroll=False)


def backup_expected(state):
    """Normalize only the documented portable-state differences."""
    portable = json.loads(json.dumps(state))
    portable["viewing"] = [
        dict(v, reopenAllowed=False)
        for v in portable.get("viewing", [])
        if v["media"]["provider"] == "local-document"
    ]
    return normalize_backup(portable)


def normalize_backup(state):
    value = json.loads(json.dumps(state))
    value.setdefault("schemaVersion", 1)
    value.setdefault("profiles", [])
    value.setdefault("activeId", None)
    value.setdefault("viewing", [])
    for item in value["profiles"]:
        item.setdefault("avatar", "")
    for item in value["viewing"]:
        item.setdefault("reopenAllowed", False)
    return value


def run_household_backup():
    # Destructive reset is deliberately limited to a clean, synthetic CI emulator.
    assert os.environ.get("CI") == "true" and os.environ.get("ANDROID_SERIAL", "").startswith("emulator-")
    original = snapshot()
    assert original and original.get("profiles")
    expected = backup_expected(original)
    filename = "erkvision-household.json"
    remote = "/sdcard/Download/" + filename
    adb("shell", "rm", "-f", remote)

    tap("Profil yedeği al")
    until(lambda: visible("Yedek şifrelenmemiş JSON dosyasıdır; profil ve video adları ile izleme bilgilerini içerir. Güvenli bir konuma kaydedin. Medya dosyaları ve erişim izinleri taşınmaz."), "plaintext backup warning")
    tap("Profil yedeği al", scroll=False)
    until(document_picker_visible, "Android CreateDocument picker")
    open_downloads()
    pos = until(lambda: picker_save_target(tree()), "DocumentsUI SAVE button", seconds=40)
    adb("shell", "input", "tap", str(pos[0]), str(pos[1]))
    until(lambda: visible("Profil yedeği kaydedildi."), "backup export success", seconds=60)

    def read_export():
        result = adb("shell", "cat", remote, check=False)
        if result.returncode:
            return None
        try:
            return json.loads(result.stdout)
        except json.JSONDecodeError:
            return None

    exported = until(read_export, "actual JSON backup on emulator storage")
    assert normalize_backup(exported) == expected
    assert all(not v.get("reopenAllowed", False) for v in exported.get("viewing", []))
    assert snapshot() == original
    print("PASS actual Android backup export preserves original and strips access flags", flush=True)

    # A populated household must not offer an enabled restore action.
    root = until(tree, "backup controls")
    assert find_target(root, "Profil yedeğini yükle") is None
    print("PASS restore unavailable for nonempty household", flush=True)

    invalid = "erkvision-invalid-backup.json"
    invalid_path = "/sdcard/Download/" + invalid
    # Write fixed invalid synthetic JSON into the disposable emulator's Downloads.
    # No interpolation of real profile data or credentials.
    adb("shell", "printf '%s' '{invalid' > " + invalid_path)
    adb("shell", "pm", "clear", PACKAGE)
    launch()
    assert snapshot() is None or not snapshot().get("profiles")

    def choose_backup(name):
        tap("Profil yedeğini yükle")
        until(document_picker_visible, "Android OpenDocument backup picker")
        if not visible(name):
            open_downloads()
        tap(name, scroll=False)

    choose_backup(invalid)
    until(lambda: visible("Profil işlemi başarısız. Mevcut kayıtlar otomatik silinmedi."), "invalid backup rejected")
    assert snapshot() is None or not snapshot().get("profiles")
    print("PASS malformed backup does not modify empty household", flush=True)

    choose_backup(filename)
    until(lambda: visible("Profil yedeği yüklendi. Videoları yeniden seçmeniz gerekir."), "backup restore success", seconds=60)
    restored = expect_state(lambda s: normalize_backup(s) == expected, "exact restored portable snapshot")
    adb("shell", "am", "force-stop", PACKAGE)
    launch()
    assert normalize_backup(snapshot()) == normalize_backup(restored)
    print("PASS backup restored through Android picker and persists after restart", flush=True)


class HarnessTests(unittest.TestCase):
    def test_documents_downloads_root_requires_system_drawer(self):
        root = ET.fromstring('<hierarchy><node package="com.google.android.documentsui" text="Open from" bounds="[0,0][100,50]"/><node package="com.google.android.documentsui" class="android.widget.ListView" enabled="true" bounds="[0,50][500,900]"><node package="com.google.android.documentsui" text="Downloads" enabled="true" bounds="[96,231][468,260]"/></node></hierarchy>')
        self.assertEqual((282,245), document_downloads_root(root))
        root[0].set("package", PACKAGE)
        self.assertIsNone(document_downloads_root(root))
        root[0].set("package", "com.google.android.documentsui")
        root[1][0].set("enabled", "false")
        self.assertIsNone(document_downloads_root(root))

    def test_home_cinema_display_requires_app_owned_and_valid_values(self):
        def root(label, package=PACKAGE):
            return ET.fromstring(f'<hierarchy><node package="{package}" text="{label}" bounds="[1,1][200,40]"/></hierarchy>')
        mode = "Android tarafından bildirilen ekran modu: 1920 × 1080 · 59.94 Hz"
        hdr = "Bildirilen ekran HDR türleri: HDR10, HLG"
        self.assertEqual(mode, home_cinema_display_label(root(mode), "mode"))
        self.assertIsNone(home_cinema_display_label(root(mode, "other.app"), "mode"))
        self.assertIsNone(home_cinema_display_label(root(mode.replace("59.94", "0.0")), "mode"))
        self.assertIsNone(home_cinema_display_label(root("Seçili parça çözünürlüğü: 1920 × 1080"), "mode"))
        self.assertEqual(hdr, home_cinema_display_label(root(hdr), "hdr"))
        self.assertEqual("Bildirilen ekran HDR türleri: Bildirilmedi", home_cinema_display_label(root("Bildirilen ekran HDR türleri: Bildirilmedi"), "hdr"))
        self.assertIsNone(home_cinema_display_label(root("Bildirilen ekran HDR türleri: Bilinmiyor"), "hdr"))
        en_mode = "Android-reported display mode: 320 × 640 · 60.000004 Hz"
        en_hdr = "Advertised display HDR types: None reported"
        self.assertEqual(en_mode, home_cinema_display_label(root(en_mode), "mode"))
        self.assertEqual(en_hdr, home_cinema_display_label(root(en_hdr), "hdr"))
        self.assertIsNone(home_cinema_display_label(root(en_mode.replace("60.000004", "0.0")), "mode"))
        self.assertIsNone(home_cinema_display_label(root("Advertised display HDR types: Unknown"), "hdr"))
        actual_mode = "Reported display mode: 320 × 640 · 60.000004 Hz"
        actual_hdr = "Reported HDR capabilities: No HDR capability reported"
        self.assertEqual(actual_mode, home_cinema_display_label(root(actual_mode), "mode"))
        self.assertEqual(actual_hdr, home_cinema_display_label(root(actual_hdr), "hdr"))
        self.assertIsNone(home_cinema_display_label(root(actual_mode, "other.app"), "mode"))
        self.assertIsNone(home_cinema_display_label(root(actual_mode.replace("60.000004", "0.0")), "mode"))
        self.assertIsNone(home_cinema_display_label(root("Reported HDR capabilities: Unknown"), "hdr"))

    def test_portable_backup_comparison(self):
        initial = {"profiles": [{"id": "one", "name": "One"}], "activeId": "one",
                   "viewing": [{"profileId": "one", "media": {"provider": "local-document", "item": "a"},
                                "reopenAllowed": True}, {"profileId": "one", "media": {"provider": "jellyfin", "item": "b"}}]}
        expected = backup_expected(initial)
        self.assertEqual(1, len(expected["viewing"]))
        self.assertFalse(expected["viewing"][0]["reopenAllowed"])
        self.assertTrue(initial["viewing"][0]["reopenAllowed"])
        self.assertEqual(expected, normalize_backup(expected))

    def test_track_label_requires_matching_type_and_selection(self):
        root = ET.fromstring('<hierarchy><node text="Seçili: 1 · en · audio/mp4a-latm"/><node text="2 · tr · audio/mp4a-latm"/><node text="1 · tr · application/x-quicktime-tx3g"/></hierarchy>')
        self.assertEqual("Seçili: 1 · en · audio/mp4a-latm", track_label(root, "audio", True))
        self.assertEqual("2 · tr · audio/mp4a-latm", track_label(root, "audio", False))
        self.assertEqual("1 · tr · application/x-quicktime-tx3g", track_label(root, "subtitle", False))
        self.assertIsNone(track_label(root, "subtitle", True))

    def test_picker_save_is_case_insensitive_and_scoped(self):
        def root(label, package="com.google.android.documentsui", enabled="true"):
            return ET.fromstring(f'<hierarchy><node text="{label}" package="{package}" class="android.widget.Button" clickable="true" enabled="{enabled}" bounds="[927,1800][1059,1872]"/></hierarchy>')
        self.assertEqual((993, 1836), picker_save_target(root("SAVE")))
        self.assertEqual((993, 1836), picker_save_target(root("Save")))
        self.assertIsNone(picker_save_target(root("SAVE", "unrelated.app")))
        self.assertIsNone(picker_save_target(root("SAVE", enabled="false")))
        self.assertIsNone(picker_save_target(root("Save as")))

    def test_selected_presentation_checks_disabled_control_not_ancestor(self):
        root = ET.fromstring('<hierarchy><node clickable="true" enabled="true" bounds="[0,0][300,300]"><node clickable="false" enabled="false"><node text="Normal" enabled="true"/></node><node text="Büyük" enabled="true"/></node></hierarchy>')
        self.assertEqual("Normal", presentation_selected(root, "Normal"))
        self.assertIsNone(find_target(root, "Normal"))
        self.assertIsNone(presentation_selected(root, "Büyük"))
        self.assertIsNone(presentation_selected(root, "Missing"))

    def test_pinned_task_requires_own_task_and_mode(self):
        self.assertEqual(42, own_pinned_task(f"Task{{abc #42 type=standard A=10090:{PACKAGE} U=0 mode=pinned}}"))
        self.assertIsNone(own_pinned_task(f"Task{{abc #42 A=10090:{PACKAGE} mode=fullscreen}}"))
        self.assertIsNone(own_pinned_task(f"Task{{abc #42 A=10090:{PACKAGE}.other mode=pinned}}"))
        self.assertIsNone(own_pinned_task("Task{abc #42 A=10090:another.app mode=pinned}"))

    def test_own_visible_text_requires_exact_package_and_nonempty_bounds(self):
        def node(package, label, bounds):
            return ET.fromstring(f'<hierarchy><node package="{package}" text="{label}" bounds="{bounds}"/></hierarchy>')
        self.assertTrue(own_visible_text(node(PACKAGE, "fixture.mp4", "[10,20][200,60]"), "fixture.mp4"))
        self.assertFalse(own_visible_text(node("other.app", "fixture.mp4", "[10,20][200,60]"), "fixture.mp4"))
        self.assertFalse(own_visible_text(node(PACKAGE, "fixture.mp4", "[0,0][0,0]"), "fixture.mp4"))
        self.assertFalse(own_visible_text(node(PACKAGE, "other.mp4", "[10,20][200,60]"), "fixture.mp4"))

    def test_bounds(self):
        self.assertEqual(center("[0,2][10,12]"), (5, 7))
        self.assertIsNone(center("[2,2][2,8]"))
        self.assertIsNone(center("bad"))

    def test_clickable_ancestor(self):
        root = ET.fromstring('<hierarchy><node clickable="true" enabled="true" bounds="[0,0][100,40]"><node text="Profil ekle"/></node></hierarchy>')
        self.assertEqual(find_target(root, "Profil ekle"), (50, 20))
        self.assertIsNone(find_target(root, "missing"))

    def test_dialog_title_is_not_action(self):
        root = ET.fromstring('<hierarchy><node text="Profili sil" clickable="false" bounds="[0,0][100,20]"/><node text="Profili sil" clickable="true" enabled="true" bounds="[0,100][100,140]"/></hierarchy>')
        self.assertEqual(find_target(root, "Profili sil"), (50, 120))


if __name__ == "__main__":
    import sys
    if sys.argv[1:] == ["--self-test"]:
        unittest.main(argv=[sys.argv[0]], verbosity=2)
    elif sys.argv[1:] == ["--sidecar-formats-only"]:
        run_sidecar_formats_only()
    elif sys.argv[1:] == ["--sidecar-only"]:
        run_sidecar_only()
    elif sys.argv[1:] == ["--tracks-only"]:
        run_tracks_only()
    elif sys.argv[1:] == ["--codec-matrix"]:
        run_codec_matrix()
    elif sys.argv[1:] == ["--video-diagnostics-only"]:
        run_video_diagnostics_only()
    elif sys.argv[1:] == ["--presentation-only"]:
        run_presentation_only()
    elif sys.argv[1:] == ["--caption-appearance-only"]:
        run_caption_appearance_only()
    elif sys.argv[1:] == ["--profile-presentation-only"]:
        run_profile_presentation_only()
    elif sys.argv[1:] == ["--pip-only"]:
        run_pip_only()
    elif sys.argv[1:] == ["--pin-only"]:
        run_pin_only()
    elif sys.argv[1:] == ["--avatar-only"]:
        run_avatar_only()
    elif sys.argv[1:] == ["--backup-only"]:
        run_backup_only()
    elif not sys.argv[1:]:
        run()
    else:
        raise SystemExit("Unexpected arguments")
