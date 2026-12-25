"""Synthetic TV ZIP acceptance; no coordinate taps or personal devices.
Actual DocumentsUI availability and native track evidence are mandatory.
"""
import os
from pathlib import Path
import runpy
import sys
import time
import unittest
import xml.etree.ElementTree as ET

directory = Path(__file__).parent
zip_ui = runpy.run_path(str(directory / "integrated-zip-phone-smoke.py"))
tv = runpy.run_path(str(directory / "tv-profile-smoke.py"))
phone = zip_ui["phone"]
PACKAGE = zip_ui["PACKAGE"]
adb, tree, until, key = (tv[k] for k in ("adb", "tree", "until", "key"))

def owner(package, picker):
    return package in zip_ui["PICKER_PACKAGES"] if picker else package == PACKAGE

def owned_focus(root, label, picker=False):
    if root is None:
        return False
    labels = (label,) if picker else zip_ui["alternatives"](label)
    for node in root.iter("node"):
        if not owner(node.get("package", ""), picker) or node.get("focused") != "true" or node.get("enabled") == "false":
            continue
        for child in node.iter("node"):
            if owner(child.get("package", ""), picker) and child.get("enabled") != "false" and any(value in (child.get("text"), child.get("content-desc")) for value in labels):
                return True
    return False

def state(root, picker):
    return (tv["focus_signature"](root), tuple(
        (n.get("text"), n.get("content-desc"), n.get("bounds")) for n in root.iter("node")
        if owner(n.get("package", ""), picker) and (n.get("text") or n.get("content-desc"))))

def explore(predicate, description, picker=False):
    # Explore actual observed focus transitions, bounded by both edges and time.
    # Do not infer direction inverses, use touch, or launch an alternative picker.
    deadline = time.monotonic() + 90
    root = until(tree, "TV ZIP focus hierarchy", seconds=15)
    edges = {}
    for _ in range(64):
        if predicate(root):
            return
        if time.monotonic() >= deadline:
            break
        before = state(root, picker)
        direction = tv["next_direction"](before, edges)
        if direction is None:
            break
        key(direction)
        root = until(tree, "TV ZIP focus update", seconds=15)
        edges[(before, direction)] = state(root, picker)
    tv["dump_ui"](root, "TV ZIP target not reached: " + description)
    raise AssertionError("D-pad target not reached: " + description)

def focus(label, picker=False):
    explore(lambda root: owned_focus(root, label, picker), label, picker)

def click(label, picker=False):
    focus(label, picker)
    assert owned_focus(tree(), label, picker), "focus identity changed before OK"
    key(23)

def pick(filename):
    until(phone["document_picker_visible"], "TV actual system document picker (required)", seconds=30)
    root = until(tree, "TV document picker hierarchy")
    if not any(owner(n.get("package", ""), True) and filename in (n.get("text"), n.get("content-desc")) for n in root.iter("node")):
        # Navigate the stock picker by D-pad only; missing picker/roots is a blocker.
        click("Show roots", True)
        click("Downloads", True)
    click(filename, True)

def has_tv_feature(features):
    return "feature:android.software.leanback" in {line.strip() for line in features.splitlines()}

def known_stub(output):
    return any(line.strip() in (
        "com.android.tv.frameworkpackagestubs/.Stubs$DocumentsStub",
        "com.android.tv.frameworkpackagestubs/com.android.tv.frameworkpackagestubs.Stubs$DocumentsStub"
    ) for line in output.splitlines())

PICKER_ERROR = "Cihazda uygun dosya seçici yok veya dosyaya erişilemiyor."

def blocked_picker_visible(root, adjacent=False):
    # Old candidates put the error above the household header. New candidates
    # reveal it beside the actual focused media action without moving focus.
    anchor = (owned_focus(root, zip_ui["ACTION"]) if adjacent
              else zip_ui["own"](root, "Aile profilleri"))
    return (anchor and
            zip_ui["own"](root, PICKER_ERROR) and
            not zip_ui["own"](root, zip_ui["CHOOSER"]) and
            not zip_ui["own"](root, zip_ui["FIRST_FRAME"]))

def run():
    assert os.environ.get("CI") == "true" and os.environ.get("ANDROID_SERIAL") == "emulator-5554"
    assert adb("shell", "getprop", "ro.kernel.qemu").stdout.strip() == "1"
    # Google TV images need not use a "tv" token in ro.build.characteristics.
    # The same platform feature was required by the existing TV setup script.
    features = adb("shell", "pm", "list", "features").stdout
    assert has_tv_feature(features), "Android Leanback feature missing"
    print("Verified Android TV Leanback feature on disposable emulator", flush=True)
    adb("shell", "pm", "clear", PACKAGE)
    tv["launch_tv"]()
    tv["enter_name"]("ZipTvSmoke")
    click("Profil ekle")
    tv["expect_state"](lambda s: tv["names"](s) == {"ZipTvSmoke"}, "TV ZIP synthetic profile")
    if os.environ.get("ZIP_REQUIRE_RECOVERY") == "1":
        # AndroidX OpenDocument sets type */* and carries specific MIME
        # values in extras. Query the equivalent filter, not a video-only
        # filter. Exact known stub is a capability failure, not playback.
        resolved = adb("shell", "cmd package resolve-activity --brief -a android.intent.action.OPEN_DOCUMENT -t '*/*'").stdout
        print("Actual document intent resolver:", resolved.strip(), flush=True)
        if known_stub(resolved):
            adjacent = os.environ.get("ZIP_PICKER_ADJACENT") == "1"
            if adjacent:
                # Require the real action focus and absence of a stale error
                # immediately before one activation. Do not navigate after OK:
                # the new product must reveal its own error and retain focus.
                focus(zip_ui["ACTION"])
                before = until(tree, "focused ZIP action before unavailable picker")
                assert owned_focus(before, zip_ui["ACTION"])
                assert not zip_ui["own"](before, PICKER_ERROR)
                assert not zip_ui["own"](before, zip_ui["CHOOSER"])
                assert not zip_ui["own"](before, zip_ui["FIRST_FRAME"])
                assert not zip_ui["sidecars"]()
                key(23)
                until(lambda: blocked_picker_visible(tree(), adjacent=True),
                      "actual adjacent picker error and retained ZIP action focus", seconds=30)
            else:
                explore(lambda root: zip_ui["own"](root, "Aile profilleri"),
                        "household header before unavailable-picker request")
                assert not zip_ui["own"](tree(), PICKER_ERROR)
                click(zip_ui["ACTION"])
                explore(blocked_picker_visible, "actual app reports unavailable document picker")
            root = until(tree, "visible household after blocked picker")
            assert blocked_picker_visible(root, adjacent=adjacent)
            assert not zip_ui["sidecars"]()
            zip_ui["capture_screen"]("tv-zip-picker-blocked")
            if adjacent:
                print("PASS actual adjacent TV picker error retains ZIP action focus", flush=True)
            print("PASS actual TV D-pad rejects known DocumentsStub and shows access error", flush=True)
            print("TV_PLAYBACK_BLOCKED: no usable system document picker", flush=True)
            return
    video, archive = "erkvision-zip-tv-video.mp4", "erkvision-zip-tv-good.zip"
    remote = "/sdcard/Download/"
    adb("shell", "mkdir", "-p", remote)
    adb("push", os.environ["SMOKE_VIDEO"], remote + video, timeout=60)
    fixture = Path(os.environ["RUNNER_TEMP"]) / archive
    fixture.write_bytes(zip_ui["archive_bytes"]())
    adb("push", str(fixture), remote + archive)
    for name in (video, archive):
        adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
            "-d", "file://" + remote + name, check=False)
    click(zip_ui["ACTION"])
    pick(video)
    pick(archive)
    until(lambda: zip_ui["own"](tree(), zip_ui["CHOOSER"]), "actual TV ZIP chooser")
    until(lambda: owned_focus(tree(), "episode1.srt"), "initial TV focus on first entry without activation", seconds=15)
    assert not zip_ui["sidecars"](), "initial focus must not publish a subtitle"
    until(lambda: zip_ui["live_stage_matches"](fixture.read_bytes()), "exact TV staged ZIP before choice")
    click("episode2.srt")
    until(lambda: zip_ui["own"](tree(), zip_ui["FIRST_FRAME"]), "actual TV first video frame", seconds=60)
    until(zip_ui["exact_selected_text"], "TV second entry exact normalized UTF8")
    until(zip_ui["stage_clean"], "TV archive stage cleanup")
    zip_ui["capture_screen"]("tv-zip-playback")
    click("Ses ve altyazı seçimi")
    # D-pad traversal only; inspect selected track without pressing OK on it.
    explore(zip_ui["selected_external"], "actual TV selected native external track")
    zip_ui["capture_screen"]("tv-zip-track")
    click("Tamam")
    click("Kapat ve konumu kaydet")
    until(lambda: zip_ui["own"](tree(), "Aile profilleri"), "TV returns to profile home")
    until(lambda: zip_ui["stage_clean"]() and zip_ui["side_root_empty"](), "TV ZIP close cleanup", seconds=30)
    print("PASS D-pad initial focus, explicit second ZIP selection, selected native text track and cleanup", flush=True)

class FocusTests(unittest.TestCase):
    def test_blocked_picker_requires_visible_owned_error(self):
        root = ET.Element("hierarchy")
        def node(text, package=PACKAGE, bounds="[0,0][100,40]"):
            return ET.SubElement(root, "node", package=package, text=text, bounds=bounds)
        node("Aile profilleri")
        err = node(PICKER_ERROR, bounds="[0,0][0,0]")
        self.assertFalse(blocked_picker_visible(root))
        err.set("bounds", "[0,40][100,80]")
        err.set("package", "other.app")
        self.assertFalse(blocked_picker_visible(root))
        err.set("package", PACKAGE)
        self.assertTrue(blocked_picker_visible(root))
        chooser = node(zip_ui["CHOOSER"])
        self.assertFalse(blocked_picker_visible(root))
        root.remove(chooser)
        node(zip_ui["FIRST_FRAME"])
        self.assertFalse(blocked_picker_visible(root))

    def test_adjacent_error_requires_real_action_focus(self):
        root = ET.Element("hierarchy")
        action = ET.SubElement(root, "node", package=PACKAGE, text=zip_ui["ACTION"],
                               focused="true", enabled="true", bounds="[0,0][100,40]")
        err = ET.SubElement(root, "node", package=PACKAGE, text=PICKER_ERROR,
                            bounds="[0,40][100,80]")
        self.assertTrue(blocked_picker_visible(root, adjacent=True))
        self.assertFalse(blocked_picker_visible(root))
        action.set("focused", "false")
        self.assertFalse(blocked_picker_visible(root, adjacent=True))
        action.set("focused", "true")
        err.set("package", "other.app")
        self.assertFalse(blocked_picker_visible(root, adjacent=True))
        err.set("package", PACKAGE)
        chooser = ET.SubElement(root, "node", package=PACKAGE, text=zip_ui["CHOOSER"],
                                bounds="[0,80][100,120]")
        self.assertFalse(blocked_picker_visible(root, adjacent=True))
        root.remove(chooser)
        action.set("enabled", "false")
        self.assertFalse(blocked_picker_visible(root, adjacent=True))

    def test_exact_stub_component(self):
        self.assertTrue(known_stub("priority=0\ncom.android.tv.frameworkpackagestubs/.Stubs$DocumentsStub\n"))
        self.assertTrue(known_stub("com.android.tv.frameworkpackagestubs/com.android.tv.frameworkpackagestubs.Stubs$DocumentsStub"))
        self.assertFalse(known_stub("com.android.documentsui/.files.FilesActivity"))
        self.assertFalse(known_stub("com.android.tv.frameworkpackagestubs/.Stubs$DocumentsStubFake"))

    def test_exact_tv_feature(self):
        self.assertTrue(has_tv_feature("feature:android.software.leanback\r\nfeature:android.hardware.type.television\n"))
        self.assertFalse(has_tv_feature("feature:android.software.leanback_only\n"))
        self.assertFalse(has_tv_feature("feature:android.hardware.touchscreen\n"))

    def test_app_owned_focus(self):
        root = ET.fromstring(f'<hierarchy><node package="{PACKAGE}" focused="true" enabled="true"><node package="{PACKAGE}" text="episode2.srt"/></node></hierarchy>')
        self.assertTrue(owned_focus(root, "episode2.srt"))
        self.assertFalse(owned_focus(root, "episode1.srt"))
        self.assertFalse(owned_focus(root, "episode2.srt", True))
        root[0][0].set("package", "other.app")
        self.assertFalse(owned_focus(root, "episode2.srt"))
        root[0][0].set("package", PACKAGE)
        root[0].set("enabled", "false")
        self.assertFalse(owned_focus(root, "episode2.srt"))
    def test_exact_localized_focus(self):
        root = ET.Element("hierarchy")
        n = ET.SubElement(root, "node", package=PACKAGE, focused="true", enabled="true",
                          text="Open video with ZIP subtitle (experimental)")
        self.assertTrue(owned_focus(root,zip_ui["ACTION"]))
        n.set("text",zip_ui["ACTION"])
        self.assertTrue(owned_focus(root,zip_ui["ACTION"]))
        n.set("text",zip_ui["ACTION"] + " extra")
        self.assertFalse(owned_focus(root,zip_ui["ACTION"]))
        n.set("text",zip_ui["ACTION"])
        n.set("package","other.app")
        self.assertFalse(owned_focus(root,zip_ui["ACTION"]))
    def test_picker_focus(self):
        root = ET.fromstring('<hierarchy><node package="com.google.android.documentsui" focused="true" enabled="true" text="archive.zip"/></hierarchy>')
        self.assertTrue(owned_focus(root, "archive.zip", True))
        self.assertFalse(owned_focus(root, "archive.zip"))
        root[0].set("focused", "false")
        self.assertFalse(owned_focus(root, "archive.zip", True))
        self.assertFalse(owned_focus(None, "archive.zip", True))

if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        unittest.main(argv=[sys.argv[0]], verbosity=2)
    elif not sys.argv[1:]:
        run()
    else:
        raise SystemExit("Unexpected arguments")
