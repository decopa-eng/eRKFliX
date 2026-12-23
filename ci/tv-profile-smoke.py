"""D-pad-only household profile smoke on a disposable Android TV emulator."""
import runpy
import sys
import time
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

phone = runpy.run_path(str(Path(__file__).with_name("phone-profile-smoke.py")))
adb = phone["adb"]
tree = phone["tree"]
snapshot = phone["snapshot"]
until = phone["until"]
expect_state = phone["expect_state"]
names = phone["names"]
PACKAGE = phone["PACKAGE"]
NAMES = phone["NAMES"]


def focused_matches(root, label, editable=False):
    """Match only a currently focused node or its own merged semantics."""
    for node in root.iter("node"):
        if node.get("focused") != "true" or node.get("enabled") == "false":
            continue
        if editable and node.get("class") == "android.widget.EditText":
            return True
        if any(label in (n.get("text"), n.get("content-desc")) for n in node.iter("node")):
            return True
    return False


def focus_signature(root):
    return tuple((n.get("text"), n.get("content-desc"), n.get("class"), n.get("bounds"))
                 for n in root.iter("node") if n.get("focused") == "true")


def entered_name(root, name):
    return root is not None and any(
        n.get("class") == "android.widget.EditText" and n.get("text") == name
        for n in root.iter("node")
    )


def dump_ui(root, reason):
    # Synthetic CI emulator only. Preserve the actual labels and focus states on failure.
    print("TV UI diagnostic:", reason, flush=True)
    if root is not None:
        for n in root.iter("node"):
            if n.get("text") or n.get("content-desc") or n.get("focused") == "true":
                print({k: n.get(k) for k in
                       ("text", "content-desc", "class", "focused", "enabled", "bounds")},
                      flush=True)


def key(code):
    # Explicitly inject a remote-control source, not the default keyboard source.
    adb("shell", "input", "dpad", "keyevent", str(code))
    time.sleep(0.25)


def focus(label, editable=False):
    root = until(tree, "TV accessibility hierarchy")
    if focused_matches(root, label, editable):
        return
    # Traverse the actual focus graph with a remote, not coordinate taps.
    # Reverse directions at boundaries; repeated states bound the scan.
    for direction in (20, 19, 22, 21, 20, 19):
        seen = set()
        for _ in range(18):
            key(direction)
            root = until(tree, "TV focus update")
            if focused_matches(root, label, editable):
                return
            signature = focus_signature(root)
            if signature in seen:
                break
            seen.add(signature)
    dump_ui(root, "D-pad could not focus: " + label)
    # Capture actual window and IME state on the disposable CI device.
    # No fallback click, key injection or synthetic success.
    for command in (("window", "windows"), ("input_method",), ("input",)):
        try:
            info = adb("shell", "dumpsys", *command, check=False).stdout
            lines = [line.strip() for line in info.splitlines()
                     if any(key in line for key in ("mCurrentFocus", "mFocusedApp", "mInputShown",
                         "mIsInputViewShown", "mServedView", "FocusedWindow", "FocusedApplications",
                         "FocusedWindows", "mCurMethodId", "mShowRequested", "DispatchEnabled"))]
            print("TV focus diagnostic", command[0], lines[:80], flush=True)
        except Exception as error:
            print("TV focus diagnostic unavailable", type(error).__name__, flush=True)
    raise AssertionError("D-pad could not focus: " + label)


def click(label):
    focus(label)
    key(23)


def enter_name(name):
    focus("Profil adı", editable=True)
    # The field is already focused. DPAD_CENTER can select a virtual-keyboard
    # key (observed extra "q" in run 51450956728). Inject hardware text only.
    adb("shell", "input", "text", name)
    try:
        until(lambda: entered_name(tree(), name), "TV editable field contains " + name, seconds=20)
    except AssertionError:
        dump_ui(tree(), "name entry failed before save")
        raise
    print("PASS TV name input: " + name, flush=True)
    # The exact name is present. Do not send Enter/Back based on stale IME flags:
    # run 51452505794 left the app and opened Google TV setup after those keys.
    # The following click() must navigate the actual focus graph and save.
    if not entered_name(tree(), name):
        dump_ui(tree(), "name not present before D-pad save")
        raise AssertionError("TV name disappeared before D-pad save")


def run():
    # This intentionally clears only the debug app in the fresh CI emulator.
    adb("shell", "pm", "clear", PACKAGE)
    phone["launch"]()
    expected = set()
    for name in NAMES:
        enter_name(name)
        click("Profil ekle")
        expected.add(name)
        expect_state(lambda s: names(s) == expected, "TV persist " + name)
        print("PASS TV D-pad create " + name, flush=True)
    before = snapshot()
    assert before and len({p["id"] for p in before["profiles"]}) == 4
    adb("shell", "am", "force-stop", PACKAGE)
    phone["launch"]()
    assert expect_state(lambda s: names(s) == set(NAMES), "TV restart") == before
    print("PASS TV restart preserves four profiles", flush=True)
    click("SmokeTwo")
    selected = expect_state(lambda s: any(
        p["id"] == s.get("activeId") and p["name"] == "SmokeTwo"
        for p in s["profiles"]), "TV select profile")
    print("PASS TV D-pad profile switch", flush=True)
    click("Profili sil")
    click("Profili sil")
    final = expect_state(lambda s: names(s) == set(NAMES) - {"SmokeTwo"}, "TV confirmed delete")
    assert selected["activeId"] not in {p["id"] for p in final["profiles"]}
    assert final["activeId"] in {p["id"] for p in final["profiles"]}
    adb("shell", "am", "force-stop", PACKAGE)
    phone["launch"]()
    assert expect_state(lambda s: names(s) == set(NAMES) - {"SmokeTwo"}, "TV final restart") == final
    print("PASS TV deletion preserves remaining profiles across restart", flush=True)


class FocusTests(unittest.TestCase):
    def test_focused_merged_label(self):
        root = ET.fromstring('<hierarchy><node focused="true" enabled="true"><node text="Profil ekle"/></node><node text="SmokeTwo" focused="false"/></hierarchy>')
        self.assertTrue(focused_matches(root, "Profil ekle"))
        self.assertFalse(focused_matches(root, "SmokeTwo"))

    def test_unfocused_or_disabled_is_not_a_match(self):
        root = ET.fromstring('<hierarchy><node focused="false" text="Profili sil"/><node focused="true" enabled="false" text="Profili sil"/></hierarchy>')
        self.assertFalse(focused_matches(root, "Profili sil"))

    def test_entered_name_requires_editable_field(self):
        root = ET.fromstring('<hierarchy><node class="android.widget.TextView" text="SmokeOne"/><node class="android.widget.EditText" text="SmokeTwo"/></hierarchy>')
        self.assertFalse(entered_name(root, "SmokeOne"))
        self.assertTrue(entered_name(root, "SmokeTwo"))
        self.assertFalse(entered_name(None, "SmokeTwo"))

    def test_editable_focus_and_signature(self):
        root = ET.fromstring('<hierarchy><node focused="true" enabled="true" class="android.widget.EditText" bounds="[1,2][3,4]"/></hierarchy>')
        self.assertTrue(focused_matches(root, "Profil adı", editable=True))
        self.assertEqual(len(focus_signature(root)), 1)


if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        unittest.main(argv=[sys.argv[0]], verbosity=2)
    elif not sys.argv[1:]:
        run()
    else:
        raise SystemExit("Unexpected arguments")
