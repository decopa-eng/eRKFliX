#!/usr/bin/env python3
import importlib.util
import pathlib
import struct
import tempfile
import unittest
import warnings
import zipfile

spec = importlib.util.spec_from_file_location("audit", pathlib.Path(__file__).with_name("audit-native-apk.py"))
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)


def elf(abi, align=None):
    cls, machine, page = audit.ABI[abi]
    align = page if align is None else align
    data = bytearray(128)
    data[:7] = b"\x7fELF" + bytes((cls, 1, 1))
    struct.pack_into("<HHI", data, 16, 3, machine, 1)
    if cls == 1:
        struct.pack_into("<I", data, 28, 64)
        struct.pack_into("<HHH", data, 40, 52, 32, 1)
        struct.pack_into("<IIIIIIII", data, 64, 1, 0, 0, 0, 128, 128, 5, align)
    else:
        struct.pack_into("<Q", data, 32, 64)
        struct.pack_into("<HHH", data, 52, 64, 56, 1)
        struct.pack_into("<IIQQQQQQ", data, 64, 1, 5, 0, 0, 0, 128, 128, align)
    return data


class TestAudit(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.path = pathlib.Path(self.tmp.name) / "fixture.apk"

    def write(self, entries, stored=False, aligned=False):
        with zipfile.ZipFile(self.path, "w") as apk:
            for name, data in entries:
                info = zipfile.ZipInfo(name)
                info.compress_type = zipfile.ZIP_STORED if stored else zipfile.ZIP_DEFLATED
                if aligned:
                    page = audit.ABI[name.split("/")[1]][2]
                    pad = (-(apk.fp.tell() + 30 + len(name))) % page
                    if 0 < pad < 4:
                        pad += page
                    if pad:
                        info.extra = struct.pack("<HH", 0xFFFF, pad - 4) + bytes(pad - 4)
                with warnings.catch_warnings():
                    warnings.simplefilter("ignore", UserWarning)
                    apk.writestr(info, data)

    def run_audit(self, abis=("x86_64",)):
        return audit.audit(self.path, abis)

    def test_four_abis_and_multiple_libraries(self):
        entries = [(f"lib/{abi}/{name}.so", elf(abi)) for abi in audit.ABI for name in ("a", "b")]
        self.write(entries)
        rows = self.run_audit(tuple(audit.ABI))
        self.assertEqual(len(rows), 8)
        self.assertTrue(all(r["status"] == "PASS" for r in rows))

    def test_reports_multiple_independent_failures(self):
        self.write([("lib/x86_64/good.so", elf("x86_64")),
                    ("lib/x86_64/bad.so", elf("x86_64", 4096)),
                    ("lib/x86_64/wrong.so", elf("arm64-v8a"))])
        rows = self.run_audit()
        self.assertEqual([r["status"] for r in rows], ["PASS", "FAIL", "FAIL"])

    def test_stored_aligned(self):
        self.write([("lib/x86_64/a.so", elf("x86_64")), ("lib/x86_64/b.so", elf("x86_64"))], True, True)
        self.assertTrue(all(r["status"] == "PASS" for r in self.run_audit()))

    def test_stored_unaligned(self):
        self.write([("lib/x86_64/a.so", elf("x86_64"))], True)
        self.assertIn("misaligned", self.run_audit()[0]["reason"])

    def test_duplicate(self):
        self.write([("lib/x86_64/a.so", elf("x86_64"))] * 2)
        self.assertIn("duplicate", self.run_audit()[1]["reason"])

    def test_missing_and_unexpected_abi(self):
        self.write([("lib/x86/a.so", elf("x86"))])
        self.assertEqual([r["status"] for r in self.run_audit()], ["FAIL", "FAIL"])

    def test_header_budget(self):
        data = elf("x86_64")
        struct.pack_into("<Q", data, 32, audit.MAX_HEADERS)
        self.write([("lib/x86_64/a.so", data)])
        self.assertIn("program headers", self.run_audit()[0]["reason"])

    def test_truncated(self):
        self.write([("lib/x86_64/a.so", elf("x86_64")[:70])])
        self.assertEqual(self.run_audit()[0]["status"], "FAIL")


if __name__ == "__main__":
    unittest.main()
