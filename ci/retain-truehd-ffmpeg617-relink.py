#!/usr/bin/env python3
"""Verify exact successful portable relink evidence, not the object archive itself."""
import base64
import hashlib
import io
import json
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
ART=17894496785
RUN=51902499102
HEAD="8b894f03a47019a041ad21fe885a3173517fef09"
SHA="4e1ad0927d837897830f75b4c2bec07915d8d48e778a191c8e281f32ad511640"
SIZE=211878
RELINK_SHA="35b5331b0f70199aae64bd02d922a6143b55c036f4aeda89d1dc18f5981a9048"
CANDIDATE="64f08760e20e4b48b5278f1cc1f8829f3c198f5c"
FILES=("ffmpeg_jni.cc.o","libavcodec.a","libavutil.a","libswresample.a")
def require(ok,msg):
    if not ok: raise ValueError(msg)
def sha(b): return hashlib.sha256(b).hexdigest()
def api(endpoint): return subprocess.check_output(["gh","api","repos/decopa-eng/eRKVision/"+endpoint])
def verify(raw):
    require(len(raw)==SIZE and sha(raw)==SHA,"original evidence ZIP identity")
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        members=z.infolist()
        require(len(members)==len({i.filename for i in members}) and 0<len(members)<=100,"unique inventory")
        require(sum(i.file_size for i in members)<=16000000,"expanded bound")
        for i in members:
            p=Path(i.filename)
            require(len(p.parts)==1 and not i.is_dir() and i.file_size<=8000000 and
                (p.suffix in {".json",".sha256",".members",".nm",".txt"} or p.name in {"truehd-candidate.patch","truehd-jni-boundary.patch"}),"text evidence inventory "+i.filename)
            z.read(i).decode("utf-8")
        require(z.testzip() is None,"ZIP CRC")
        r=json.loads(z.read("relink-receipt.json"))
        m=json.loads(z.read("relink-manifest.json"))
        old=json.loads(z.read("linked-scope.json"))
        src=json.loads(z.read("source-recovery.json"))
    require(r["candidate"]==m["candidate"]==CANDIDATE and r["security_admission"]==m["security_admission"]==old["security_admission"]=="OPEN","admission")
    require(r["archive_sha256"]==RELINK_SHA and r["archive_bytes"]==14401628 and r["archive_members"]==17 and r["link_inputs"]==16 and r["negative_checks"]==7,"portable qualification counters")
    require(src["recovered_archive_sha256"]=="e0bf963f27d7a4c66bdabca28a44e9e8105d171fc93a983f2ea20e4207f8d82f","source recovery")
    expected=json.loads((ROOT/"docs/project/evidence/truehd-ffmpeg617-path-comparison.json").read_text())
    baseline={x["abi"]:x for x in expected["rows"]}
    for group in (r["rows"],m["rows"],old["rows"]):
        require(len(group)==4 and {x["abi"] for x in group}==set(baseline),"ABI set")
    for row in r["rows"]:
        abi=row["abi"]; orig=baseline[abi]; recipe=next(x for x in m["rows"] if x["abi"]==abi); linked=next(x for x in old["rows"] if x["abi"]==abi)
        require(row["input_sha256"]==recipe["input_sha256"]==linked["link_inputs_sha256"]==orig["qualified_path_inputs"],"input identity "+abi)
        require(row["output_sha256"]==recipe["output_sha256"]==linked["native_sha256"]==orig["qualified_output_sha256"],"output identity "+abi)
        require(all(recipe["argv"].count("inputs/"+n)==1 for n in FILES),"recipe input set "+abi)
        require(recipe["argv"][0]=="@NDK@/toolchains/llvm/prebuilt/linux-x86_64/bin/clang++","recipe compiler")
    require(r["tool_hashes"]==m["tool_hashes"] and set(m["tool_hashes"])=={"clang++","llvm-strip","ld.lld"},"tool hashes")
    print(f"PASS exact portable relink evidence {len(members)} text entries, 16 inputs, four outputs")
    print("PASS relink manifest and original evidence reconciliation; security OPEN")
def main():
    acquire=sys.argv[1:]==["--acquire"]
    require(acquire or not sys.argv[1:],"usage")
    if acquire:
        run=json.loads(api("actions/runs/"+str(RUN))); art=json.loads(api("actions/artifacts/"+str(ART)))
        require(run["id"]==RUN and run["head_sha"]==HEAD and run["conclusion"]=="success","original run")
        require(art["id"]==ART and not art["expired"] and art["size_in_bytes"]==SIZE and art["digest"]=="sha256:"+SHA and art["workflow_run"]["id"]==RUN and art["workflow_run"]["head_sha"]==HEAD,"original artifact")
        raw=api("actions/artifacts/"+str(ART)+"/zip")
    else:
        raw=(ROOT/"docs/project/evidence/ffmpeg617-retained"/f"{ART}.zip").read_bytes()
    verify(raw)
    for bad in (raw[:-1],raw+b"x"):
        try: verify(bad)
        except ValueError: continue
        raise RuntimeError("invalid evidence accepted")
    print("PASS two evidence byte mutation checks")
    if acquire:
        enc=base64.b64encode(raw).decode("ascii")
        parts=[enc[i:i+2048] for i in range(0,len(enc),2048)]
        for i,p in enumerate(parts): print(f"RELINK_ZIP {i} {len(parts)} {p}")
if __name__=="__main__": main()
