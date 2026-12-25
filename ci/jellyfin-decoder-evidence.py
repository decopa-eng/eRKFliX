"""Strict stage-scoped decoder callback evidence on disposable Jellyfin UI tests.
Not proof of physical output, pixel detail or hardware decoding.
"""
import os
import re
from pathlib import Path

DECODER = re.compile(r"decoder_initialized name=([A-Za-z0-9._-]{1,128})")
GEOMETRY = re.compile(r"(decoder_input|reported_video_size) size=(unknown|[1-9][0-9]{0,4}x[1-9][0-9]{0,4})")

def parse_stage(raw, width, height):
    expected = f"{width}x{height}"
    decoder = None
    input_seen = reported_seen = frame_seen = False
    for row in raw.splitlines():
        row = row.strip()
        if not row or re.fullmatch(r"-+ beginning of (main|system|crash|events)", row):
            continue
        name = DECODER.fullmatch(row)
        geometry = GEOMETRY.fullmatch(row)
        if name:
            assert name[1] != "unknown", "Unknown actual decoder"
            decoder = name[1]
            frame_seen = False
        elif geometry:
            assert geometry[2] == expected, "Unexpected or unknown observed video size"
            if geometry[1] == "decoder_input":
                input_seen = True
                frame_seen = False
            else:
                reported_seen = True
        elif row == "first_frame_observed":
            if decoder and input_seen:
                frame_seen = True
        else:
            raise AssertionError("Unexpected decoder evidence record")
    if decoder and input_seen and reported_seen and frame_seen:
        return {"decoder": decoder, "decoder_input": expected, "reported_video_size": expected,
                "first_frame_observed": True}
    return None


class StageEvidence:
    def __init__(self, adb, package, role, directory="evidence"):
        assert os.environ.get("CI") == "true" and os.environ.get("ANDROID_SERIAL") == "emulator-5554"
        assert package == "com.decopa.erkvision.debug" and role in ("phone", "tv")
        assert adb("shell", "getprop", "ro.kernel.qemu").stdout.strip() == "1"
        self.adb, self.package, self.role = adb, package, role
        self.directory = Path(directory)
        self.directory.mkdir(parents=True, exist_ok=True)
        self.pid = None
        self.stage = None
        self.completed = set()

    def _pid(self):
        pid = self.adb("shell", "pidof", self.package).stdout.strip()
        assert re.fullmatch(r"[1-9][0-9]*", pid), "Expected exactly one main app process"
        return pid

    def begin(self, width, height):
        assert self.stage is None and (width,height) in {(1280,720),(640,360)}
        assert (width,height) not in self.completed, "Repeated source stage"
        self.pid = self._pid()
        self.adb("logcat", "-c")
        assert self._pid() == self.pid, "App process changed before selection"
        self.stage = (width,height)

    def observe(self):
        assert self.stage is not None and self._pid() == self.pid, "App process changed during selection"
        width,height = self.stage
        raw = self.adb("logcat", "-d", "-v", "raw", "--pid="+self.pid,
                       "-s", "eRKVISION.VideoEvidence:I", "*:S").stdout
        assert self._pid() == self.pid, "App process changed during evidence capture"
        (self.directory / f"{self.role}-{width}x{height}-decoder.txt").write_text(raw)
        return parse_stage(raw,width,height)

    def finish(self, width, height, play_method, until):
        assert self.stage == (width,height) and play_method == "DirectPlay", "Exact-source DirectPlay required"
        result = until(self.observe, f"actual {width}x{height} decoder evidence", 30)
        assert result["decoder_input"] == result["reported_video_size"] == f"{width}x{height}"
        self.completed.add(self.stage)
        self.stage = None
        print(f"PASS {self.role} independent decoder input and reported size {width}x{height}; first frame; decoder={result['decoder']}", flush=True)
        return result

    def assert_complete(self):
        assert self.stage is None and self.completed == {(1280,720),(640,360)}
