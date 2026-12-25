"""Disposable CI only: same-signer synthetic application upgrade, no real product data."""
import hashlib
import os
from pathlib import Path
import re
import subprocess
import sys
import time

PACKAGE = "dev.erkvision.fixture.continuity"
ACTIVITY = PACKAGE + "/.ContinuityActivity"

def adb(*args, timeout=30):
    return subprocess.run(["adb","-s","emulator-5554",*args], check=True,
                          capture_output=True,text=True,timeout=timeout).stdout

def apk_hash():
    rows = adb("shell","pm","path",PACKAGE).splitlines()
    assert len(rows)==1 and re.fullmatch(r"package:/data/app/[A-Za-z0-9_./+=~-]+/base\.apk",rows[0])
    path = rows[0].removeprefix("package:")
    assert ".." not in path.split("/")
    row = adb("shell","sha256sum",path).split()
    assert len(row)==2 and row[1]==path and re.fullmatch(r"[a-f0-9]{64}",row[0])
    return row[0]

def file_hash(path):
    with Path(path).open("rb") as f:
        return hashlib.file_digest(f,"sha256").hexdigest()

def observe(version, mode):
    # Clear only disposable emulator log buffer, never application data.
    adb("logcat","-c")
    out=adb("shell","am","start","-W","-S","-n",ACTIVITY,"--es","mode",mode,timeout=60)
    assert "Status: ok" in out, out
    deadline=time.monotonic()+30
    while time.monotonic()<deadline:
        log=adb("logcat","-d","-s","ContinuityFixture:I","*:S")
        if "FAIL fixture invariant" in log:
            raise AssertionError(log[-3000:])
        markers=re.findall(r"PASS version=(\d+) uid=(\d+) private=([a-f0-9]{64}) sealed=([a-f0-9]{64})",log)
        if markers:
            assert len(set(markers))==1
            found=markers[0]
            assert int(found[0])==version
            print("PASS actual fixture",mode,version,"uid",found[1],"private",found[2],"sealed",found[3],flush=True)
            return found[1:]
        time.sleep(1)
    raise AssertionError("Missing actual application marker")

def main(old,new):
    assert os.environ.get("CI")=="true" and os.environ.get("ANDROID_SERIAL")=="emulator-5554"
    assert adb("shell","getprop","ro.kernel.qemu").strip()=="1"
    assert adb("shell","getprop","sys.boot_completed").strip()=="1"
    assert adb("shell","getprop","ro.build.version.sdk").strip()=="35"
    assert not adb("shell","pm","list","packages",PACKAGE).strip()
    old_hash,new_hash=file_hash(old),file_hash(new)
    assert old_hash!=new_hash
    assert "Success" in adb("install",old,timeout=180)
    assert apk_hash()==old_hash
    before=observe(100,"seed")
    assert observe(100,"verify")==before
    assert "Success" in adb("install","-r",new,timeout=180)
    assert apk_hash()==new_hash
    assert observe(200,"verify")==before
    assert observe(200,"verify")==before
    assert apk_hash()==new_hash
    print("PASS same-signer actual Android update preserves UID, preferences, private file and Keystore ciphertext across restart",flush=True)

if __name__=="__main__":
    if len(sys.argv)!=3:
        raise SystemExit("Expected two fixture APK paths")
    main(*sys.argv[1:])
