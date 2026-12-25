#!/usr/bin/env python3
"""Audit every packaged ELF shared library; not a runtime or signing test."""
import argparse
import json
import struct
import zipfile
from pathlib import Path

ABI = {"armeabi-v7a": (1, 40, 4096), "arm64-v8a": (2, 183, 16384),
       "x86": (1, 3, 4096), "x86_64": (2, 62, 16384)}
MAX_HEADERS = 1024 * 1024


def require(ok, message):
    if not ok:
        raise ValueError(message)


def elf_loads(stream, size, abi):
    cls, machine, page = ABI[abi]
    header = stream.read(64)
    require(len(header) >= (52 if cls == 1 else 64), "truncated ELF header")
    require(header[:7] == b"\x7fELF" + bytes((cls, 1, 1)), "wrong ELF class/encoding")
    require(struct.unpack_from("<HHI", header, 16) == (3, machine, 1), "wrong ELF type/machine/version")
    if cls == 1:
        offset, = struct.unpack_from("<I", header, 28)
        ehsize, entsize, count = struct.unpack_from("<HHH", header, 40)
        layout = "<IIIIIIII"
    else:
        offset, = struct.unpack_from("<Q", header, 32)
        ehsize, entsize, count = struct.unpack_from("<HHH", header, 52)
        layout = "<IIQQQQQQ"
    end = offset + entsize * count
    require(ehsize == (52 if cls == 1 else 64) and offset >= ehsize and
            entsize == struct.calcsize(layout) and 0 < count < 65535 and
            end <= min(size, MAX_HEADERS), "invalid or oversized program headers")
    stream.seek(offset)
    table = stream.read(entsize * count)
    require(len(table) == entsize * count, "truncated program headers")
    loads = 0
    minimum = None
    for values in struct.iter_unpack(layout, table):
        if values[0] != 1:
            continue
        if cls == 1:
            _, off, vaddr, _, filesz, memsz, _, align = values
        else:
            _, _, off, vaddr, _, filesz, memsz, align = values
        require(filesz <= memsz and off + filesz <= size, "invalid PT_LOAD extent")
        require(align >= page and align & (align - 1) == 0 and off % align == vaddr % align,
                f"PT_LOAD alignment {align} below/incompatible with {page}")
        loads += 1
        minimum = align if minimum is None else min(minimum, align)
    require(loads > 0, "no PT_LOAD segments")
    return loads, minimum


def audit(path, expected):
    rows = []
    with path.open("rb") as raw, zipfile.ZipFile(raw) as apk:
        entries = [i for i in apk.infolist() if i.filename.startswith("lib/")
                   and i.filename.endswith(".so")]
        seen = set()
        found = set()
        for info in entries:
            name = info.filename
            row = {"entry": name, "bytes": info.file_size}
            try:
                parts = name.split("/")
                require(len(parts) == 3 and parts[1] in ABI and parts[2] not in (".so", ".."),
                        "unexpected native path")
                abi = parts[1]
                require(abi in expected, "unexpected ABI")
                require(name not in seen, "duplicate native entry")
                seen.add(name)
                found.add(abi)
                require(not info.flag_bits & 1, "encrypted native entry")
                require(info.compress_type in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED),
                        "unsupported compression")
                with apk.open(info) as stream:
                    loads, minimum = elf_loads(stream, info.file_size, abi)
                    # Stream entire entry to verify its CRC; avoid unbounded allocation.
                    while stream.read(65536):
                        pass
                if info.compress_type == zipfile.ZIP_STORED:
                    raw.seek(info.header_offset)
                    header = raw.read(30)
                    require(len(header) == 30 and header[:4] == b"PK\x03\x04", "invalid ZIP local header")
                    n, extra = struct.unpack_from("<HH", header, 26)
                    data_offset = info.header_offset + 30 + n + extra
                    require(data_offset % ABI[abi][2] == 0, "stored ZIP data misaligned")
                    row["zip_data_offset"] = data_offset
                row.update(status="PASS", abi=abi, loads=loads, minimum_alignment=minimum)
            except (ValueError, OSError, RuntimeError, struct.error, zipfile.BadZipFile) as exc:
                row.update(status="FAIL", reason=str(exc))
            rows.append(row)
        for abi in sorted(set(expected) - found):
            rows.append({"abi": abi, "status": "FAIL", "reason": "no native library for required ABI"})
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--abi", required=True, choices=ABI, action="append")
    args = parser.parse_args()
    if len(set(args.abi)) != len(args.abi):
        parser.error("duplicate expected ABI")
    try:
        rows = audit(args.apk, args.abi)
    except (OSError, ValueError, zipfile.BadZipFile) as exc:
        parser.exit(1, f"FAIL {args.apk}: {exc}\n")
    print(json.dumps({"apk": args.apk.name, "libraries": rows}, indent=2))
    return int(any(r["status"] != "PASS" for r in rows))


if __name__ == "__main__":
    raise SystemExit(main())
