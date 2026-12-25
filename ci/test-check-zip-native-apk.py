#!/usr/bin/env python3
"""Synthetic APKs with constructed ELF headers; no Android acceptance claimed."""
import importlib.util
import pathlib
import struct
import tempfile
import unittest
import warnings
import zipfile

HERE = pathlib.Path(__file__).resolve().parent
SPEC = importlib.util.spec_from_file_location("checker", HERE / "check-zip-native-apk.py")
checker = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(checker)
LIB = "liberkvision_archive_fd.so"
ENTRY = "lib/x86_64/" + LIB


def elf32(align=4096, machine=40):
    data = bytearray(128)
    data[:7] = b"\x7fELF\x01\x01\x01"
    struct.pack_into("<HH", data, 16, 3, machine)
    struct.pack_into("<I", data, 28, 64)
    struct.pack_into("<HH", data, 42, 32, 1)
    struct.pack_into("<IIIIIIII", data, 64, 1, 0, 0, 0, len(data), len(data), 5, align)
    return data


def elf(align=16384, machine=62):
    data = bytearray(128)
    data[:7] = b"\x7fELF\x02\x01\x01"
    struct.pack_into("<HH", data, 16, 3, machine)
    struct.pack_into("<Q", data, 32, 64)
    struct.pack_into("<HH", data, 54, 56, 1)
    struct.pack_into("<IIQQQQQQ", data, 64, 1, 5, 0, 0, 0, len(data), len(data), align)
    return data


class TestPackage(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.path = pathlib.Path(self.tmp.name) / "fixture.apk"

    def build(self, data, compression=zipfile.ZIP_DEFLATED, align=False, duplicate=False):
        with zipfile.ZipFile(self.path, "w", compression=compression) as apk:
            info = zipfile.ZipInfo(ENTRY)
            info.compress_type = compression
            if align:
                pad = (-30 - len(ENTRY)) % checker.PAGE
                info.extra = struct.pack("<HH", 0xFFFF, pad - 4) + bytes(pad - 4)
            apk.writestr(info, data)
            if duplicate:
                with warnings.catch_warnings():
                    warnings.simplefilter("ignore")
                    apk.writestr(ENTRY, data)

    def check(self, abis=("x86_64",)):
        checker.check_apk(self.path, LIB, abis)

    def test_deflated_valid(self):
        self.build(elf()); self.check()

    def test_stored_aligned(self):
        self.build(elf(), zipfile.ZIP_STORED, align=True); self.check()

    def test_stored_unaligned(self):
        self.build(elf(), zipfile.ZIP_STORED)
        with self.assertRaisesRegex(ValueError, "ZIP aligned"): self.check()

    def test_elf_unaligned(self):
        self.build(elf(align=4096))
        with self.assertRaisesRegex(ValueError, "load segment not"): self.check()

    def test_wrong_machine(self):
        self.build(elf(machine=183))
        with self.assertRaisesRegex(ValueError, "machine mismatch"): self.check()

    def test_missing_abi(self):
        self.build(elf())
        with self.assertRaisesRegex(ValueError, "missing, unexpected"): self.check(("x86_64", "arm64-v8a"))

    def test_duplicate(self):
        self.build(elf(), duplicate=True)
        with self.assertRaisesRegex(ValueError, "duplicate"): self.check()

    def test_legacy_32bit_alignment(self):
        for abi, machine in (("armeabi-v7a", 40), ("x86", 3)):
            with self.subTest(abi=abi):
                entry = f"lib/{abi}/{LIB}"
                with zipfile.ZipFile(self.path, "w") as apk:
                    info = zipfile.ZipInfo(entry)
                    pad = (-30 - len(entry)) % 4096
                    info.extra = struct.pack("<HH", 0xFFFF, pad - 4) + bytes(pad - 4)
                    apk.writestr(info, elf32(machine=machine))
                self.check((abi,))

    def test_legacy_32bit_undersized_alignment(self):
        with self.assertRaisesRegex(ValueError, "4 KiB"):
            checker.check_elf(elf32(align=2048), "armeabi-v7a")

    def test_64bit_arm_alignment_required(self):
        with self.assertRaisesRegex(ValueError, "16 KiB"):
            checker.check_elf(elf(align=4096, machine=183), "arm64-v8a")

    def test_truncated(self):
        self.build(elf()[:90])
        with self.assertRaisesRegex(ValueError, "program headers"): self.check()


if __name__ == "__main__":
    unittest.main()
