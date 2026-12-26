#!/usr/bin/env python3
"""Fail closed on changes to the retained FFmpeg configure scope. Not CVE clearance."""
import copy
import json
import re
import sys
from pathlib import Path

EXPECTED = {
    "Libraries:": "avcodec avutil swresample",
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
    require(record["schema"] == 1 and record["run_id"] == 51867207166 and
            record["job_id"] == 160355609729 and record["workflow_sha"] ==
            "47fe152ad792f42126590b6efc787944cdd84eb2", "unrecognized evidence identity")
    require(record["artifact_id"] == 17880441961 and record["artifact_sha256"] ==
            "11520320d8f2c177a57dcd3c830d2ac1111609b268a66f5f9af9e6a363354ee5"
            and record["ffmpeg"] == "37c90f55d8b6c3948c79449b04755527b4ae1351",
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
