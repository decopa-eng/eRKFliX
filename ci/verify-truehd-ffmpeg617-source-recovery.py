#!/usr/bin/env python3
"""Compare reconstructed source material with preserved successful rebuild evidence."""
import copy
import hashlib
import json
import sys
import tarfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
E = ROOT / "docs/project/evidence"
PLAN = json.loads((E / "truehd-ffmpeg617-source-recovery.json").read_text())

def require(ok, message):
    if not ok:
        raise ValueError(message)

def digest(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()

def verify(meta, expected, archive_hash, archive_bytes):
    require(PLAN["security_admission"] == "OPEN" and meta["security_admission"] == "OPEN", "admission must remain open")
    require(meta == expected, "historical source metadata mismatch")
    require(meta["archive_sha256"] == archive_hash == PLAN["original_inner_sha256"], "exact inner archive digest")
    require(meta["archive_bytes"] == archive_bytes, "archive byte count")
    require(meta["verified_archive_members"] == PLAN["archive_count"], "archive count")
    require(sum(r["tracked_blobs"] for r in meta["sources"]) == PLAN["source_count"], "source count")
    require(meta["ffmpeg_override"]["candidate"] == "64f08760e20e4b48b5278f1cc1f8829f3c198f5c", "FFmpeg identity")

def main(archive, metadata, output):
    retained = E / "ffmpeg617-retained" / f'{PLAN["retained_rebuild_artifact"]}.zip'
    require(digest(retained) == PLAN["retained_rebuild_sha256"], "retained rebuild evidence identity")
    with zipfile.ZipFile(retained) as z:
        expected = json.loads(z.read("source-material.json"))
    meta = json.loads(metadata.read_text())
    actual = digest(archive)
    size = archive.stat().st_size
    verify(meta, expected, actual, size)
    # Reopen independent of original staging script; no extraction or execution.
    seen = set()
    with tarfile.open(archive, "r|gz") as tar:
        for member in tar:
            require(member.name not in seen, "duplicate archive member")
            seen.add(member.name)
            if member.name == "materials/source-material.json":
                inner = json.loads(tar.extractfile(member).read())
                require(inner == {k:v for k,v in meta.items() if k not in {"archive_sha256","archive_bytes","verified_archive_members"}}, "embedded source metadata")
    require(len(seen) == PLAN["archive_count"] and "materials/source-material.json" in seen, "reopened inventory")
    mutations = [
        (dict(meta, security_admission="PASS"), expected, actual, size),
        (dict(meta, archive_sha256="0"*64), expected, actual, size),
        (meta, expected, "0"*64, size),
        (meta, expected, actual, size+1),
        (dict(meta, verified_archive_members=14687), expected, actual, size),
        (dict(meta, sources=meta["sources"][:-1]), expected, actual, size),
    ]
    for args in mutations:
        try:
            verify(*args)
        except ValueError:
            continue
        raise RuntimeError("mutated source receipt accepted")
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(dict(candidate=meta["ffmpeg_override"]["candidate"], original_run=PLAN["original_run"],
        original_artifact=PLAN["original_artifact"], recovered_archive_sha256=actual, recovered_archive_bytes=size,
        source_blobs=PLAN["source_count"], archive_members=len(seen), metadata_equal=True, negative_checks=len(mutations),
        security_admission="OPEN", limits="Exact reconstructed source archive only; original outer Actions ZIP not reproduced. Upstream Git availability and toolchain remain required. No permanent large archive, relink objects or distribution acceptance."),indent=2)+"\n")
    print(f"PASS exact source reconstruction {size} bytes {len(seen)} members SHA256 {actual}")
    print("PASS historical metadata equality and six negative checks; security admission OPEN")

if __name__ == "__main__":
    main(*map(Path,sys.argv[1:]))
