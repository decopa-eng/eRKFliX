"""Trusted synthetic phone ZIP UI acceptance; exact candidate supplied by future replay.
Never run against a personal device. No user files or production data.
"""
import os
import re
import runpy
import sys
import unittest
import zipfile
import io
from pathlib import Path
import xml.etree.ElementTree as ET

phone = runpy.run_path(str(Path(__file__).with_name("phone-profile-smoke.py")))
PACKAGE = phone["PACKAGE"]
adb, tree, until = (phone[k] for k in ("adb", "tree", "until"))
ACTION = "ZIP altyazıyla video aç (deneysel)"
CHOOSER = "ZIP arşivinden altyazı seç"
SKIP = "Altyazısız devam et"
FIRST_FRAME = "İlk görüntü alındı · Video boyutu: 640 × 360"
FIRST = "1\n00:00:01,000 --> 00:02:50,000\nBirinci bölüm.\n"
SECOND = "1\n00:00:01,000 --> 00:02:50,000\nİkinci bölüm, İstanbul.\n"
SIDE_ROOT = "cache/erkvision-local-subtitles"
STAGE_ROOT = "cache/erkvision-manual-zip-v1"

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
    return phone["own_visible_text"](root, text)

def own_target(root, label):
    if root is None:
        return None
    parents = {child: parent for parent in root.iter() for child in parent}
    for node in root.iter("node"):
        if node.get("package") != PACKAGE or label not in (node.get("text"), node.get("content-desc")):
            continue
        current = node
        while current is not None and current.get("package") == PACKAGE and current.get("enabled") != "false":
            if current.get("clickable") == "true" and current.get("enabled") == "true":
                pos = phone["center"](current.get("bounds", ""))
                if pos:
                    return pos
            current = parents.get(current)
    return None

def tap_owned(label):
    pos = until(lambda: own_target(tree(), label), "owned ZIP action " + label, seconds=40)
    adb("shell", "input", "tap", str(pos[0]), str(pos[1]))

def stage_clean():
    result = adb("shell", "run-as", PACKAGE, "ls", "-A", STAGE_ROOT, check=False)
    return result.returncode == 0 and result.stdout.strip() == "owner.lock"

def sidecars():
    result = adb("shell", "run-as", PACKAGE, "find", SIDE_ROOT, "-type", "f", check=False)
    if result.returncode != 0:
        if "No such file" in result.stderr:
            return []
        raise AssertionError("cannot inspect synthetic subtitle cache")
    return result.stdout.splitlines()

def exact_selected_text():
    paths = sidecars()
    if len(paths) != 1 or not re.fullmatch(re.escape(SIDE_ROOT) + r"/[0-9a-f-]{36}/archive-srt-[0-9]+\.srt", paths[0]):
        return False
    result = adb("shell", "run-as", PACKAGE, "cat", paths[0], check=False)
    return result.returncode == 0 and result.stdout == SECOND

def selected_external(root):
    return root is not None and any(n.get("package") == PACKAGE and
        n.get("text", "").startswith("Seçili: ") and "Harici altyazı" in n.get("text", "")
        and " · " in n.get("text", "") for n in root.iter("node"))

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
        adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
            "-d", "file://" + remote + name, check=False)

    def pick(name):
        until(phone["document_picker_visible"], "actual DocumentsUI picker")
        if not phone["visible"](name):
            phone["open_downloads"]()
        phone["tap"](name, scroll=False)
    def open_zip(name):
        phone["reveal_household_text"](ACTION, "explicit debug ZIP action")
        tap_owned(ACTION)
        pick(video)
        pick(name)
    def first_frame():
        until(lambda: own(tree(), FIRST_FRAME), "actual first rendered video frame", seconds=60)
    def close():
        tap_owned("Kapat ve konumu kaydet")
        until(lambda: own(tree(), "Aile profilleri"), "return to profile home")
        until(lambda: stage_clean() and not sidecars(), "archive and sidecar cleanup", seconds=30)
    open_zip(good)
    until(lambda: own(tree(), CHOOSER) and own(tree(), "episode1.srt") and own(tree(), "episode2.srt"),
          "explicit two-entry chooser")
    assert not sidecars(), "sidecar published before selection"
    tap_owned("episode2.srt")
    first_frame()
    until(exact_selected_text, "exact second-entry normalized UTF8 sidecar")
    until(stage_clean, "private archive stage cleaned")
    tap_owned("Ses ve altyazı seçimi")
    # The existing explicit-sidecar preference must select the actual text track.
    until(lambda: selected_external(tree()), "selected native external subtitle track")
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

class Helpers(unittest.TestCase):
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
        root = ET.fromstring('<hierarchy><node package="'+PACKAGE+'" text="Seçili: 1 · Harici altyazı · application/x-subrip"/></hierarchy>')
        self.assertTrue(selected_external(root))
        root[0].set("package","other.app")
        self.assertFalse(selected_external(root))
        root[0].set("package",PACKAGE)
        root[0].set("text","1 · Harici altyazı · application/x-subrip")
        self.assertFalse(selected_external(root))

if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        unittest.main(argv=[sys.argv[0]], verbosity=2)
    elif not sys.argv[1:]:
        run()
    else:
        raise SystemExit("Unexpected arguments")
