"""Verify Android rejects the exact incompatible debug update without losing synthetic data.

Exclusive disposable CI emulator only; no uninstall, pm clear, signing or key access.
"""
import hashlib
import os
from pathlib import Path
import re
import runpy
import sys

phone = runpy.run_path(str(Path(__file__).with_name("phone-profile-smoke.py")))
adb = phone["adb"]
package = phone["PACKAGE"]

def apk_digest():
    paths = adb("shell", "pm", "path", package).stdout.splitlines()
    assert len(paths) == 1
    assert re.fullmatch(r"package:/data/app/[A-Za-z0-9_./+=~-]+/base\.apk", paths[0])
    path = paths[0].removeprefix("package:")
    assert ".." not in path.split("/")
    row = adb("shell", "sha256sum", path, timeout=90).stdout.split()
    assert len(row) == 2 and row[1] == path and re.fullmatch(r"[a-f0-9]{64}", row[0])
    return row[0]

def digest(path):
    with Path(path).open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()

def main(old, new):
    assert os.environ.get("CI") == "true"
    assert os.environ.get("ANDROID_SERIAL") == "emulator-5554"
    assert adb("shell", "getprop", "ro.kernel.qemu").stdout.strip() == "1"
    assert adb("shell", "getprop", "sys.boot_completed").stdout.strip() == "1"
    assert adb("shell", "pm", "list", "packages", package).stdout.strip() == ""
    old_hash, new_hash = digest(old), digest(new)
    assert old_hash != new_hash
    assert "Success" in adb("install", old, timeout=180).stdout
    assert apk_digest() == old_hash
    phone["launch"]()
    for name in ("UpdateFixtureOne", "UpdateFixtureTwo"):
        phone["enter_profile_name"](name)
        phone["tap"]("Profil ekle")
        phone["expect_state"](lambda state: name in phone["names"](state), "persist synthetic " + name)
    before = phone["snapshot"]()
    assert before and len(before["profiles"]) == 2
    # Android must reject the actual normal replacement. Do not bypass signature
    # checks or install with a different package name.
    result = adb("install", "-r", new, timeout=180, check=False)
    print(result.stdout[:2000], result.stderr[:2000], flush=True)
    assert result.returncode != 0
    assert "INSTALL_FAILED_UPDATE_INCOMPATIBLE" in result.stdout + result.stderr
    assert apk_digest() == old_hash
    assert phone["snapshot"]() == before
    adb("shell", "am", "force-stop", package)
    phone["launch"]()
    assert phone["snapshot"]() == before
    assert apk_digest() == old_hash
    print("PASS actual incompatible debug update rejected; original APK and two synthetic profiles preserved", flush=True)

if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("Expected previous and successor verified APK paths")
    main(*sys.argv[1:])
