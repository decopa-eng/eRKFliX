"""Check one common verified debug signer in eight apksigner reports."""
import re
import sys
import unittest
from pathlib import Path

def signer(report):
    if not re.search(r"(?m)^Verifies\r?$", report):
        raise ValueError("APK did not verify")
    if re.findall(r"(?m)^Number of signers: (\d+)\s*$", report) != ["1"]:
        raise ValueError("Expected exactly one signer")
    if not re.search(r"(?m)^Verified using v2 scheme \(APK Signature Scheme v2\): true\r?$", report):
        raise ValueError("Expected verified APK Signature Scheme v2")
    # Accept the old numbered signer and current scheme-specific output.
    rows = re.findall(r"(?m)^(Signer #1|V2 Signer:) certificate SHA-256 digest: ([0-9a-fA-F]{64})[ \t]*\r?$", report)
    if len(rows) != 1:
        raise ValueError("Expected exactly one recognized certificate digest")
    all_rows = re.findall(r"(?m)^.* certificate SHA-256 digest:.*$", report)
    if len(all_rows) != 1:
        raise ValueError("Unexpected additional certificate digest")
    return rows[0][1].lower()

def common(reports):
    if len(reports) != 8:
        raise ValueError("Expected eight APK reports")
    values = {signer(r) for r in reports}
    if len(values) != 1:
        raise ValueError("APK signer certificates differ")
    return values.pop()

class Checks(unittest.TestCase):
    def report(self, prefix="V2 Signer:", digest="a"*64):
        return ("Verifies\nVerified using v2 scheme (APK Signature Scheme v2): true\n"
                "Number of signers: 1\n" + prefix + " certificate SHA-256 digest: " + digest + "\n")
    def test_both_formats(self):
        self.assertEqual(common([self.report("Signer #1")]*4+[self.report()]*4), "a"*64)
    def test_different_certificates(self):
        with self.assertRaises(ValueError):
            common([self.report()]*7+[self.report(digest="b"*64)])
    def test_failed_or_ambiguous_report(self):
        valid = self.report()
        for bad in (valid.replace("Verifies","DOES NOT VERIFY"), valid.replace("true","false"),
                    valid.replace("signers: 1","signers: 2"), valid+self.report(),
                    valid+"Signer #2 certificate SHA-256 digest: "+"a"*64+"\n",
                    valid.replace("a"*64,"a"*63), valid.replace("V2 Signer","Unknown Signer")):
            with self.assertRaises(ValueError):
                signer(bad)
    def test_incomplete_set(self):
        with self.assertRaises(ValueError):
            common([self.report()]*7)

if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        unittest.main(argv=[sys.argv[0]], verbosity=2)
    elif len(sys.argv) == 2:
        root = Path(sys.argv[1])
        reports = sorted(root.glob("*.signature.txt"))
        expected = {f"{target}-{target}-libre-{abi}-debug.apk.signature.txt"
                    for target in ("phone","tv") for abi in ("arm64-v8a","armeabi-v7a","x86","x86_64")}
        if {p.name for p in reports} != expected:
            raise SystemExit("Unexpected report filenames")
        digest = common([p.read_text() for p in reports])
        (root/"DEBUG-CERT-SHA256.txt").write_text(digest+"\n")
        print("PASS eight verified APK signatures, one common debug signer:", digest)
    else:
        raise SystemExit("Expected evidence directory or --self-test")
