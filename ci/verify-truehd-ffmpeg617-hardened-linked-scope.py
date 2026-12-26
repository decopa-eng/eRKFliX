#!/usr/bin/env python3
"""Bounded member/symbol exclusion evidence for the exact reproduced native candidate."""
import copy
import hashlib
import json
import re
import sys
from pathlib import Path

root=Path(__file__).resolve().parents[1]
abis=("armeabi-v7a","arm64-v8a","x86","x86_64")
receipt=json.loads((root/"docs/project/evidence/wp02-ffmpeg617-relink-delay-receipt.json").read_text())
# The two path experiments are distinct. Require independently captured exact
# hardened-path input digests and retain the alternate path comparison.
path_record=json.loads((root/"docs/project/evidence/truehd-ffmpeg617-path-comparison.json").read_text())
expected={r["abi"]:dict(output_sha256=r["qualified_output_sha256"],link_inputs_sha256=r["qualified_path_inputs"]) for r in path_record["rows"]}
prior={r["abi"]:r for r in receipt["rebuild"]["rows"]}
if set(expected)!=set(abis) or len(path_record["rows"])!=4 or path_record["security_admission"]!="OPEN":
    raise ValueError("path comparison identity")
for r in path_record["rows"]:
    abi=r["abi"]
    for k in ("libavcodec.a","libavutil.a","libswresample.a"):
        if r["alternate_path_inputs"][k]!=prior[abi]["link_inputs_sha256"][k] or r["qualified_path_inputs"][k]==r["alternate_path_inputs"][k]:
            raise ValueError("cross-path evidence mismatch")
    if r["qualified_output_sha256"]==r["alternate_output_sha256"]:
        raise ValueError("distinct output paths must not be equated")

required_members={"mpegaudiodec_fixed.o","flacdec.o","aacdec.o","dcadec.o","mlpdec.o","pcm.o","alac.o","ac3dec_float.o","mlp_parser.o","aac_ac3_parser.o"}
forbidden_members={"dcaenc.o","flac_parser.o","aac_adtstoasc_bsf.o","pcm-bluray.o"}
required_symbols={"ff_"+codec+"_decoder" for codec in ("aac","ac3","alac","dca","eac3","flac","mlp","mp3","pcm_alaw","pcm_mulaw","truehd")} | {"ff_ac3_parser","ff_mlp_parser"}
forbidden_symbols={"ff_dca_encoder","ff_flac_parser","ff_aac_adtstoasc_bsf","ff_pcm_bluray_decoder","ff_mp3adu_decoder","ff_mp3adufloat_decoder"}

def require(ok,msg):
    if not ok: raise ValueError(msg)
def sha(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def verify(row):
    abi=row["abi"]
    require(row["native_sha256"]==expected[abi]["output_sha256"],"native identity")
    require(row["link_inputs_sha256"]==expected[abi]["link_inputs_sha256"],"exact hardened-path input identity")
    require(required_members<=set(row["codec_members"]),"required objects absent")
    require(not forbidden_members.intersection(row["all_archive_members"]),"disabled object present")
    require(required_symbols<=set(row["symbols"]),"required symbols absent")
    require(not forbidden_symbols.intersection(row["symbols"]),"disabled symbol present")
    require(row["security_admission"]=="OPEN","security admission must remain open")
def read_row(p,abi,report):
    archive_lists={a:[x.strip() for x in (p/f"{abi}-{a}.members").read_text().splitlines() if x.strip()] for a in ("avcodec","avutil","swresample")}
    for a,items in archive_lists.items():
        require(bool(items) and all(re.fullmatch(r"[A-Za-z0-9_.+-]+\.o",x) for x in items),"invalid archive member inventory "+a)
    symbols=[]
    for line in (p/f"{abi}-prestrip.nm").read_text().splitlines():
        parts=line.split()
        if not parts: continue
        require(len(parts)>=3 and len(parts[1])==1,"invalid nm record")
        symbols.append(parts[0])
    inputs={}
    for line in (p/f"{abi}-link-inputs.sha256").read_text().splitlines():
        digest,path=line.split(maxsplit=1)
        name=Path(path).name
        require(name not in inputs and re.fullmatch(r"[a-f0-9]{64}",digest),"invalid input record")
        inputs[name]=digest
    candidate=next(r for r in report["rows"] if r["abi"]==abi)
    row=dict(abi=abi,native_sha256=candidate["candidate_sha256"],link_inputs_sha256=inputs,
        codec_members=archive_lists["avcodec"],all_archive_members=[x for items in archive_lists.values() for x in items],symbols=symbols,security_admission="OPEN")
    verify(row)
    return row,archive_lists

p=Path(sys.argv[1])
report=json.loads((p/"archive-rebuild.json").read_text())
require(report["ffmpeg"]=="64f08760e20e4b48b5278f1cc1f8829f3c198f5c" and report["relinked_all_four"] is True,"rebuild identity")
require(report["hardened_patch_sha256"]=="1ce8adea204a4baf8568413062013bb4ac9ea9f5537fa57fa5a479bcbbfe8ae1" and report["security_admission"]=="OPEN","hardened identity")
require(sorted(r["abi"] for r in report["rows"])==sorted(abis),"ABI inventory")
rows=[]
for abi in abis:
    row,lists=read_row(p,abi,report)
    rows.append(dict(abi=abi,native_sha256=row["native_sha256"],link_inputs_sha256=row["link_inputs_sha256"],
        member_counts={a:len(items) for a,items in lists.items()},defined_symbols=len(row["symbols"]),
        required_objects=sorted(required_members),required_symbols=sorted(required_symbols),
        absent_selected_objects=sorted(forbidden_members),absent_selected_symbols=sorted(forbidden_symbols),
        evidence_sha256={n:sha(p/n) for n in [f"{abi}-prestrip.nm",*[f"{abi}-{a}.members" for a in lists]]}))
    print(f"PASS {abi} exact input/output identity, selected objects and symbols, {len(row['symbols'])} defined symbols")
    for mutate in (lambda x:x["all_archive_members"].append("dcaenc.o"),lambda x:x["symbols"].append("ff_flac_parser"),
                   lambda x:x["symbols"].remove("ff_mp3_decoder"),lambda x:x.update(native_sha256="0"*64),
                   lambda x:x["link_inputs_sha256"].update({"libavcodec.a":"0"*64}),lambda x:x.update(security_admission="PASS")):
        bad=copy.deepcopy(row);mutate(bad)
        try: verify(bad)
        except ValueError: continue
        raise RuntimeError("negative mutation accepted "+abi)
(p/"linked-scope.json").write_text(json.dumps(dict(schema=1,ffmpeg=report["ffmpeg"],rows=rows,negative_checks=24,security_admission="OPEN",
    limits="Exact hardened stripped outputs and sixteen independently captured same-path input hashes bound to unchanged-input relinks; alternate-path differences retained separately; selected archive members and defined symbols in corresponding pre-strip ELF, not complete reachability or absence of inlined/shared code; no security, runtime or product acceptance."),indent=2)+"\n")
print("PASS four ABI linked-scope records and 24 negative checks; security admission OPEN")
