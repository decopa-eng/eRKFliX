"""Verify the exact self-instrumenting Android test APK's aapt XML tree."""
import re
import sys
import unittest
from pathlib import Path

RUNNER = "androidx.test.runner.AndroidJUnitRunner"
PACKAGE = "dev.jdtech.jellyfin.core.test"

def verify(manifest):
    lines = manifest.splitlines()
    indexes = [i for i, line in enumerate(lines)
               if re.fullmatch(r"E: instrumentation(?:\s+.*)?", line.strip())]
    if len(indexes) != 1:
        raise ValueError("Expected one instrumentation element")
    i = indexes[0]
    indent = len(lines[i]) - len(lines[i].lstrip())
    attributes = {}
    for line in lines[i+1:]:
        if not line.strip():
            continue
        if len(line)-len(line.lstrip()) <= indent:
            break
        match = re.fullmatch(r'\s*A: android:(name|targetPackage)(?:\([^)]*\))?="([^"]+)"(?:\s+.*)?', line)
        if match:
            key, value = match.groups()
            if key in attributes:
                raise ValueError("Duplicate instrumentation attribute")
            attributes[key] = value
    if attributes != {"name": RUNNER, "targetPackage": PACKAGE}:
        raise ValueError("Unexpected instrumentation identity: " + repr(attributes))
    return attributes

class Checks(unittest.TestCase):
    def test_real_aapt_line_suffix(self):
        verify('  E: manifest (line=2)\n    E: instrumentation (line=9)\n      A: android:name(0x01010003)="'+RUNNER+'" (Raw: "'+RUNNER+'")\n      A: android:targetPackage(0x01010021)="'+PACKAGE+'" (Raw: "'+PACKAGE+'")\n    E: application (line=12)\n')

    def test_wrong_target_and_unrelated_element(self):
        for sample in ('    E: instrumentation (line=9)\n      A: android:name="'+RUNNER+'"\n      A: android:targetPackage="other.app"\n',
                       '    E: instrumentation (line=9)\n    E: application (line=10)\n      A: android:name="'+RUNNER+'"\n      A: android:targetPackage="'+PACKAGE+'"\n'):
            with self.assertRaises(ValueError):
                verify(sample)

    def test_duplicate_elements_and_attributes(self):
        row = '    E: instrumentation\n      A: android:name="'+RUNNER+'"\n      A: android:targetPackage="'+PACKAGE+'"\n'
        verify(row)
        for sample in (row+row, row+'      A: android:targetPackage="'+PACKAGE+'"\n'):
            with self.assertRaises(ValueError):
                verify(sample)

if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        unittest.main(argv=[sys.argv[0]], verbosity=2)
    elif len(sys.argv) == 2:
        print("PASS exact fixture manifest:", verify(Path(sys.argv[1]).read_text()))
    else:
        raise SystemExit("Expected manifest path or --self-test")
