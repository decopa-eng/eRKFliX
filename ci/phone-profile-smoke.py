"""Fresh-install household profile smoke test on a disposable Android emulator."""
import json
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


def visible(label):
    root = tree()
    return root is not None and any(
        label in (n.get("text"), n.get("content-desc")) for n in root.iter("node")
    )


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
        tap("Profil adı")
        adb("shell", "input", "text", name)
        # Hide the keyboard before tapping a potentially lower button.
        adb("shell", "input", "keyevent", "4")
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


class HarnessTests(unittest.TestCase):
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
    elif not sys.argv[1:]:
        run()
    else:
        raise SystemExit("Unexpected arguments")
