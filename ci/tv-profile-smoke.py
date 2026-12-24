"""D-pad-only household profile smoke on a disposable Android TV emulator."""
from collections import deque
import re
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
        n.get("package") == PACKAGE and n.get("class") == "android.widget.EditText" and n.get("text") == name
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


DIRECTIONS = (20, 22, 19, 21)


def navigation_state(root):
    # Include visible app labels and geometry so scroll movement is not confused
    # with a repeated focused node. Only local synthetic CI hierarchies are used.
    viewport = tuple((n.get("text"), n.get("content-desc"), n.get("bounds"))
                     for n in root.iter("node") if n.get("package") == PACKAGE
                     and (n.get("text") or n.get("content-desc")))
    return focus_signature(root), viewport


def next_direction(state, edges):
    """Find a known route to an untried edge, without assuming inverse keys work."""
    queue = deque([(state, None)])
    visited = {state}
    while queue:
        current, first = queue.popleft()
        for direction in DIRECTIONS:
            if (current, direction) not in edges:
                return first if first is not None else direction
        for direction in DIRECTIONS:
            target = edges[(current, direction)]
            if target not in visited:
                visited.add(target)
                queue.append((target, first if first is not None else direction))
    return None


def explore_focus(root, label, editable=False):
    # Follow observed edges only. An unexpected transition is learned from the
    # next real hierarchy, not inferred or treated as successful traversal.
    edges = {}
    for _ in range(64):
        if focused_matches(root, label, editable):
            return root
        state = navigation_state(root)
        direction = next_direction(state, edges)
        if direction is None:
            break
        key(direction)
        root = until(tree, "TV mixed-direction focus update")
        edges[(state, direction)] = navigation_state(root)
    return root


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
    print("TV trying bounded mixed-direction focus traversal:", label, flush=True)
    root = explore_focus(root, label, editable)
    if focused_matches(root, label, editable):
        return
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


def ime_visibility(input_dump, window_dump):
    # Prefer actual display policy/source state; ignore initial control visibility.
    policy = re.findall(r"(?m)^\s*mIsImeShowing=(true|false)\b", window_dump)
    sources = re.findall(r"\bInsetsSource\s+(?:id=\S+\s+)?(?:mType|type)=ime\b[^\n]*?\b(?:mVisible|visible)=(true|false)\b", window_dump)
    shown = re.findall(r"\bmInputShown=(true|false)\b", input_dump)
    view_shown = re.findall(r"\bmIsInputViewShown=(true|false)\b", input_dump)
    input_agrees = shown and view_shown and len(set(shown + view_shown)) == 1
    authoritative = policy + sources
    if authoritative and len(set(authoritative)) == 1:
        return authoritative[0] == "true"
    # Observed TV floating IME: policy=false, actual source visible=true (zero inset
    # height), and both IME service/view shown flags true. An overlay need not resize
    # the app. Only this exact corroborated OPEN case permits a single Back.
    if (policy and set(policy) == {"false"} and sources and set(sources) == {"true"}
            and input_agrees and shown[0] == "true"):
        return True
    if not authoritative and input_agrees:
        return shown[0] == "true"
    return None


def ime_state():
    # Use the activity display dump recorded in the failed replay evidence.
    window = adb("shell", "dumpsys", "activity", "activities", check=False)
    input_method = adb("shell", "dumpsys", "input_method", check=False)
    return ime_visibility(input_method.stdout if input_method.returncode == 0 else "",
                          window.stdout if window.returncode == 0 else "")


def name_and_hub_visible(root, name):
    return entered_name(root, name) and any(
        node.get("package") == PACKAGE and node.get("text") == "Profil ekle"
        for node in root.iter("node")
    )


def stable_ime_state(observe, timeout=10):
    # During an IME animation, display sources and policy may temporarily disagree.
    # Require two consecutive known observations before navigating or dismissing.
    deadline = time.monotonic() + timeout
    previous = None
    while time.monotonic() < deadline:
        current = observe()
        if current is not None and current == previous:
            return current
        previous = current
        time.sleep(0.35)
    return None


def dismiss_open_keyboard(name):
    state = stable_ime_state(ime_state)
    print("TV IME before dismissal:", state, flush=True)
    if state is True:
        # Guard even the single Back with the current app and exact pending input.
        if not name_and_hub_visible(until(tree, "TV hub before keyboard dismissal"), name):
            raise AssertionError("Exact name or app hub missing before Back")
        key(4)
        previous = None
        def hidden_with_hub():
            nonlocal previous
            visibility = ime_state()
            root = tree()
            observation = (visibility, name_and_hub_visible(root, name))
            if observation != previous:
                print("TV IME after dismissal (visible, exact hub):", observation, flush=True)
                previous = observation
            return observation == (False, True)
        until(hidden_with_hub, "TV keyboard hidden and exact name retained in household hub", seconds=25)
        print("PASS TV open keyboard dismissed without leaving household hub", flush=True)
    elif state is None:
        print("TV IME visibility unknown after settling; no speculative Back injected", flush=True)
        dump_ui(tree(), "IME visibility unresolved")
        for command in (("activity", "activities"), ("input_method",)):
            info = adb("shell", "dumpsys", *command, check=False).stdout
            print("TV IME unresolved", command[0], [
                line.strip() for line in info.splitlines()
                if any(term in line for term in ("mIsImeShowing=", "type=ime ", "mInputShown=", "mIsInputViewShown="))
            ][:80], flush=True)
        raise AssertionError("IME visibility did not settle")
    else:
        print("TV keyboard already hidden; no Back injected", flush=True)


def retryable_name_value(root):
    if root is None or not any(n.get("package") == PACKAGE and n.get("text") == "Profil ekle" for n in root.iter("node")):
        return None
    fields = [n for n in root.iter("node") if n.get("package") == PACKAGE
              and n.get("class") == "android.widget.EditText" and n.get("focused") == "true"
              and n.get("enabled") == "true"]
    if len(fields) != 1:
        return None
    value = fields[0].get("text", "")
    # Only a bounded, synthetic ASCII value in the focused name editor can be replaced.
    return value if re.fullmatch(r"[A-Za-z]{1,32}", value) else None


def enter_name(name):
    focus("Profil adı", editable=True)
    # The field is already focused. DPAD_CENTER can select a virtual-keyboard
    # key (observed extra "q" in run 51450956728). Inject hardware text only.
    adb("shell", "input", "text", name)
    try:
        until(lambda: entered_name(tree(), name), "TV editable field contains " + name, seconds=20)
    except AssertionError:
        root = tree()
        wrong = retryable_name_value(root)
        if wrong is None or wrong == name:
            dump_ui(root, "name entry failed before save")
            raise
        print("TV synthetic name input mismatch; one paced hardware-text retry:", wrong, flush=True)
        # Clear only the verified focused editable value; never click save before exact match.
        adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
        for _ in wrong:
            adb("shell", "input", "keyevent", "KEYCODE_DEL")
            time.sleep(0.12)
        def empty_editor():
            root = tree()
            if root is None or not any(n.get("package") == PACKAGE and n.get("text") == "Profil ekle" for n in root.iter("node")):
                return False
            fields = [n for n in root.iter("node") if n.get("package") == PACKAGE and
                      n.get("class") == "android.widget.EditText" and n.get("focused") == "true" and
                      n.get("enabled") == "true"]
            return len(fields) == 1 and fields[0].get("text", "") in ("", "Profil adı")
        until(empty_editor, "TV focused editor cleared", seconds=15)
        for char in name:
            adb("shell", "input", "text", char)
            time.sleep(0.35)
        until(lambda: entered_name(tree(), name), "TV exact name after paced retry", seconds=20)
    print("PASS TV name input: " + name, flush=True)
    # Screenshot from 51464537146 shows the keyboard still open after hardware text.
    dismiss_open_keyboard(name)
    if not name_and_hub_visible(tree(), name):
        dump_ui(tree(), "name or household hub not present before D-pad save")
        raise AssertionError("TV name or hub disappeared before D-pad save")


def own_household(root):
    return root is not None and any(n.get("package") == PACKAGE and n.get("text") == "Aile profilleri"
                                    for n in root.iter("node"))


def google_tv_setup(root):
    return root is not None and any(
        n.get("package") == "com.google.android.apps.tv.launcherx"
        and n.get("text") == "Set up Google TV" for n in root.iter("node")
    )


def launch_tv():
    # An ordinary explicit activity start, with a single bounded retry only when
    # the documented launcher/setup screen obscures the app on this CI emulator.
    for attempt in (1, 2):
        # Do not block on ActivityManager's -W drawn callback: a previous
        # restart timed out there before the actual UI was inspected.
        result = adb("shell", "am", "start", "-n", phone["ACTIVITY"], timeout=45, check=False)
        print("TV launch", attempt, result.returncode, result.stdout.strip(), result.stderr.strip(), flush=True)
        if result.returncode != 0 or re.search(r"(?im)^\s*(?:Error|Exception):", result.stdout + result.stderr):
            raise AssertionError("TV explicit activity start failed")
        deadline = time.monotonic() + 90
        while time.monotonic() < deadline:
            root = tree()
            if own_household(root):
                return
            time.sleep(1)
        root = tree()
        if attempt == 1 and google_tv_setup(root):
            # Do not retry over a crash or an arbitrary screen. No launcher setup,
            # sign-in, package disablement, reset or coordinate input is performed.
            crash = adb("logcat", "-b", "crash", "-d", check=False).stdout
            if re.search(r"Process: " + re.escape(PACKAGE) + r"(?:,|\s|:)", crash):
                raise AssertionError("App crash recorded during TV launch")
            dump_ui(root, "Google TV setup obscured explicit launch; one bounded retry")
        else:
            break
    phone["diagnose_timeout"]("TV own household after explicit launch")
    raise AssertionError("TV app did not reach its own household screen")


def run():
    # This intentionally clears only the debug app in the fresh CI emulator.
    adb("shell", "pm", "clear", PACKAGE)
    launch_tv()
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
    launch_tv()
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
    launch_tv()
    assert expect_state(lambda s: names(s) == set(NAMES) - {"SmokeTwo"}, "TV final restart") == final
    print("PASS TV deletion preserves remaining profiles across restart", flush=True)


class FocusTests(unittest.TestCase):
    def test_launch_screen_identity_requires_own_package(self):
        own = ET.fromstring(f'<hierarchy><node package="{PACKAGE}" text="Aile profilleri"/></hierarchy>')
        setup = ET.fromstring('<hierarchy><node package="com.google.android.apps.tv.launcherx" text="Set up Google TV"/></hierarchy>')
        unrelated = ET.fromstring('<hierarchy><node package="other.app" text="Set up Google TV"/><node package="other.app" text="Aile profilleri"/></hierarchy>')
        self.assertTrue(own_household(own))
        self.assertTrue(google_tv_setup(setup))
        self.assertFalse(own_household(setup))
        self.assertFalse(own_household(unrelated))
        self.assertFalse(google_tv_setup(unrelated))
        self.assertFalse(google_tv_setup(None))

    def test_mixed_focus_planner_uses_observed_routes_not_inverse_assumptions(self):
        # A reaches B only via down, B reaches A via right, all B edges known.
        # A's right is unexplored; return right from B rather than assume up.
        edges = {("A", 20): "B", ("B", 20): "B", ("B", 22): "A",
                 ("B", 19): "B", ("B", 21): "B"}
        self.assertEqual(22, next_direction("B", edges))
        self.assertEqual(22, next_direction("A", edges))
        for direction in DIRECTIONS:
            edges[("A", direction)] = "A" if direction != 20 else "B"
        self.assertIsNone(next_direction("B", edges))

    def test_navigation_state_distinguishes_scroll_with_same_focus(self):
        def root(bounds):
            return ET.fromstring(f'<hierarchy><node package="{PACKAGE}" focused="true" bounds="[1,2][3,4]"/><node package="{PACKAGE}" text="Profili sil" bounds="{bounds}"/></hierarchy>')
        self.assertNotEqual(navigation_state(root("[0,0][10,10]")),
                            navigation_state(root("[0,20][10,30]")))

    def test_focused_merged_label(self):
        root = ET.fromstring('<hierarchy><node focused="true" enabled="true"><node text="Profil ekle"/></node><node text="SmokeTwo" focused="false"/></hierarchy>')
        self.assertTrue(focused_matches(root, "Profil ekle"))
        self.assertFalse(focused_matches(root, "SmokeTwo"))

    def test_unfocused_or_disabled_is_not_a_match(self):
        root = ET.fromstring('<hierarchy><node focused="false" text="Profili sil"/><node focused="true" enabled="false" text="Profili sil"/></hierarchy>')
        self.assertFalse(focused_matches(root, "Profili sil"))

    def test_paced_retry_requires_own_focused_editor_and_save_label(self):
        root = ET.fromstring(f'<hierarchy><node package="{PACKAGE}" class="android.widget.EditText" focused="true" enabled="true" text="Smom"/><node package="{PACKAGE}" text="Profil ekle"/></hierarchy>')
        self.assertEqual("Smom", retryable_name_value(root))
        self.assertIsNone(retryable_name_value(None))
        for wrong in ('focused="false"', 'enabled="false"', 'text="Profil adı"', 'text="Smom!"'):
            attr = wrong.split("=")[0]
            source = ET.tostring(root, encoding="unicode")
            source = re.sub(attr + r'="[^"]*"', wrong, source, count=1)
            self.assertIsNone(retryable_name_value(ET.fromstring(source)))
        self.assertIsNone(retryable_name_value(ET.fromstring(ET.tostring(root, encoding="unicode").replace(PACKAGE, "other.app"))))

    def test_entered_name_requires_editable_field(self):
        root = ET.fromstring(f'<hierarchy><node package="{PACKAGE}" class="android.widget.TextView" text="SmokeOne"/><node package="{PACKAGE}" class="android.widget.EditText" text="SmokeTwo"/></hierarchy>')
        self.assertFalse(entered_name(root, "SmokeOne"))
        self.assertTrue(entered_name(root, "SmokeTwo"))
        self.assertFalse(entered_name(None, "SmokeTwo"))

    def test_ime_visibility_prefers_actual_insets_and_rejects_conflicting_flags(self):
        self.assertTrue(ime_visibility("mInputShown=false mIsInputViewShown=false",
                                       "InsetsSource type=ime frame=[0,0][1,1] visible=true"))
        self.assertFalse(ime_visibility("mInputShown=true mIsInputViewShown=true",
                                        "InsetsSource mType=ime mFrame=[0,0][1,1] mVisible=false"))
        self.assertTrue(ime_visibility("mInputShown=true mIsInputViewShown=true", ""))
        self.assertIsNone(ime_visibility("mInputShown=true mIsInputViewShown=false", ""))
        self.assertIsNone(ime_visibility("mInputShown=true", ""))

    def test_stable_visibility_waits_through_transient_unknown(self):
        samples = iter([None, True, None, True, True])
        self.assertTrue(stable_ime_state(lambda: next(samples), timeout=5))
        self.assertFalse(stable_ime_state(lambda: False, timeout=2))
        self.assertIsNone(stable_ime_state(lambda: None, timeout=0.1))

    def test_actual_replay_policy_and_source_agree_despite_stale_control(self):
        dump = """    mIsImeShowing=false
    mImeHeight=0
        InsetsSource id=3 type=ime frame=[0,0][0,0] visibleFrame=[0,1080][1920,1080] visible=false flags= sideHint=NONE boundingRects=null
        mControl=InsetsSourceControl mId=3 mType=ime mInitiallyVisible=true
"""
        self.assertFalse(ime_visibility("mInputShown=true mIsInputViewShown=true", dump))
        self.assertTrue(ime_visibility("", dump.replace("mIsImeShowing=false", "mIsImeShowing=true").replace(" visible=false", " visible=true")))
        self.assertIsNone(ime_visibility("", dump.replace("mIsImeShowing=false", "mIsImeShowing=true")))

    def test_observed_floating_ime_requires_corroborating_shown_flags(self):
        dump = """mIsImeShowing=false
InsetsSource id=3 type=ime frame=[0,1080][1920,1080] visibleFrame=[0,1080][1920,1080] visible=true flags= sideHint=NONE boundingRects=null
mSource=InsetsSource id=3 type=ime frame=[0,1080][1920,1080] visible=true
"""
        self.assertTrue(ime_visibility("mInputShown=true mIsInputViewShown=true", dump))
        self.assertIsNone(ime_visibility("mInputShown=true mIsInputViewShown=false", dump))
        self.assertIsNone(ime_visibility("mInputShown=false mIsInputViewShown=false", dump))
        self.assertIsNone(ime_visibility("", dump))
        self.assertIsNone(ime_visibility("mInputShown=true mIsInputViewShown=true",
            dump + "\nInsetsSource id=4 type=ime visible=false"))
        self.assertIsNone(ime_visibility("mInputShown=false mIsInputViewShown=false",
            "mIsImeShowing=true\nInsetsSource id=3 type=ime visible=false"))

    def test_hub_requires_exact_editable_text_and_own_save_button(self):
        root = ET.fromstring(f'<hierarchy><node package="{PACKAGE}" class="android.widget.EditText" text="SmokeOne"/><node package="{PACKAGE}" text="Profil ekle"/></hierarchy>')
        self.assertTrue(name_and_hub_visible(root, "SmokeOne"))
        self.assertFalse(name_and_hub_visible(root, "SmokeTwo"))
        self.assertFalse(name_and_hub_visible(None, "SmokeOne"))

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
