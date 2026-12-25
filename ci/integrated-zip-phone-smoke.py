"""Trusted synthetic phone ZIP UI acceptance; exact candidate supplied by future replay.
Never run against a personal device. No user files or production data.
"""
import os
import re
import runpy
import sys
import time
import unittest
import zipfile
import io
import hashlib
import subprocess
from pathlib import Path
import xml.etree.ElementTree as ET

phone = runpy.run_path(str(Path(__file__).with_name("phone-profile-smoke.py")))
PACKAGE = phone["PACKAGE"]
adb, tree, until = (phone[k] for k in ("adb", "tree", "until"))
ACTION = "ZIP altyazıyla video aç (deneysel)"
CHOOSER = "ZIP arşivinden altyazı seç"
SKIP = "Altyazısız devam et"
# Exact resource pairs from values/erk_zip_subtitle.xml and values-tr.
# The legacy household UI remains Turkish even on an English device.
ZIP_LABELS = {
    ACTION: (ACTION, "Open video with ZIP subtitle (experimental)"),
    CHOOSER: (CHOOSER, "Choose a subtitle from the ZIP"),
    SKIP: (SKIP, "Continue without subtitle"),
}

def alternatives(label):
    return ZIP_LABELS.get(label, (label,))

def visible_label(root, label):
    if root is None:
        return None
    matches = [value for value in alternatives(label) if phone["own_visible_text"](root, value)]
    if len(matches) > 1:
        raise AssertionError("Ambiguous localized ZIP label")
    return matches[0] if matches else None
FIRST_FRAME = "İlk görüntü alındı · Video boyutu: 640 × 360"
FIRST = "1\n00:00:01,000 --> 00:02:50,000\nBirinci bölüm.\n"
SECOND = "1\n00:00:01,000 --> 00:02:50,000\nİkinci bölüm, İstanbul.\n"
SIDE_ROOT = "cache/erkvision-local-subtitles"
STAGE_ROOT = "cache/erkvision-manual-zip-v1"
LEASE_ROOT = "cache/erkvision-zip-playback-owners-v1"
PLAIN_SENTINEL_ROOT = SIDE_ROOT + "/00000000-0000-4000-8000-000000000099"
PLAIN_SENTINEL = PLAIN_SENTINEL_ROOT + "/plain-ci.srt"

def lease_marker(sidecar):
    match = re.fullmatch(re.escape(SIDE_ROOT) +
        r"/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})/archive-srt-[0-9]{1,20}\.srt", sidecar)
    return "lease-" + match.group(1) if match else None

def lease_names():
    result = adb("shell", "run-as", PACKAGE, "ls", "-A", LEASE_ROOT)
    return set(result.stdout.splitlines())

def process_ids():
    result = adb("shell", "pidof", PACKAGE, check=False)
    if result.returncode != 0:
        if result.returncode == 1 and not result.stdout.strip():
            return set()
        raise AssertionError("Cannot inspect synthetic app process")
    ids = result.stdout.split()
    assert ids and all(re.fullmatch(r"[1-9][0-9]*", item) for item in ids)
    return set(ids)

def exists(path):
    result = adb("shell", "run-as", PACKAGE, "test", "-e", path, check=False)
    assert result.returncode in (0, 1), "Cannot inspect synthetic path"
    return result.returncode == 0

def archive_bytes(invalid=False):
    output = io.BytesIO()
    with zipfile.ZipFile(output, "w") as z:
        for name, value in (("../bad.srt" if invalid else "episode1.srt", FIRST), ("episode2.srt", SECOND)):
            e = zipfile.ZipInfo(name)
            e.create_system = 3
            e.external_attr = 0o100600 << 16
            e.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(e, value.encode("utf-8"))
    return output.getvalue()

def own(root, text):
    return visible_label(root, text) is not None

PICKER_PACKAGES = {"com.android.documentsui", "com.google.android.documentsui"}

def owned_target(root, label, packages):
    if root is None:
        return None
    parents = {child: parent for parent in root.iter() for child in parent}
    for node in root.iter("node"):
        if node.get("package") not in packages or label not in (node.get("text"), node.get("content-desc")):
            continue
        current = node
        while current is not None and current.get("package") == node.get("package") and current.get("enabled") != "false":
            if current.get("clickable") == "true" and current.get("enabled") == "true":
                pos = phone["center"](current.get("bounds", ""))
                if pos:
                    return pos
            current = parents.get(current)
    return None

def own_target(root, label):
    matches = [pos for value in alternatives(label)
               if (pos := owned_target(root, value, {PACKAGE})) is not None]
    if len(matches) > 1:
        raise AssertionError("Ambiguous localized ZIP action")
    return matches[0] if matches else None

def tap_picker(label):
    pos = until(lambda: owned_target(tree(), label, PICKER_PACKAGES), "actual picker action " + label, seconds=40)
    adb("shell", "input", "tap", str(pos[0]), str(pos[1]))

def exact_fixture_digest(local, remote):
    # Verify the actual bytes visible to the ordinary shell, not just adb push status.
    # The system picker must still issue the real URI grant.
    digest = hashlib.sha256()
    with open(local, "rb") as stream:
        for block in iter(lambda: stream.read(65536), b""):
            digest.update(block)
    result = adb("shell", "sha256sum", remote, timeout=60)
    assert result.stdout.split() == [digest.hexdigest(), remote], "Synthetic fixture differs on device"
    print("Verified synthetic fixture:", remote, digest.hexdigest(), flush=True)

def downloads_drawer_target(root):
    # Reuse the known system-owned drawer row helper, not the Downloads breadcrumb.
    return phone["document_downloads_root"](root)

def select_downloads_document(name):
    until(phone["document_picker_visible"], "actual DocumentsUI picker")
    root = until(tree, "actual DocumentsUI hierarchy")
    if not owned_target(root, name, PICKER_PACKAGES):
        # A remembered Downloads breadcrumb does not prove the current document
        # listing has refreshed. Reopen the real roots drawer once and select
        # its exact Downloads row even when the breadcrumb already says Downloads.
        if downloads_drawer_target(root) is None:
            tap_picker("Show roots")
        pos = until(lambda: downloads_drawer_target(tree()), "exact system Downloads drawer row", seconds=30)
        adb("shell", "input", "tap", str(pos[0]), str(pos[1]))
    try:
        tap_picker(name)
    except Exception:
        # Read-only diagnostics distinguish missing fixture, inaccessible media
        # index and a visible picker that did not enumerate the expected row.
        # Never insert a MediaStore row or bypass the user-visible chooser.
        remote = "/sdcard/Download/" + name
        for args in (("ls", "-l", remote), ("sha256sum", remote),
                     ("content", "query", "--uri", "content://media/external/file",
                      "--projection", "_id:_display_name:mime_type:_size",
                      "--where", "'_display_name=\""+name+"\"'")):
            try:
                result = adb("shell", *args, check=False, timeout=15)
                print("Picker diagnostic:", args, result.returncode,
                      result.stdout[:4000], result.stderr[:1000], flush=True)
            except Exception as error:
                print("Picker diagnostic unavailable:", type(error).__name__, flush=True)
        raise

def tap_owned(label):
    pos = until(lambda: own_target(tree(), label), "owned ZIP action " + label, seconds=40)
    adb("shell", "input", "tap", str(pos[0]), str(pos[1]))

def stage_clean():
    result = adb("shell", "run-as", PACKAGE, "ls", "-A", STAGE_ROOT, check=False)
    return result.returncode == 0 and result.stdout.strip() == "owner.lock"

def live_stage_path(listing):
    names = listing.splitlines()
    if len(names) != 2 or "owner.lock" not in names:
        return None
    stage = next(n for n in names if n != "owner.lock")
    if not re.fullmatch(r"stage-[0-9]{1,20}", stage):
        return None
    return STAGE_ROOT + "/" + stage + "/archive.bin"

def live_stage_matches(expected):
    # No stage, multiple stages or an unknown file cannot satisfy this gate.
    listing = adb("shell", "run-as", PACKAGE, "ls", "-A", STAGE_ROOT, check=False)
    path = live_stage_path(listing.stdout) if listing.returncode == 0 else None
    if path is None:
        return False
    result = adb("shell", "run-as", PACKAGE, "sha256sum", path, check=False)
    if result.returncode:
        return False
    return result.stdout.split() == [hashlib.sha256(expected).hexdigest(), path]

def capture_screen(name):
    # Synthetic disposable CI only. Diagnostic image, not a pixel/cue oracle.
    assert name in ("phone-zip-playback", "phone-zip-track", "tv-zip-playback", "tv-zip-track",
                    "phone-zip-recovered", "tv-zip-picker-blocked")
    assert os.environ.get("CI") == "true" and os.environ.get("ANDROID_SERIAL") == "emulator-5554"
    evidence = Path("evidence")
    evidence.mkdir(exist_ok=True)
    result = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=20, check=True)
    data = result.stdout
    assert 24 <= len(data) <= 32*1024*1024 and data.startswith(b"\x89PNG\r\n\x1a\n") and data[12:16] == b"IHDR"
    assert int.from_bytes(data[16:20], "big") > 0 and int.from_bytes(data[20:24], "big") > 0
    (evidence / (name + ".png")).write_bytes(data)

def sidecars():
    result = adb("shell", "run-as", PACKAGE, "find", SIDE_ROOT, "-type", "f", check=False)
    if result.returncode != 0:
        if "No such file" in result.stderr:
            return []
        raise AssertionError("cannot inspect synthetic subtitle cache")
    return result.stdout.splitlines()

def side_root_empty():
    # No leftover files, empty session directories or symlinks may remain.
    result = adb("shell", "run-as", PACKAGE, "ls", "-A", SIDE_ROOT, check=False)
    return ((result.returncode == 0 and not result.stdout.strip()) or
            (result.returncode != 0 and "No such file" in result.stderr and not result.stdout.strip()))

def exact_selected_text():
    paths = sidecars()
    if len(paths) != 1 or not re.fullmatch(re.escape(SIDE_ROOT) + r"/[0-9a-f-]{36}/archive-srt-[0-9]+\.srt", paths[0]):
        return False
    result = adb("shell", "run-as", PACKAGE, "cat", paths[0], check=False)
    return result.returncode == 0 and result.stdout == SECOND

def selected_external(root):
    # Source contract LocalTrackControls.kt: actual selected track ordinal,
    # optional language, exact sidecar label, sample MIME. Require visibility.
    if root is None:
        return False
    for n in root.iter("node"):
        text = n.get("text", "")
        if n.get("package") != PACKAGE or not phone["center"](n.get("bounds", "")):
            continue
        if not re.match(r"^Seçili: [1-9]\d* · ", text):
            continue
        if "Harici altyazı" in text.split(" · ")[1:]:
            return True
    return False

def reveal_selected_external():
    # Lazy/scrollable track dialog can hide the text row; only scroll a
    # visible, app-owned container. Never select a track to make the test pass.
    for direction in (1, -1):
        for _ in range(6):
            root = until(tree, "actual native track dialog")
            if selected_external(root):
                return
            if not own(root, "Ses ve altyazı seçimi"):
                raise AssertionError("native track dialog not visible")
            for node in root.iter("node"):
                if node.get("package") != PACKAGE or node.get("scrollable") != "true":
                    continue
                match = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
                if not match:
                    continue
                x1, y1, x2, y2 = map(int, match.groups())
                if y2-y1 < 80 or x2 <= x1:
                    continue
                x = (x1+x2)//2
                upper, lower = y1+(y2-y1)//5, y2-(y2-y1)//5
                start, end = (lower, upper) if direction == 1 else (upper, lower)
                adb("shell", "input", "swipe", str(x), str(start), str(x), str(end), "400")
                time.sleep(.3)
                break
            else:
                break
    until(lambda: selected_external(tree()), "selected native external subtitle track", seconds=15)

def run():
    assert os.environ.get("CI") == "true" and os.environ.get("ANDROID_SERIAL") == "emulator-5554"
    assert adb("shell", "getprop", "ro.kernel.qemu").stdout.strip() == "1"
    # fresh_two_profiles clears ONLY the synthetic APK on the disposable emulator.
    phone["fresh_two_profiles"]()
    fixture_dir = Path(os.environ["RUNNER_TEMP"])
    video, good, bad = "erkvision-zip-video.mp4", "erkvision-zip-good.zip", "erkvision-zip-bad.zip"
    remote = "/sdcard/Download/"
    adb("shell", "mkdir", "-p", remote)
    adb("push", os.environ["SMOKE_VIDEO"], remote + video, timeout=60)
    for name, invalid in ((good, False), (bad, True)):
        path = fixture_dir / name
        path.write_bytes(archive_bytes(invalid))
        adb("push", str(path), remote + name)
    for name in (video, good, bad):
        local = os.environ["SMOKE_VIDEO"] if name == video else fixture_dir / name
        exact_fixture_digest(local, remote + name)
        scan = adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
            "-d", "file://" + remote + name, check=False)
        print("Synthetic media scan broadcast:", name, scan.returncode, scan.stdout.strip(), flush=True)

    def pick(name):
        select_downloads_document(name)
    def open_zip(name):
        # Reveal the exact localized action without assuming the device locale.
        for direction in ("down", "up"):
            for _ in range(5):
                root = tree()
                if own(root, ACTION):
                    break
                if root is None or not any(n.get("package") == PACKAGE and n.get("scrollable") == "true"
                                           for n in root.iter("node")):
                    break
                start, end = ("1510", "530") if direction == "down" else ("530", "1510")
                adb("shell", "input", "swipe", "540", start, "540", end, "400")
                time.sleep(.6)
            if own(tree(), ACTION):
                break
        tap_owned(ACTION)
        pick(video)
        pick(name)
    def first_frame():
        until(lambda: own(tree(), FIRST_FRAME), "actual first rendered video frame", seconds=60)
    def close():
        tap_owned("Kapat ve konumu kaydet")
        until(lambda: own(tree(), "Aile profilleri"), "return to profile home")
        until(lambda: stage_clean() and side_root_empty(), "archive and sidecar session root cleanup", seconds=30)
    open_zip(good)
    until(lambda: own(tree(), CHOOSER) and own(tree(), "episode1.srt") and own(tree(), "episode2.srt"),
          "explicit two-entry chooser")
    assert not sidecars(), "sidecar published before selection"
    until(lambda: live_stage_matches((fixture_dir / good).read_bytes()), "exact staged ZIP bytes before choice")
    tap_owned("episode2.srt")
    first_frame()
    until(exact_selected_text, "exact second-entry normalized UTF8 sidecar")
    until(stage_clean, "private archive stage cleaned")
    capture_screen("phone-zip-playback")
    tap_owned("Ses ve altyazı seçimi")
    # The existing explicit-sidecar preference must select the actual text track.
    reveal_selected_external()
    capture_screen("phone-zip-track")
    tap_owned("Tamam")
    close()
    print("PASS explicit second ZIP entry reaches selected native text track and cleans on close", flush=True)
    open_zip(good)
    until(lambda: own(tree(), CHOOSER), "ZIP chooser for explicit skip")
    tap_owned(SKIP)
    first_frame()
    assert not sidecars(), "skip prepared an unexpected sidecar"
    close()
    print("PASS explicit ZIP skip renders video without a prepared sidecar", flush=True)
    open_zip(bad)
    first_frame()
    until(lambda: own(tree(), "Altyazı okunamadı veya desteklenmiyor. Video altyazısız açılıyor."),
          "invalid archive reported without playback failure")
    assert not sidecars(), "unsafe archive published a sidecar"
    close()
    print("PASS unsafe ZIP rejected, video renders and private storage cleaned", flush=True)
    # Actual foreground loss during an unresolved chooser. No selected text
    # or persisted playback record may be created from this pending request.
    before = phone["snapshot"]()
    assert before is not None, "missing persisted baseline"
    open_zip(good)
    until(lambda: own(tree(), CHOOSER) and own(tree(), "episode2.srt"), "pending ZIP selection before HOME")
    assert not sidecars(), "unexpected published sidecar"
    until(lambda: live_stage_matches((fixture_dir / good).read_bytes()), "exact live staged ZIP before HOME")
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    until(lambda: stage_clean() and side_root_empty(), "background cancellation releases both roots", seconds=35)
    phone["launch"]()
    until(lambda: own(tree(), "Aile profilleri") and not own(tree(), CHOOSER), "resumed household, canceled chooser absent")
    assert phone["snapshot"]() == before, "pending ZIP request changed persisted household state"
    print("PASS background cancels unresolved ZIP selection without publication or archive change", flush=True)
    if os.environ.get("ZIP_REQUIRE_RECOVERY") == "1":
        # Run only against the new combined APK. Do not manufacture its lease
        # marker or remove an orphan in the harness. Exercise actual SIGKILL.
        assert lease_names() == {"owner.lock"}
        open_zip(good)
        until(lambda: own(tree(), CHOOSER), "chooser before abrupt process loss")
        tap_owned("episode2.srt")
        first_frame()
        until(exact_selected_text, "actual owned subtitle before abrupt process loss")
        old = sidecars()[0]
        marker = lease_marker(old)
        assert marker and lease_names() == {"owner.lock", marker}
        assert not exists(PLAIN_SENTINEL_ROOT)
        adb("shell", "run-as", PACKAGE, "mkdir", PLAIN_SENTINEL_ROOT)
        # Fixed synthetic content and fixed path; no input from the device.
        adb("shell", f"run-as {PACKAGE} sh -c 'printf plain-ci-preserved > {PLAIN_SENTINEL}'")
        assert adb("shell", "run-as", PACKAGE, "cat", PLAIN_SENTINEL).stdout == "plain-ci-preserved"
        ids = process_ids()
        assert len(ids) == 1, "Expected one exact main app process"
        old_pid = next(iter(ids))
        adb("shell", "run-as", PACKAGE, "kill", "-9", old_pid)
        until(lambda: old_pid not in process_ids(), "actual main process death", seconds=20)
        assert exists(old) and lease_names() == {"owner.lock", marker}, "No actual retained orphan"
        phone["launch"]()
        until(lambda: process_ids() and old_pid not in process_ids(), "new app process", seconds=20)
        open_zip(good)
        until(lambda: own(tree(), CHOOSER) and own(tree(), "episode2.srt"), "fresh chooser after process death")
        until(lambda: not exists(old) and not exists(old.rsplit("/",1)[0]), "marked orphan recovered by application")
        names = lease_names()
        assert len(names) == 2 and "owner.lock" in names and marker not in names
        assert adb("shell", "run-as", PACKAGE, "cat", PLAIN_SENTINEL).stdout == "plain-ci-preserved"
        adb("shell", "run-as", PACKAGE, "rm", PLAIN_SENTINEL)
        adb("shell", "run-as", PACKAGE, "rmdir", PLAIN_SENTINEL_ROOT)
        tap_owned("episode2.srt")
        first_frame()
        until(exact_selected_text, "new exact subtitle after process recovery")
        capture_screen("phone-zip-recovered")
        close()
        assert lease_names() == {"owner.lock"}
        print("PASS abrupt main process death recovers only marked ZIP root and fresh playback", flush=True)

class Helpers(unittest.TestCase):
    def test_exact_lease_marker(self):
        root = SIDE_ROOT + "/00000000-0000-4000-8000-000000000001/"
        self.assertEqual(lease_marker(root + "archive-srt-123.srt"), "lease-00000000-0000-4000-8000-000000000001")
        for value in (root + "plain.srt", root + "../archive-srt-123.srt",
                      root + "archive-srt-123.srt.extra", SIDE_ROOT + "/bad/archive-srt-123.srt"):
            self.assertIsNone(lease_marker(value))
    def test_fixture(self):
        with zipfile.ZipFile(io.BytesIO(archive_bytes())) as z:
            self.assertEqual(z.namelist(), ["episode1.srt", "episode2.srt"])
            self.assertEqual(z.read("episode2.srt"), SECOND.encode())
            self.assertEqual(z.testzip(), None)
            self.assertTrue(all(e.compress_type == zipfile.ZIP_DEFLATED and e.external_attr >> 16 == 0o100600 for e in z.infolist()))
        with zipfile.ZipFile(io.BytesIO(archive_bytes(True))) as z:
            self.assertEqual(z.namelist()[0], "../bad.srt")
    def test_ownership(self):
        root = ET.fromstring('<hierarchy><node package="other.app" text="episode2.srt" enabled="true" clickable="true" bounds="[0,0][100,40]"/><node package="'+PACKAGE+'" enabled="true" clickable="true" bounds="[0,40][100,80]"><node package="'+PACKAGE+'" text="episode2.srt"/></node></hierarchy>')
        self.assertEqual(own_target(root, "episode2.srt"), (50,60))
        root[1].set("enabled","false")
        self.assertIsNone(own_target(root, "episode2.srt"))
    def test_native_track(self):
        root = ET.fromstring('<hierarchy><node package="'+PACKAGE+'" text="Seçili: 1 · Harici altyazı · application/x-subrip" bounds="[0,0][100,40]"/></hierarchy>')
        self.assertTrue(selected_external(root))
        root[0].set("package","other.app")
        self.assertFalse(selected_external(root))
        root[0].set("package",PACKAGE)
        root[0].set("text","1 · Harici altyazı · application/x-subrip")
        self.assertFalse(selected_external(root))
        root[0].set("text","Seçili: 1 · Sahte Harici altyazı · application/x-subrip")
        self.assertFalse(selected_external(root))
        root[0].set("text","Seçili: 1 · Harici altyazı · application/x-subrip")
        root[0].set("bounds","[0,0][0,0]")
        self.assertFalse(selected_external(root))
    def test_live_stage_inventory(self):
        self.assertEqual(live_stage_path("owner.lock\nstage-123\n"), STAGE_ROOT + "/stage-123/archive.bin")
        for listing in ("", "owner.lock\n", "owner.lock\nstage-1\nstage-2\n",
                        "owner.lock\nother\n", "owner.lock\nstage-../escape\n"):
            self.assertIsNone(live_stage_path(listing))
    def test_exact_localized_zip_actions(self):
        for label in (ACTION, CHOOSER, SKIP):
            for value in alternatives(label):
                root = ET.Element("hierarchy")
                n = ET.SubElement(root, "node", package=PACKAGE, text=value,
                                  clickable="true", enabled="true", bounds="[0,0][100,40]")
                self.assertTrue(own(root, label))
                self.assertEqual(own_target(root, label), (50,20))
                n.set("package","other.app")
                self.assertFalse(own(root, label))
                self.assertIsNone(own_target(root, label))
                n.set("package",PACKAGE)
                n.set("text",value + " extra")
                self.assertFalse(own(root, label))
            self.assertEqual(len(alternatives(label)),2)
        root = ET.Element("hierarchy")
        for value in alternatives(ACTION):
            ET.SubElement(root, "node", package=PACKAGE, text=value,
                          clickable="true", enabled="true", bounds="[0,0][100,40]")
        with self.assertRaises(AssertionError):
            own(root,ACTION)
        with self.assertRaises(AssertionError):
            own_target(root,ACTION)
    def test_downloads_breadcrumb_is_not_a_drawer_target(self):
        root = ET.fromstring('<hierarchy><node package="com.google.android.documentsui" text="Downloads" enabled="true" bounds="[0,0][100,40]"/></hierarchy>')
        self.assertIsNone(downloads_drawer_target(root))
        ET.SubElement(root, "node", package="com.google.android.documentsui", text="Open from", bounds="[0,0][100,50]")
        drawer = ET.SubElement(root, "node", package="com.google.android.documentsui",
                               enabled="true", attrib={"class":"android.widget.ListView"}, bounds="[0,50][500,900]")
        row = ET.SubElement(drawer, "node", package="com.google.android.documentsui", text="Downloads",
                            enabled="true", bounds="[96,231][468,260]")
        self.assertEqual(downloads_drawer_target(root), (282,245))
        row.set("package", "other.app")
        self.assertIsNone(downloads_drawer_target(root))

    def test_picker_ownership(self):
        root = ET.fromstring('<hierarchy><node package="other.app" text="archive.zip" enabled="true" clickable="true" bounds="[0,0][100,40]"/><node package="com.google.android.documentsui" enabled="true" clickable="true" bounds="[0,40][100,80]"><node package="com.google.android.documentsui" text="archive.zip"/></node></hierarchy>')
        self.assertEqual(owned_target(root,"archive.zip",PICKER_PACKAGES),(50,60))
        root[1][0].set("package","com.android.documentsui")
        self.assertIsNone(owned_target(root,"archive.zip",PICKER_PACKAGES))

if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        unittest.main(argv=[sys.argv[0]], verbosity=2)
    elif not sys.argv[1:]:
        run()
    else:
        raise SystemExit("Unexpected arguments")
