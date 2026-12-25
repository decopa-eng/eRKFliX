"""Actual installed debug product: closed TMDB settings and healthy-file inspection.
Run only after the ZIP scenario on the dedicated disposable CI emulator.
No credential, network request, recovery reset, app clear or media mutation.
"""
import os
import re
import runpy
import subprocess
import sys
import time
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

zip_ui = runpy.run_path(str(Path(__file__).with_name("integrated-zip-phone-smoke.py")))
phone = zip_ui["phone"]
PACKAGE = zip_ui["PACKAGE"]
adb, tree, until = (phone[k] for k in ("adb", "tree", "until"))
SETTINGS = "TMDB ayarları ve kaynak bildirimi"
PENDING = "Resmî logo ve ürün doğrulaması tamamlanana kadar bağlantı kapalıdır."
DISABLED = "TMDB erişimi kapalı"
CREDITS = "This product uses the TMDB API but is not endorsed or certified by TMDB."
INSPECT = "TMDB eşleştirme dosyasını denetle"
HEALTHY = "Dosya sağlam veya henüz mevcut değil. Hiçbir eşleştirme silinmedi."
FORBIDDEN = {"API Read Access Token", "TMDB erişimine izin ver", "TMDB erişimi açık",
             "TMDB film / dizi eşleştirme", "Bozuk dosyayı sıfırla"}
PRIVATE = ("no_backup/tmdb-token-v1.enc", "no_backup/tmdb-token-v1.enc.bak",
           "no_backup/tmdb-token-v1.enc.new", "no_backup/tmdb-bindings-v1.json")

def observe(root):
    if root is None:
        return set()
    labels = {value for n in root.iter("node")
              if n.get("package") == PACKAGE and phone["center"](n.get("bounds", ""))
              for value in (n.get("text"), n.get("content-desc")) if value}
    assert not labels & FORBIDDEN, "Unexpected visible product admission/reset control"
    return labels

def phone_reveal(label):
    for direction in (1, -1):
        for _ in range(9):
            root = until(tree, "actual product household hierarchy", seconds=15)
            if label in observe(root):
                return
            for n in root.iter("node"):
                if n.get("package") != PACKAGE or n.get("scrollable") != "true":
                    continue
                m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
                if not m:
                    continue
                x1, y1, x2, y2 = map(int, m.groups())
                if y2-y1 < 120 or x2 <= x1:
                    continue
                x = (x1+x2)//2
                top, bottom = y1+(y2-y1)//5, y2-(y2-y1)//5
                start, end = (bottom, top) if direction == 1 else (top, bottom)
                adb("shell", "input", "swipe", str(x), str(start), str(x), str(end), "400")
                time.sleep(.5)
                break
            else:
                break
    until(lambda: label in observe(tree()), "actual product label " + label, seconds=15)

def screenshot(target, stage):
    assert target in ("phone", "tv") and stage in ("settings", "healthy")
    data = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True,
                          check=True, timeout=20).stdout
    assert 10000 < len(data) <= 32*1024*1024 and data[:8] == b"\x89PNG\r\n\x1a\n" and data[12:16] == b"IHDR"
    dimensions = (int.from_bytes(data[16:20], "big"), int.from_bytes(data[20:24], "big"))
    assert dimensions == ((1080,1920) if target == "phone" else (1920,1080)), dimensions
    Path("evidence").mkdir(exist_ok=True)
    Path("evidence", f"tmdb-product-{target}-{stage}.png").write_bytes(data)

def assert_no_private_records():
    for path in PRIVATE:
        assert not zip_ui["exists"](path), "Unexpected device-local TMDB credential or binding: " + path

def run(target):
    assert target in ("phone", "tv")
    assert os.environ.get("CI") == "true" and os.environ.get("ANDROID_SERIAL") == "emulator-5554"
    assert adb("shell", "getprop", "ro.kernel.qemu").stdout.strip() == "1"
    # ZIP has already created real synthetic profiles. Preserve them byte-semantically.
    before = phone["snapshot"]()
    assert before and before.get("activeId") and before.get("profiles")
    assert_no_private_records()
    if target == "tv":
        tv = runpy.run_path(str(Path(__file__).with_name("integrated-zip-tv-smoke.py")))
        assert tv["has_tv_feature"](adb("shell", "pm", "list", "features").stdout)
        def reveal(label):
            tv["explore"](lambda root: label in observe(root), "TMDB product " + label)
        def activate(label):
            def focused(root):
                observe(root)
                return tv["owned_focus"](root, label)
            tv["explore"](focused, "TMDB product action " + label)
            root = until(tree, "focused TMDB product action")
            observe(root)
            assert tv["owned_focus"](root, label)
            tv["key"](23)
    else:
        reveal = phone_reveal
        def activate(label):
            reveal(label)
            zip_ui["tap_owned"](label)

    activate(SETTINGS)
    # Positive, actual installed-product labels across the bounded scroll area;
    # forbidden controls checked in every observed viewport, not an absence
    # claim about content outside the accessibility hierarchy.
    for label in (CREDITS, PENDING, DISABLED):
        reveal(label)
    screenshot(target, "settings")
    activate(INSPECT)
    reveal(HEALTHY)
    screenshot(target, "healthy")
    assert phone["snapshot"]() == before
    assert_no_private_records()
    print("PASS actual product TMDB closed settings and healthy-file inspection preserve profile and private records", flush=True)

class Checks(unittest.TestCase):
    def test_only_visible_owned_controls(self):
        root = ET.Element("hierarchy")
        ET.SubElement(root, "node", package=PACKAGE, text=DISABLED, bounds="[0,0][100,40]")
        ET.SubElement(root, "node", package="other.app", text=PENDING, bounds="[0,0][100,40]")
        ET.SubElement(root, "node", package=PACKAGE, text=CREDITS, bounds="[0,0][0,0]")
        assert observe(root) == {DISABLED}
        assert observe(None) == set()
    def test_forbidden_visible_controls_fail(self):
        for label in FORBIDDEN:
            root = ET.Element("hierarchy")
            n = ET.SubElement(root, "node", package=PACKAGE, text=label, bounds="[0,0][100,40]")
            with self.assertRaises(AssertionError):
                observe(root)
            n.set("text", "")
            n.set("content-desc", label)
            with self.assertRaises(AssertionError):
                observe(root)
            n.set("bounds", "[0,0][0,0]")
            assert observe(root) == set()

if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        unittest.main(argv=[sys.argv[0]], verbosity=2)
    elif len(sys.argv) == 2:
        run(sys.argv[1])
    else:
        raise SystemExit("Expected phone, tv or --self-test")
