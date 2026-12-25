"""Offline adversarial tests; never connect to Android or Jellyfin."""
import runpy
from pathlib import Path
import unittest

parse = runpy.run_path(str(Path(__file__).with_name("jellyfin-decoder-evidence.py")))["parse_stage"]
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

if __name__ == "__main__":
    unittest.main(verbosity=2)
