"""Disposable Android emulator only: actual independent stage-owner processes.
No real devices, user files, broad process search or arbitrary process signals.
"""
import os
from pathlib import Path
import re
import subprocess
import sys
import time

assert os.environ.get("CI") == "true"
assert os.environ.get("ANDROID_SERIAL") == "emulator-5554"
assert len(sys.argv) == 3 and sys.argv[1] in ("28", "35")
evidence = Path("evidence")
evidence.mkdir(exist_ok=True)
def adb(*args, timeout=15, check=True):
    result = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    if check and result.returncode != 0:
        print("Synthetic adb failure:", result.returncode, result.stderr[-4096:].decode("utf-8",errors="replace"), flush=True)
        result.check_returncode()
    return result
def shell(command, **kw):
    return adb("shell", command, **kw)
assert adb("shell", "getprop", "ro.kernel.qemu").stdout.strip() == b"1"
assert adb("shell", "getprop", "ro.build.version.sdk").stdout.strip() == sys.argv[1].encode()
# mktemp creates a unique test-only namespace; owner lock lives in a subdir.
remote = shell("mktemp -d /data/local/tmp/erk-owner-process-XXXXXXXX").stdout.decode().strip()
assert re.fullmatch(r"/data/local/tmp/erk-owner-process-[A-Za-z0-9]+", remote)
root = remote + "/root"
jar = remote + "/probe.zip"
shell("mkdir -m 700 " + root)
adb("push", sys.argv[2], jar, timeout=30)
# env is an executable; exec CLASSPATH=... is not a shell assignment.
prefix = "env CLASSPATH=" + jar + " app_process /system/bin SubtitleStageOwnerProbe "
holder = None
pid = None
try:
    with (evidence / "android-holder.txt").open("wb") as log:
        holder = subprocess.Popen(["adb", "shell",
            "echo $$ > " + remote + "/holder.pid; exec " + prefix + "hold " + root],
            stdout=log, stderr=subprocess.STDOUT)
        deadline = time.monotonic() + 30
        while time.monotonic() < deadline:
            data = (evidence / "android-holder.txt").read_bytes()
            if b"READY owner holds staged archive" in data:
                break
            if holder.poll() is not None:
                print("Synthetic holder exit:", holder.returncode, flush=True)
                print(data[-4096:].decode("utf-8",errors="replace"), flush=True)
                raise AssertionError("holder exited before ready")
            time.sleep(.25)
        else:
            print((evidence / "android-holder.txt").read_bytes()[-4096:].decode("utf-8",errors="replace"),flush=True)
            raise AssertionError("holder did not become ready")
        assert b"PASS same JVM duplicate owner blocked before cross-process check" in data
        raw = shell("cat " + remote + "/holder.pid").stdout.strip()
        assert re.fullmatch(rb"[1-9][0-9]{0,9}", raw)
        pid = raw.decode()
        # Verify PID identity from this exact launch before using it.
        def identity():
            result = adb("exec-out", "cat", "/proc/" + pid + "/cmdline", check=False)
            return result.returncode == 0 and all(x in result.stdout.split(b"\0") for x in
                [b"SubtitleStageOwnerProbe", b"hold", root.encode()])
        assert identity(), "cannot establish exact holder process identity"
        def snapshot():
            result = shell("find " + root + " -mindepth 2 -maxdepth 2 -type f -name archive.bin")
            paths = result.stdout.decode().splitlines()
            assert len(paths) == 1 and re.fullmatch(re.escape(root) + r"/stage-[0-9]{1,20}/archive\.bin", paths[0])
            return paths[0], adb("exec-out", "cat", paths[0]).stdout
        before = snapshot()
        assert before[1] == b"\x01\x02\x03"
        blocked = shell(prefix + "busy " + root, timeout=20)
        (evidence / "android-contender.txt").write_bytes(blocked.stdout + blocked.stderr)
        assert b"PASS independent owner blocked" in blocked.stdout
        assert holder.poll() is None and identity() and snapshot() == before
        print("PASS Android independent process blocked and active bytes retained", flush=True)
        # Signal only our verified disposable process; never a real app.
        assert identity()
        shell("kill -9 " + pid)
        rc = holder.wait(timeout=15)
        assert rc == 137, "expected remote SIGKILL exit, got " + str(rc)
        assert not identity(), "holder still running"
        assert snapshot() == before, "expected unswept orphan"
        recovered = shell(prefix + "recover " + root, timeout=20)
        (evidence / "android-recovery.txt").write_bytes(recovered.stdout + recovered.stderr)
        assert b"PASS killed owner orphan recovered" in recovered.stdout
        assert shell("ls -A " + root).stdout.strip() == b"owner.lock"
        # Product-research owner root must be empty after removing only the
        # persistent test lock. Do not use recursive cleanup on this root.
        shell("rm " + root + "/owner.lock && rmdir " + root)
        shell("test ! -e " + root + " && test ! -L " + root)
        print("PASS Android owner root clean after recovery", flush=True)
        # The outer namespace belongs exclusively to this disposable test,
        # not the archive owner. Android may create runtime/cache files next
        # to the probe. Record residual top-level names before harness cleanup;
        # the exact API28 residual was not recorded by the previous run.
        shell("rm " + jar + " " + remote + "/holder.pid")
        residual = shell("ls -A " + remote).stdout
        assert len(residual) <= 8192, "unexpected test namespace listing"
        (evidence / "android-test-namespace-residual.txt").write_bytes(residual)
        print("Synthetic harness namespace residual:", repr(residual.decode("utf-8",errors="replace")), flush=True)
        assert re.fullmatch(r"/data/local/tmp/erk-owner-process-[A-Za-z0-9]+", remote)
        assert adb("shell", "getprop", "ro.kernel.qemu").stdout.strip() == b"1"
        # Only the exact fresh mktemp namespace on the disposable emulator.
        # No product-root recursion, no external path, no glob.
        shell("test -d " + remote + " && test ! -L " + remote + " && rm -rf -- " + remote + " && test ! -e " + remote + " && test ! -L " + remote)
        print("PASS Android killed owner orphan recovered and namespace cleaned", flush=True)
finally:
    # On any failure, stop only our local adb child. Workflow shuts down the
    # disposable emulator; never search for or kill an unverified remote PID.
    if holder is not None and holder.poll() is None:
        holder.terminate()
        try:
            holder.wait(timeout=5)
        except subprocess.TimeoutExpired:
            holder.kill()
            holder.wait(timeout=5)
