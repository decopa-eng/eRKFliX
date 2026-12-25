#!/usr/bin/env python3
"""Check an exact APK split's ZIP descriptor JNI library without extracting it."""
import argparse
import struct
import zipfile
from pathlib import Path

ABI = {"armeabi-v7a": (1, 40), "arm64-v8a": (2, 183),
       "x86": (1, 3), "x86_64": (2, 62)}
PAGE = 16384


def page_for_abi(abi):
    # Android 16 KiB devices use 64-bit ABIs. Legacy 32-bit builds need 4 KiB.
    return PAGE if ABI[abi][0] == 2 else 4096


def require(condition, message):
    if not condition:
        raise ValueError(message)


def check_elf(data, abi):
    cls, machine = ABI[abi]
    page = page_for_abi(abi)
    require(len(data) >= 64 and data[:4] == b"\x7fELF", "not an ELF library")
    require(data[4:7] == bytes((cls, 1, 1)), "ELF class/endianness/version mismatch")
    require(struct.unpack_from("<HH", data, 16) == (3, machine), "ELF type/machine mismatch")
    if cls == 1:
        phoff, = struct.unpack_from("<I", data, 28)
        entsize, count = struct.unpack_from("<HH", data, 42)
        layout = "<IIIIIIII"
    else:
        phoff, = struct.unpack_from("<Q", data, 32)
        entsize, count = struct.unpack_from("<HH", data, 54)
        layout = "<IIQQQQQQ"
    require(entsize == struct.calcsize(layout) and 0 < count < 65535
            and phoff + entsize * count <= len(data), "invalid ELF program headers")
    loads = 0
    for i in range(count):
        values = struct.unpack_from(layout, data, phoff + i * entsize)
        if values[0] != 1:
            continue
        loads += 1
        if cls == 1:
            _, offset, vaddr, _, filesz, memsz, _, align = values
        else:
            _, _, offset, vaddr, _, filesz, memsz, align = values
        require(filesz <= memsz and offset + filesz <= len(data), "invalid load segment extent")
        require(align >= page and align & (align - 1) == 0
                and offset % align == vaddr % align,
                f"{abi} ELF load segment not {page // 1024} KiB compatible (p_align={align})")
    require(loads > 0, "ELF contains no load segments")
    return loads


def check_apk(path, library, expected_abis):
    with path.open("rb") as raw, zipfile.ZipFile(raw) as apk:
        matches = [i for i in apk.infolist() if i.filename.startswith("lib/")
                   and i.filename.rsplit("/", 1)[-1] == library]
        expected = {f"lib/{abi}/{library}" for abi in expected_abis}
        require(len(matches) == len(expected) and {i.filename for i in matches} == expected,
                "missing, unexpected or duplicate JNI library entries")
        for info in matches:
            abi = info.filename.split("/")[1]
            require(0 < info.file_size <= 1024 * 1024, "invalid JNI library size")
            loads = check_elf(apk.read(info), abi)
            if info.compress_type == zipfile.ZIP_STORED:
                raw.seek(info.header_offset)
                header = raw.read(30)
                require(len(header) == 30 and header[:4] == b"PK\x03\x04", "invalid ZIP local header")
                name_len, extra_len = struct.unpack_from("<HH", header, 26)
                data_offset = info.header_offset + 30 + name_len + extra_len
                require(data_offset % page_for_abi(abi) == 0,
                        f"{abi} stored JNI library not {page_for_abi(abi) // 1024} KiB ZIP aligned")
            elif info.compress_type != zipfile.ZIP_DEFLATED:
                raise ValueError("unsupported native library compression method")
            print(f"PASS {path.name} {abi} {library} bytes={info.file_size} loads={loads}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--library", required=True, choices=("liberkvision_archive_fd.so", "liberkvision_zip_fd.so"))
    parser.add_argument("--abi", required=True, choices=ABI, action="append")
    args = parser.parse_args()
    if len(set(args.abi)) != len(args.abi):
        parser.error("duplicate expected ABI")
    try:
        check_apk(args.apk, args.library, args.abi)
    except (OSError, ValueError, zipfile.BadZipFile, struct.error) as exc:
        parser.exit(1, f"FAIL {args.apk}: {exc}\n")


if __name__ == "__main__":
    main()
