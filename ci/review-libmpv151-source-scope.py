#!/usr/bin/env python3
"""Check cited source fix and recipe/binary filter exclusion leads, not runtime clearance."""
import hashlib,json,re,sys,tarfile,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1];E=ROOT/"docs/project/evidence"
PREFIX="libmpv-1.5.1-sources/"
ABIS=("armeabi-v7a","arm64-v8a","x86","x86_64")
def require(ok,msg):
    if not ok:raise ValueError(msg)
def sha(b):return hashlib.sha256(b).hexdigest()
def digest(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def blob(b):return hashlib.sha1(b"blob "+str(len(b)).encode()+b"\0"+b).hexdigest()
# Explicit filter-name mapping, including multiple registrations in a shared source file.
FILTERS={
"af_tremolo.c":["tremolo"],"f_drawgraph.c":["drawgraph","adrawgraph"],"vf_v360.c":["v360"],
"af_ladspa.c":["ladspa"],"af_flanger.c":["flanger"],"af_vibrato.c":["vibrato"],"vf_stereo3d.c":["stereo3d"],
"af_mcompand.c":["mcompand"],"vf_drawvg.c":["drawvg"],"vf_vaguedenoiser.c":["vaguedenoiser"],
"avf_showfreqs.c":["showfreqs"],"af_headphone.c":["headphone"],"textutils.c":["drawtext","qrencode"],
"af_aecho.c":["aecho"],"vf_hflip.c":["hflip"],"avf_showvolume.c":["showvolume"],"vf_removelogo.c":["removelogo"],
"vf_waveform.c":["waveform"],"vf_smartblur.c":["smartblur"],"vf_removegrain.c":["removegrain"],"vf_swapuv.c":["swapuv"],
"vf_dctdnoiz.c":["dctdnoiz"],"vf_histogram.c":["histogram","thistogram"],"src_movie.c":["movie","amovie"]}
def main(source,aar,out):
    require(digest(source)=="4480cf34c93d1bab8178e033126d6b0af73b587bf95b92b653b159b98eba43ec","source")
    require(digest(aar)=="2f95b27f170ed73d443872d5227f77b33e752df9bafe3fd306db1790d5a7f2da","AAR")
    rec=json.loads((E/"libmpv151-triage-inputs-receipt.json").read_text())
    require(rec["security_admission"]=="OPEN" and len(rec["rows"])==33,"receipt")
    paths={"buildscripts/scripts/ffmpeg.sh","buildscripts/deps/ffmpeg/libavformat/iamf_parse.c","buildscripts/deps/ffmpeg/RELEASE","buildscripts/deps/mbedtls/include/mbedtls/mbedtls_config.h"}
    found={}
    with tarfile.open(source,"r|xz") as t:
        for m in t:
            if m.name.startswith(PREFIX) and m.name[len(PREFIX):] in paths:
                n=m.name[len(PREFIX):];require(m.isfile() and n not in found and m.size<2000000,"source metadata")
                found[n]=t.extractfile(m).read()
    require(set(found)==paths,"required source files")
    recipe=found["buildscripts/scripts/ffmpeg.sh"]
    require(blob(recipe)=="c24bb1241858782078c93a31abbe1c77d5129a7f","exact publisher recipe")
    require(b"--disable-{muxers,encoders,devices,filters}" in recipe and b"--enable-shared" in recipe and b"--enable-{gpl,version3}" in recipe,"recipe flags")
    require(found["buildscripts/deps/ffmpeg/RELEASE"].decode().strip()=="9.1","declared source release")
    iamf=found["buildscripts/deps/ffmpeg/libavformat/iamf_parse.c"].decode()
    # Actual cited upstream fix d5873be... targets this caller, not the generic allocator.
    block=re.search(r"if\s*\(!mode\s*&&\s*!constant_subblock_duration\s*&&\s*total_duration\s*!=\s*duration\)\s*\{([^{}]*)\}",iamf,re.S)
    fixed=bool(block and re.search(r"av_free\(param\);\s*return AVERROR_INVALIDDATA;",block.group(1)))
    # A missing/changed caller is not proof of an equivalent fix.
    with zipfile.ZipFile(aar) as z:
        old=E/"libmpv151-retained/17872348128.zip"
        require(digest(old)=="0eceb91cf790df8e71144308abc1f45ba554f2f1c539b94865fa7df895c7e1fa","publisher inventory")
        with zipfile.ZipFile(old) as o:expected={r["name"]:r["sha256"] for r in json.loads(o.read("native-inventory.json"))}
        libs={}
        for abi in ABIS:
            path=f"jni/{abi}/libavfilter.so";raw=z.read(path)
            require(sha(raw)==expected[path] and raw.startswith(b"\x7fELF"),"exact avfilter identity")
            libs[abi]=raw
    rows=[]
    for r in rec["rows"]:
        row=dict(id=r["id"],component=r["component"],status="OPEN",basis="No applicability disposition")
        if r["id"] in ("CVE-2025-25468","CVE-2025-25469"):
            row.update(status="CITED_FIX_PRESENT_IN_PUBLISHED_SOURCE" if fixed else "OPEN",basis="Cited d5873be583ada9e1fb887e2fe8dcfd4b12e0efcd caller cleanup",source_sha256=sha(found["buildscripts/deps/ffmpeg/libavformat/iamf_parse.c"]))
        elif r["component"]=="ffmpeg":
            match=re.search(r"libavfilter/([A-Za-z0-9_]+\.c)",r["description"])
            require(match and match.group(1) in FILTERS,"filter mapping "+r["id"])
            names=FILTERS[match.group(1)]
            hits={abi:{n:raw.count(n.encode()+b"\0") for n in names} for abi,raw in libs.items()}
            row.update(status="OPEN_RECIPE_EXCLUSION_LEAD",path="libavfilter/"+match.group(1),names=names,nul_terminated_name_suffix_hits=hits,basis="Exact published recipe disables filters; raw NUL-terminated name suffix scan is a lead, not a filter registry or reachability proof.")
        elif r["component"]=="mbedtls":
            cfg=found["buildscripts/deps/mbedtls/include/mbedtls/mbedtls_config.h"]
            asm=bool(re.search(rb"(?m)^\s*#define\s+MBEDTLS_HAVE_ASM\b",cfg))
            row.update(status="OPEN_COMPILER_CONFIGURATION",source_default_have_asm=asm,source_config_sha256=sha(cfg),basis="Vendor advisory requires actual architecture/compiler/optimization and ASM configuration; default source config alone not build evidence.")
        rows.append(row)
    require(len(rows)==33 and len([r for r in rows if r["status"]=="OPEN_RECIPE_EXCLUSION_LEAD"])==28,"scope")
    for r in rows:print("TRIAGE_ROW "+json.dumps(r,separators=(",",":")),flush=True)
    out.mkdir(parents=True,exist_ok=True)
    (out/"source-scope.json").write_text(json.dumps(dict(rows=rows,security_admission="OPEN",source_fixed=sum(r["status"]=="CITED_FIX_PRESENT_IN_PUBLISHED_SOURCE" for r in rows),limits="Source fix verification only; binary fix identity not established. No registry execution or compiler configuration proof."),indent=2)+"\n")
    print("PASS exact source recipe and four avfilter ELF hashes; 33 scoped rows; security OPEN")
if __name__=="__main__":main(*map(Path,sys.argv[1:]))
