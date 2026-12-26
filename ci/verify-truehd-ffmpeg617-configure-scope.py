#!/usr/bin/env python3
"""Fail closed on changes to the retained FFmpeg configure scope. Not CVE clearance."""
import copy
import hashlib
import json
import re
import sys
from pathlib import Path

EXPECTED = {
    "Libraries:": "avcodec avutil swresample",
    "External libraries:": "zlib",
    "External libraries providing hardware acceleration:": "cuda_llvm",
    "Programs:": "",
    "Enabled decoders:": "aac ac3 alac dca eac3 flac mlp mp3 pcm_alaw pcm_mulaw truehd",
    "Enabled parsers:": "ac3 mlp",
    **{f"Enabled {name}:": "" for name in (
        "encoders", "hwaccels", "demuxers", "muxers", "protocols", "filters", "bsfs", "indevs", "outdevs")},
}
COMPILERS = {
    "armv7a-linux-androideabi23-clang", "aarch64-linux-android23-clang",
    "i686-linux-android23-clang", "x86_64-linux-android23-clang",
}
def require(condition, reason):
    if not condition:
        raise ValueError(reason)

def verify(record):
    require(record["schema"] == 1 and record["run_id"] == 51877148981 and
            record["job_id"] == 160387659783 and record["workflow_sha"] ==
            "3d46ea9ed608e7dc76c1e7c5c51ee9da0092ce67", "unrecognized evidence identity")
    require(record["artifact_id"] == 17884076523 and record["artifact_sha256"] ==
            "10633b0499036c3f9df24d794ad2039889653837d03bebf8fd0547e63bf9c4d7"
            and record["ffmpeg"] == "64f08760e20e4b48b5278f1cc1f8829f3c198f5c",
            "unrecognized source or archive binding")
    seen = set()
    require(len(record["blocks"]) == 4, "expected four configure summaries")
    for block in record["blocks"]:
        lines = block.splitlines()
        cc = [line.split()[-1].rsplit("/", 1)[-1] for line in lines if line.startswith("C compiler ")]
        require(len(cc) == 1 and cc[0] in COMPILERS and cc[0] not in seen, "compiler/ABI mismatch")
        seen.add(cc[0])
        for key, expected in EXPECTED.items():
            require(lines.count(key) == 1, f"{cc[0]} missing/duplicate {key}")
            start = lines.index(key) + 1
            end = start
            while end < len(lines) and lines[end].strip():
                end += 1
            require(end < len(lines), f"unterminated section {key}")
            actual = " ".join(lines[start:end]).split()
            require(sorted(actual) == expected.split(), f"{cc[0]} changed {key}: {actual}")
        for key, value in (("network support", "no"), ("static", "yes"), ("shared", "no"),
                           ("safe bitstream reader", "yes")):
            require(len([l for l in lines if re.fullmatch(re.escape(key)+r"\s+"+value, l)]) == 1,
                    f"{cc[0]} changed {key}")
        require(lines[-1] == "License: LGPL version 2.1 or later", "license label mismatch")
    require(seen == COMPILERS, "missing compiler")
    expected_hashes = ["fb82f6656d17bd9e81605cf0c0f2e375ab8696ed085110b75a52188282384e65","0bd02369d93470c1089985f59bfa5f63182b14189a25e449ed19616671ffcb4c","ee08675514834ed57f5e46866940054ded4479ca15525b9633302448ba01a26d","e61b68cf6df69965671cc086931ce6611a9c9260b8624898a5dda61b67ce1a82"]
    require(record["native_build_log_sha256"] == "1c358c0a75e830bbbf7f4cd387ee1a8f3a702e96372e0f5727d4d405cb5dcaf7",
            "raw build log identity changed")
    require(record["block_sha256"] == expected_hashes and
            [hashlib.sha256(b.encode()).hexdigest() for b in record["blocks"]] == expected_hashes,
            "exact configure excerpt identity changed")

def self_test(record):
    cases = [
        lambda r: r["blocks"].pop(),
        lambda r: r["blocks"].append(r["blocks"][0]),
        lambda r: r["blocks"].__setitem__(1, r["blocks"][0]),
        lambda r: r["blocks"].__setitem__(0, r["blocks"][0].replace("Enabled encoders:\n", "Enabled encoders:\naac\n")),
        lambda r: r["blocks"].__setitem__(0, r["blocks"][0].replace("Enabled bsfs:\n", "Enabled bsfs:\naac_adtstoasc\n")),
        lambda r: r["blocks"].__setitem__(0, r["blocks"][0].replace("Enabled decoders:", "Enabled decoders:\nadx")),
        lambda r: r["blocks"].__setitem__(0, r["blocks"][0].replace("network support           no", "network support           yes")),
        lambda r: r["blocks"].__setitem__(0, r["blocks"][0].replace("License: LGPL version 2.1 or later", "License: GPL")),
        lambda r: r["blocks"].__setitem__(0, r["blocks"][0].replace("Enabled parsers:", "Missing parsers:")),
        lambda r: r.__setitem__("artifact_sha256", "0"*64),
        lambda r: r["blocks"].__setitem__(0, r["blocks"][0].replace("External libraries:\nzlib", "External libraries:\nzlib libx264")),
        lambda r: r["blocks"].__setitem__(0, r["blocks"][0].replace("Enabled protocols:\n", "Enabled protocols:\nhttp\n")),
        lambda r: r["blocks"].__setitem__(0, r["blocks"][0].replace("safe bitstream reader     yes", "safe bitstream reader     no")),
        lambda r: r["blocks"].__setitem__(0, r["blocks"][0].replace("debug symbols             yes", "debug symbols             no")),
        lambda r: r.__setitem__("native_build_log_sha256", "0"*64),
    ]
    for index, mutate in enumerate(cases):
        changed = copy.deepcopy(record)
        mutate(changed)
        try:
            verify(changed)
        except ValueError:
            continue
        raise RuntimeError(f"negative case {index} was accepted")
    print(f"PASS {len(cases)} scope mutation rejection cases")

if __name__ == "__main__":
    record = json.loads(Path(sys.argv[1]).read_text())
    verify(record)
    self_test(record)
    print("PASS four retained configure scopes, 11 decoders, 2 parsers; no security clearance")
