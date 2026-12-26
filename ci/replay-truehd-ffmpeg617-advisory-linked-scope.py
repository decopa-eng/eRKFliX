#!/usr/bin/env python3
"""Replay the accepted exact linked-scope evidence and extend selected exclusions.
No native compilation or execution; no blanket security admission.
"""
import copy
import hashlib
import json
import re
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ABIS = ("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
LIBS = ("avcodec", "avutil", "swresample")
ZIP_SHA = "fba3cd6b73194e4c5cdcd9c68a8fd09d34c349fff8dd23f6513cbe17c351ad4d"
MEMBERS = {"mace.o", "adxdec.o", "adx.o", "adx_parser.o", "mpc7.o", "mpc.o", "interplayacm.o"}
SYMBOLS = {"ff_mace3_decoder", "ff_mace6_decoder", "ff_adpcm_adx_decoder", "ff_adx_parser",
           "ff_mpc7_decoder", "ff_interplay_acm_decoder"}
COUNTS = {"armeabi-v7a": (2517, 139, 92, 13), "arm64-v8a": (2443, 119, 91, 13),
          "x86": (2344, 106, 86, 9), "x86_64": (2340, 106, 86, 9)}

def require(ok, reason):
    if not ok:
        raise ValueError(reason)

def digest(data):
    return hashlib.sha256(data).hexdigest()

def verify(row):
    abi = row["abi"]
    require(row["security_admission"] == "OPEN", "false security closure")
    require(set(row["inventories"]) == set(LIBS), "missing inventory")
    require(tuple([len(row["symbols"])] + [len(row["inventories"][lib]) for lib in LIBS]) == COUNTS[abi],
            "inventory count mismatch")
    for lib in LIBS:
        require(not MEMBERS.intersection(row["inventories"][lib]), abi + " excluded member in " + lib)
    require(not SYMBOLS.intersection(row["symbols"]), abi + " excluded defined symbol")

def main():
    archive, output = map(Path, sys.argv[1:])
    require(archive.stat().st_size == 208310 and digest(archive.read_bytes()) == ZIP_SHA,
            "exact accepted evidence ZIP identity")
    needed = {"archive-rebuild.json", "linked-scope.json"}
    for abi in ABIS:
        needed.update({f"{abi}-prestrip.nm", f"{abi}-link-inputs.sha256"})
        needed.update(f"{abi}-{lib}.members" for lib in LIBS)
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        with zipfile.ZipFile(archive) as z:
            names = z.namelist()
            require(len(names) == len(set(names)) and needed <= set(names), "missing/duplicate ZIP entries")
            for name in sorted(needed):
                info = z.getinfo(name)
                require(not info.is_dir() and 0 < info.file_size <= 2_000_000, "invalid evidence entry")
                (work / name).write_bytes(z.read(info))
        prior = json.loads((work / "linked-scope.json").read_text())
        require(prior["security_admission"] == "OPEN" and prior["negative_checks"] == 24, "prior scope identity")
        # Replay the original verifier, then require equality with the archived receipt.
        subprocess.run([sys.executable, str(ROOT / "ci/verify-truehd-ffmpeg617-hardened-linked-scope.py"), str(work)], check=True)
        require(json.loads((work / "linked-scope.json").read_text()) == prior, "prior receipt replay mismatch")
        rows = []
        negatives = 0
        for abi in ABIS:
            old = next(row for row in prior["rows"] if row["abi"] == abi)
            raw_names = [f"{abi}-{lib}.members" for lib in LIBS] + [f"{abi}-prestrip.nm"]
            require(set(old["evidence_sha256"]) == set(raw_names), "raw inventory identity set")
            for name in raw_names:
                require(digest((work / name).read_bytes()) == old["evidence_sha256"][name], "raw inventory digest " + name)
            inventories = {lib: (work / f"{abi}-{lib}.members").read_text().split() for lib in LIBS}
            symbols = [line.split()[0] for line in (work / f"{abi}-prestrip.nm").read_text().splitlines() if line.strip()]
            row = dict(abi=abi, inventories=inventories, symbols=symbols, security_admission="OPEN")
            verify(row)
            # Replace rather than append so a count failure cannot mask the exclusion gate.
            mutations = []
            for lib in LIBS:
                for member in sorted(MEMBERS):
                    bad = copy.deepcopy(row)
                    bad["inventories"][lib][0] = member
                    mutations.append(bad)
            for symbol in sorted(SYMBOLS):
                bad = copy.deepcopy(row)
                bad["symbols"][0] = symbol
                mutations.append(bad)
            bad = copy.deepcopy(row)
            bad["security_admission"] = "PASS"
            mutations.append(bad)
            for bad in mutations:
                try:
                    verify(bad)
                except ValueError:
                    negatives += 1
                else:
                    raise RuntimeError("negative mutation accepted " + abi)
            rows.append(dict(abi=abi, native_sha256=old["native_sha256"],
                member_counts=old["member_counts"], defined_symbols=old["defined_symbols"],
                evidence_sha256=old["evidence_sha256"], absent_members=sorted(MEMBERS),
                absent_symbols=sorted(SYMBOLS)))
            print(f"PASS {abi}: 7 selected member names absent from 3 archives; 6 symbols absent; {len(mutations)} negative checks")
        require(negatives == 112, "negative count")
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(json.dumps(dict(schema=1, source_run=51891987551, source_artifact=17890327044,
            source_zip_sha256=ZIP_SHA, prior_negative_checks=24, new_negative_checks=negatives,
            rows=rows, security_admission="OPEN",
            limits="Selected member and defined-symbol exclusion in retained inventories of exact hardened native output; not full reachability, all vulnerabilities, physical runtime or distribution acceptance."), indent=2)+"\n")
        print("PASS four ABI replay, 16 raw inventory digests and 112 new exclusion/closure mutation checks")

if __name__ == "__main__":
    main()
