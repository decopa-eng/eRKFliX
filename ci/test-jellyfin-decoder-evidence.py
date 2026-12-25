"""Offline adversarial tests; never connect to Android or Jellyfin."""
import runpy
from pathlib import Path
import unittest
import os
from tempfile import TemporaryDirectory
from types import SimpleNamespace
from unittest.mock import patch

module = runpy.run_path(str(Path(__file__).with_name("jellyfin-decoder-evidence.py")))
parse = module["parse_stage"]
StageEvidence = module["StageEvidence"]
D = "decoder_initialized name=c2.goldfish.h264.decoder"
I = "decoder_input size=1280x720"
S = "reported_video_size size=1280x720"
F = "first_frame_observed"

class EvidenceTest(unittest.TestCase):
    def parse(self, *rows):
        return parse("\n".join(rows),1280,720)

    def test_normal_order(self):
        self.assertEqual(self.parse(I,D,S,F)["decoder_input"], "1280x720")

    def test_alternate_callback_order(self):
        self.assertTrue(self.parse(D,I,F,S)["first_frame_observed"])

    def test_logcat_header_and_crlf(self):
        self.assertIsNotNone(parse("\r\n".join(["--------- beginning of main",D,I,S,F]),1280,720))

    def test_missing_required_records(self):
        rows = [D,I,S,F]
        for index in range(len(rows)):
            self.assertIsNone(self.parse(*(rows[:index]+rows[index+1:])))

    def test_stale_first_frame(self):
        self.assertIsNone(self.parse(F,D,I,S))
        self.assertIsNone(self.parse(D,F,I,S))
        self.assertIsNone(self.parse(D,I,S,F,D))
        self.assertIsNone(self.parse(D,I,S,F,I))

    def test_reinitialization_with_fresh_frame(self):
        self.assertIsNotNone(self.parse(D,I,S,F,D,F))

    def test_conflicting_geometry(self):
        for row in ("decoder_input size=640x360","reported_video_size size=640x360",
                    "decoder_input size=unknown","reported_video_size size=unknown"):
            with self.assertRaises(AssertionError):
                self.parse(D,I,S,F,row)

    def test_unknown_decoder(self):
        with self.assertRaises(AssertionError):
            self.parse("decoder_initialized name=unknown",I,S,F)

    def test_malformed_or_injected_record(self):
        for row in ("decoder_initialized name=https://example.org", "decoder_input size=01280x720",
                    "decoder_input size=1280x720 extra", "first_frame_observed fake", "unrelated"):
            with self.assertRaises(AssertionError):
                self.parse(D,I,S,F,row)

    def test_wrong_expected_source(self):
        with self.assertRaises(AssertionError):
            parse("\n".join([D,I,S,F]),640,360)

    def test_second_source(self):
        self.assertIsNotNone(parse("\n".join([D,I.replace("1280x720","640x360"),
            S.replace("1280x720","640x360"),F]),640,360))


class FakeAdb:
    """In-memory transport only: unexpected commands fail immediately."""
    def __init__(self):
        self.calls = []
        self.qemu = "1"
        self.pid = "42"
        self.raw = ""
        self.pid_reads = []
        self.change_on_clear = None
        self.change_on_capture = None

    def __call__(self, *args):
        self.calls.append(args)
        if args == ("shell", "getprop", "ro.kernel.qemu"):
            value = self.qemu
        elif args == ("shell", "pidof", "com.decopa.erkvision.debug"):
            value = self.pid_reads.pop(0) if self.pid_reads else self.pid
        elif args == ("logcat", "-c"):
            self.raw = ""
            if self.change_on_clear is not None:
                self.pid = self.change_on_clear
            value = ""
        elif args == ("logcat", "-d", "-v", "raw", "--pid=42",
                      "-s", "eRKVISION.VideoEvidence:I", "*:S"):
            value = self.raw
            if self.change_on_capture is not None:
                self.pid = self.change_on_capture
        else:
            raise AssertionError(f"unexpected mock command: {args}")
        return SimpleNamespace(stdout=value)

class StageEvidenceTest(unittest.TestCase):
    def setUp(self):
        self.env = patch.dict(os.environ, {"CI":"true","ANDROID_SERIAL":"emulator-5554"})
        self.env.start()
        self.addCleanup(self.env.stop)
        self.temp = TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.adb = FakeAdb()

    def stage(self, package="com.decopa.erkvision.debug", role="tv"):
        return StageEvidence(self.adb,package,role,self.temp.name)

    def test_refuses_non_ci_or_wrong_serial_before_any_adb(self):
        for key,value in (("CI","false"),("ANDROID_SERIAL","physical")):
            with patch.dict(os.environ,{key:value}), self.assertRaises(AssertionError):
                self.stage()
        self.assertEqual(self.adb.calls,[])

    def test_refuses_wrong_package_role_and_non_emulator(self):
        with self.assertRaises(AssertionError): self.stage(package="other.app")
        with self.assertRaises(AssertionError): self.stage(role="other")
        self.assertEqual(self.adb.calls,[])
        self.adb.qemu = "0"
        with self.assertRaises(AssertionError): self.stage()
        self.assertEqual(self.adb.calls,[("shell","getprop","ro.kernel.qemu")])

    def test_ambiguous_pid_never_clears_logs(self):
        stage = self.stage()
        self.adb.pid = "42 43"
        with self.assertRaises(AssertionError): stage.begin(1280,720)
        self.assertNotIn(("logcat","-c"),self.adb.calls)

    def test_process_replacement_during_clear_rejects_stage(self):
        stage = self.stage()
        self.adb.change_on_clear = "43"
        with self.assertRaises(AssertionError): stage.begin(1280,720)
        self.assertIsNone(stage.stage)

    def test_process_replacement_before_or_during_capture_fails(self):
        stage = self.stage()
        stage.begin(1280,720)
        self.adb.pid = "43"
        with self.assertRaises(AssertionError): stage.observe()
        self.adb.pid = "42"
        self.adb.change_on_capture = "43"
        with self.assertRaises(AssertionError): stage.observe()
        self.assertFalse(list(Path(self.temp.name).glob("*.txt")))

    def test_wrong_stage_and_transcode_never_poll(self):
        stage = self.stage()
        with self.assertRaises(AssertionError): stage.begin(1920,1080)
        stage.begin(1280,720)
        def forbidden(*args): self.fail("poll called")
        for w,h,method in ((1280,720,"Transcode"),(1280,720,"DirectStream"),(640,360,"DirectPlay")):
            with self.assertRaises(AssertionError): stage.finish(w,h,method,forbidden)

    def test_both_isolated_stages_required_and_repeat_rejected(self):
        stage = self.stage(role="phone")
        def until(predicate,label,seconds):
            self.assertEqual(seconds,30)
            result = predicate()
            self.assertIsNotNone(result)
            return result
        with self.assertRaises(AssertionError): stage.assert_complete()
        for w,h in ((1280,720),(640,360)):
            size = f"{w}x{h}"
            self.adb.raw = "old unrelated logs"
            stage.begin(w,h)
            self.assertEqual(self.adb.raw,"")
            with self.assertRaises(AssertionError): stage.begin(w,h)
            self.assertIsNone(stage.observe())
            self.adb.raw = "\n".join([D,"decoder_input size="+size,"reported_video_size size="+size,F])
            stage.finish(w,h,"DirectPlay",until)
            self.assertEqual((Path(self.temp.name)/f"phone-{size}-decoder.txt").read_text(),self.adb.raw)
            with self.assertRaises(AssertionError): stage.begin(w,h)
            if w == 1280:
                with self.assertRaises(AssertionError): stage.assert_complete()
        stage.assert_complete()
        self.assertEqual(self.adb.calls.count(("logcat","-c")),2)
        self.assertEqual(len(list(Path(self.temp.name).glob("*.txt"))),2)

if __name__ == "__main__":
    unittest.main(verbosity=2)
