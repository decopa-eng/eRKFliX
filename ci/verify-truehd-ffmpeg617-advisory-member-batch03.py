#!/usr/bin/env python3
"""Verify manually mapped advisory source-member exclusions using exact retained evidence."""
import copy
import hashlib
import json
import re
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
CANDIDATE="64f08760e20e4b48b5278f1cc1f8829f3c198f5c"
ABIS=("armeabi-v7a","arm64-v8a","x86","x86_64")
LIBS=("avcodec","avutil","swresample")
TRIAGE_SHA="5994903682c94848484d66276beb4a6ea9619b6dda4a46c9174eeadd6d65bbe4"
LINKED_SHA="fba3cd6b73194e4c5cdcd9c68a8fd09d34c349fff8dd23f6513cbe17c351ad4d"
def require(ok,msg):
    if not ok: raise ValueError(msg)
def sha(data): return hashlib.sha256(data).hexdigest()
def git(root,*args):
    return subprocess.check_output(["git","-C",str(root),*args],text=True).strip()
def check_absence(member,inventories):
    require(all(member not in items for items in inventories.values()),"member present "+member)
def main(triage_zip,linked_zip,source,output):
    require(triage_zip.stat().st_size==49360 and sha(triage_zip.read_bytes())==TRIAGE_SHA,"triage ZIP")
    require(linked_zip.stat().st_size==208310 and sha(linked_zip.read_bytes())==LINKED_SHA,"linked ZIP")
    with zipfile.ZipFile(triage_zip) as z:
        triage=json.loads(z.read("triage.json"))
    require(triage["candidate"]==CANDIDATE and triage["security_admission"]=="OPEN" and len(triage["rows"])==230,"triage identity")
    candidates={r["id"]:r for r in triage["rows"]}
    require(len(candidates)==230,"unique triage")
    plan=json.loads((ROOT/"docs/project/evidence/truehd-ffmpeg617-advisory-member-review-batch03.json").read_text())
    require(plan["candidate"]==CANDIDATE and plan["security_admission"]=="OPEN" and len(plan["rows"])==21,"batch identity")
    require(len({r["id"] for r in plan["rows"]})==21,"unique selected IDs")
    previous=set()
    for suffix in ("01","02"):
        prior=json.loads((ROOT/f"docs/project/evidence/truehd-ffmpeg617-advisory-member-review-batch{suffix}.json").read_text())
        previous.update(r["id"] for r in prior["rows"]+prior.get("shared",[]))
    selected=[r["id"] for r in plan["rows"]+plan["absent_paths"]]
    require(len(selected)==len(set(selected))==27 and not previous.intersection(selected),"batch overlap/count")
    require(git(source,"rev-parse","HEAD")==CANDIDATE and not git(source,"status","--porcelain"),"source checkout")
    make=(source/"libavcodec/Makefile").read_text()
    require(git(source,"hash-object","libavcodec/Makefile")=="477dcc016b19f5fe017147df6e950951f45c46ab","Makefile identity")
    logical=make.replace("\\\n"," ").splitlines()
    fmt=(source/"libavformat/Makefile").read_text()
    require(git(source,"hash-object","libavformat/Makefile")=="d88d40974eb53cc3a5619ad37c7d0954abbd0060","format Makefile identity")
    format_logical=fmt.replace(chr(92)+chr(10)," ").splitlines()
    cfg=json.loads((ROOT/"docs/project/evidence/truehd-ffmpeg617-configure-scope.json").read_text())
    require(cfg["ffmpeg"]==CANDIDATE and len(cfg["blocks"])==4,"configure identity")
    def section(block,kind):
        lines=block.splitlines()
        start=lines.index("Enabled "+kind+":")+1
        end=start
        while end<len(lines) and lines[end].strip(): end+=1
        return set(" ".join(lines[start:end]).split())
    scope={kind:[section(b,kind) for b in cfg["blocks"]] for kind in ("decoders","encoders","parsers","bsfs","hwaccels","demuxers","muxers")}
    with tempfile.TemporaryDirectory() as temp:
        work=Path(temp)
        required={"archive-rebuild.json","linked-scope.json"}
        for abi in ABIS:
            required.update({f"{abi}-prestrip.nm",f"{abi}-link-inputs.sha256"})
            required.update(f"{abi}-{lib}.members" for lib in LIBS)
        with zipfile.ZipFile(linked_zip) as z:
            require(len(z.namelist())==len(set(z.namelist())) and required<=set(z.namelist()),"linked entries")
            for name in required:
                require(0<z.getinfo(name).file_size<=2_000_000,"linked entry size")
                (work/name).write_bytes(z.read(name))
        old=json.loads((work/"linked-scope.json").read_text())
        subprocess.run([sys.executable,str(ROOT/"ci/verify-truehd-ffmpeg617-hardened-linked-scope.py"),str(work)],check=True)
        require(json.loads((work/"linked-scope.json").read_text())==old,"original linked receipt")
        inventories={}
        for abi in ABIS:
            row=next(r for r in old["rows"] if r["abi"]==abi)
            for name,digest in row["evidence_sha256"].items():
                require(sha((work/name).read_bytes())==digest,"inventory digest "+name)
            for lib in LIBS:
                inventories[abi,lib]=set((work/f"{abi}-{lib}.members").read_text().split())
        results=[]
        for row in plan["rows"]:
            key,path,member=row["id"],row["path"],row["member"]
            require(row["status"]=="PENDING_EXACT_MEMBER_VERIFICATION" and candidates[key]["status"]=="UNTRIAGED","candidate state")
            require(row["anchor"] in candidates[key]["description"] and member==Path(path).with_suffix(".o").name,"advisory source path "+key)
            require(re.fullmatch(r"libav(?:codec|format)/[a-z0-9_-]+\.c",path) is not None and (source/path).is_file(),"source file "+key)
            if row["function"]:
                require(row["function"] in (source/path).read_text(),"named function "+key)
            is_format=path.startswith("libavformat/")
            if is_format:
                for block in cfg["blocks"]:
                    libtext=block.split("Libraries:",1)[1].split("\n\n",1)[0]
                    require(set(libtext.split())==set(LIBS),"exact built library scope")
            mappings=[]
            for line in (format_logical if is_format else logical):
                if not re.search(r"(?<![\w.-])"+re.escape(member)+r"(?![\w.-])",line): continue
                if not re.match(r"^\s*OBJS",line): continue
                m=re.match(r"^\s*OBJS-\$\(CONFIG_([A-Z0-9_]+)\)\s*\+=",line)
                require(m is not None,"unconditional or unrecognized object mapping "+member)
                mappings.append(m.group(1))
            require(row["expected_mapping"] in mappings,"expected source mapping "+key)
            for flag in mappings:
                parts=flag.rsplit("_",1)
                if len(parts)==2 and parts[1].lower()+"s" in scope:
                    name,kind=parts
                    require(all(name.lower() not in b for b in scope[kind.lower()+"s"]),"enabled object mapping "+flag)
                else:
                    # Internal configure flags are NOT inferred from public codec lists.
                    # The actual named member absence in all 12 inventories is the gate.
                    require(flag in {"V4L2_M2M","MEDIACODEC","HEVCPARSE","CBS_JPEG","MPEGVIDEOENC","QSVENC","VDPAU","VAAPI","CBS_VP9","NVDEC","CBS_H264","CBS_H265","CBS_H266"},"unexpected internal mapping "+flag)
            check_absence(member,inventories)
            results.append(dict(id=key,path=path,member=member,source_blob=git(source,"hash-object",path),
                mappings=sorted(set(mappings)),status="SELECTED_AFFECTED_SOURCE_MEMBER_ABSENT_4_ABIS",
                scope="Exact named affected source member only; not proof for other components or product libraries."))
        # Each distinct member must independently fail when inserted into each inventory.
        mutations=0
        for member in sorted({r["member"] for r in results}):
            for inventory in inventories:
                bad=inventories.copy()
                bad[inventory]=set(bad[inventory])|{member}
                try: check_absence(member,bad)
                except ValueError: mutations+=1
                else: raise RuntimeError("mutation escaped "+member)
        absent_results=[]
        for row in plan["absent_paths"]:
            key,path,group=row["id"],row["path"],row["group"]
            require(candidates[key]["status"]=="UNTRIAGED" and path in candidates[key]["description"],"absent-path advisory "+key)
            require(not (source/path).exists(),"named source path present "+path)
            if group=="vvc":
                require(not (source/"libavcodec/vvc").exists() and "CONFIG_VVC_DECODER" not in make,"VVC implementation present")
                require(all("vvc" not in b for b in scope["decoders"]+scope["parsers"]),"VVC enabled")
                # Parser/CBS sources in this older release are separate; do not exclude all H.266 code.
            elif group=="libxevd":
                require("CONFIG_LIBXEVD_DECODER" not in make and all("libxevd" not in b for b in scope["decoders"]),"XEVD mapping present")
            elif group=="lcevc":
                require("LCEVC" not in make and all("lcevc" not in b for b in scope["decoders"]),"LCEVC mapping present")
            elif group=="dovi_encoder":
                dovi=(source/"libavcodec/dovi_rpu.c").read_text()
                require(git(source,"hash-object","libavcodec/dovi_rpu.c")=="d0f32daf5fac1efcbf3614c27867bdd10df611ef","DOVI source identity")
                require("dovi_configure_ext" not in dovi and "dovi_rpuenc.o" not in make,"named DOVI encoder present")
                require(all(not b for b in scope["encoders"]+scope["bsfs"]),"unexpected encoders or BSFs")
            else: raise ValueError("unknown absent path group")
            absent_results.append(dict(id=key,path=path,group=group,status="NAMED_AFFECTED_SOURCE_PATH_ABSENT_AND_FEATURE_SCOPE_EXCLUDED"))
        print("PASS six named affected-path and feature-scope checks; no blanket version or shared-code claim")
        output.parent.mkdir(parents=True,exist_ok=True)
        output.write_text(json.dumps(dict(candidate=CANDIDATE,source_triage_sha256=TRIAGE_SHA,source_linked_sha256=LINKED_SHA,
            rows=results,absent_path_dispositions=absent_results,distinct_members=len({r["member"] for r in results}),negative_checks=mutations,
            security_admission="OPEN",
            limits="Selected source member absence, including internal conditional Makefile mappings (not proof internal flags are disabled); six named absent paths plus excluded feature scope. Not general reachability, renamed/shared code, other binaries or all-vulnerability proof."),indent=2)+"\n")
        print(f"PASS {len(results)} selected advisory member exclusions, {len({r['member'] for r in results})} distinct members, {mutations} negative checks; security OPEN")
        for row in results: print(row["id"],row["member"],",".join(row["mappings"]))
        for row in absent_results: print(row["id"],row["path"],row["status"])
if __name__=="__main__":
    main(*map(Path,sys.argv[1:]))
