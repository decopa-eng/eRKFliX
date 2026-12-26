#!/usr/bin/env python3
"""Bounded license/provenance and actual native dependency inventory, not legal approval."""
import copy
import hashlib
import json
import re
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
E=ROOT/"docs/project/evidence"
PLAN=json.loads((E/"truehd-ffmpeg617-license-scope.json").read_text())
ABIS=("armeabi-v7a","arm64-v8a","x86","x86_64")
def require(ok,msg):
    if not ok: raise ValueError(msg)
def sha(data): return hashlib.sha256(data).hexdigest()
def blob(data): return hashlib.sha1(b"blob "+str(len(data)).encode()+b"\0"+data).hexdigest()
def git(root,*args): return subprocess.check_output(["git","-C",str(root),*args],text=True).strip()
def section(block,title):
    lines=block.splitlines()
    i=lines.index(title)+1
    values=[]
    while i<len(lines) and lines[i].strip(): values.extend(lines[i].split()); i+=1
    return sorted(values)
def verify_plan(plan):
    require(all(plan[x]=="OPEN" for x in ("license_admission","security_admission","distribution_admission")),"admission cannot be closed")
    require(len(plan["sources"])==3 and len(plan["open_requirements"])==7,"scope and open requirements")
def configure(blocks):
    require(len(blocks)==4,"four configure blocks")
    result=[]
    for b in blocks:
        require(b.splitlines()[-1]=="License: LGPL version 2.1 or later","unexpected configured license")
        require(re.search(r"(?m)^static\s+yes$",b) and re.search(r"(?m)^shared\s+no$",b),"static linking scope")
        require(section(b,"Libraries:")==["avcodec","avutil","swresample"],"configured library set")
        require(section(b,"External libraries:")==["zlib"],"external configure inventory")
        require(section(b,"External libraries providing hardware acceleration:")==["cuda_llvm"],"hardware configure inventory")
        require(not section(b,"Enabled hwaccels:"),"hardware accelerators enabled")
        result.append(dict(license_label=b.splitlines()[-1],configured_libraries=section(b,"Libraries:"),external_configure=section(b,"External libraries:"),hw_configure=section(b,"External libraries providing hardware acceleration:")))
    return result
def main(upstreams,aar,out):
    verify_plan(PLAN)
    notices=[]
    for row in PLAN["sources"]:
        path=upstreams/row["name"]
        require(git(path,"rev-parse","HEAD")==row["commit"] and not git(path,"status","--porcelain"),"exact source "+row["name"])
        for name,oid in row["files"].items():
            data=(path/name).read_bytes()
            require(blob(data)==oid,"license blob "+name)
            notices.append(dict(source=row["name"],path=name,git_blob=oid,sha256=sha(data)))
        tracked=git(path,"ls-tree","-r","--name-only","HEAD").splitlines()
        discovered=[n for n in tracked if re.match(r"(?i)^(license|copying|notice|patents)",Path(n).name)]
        print("LICENSE_PATHS",row["name"],json.dumps(discovered),flush=True)
    recipe=(upstreams/"media/libraries/decoder_ffmpeg/src/main/jni/build_ffmpeg.sh").read_bytes()
    require(blob(recipe)==PLAN["media_recipe_blob"],"exact build recipe")
    require(b"--enable-static" in recipe and b"--disable-shared" in recipe and b"--enable-gpl" not in recipe and b"--enable-nonfree" not in recipe,"recipe license flags")
    config=(E/"truehd-ffmpeg617-configure-scope.json").read_bytes()
    require(blob(config)==PLAN["configure_blob"],"configure receipt")
    blocks=json.loads(config)["blocks"]
    configured=configure(blocks)
    zpath=E/"ffmpeg617-retained"/f'{PLAN["relink_evidence"]["artifact"]}.zip'
    raw=zpath.read_bytes()
    require(sha(raw)==PLAN["relink_evidence"]["sha256"],"retained exact evidence")
    rows=[]
    with zipfile.ZipFile(zpath) as z:
        r=json.loads(z.read("archive-rebuild.json")); m=json.loads(z.read("relink-manifest.json"))
        require(r["security_admission"]==m["security_admission"]=="OPEN","historical admission")
        require({x["abi"] for x in r["rows"]}==set(ABIS) and len(r["rows"])==4,"ABI records")
        for abi in ABIS:
            row=next(x for x in r["rows"] if x["abi"]==abi)
            cmd=next(x for x in m["rows"] if x["abi"]==abi)["argv"]
            elf=z.read("candidate-"+abi+".elf.txt").decode()
            needed=sorted(re.findall(r"\(NEEDED\).*?\[([^]]+)\]",elf))
            require(needed==row["needed"] and len(needed)==len(set(needed)) and bool(needed),"actual NEEDED reconciliation")
            require(not any("cuda" in n.lower() for n in needed),"unexpected CUDA runtime dependency")
            require("libc++_shared.so" not in needed,"unexpected shared C++ runtime")
            require(all(cmd.count("inputs/"+n)==1 for n in ("ffmpeg_jni.cc.o","libavcodec.a","libavutil.a","libswresample.a")),"static link input scope")
            rows.append(dict(abi=abi,needed=needed,link_inputs=4,zlib_dynamic="libz.so" in needed,cuda_dynamic=False))
    require(sha(aar.read_bytes())==PLAN["stock_aar_sha256"],"exact stock AAR")
    with zipfile.ZipFile(aar) as z:
        names=z.namelist()
        require(len(names)==len(set(names)) and {n for n in names if n.startswith("jni/") and n.endswith(".so")}=={f"jni/{a}/libffmpegJNI.so" for a in ABIS},"stock AAR native inventory")
        stock_notice=[dict(path=n,sha256=sha(z.read(n))) for n in names if not n.endswith("/") and re.match(r"(?i)^(license|copying|notice|patents)",Path(n).name)]
        require(z.testzip() is None,"stock AAR CRC")
    negatives=0
    for key in ("license_admission","distribution_admission","security_admission"):
        bad=copy.deepcopy(PLAN); bad[key]="PASS"
        try: verify_plan(bad)
        except ValueError: negatives+=1
        else: raise RuntimeError("false approval accepted")
    for old,new in (("LGPL version 2.1 or later","GPL version 3"),("cuda_llvm","cuda"),("shared                    no","shared                    yes")):
        bad=blocks.copy(); bad[0]=bad[0].replace(old,new)
        try: configure(bad)
        except ValueError: negatives+=1
        else: raise RuntimeError("mutated configuration accepted")
    require(negatives==6,"negative count")
    out.parent.mkdir(parents=True,exist_ok=True)
    receipt=dict(candidate=PLAN["candidate"],license_admission="OPEN",distribution_admission="OPEN",security_admission="OPEN",license_files=notices,configure=configured,rows=rows,stock_aar_notice_entries=stock_notice,negative_checks=negatives,
        limits="Named source license texts, historical configure, static link recipe and actual ELF NEEDED only. No assertion all file-level notices collected, no static reachability inference for detected zlib/cuda_llvm, no final work license choice, patent or legal approval.")
    out.write_text(json.dumps(receipt,indent=2)+"\n")
    print("LICENSE_RECEIPT "+json.dumps(receipt,separators=(",",":")),flush=True)
    print("PASS seven source license files, four ABI dependency records, exact stock AAR and six negative checks; admission OPEN",flush=True)
if __name__=="__main__": main(*map(Path,sys.argv[1:]))
