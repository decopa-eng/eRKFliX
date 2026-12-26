#!/usr/bin/env python3
"""Acquire the exact evidence-only archives, or verify permanent repository copies."""
import base64
import hashlib
import io
import json
import subprocess
import sys
import zipfile
from pathlib import Path, PurePosixPath

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = ROOT / "docs/project/evidence/truehd-ffmpeg617-retention-manifest.json"

def require(ok, msg):
    if not ok:
        raise ValueError(msg)

def digest(data):
    return hashlib.sha256(data).hexdigest()

def validate(row, raw):
    require(len(raw) == row["bytes"] and digest(raw) == row["sha256"], "ZIP identity")
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        names = z.namelist()
        require(len(names) == len(set(names)) and 0 < len(names) <= 100, "ZIP inventory")
        require(sum(i.file_size for i in z.infolist()) <= 16_000_000, "ZIP expanded bound")
        for info in z.infolist():
            p = PurePosixPath(info.filename)
            require(not p.is_absolute() and ".." not in p.parts and not info.is_dir()
                    and len(p.parts) == 1 and (p.suffix in {".json", ".members", ".nm", ".sha256", ".log", ".txt"}
                        or (row["artifact"] == 17890327044 and p.name in {"truehd-candidate.patch", "truehd-jni-boundary.patch"})),
                    "non-evidence member " + info.filename)
            require(info.file_size <= 8_000_000, "member size")
            z.read(info).decode("utf-8")
        require(z.testzip() is None, "ZIP CRC")
    return len(names)

def api(endpoint):
    return subprocess.check_output(["gh", "api", "repos/decopa-eng/eRKVision/" + endpoint])

def acquire(row):
    run = json.loads(api("actions/runs/" + str(row["run"])))
    art = json.loads(api("actions/artifacts/" + str(row["artifact"])))
    require(run["id"] == row["run"] and run["head_sha"] == row["head"] and run["conclusion"] == "success", "source run")
    require(art["id"] == row["artifact"] and art["name"] == row["name"] and not art["expired"]
            and art["size_in_bytes"] == row["bytes"] and art["digest"] == "sha256:" + row["sha256"]
            and art["workflow_run"]["id"] == row["run"] and art["workflow_run"]["head_sha"] == row["head"], "artifact provenance")
    return api("actions/artifacts/" + str(row["artifact"]) + "/zip")

def main():
    m = json.loads(MANIFEST.read_text())
    require(m["security_admission"] == "OPEN" and len(m["records"]) == 10, "manifest scope")
    require(len({r["artifact"] for r in m["records"]}) == 10, "duplicate artifacts")
    acquire_mode = sys.argv[1:] == ["--acquire"]
    require(acquire_mode or not sys.argv[1:], "usage")
    for row in m["records"]:
        require(row["path"] == f'docs/project/evidence/ffmpeg617-retained/{row["artifact"]}.zip', "destination")
        raw = acquire(row) if acquire_mode else (ROOT / row["path"]).read_bytes()
        count = validate(row, raw)
        print(f'PASS {row["artifact"]} {len(raw)} bytes {count} evidence entries {digest(raw)}')
        if acquire_mode:
            encoded = base64.b64encode(raw).decode("ascii")
            chunks = [encoded[i:i+2048] for i in range(0,len(encoded),2048)]
            for i,chunk in enumerate(chunks):
                print(f'RETAIN_ZIP {row["artifact"]} {i} {len(chunks)} {chunk}')
    print("PASS ten exact evidence archives; security admission OPEN")

if __name__ == "__main__":
    main()
