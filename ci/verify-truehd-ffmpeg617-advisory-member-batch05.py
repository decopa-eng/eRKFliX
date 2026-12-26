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
    plan=json.loads((ROOT/"docs/project/evidence/truehd-ffmpeg617-advisory-member-review-batch05.json").read_text())
    require(plan["candidate"]==CANDIDATE and plan["security_admission"]=="OPEN" and len(plan["rows"])==13,"batch identity")
    require(len({r["id"] for r in plan["rows"]})==13,"unique selected IDs")
    baseline="3dbd7a001fc78be2f3209b301cafaaf5fa50476a:docs/project/evidence/truehd-ffmpeg617-advisory-discovery-ledger.json"
    require(git(ROOT,"rev-parse",baseline)=="4115d4db82c29bae2b1b1adaac167f0442141484","historical ledger identity")
    ledger=json.loads(git(ROOT,"show",baseline))
    open_ids={r["id"] for r in ledger["rows"] if r["disposition"]=="UNTRIAGED"}
    selected=plan["rows"]+plan["excluded_libraries"]+plan["fixes"]+plan["absent_paths"]
    require(len(selected)==len({r["id"] for r in selected})==20 and {r["id"] for r in selected}==open_ids,"selected unique open IDs")
    require(git(source,"rev-parse","HEAD")==CANDIDATE and not git(source,"status","--porcelain"),"source checkout")
    make=(source/"libavcodec/Makefile").read_text()
    require(git(source,"hash-object","libavcodec/Makefile")=="477dcc016b19f5fe017147df6e950951f45c46ab","Makefile identity")
    logical=make.replace("\\\n"," ").splitlines()
    cfg=json.loads((ROOT/"docs/project/evidence/truehd-ffmpeg617-configure-scope.json").read_text())
    require(cfg["ffmpeg"]==CANDIDATE and len(cfg["blocks"])==4,"configure identity")
    def section(block,kind):
        lines=block.splitlines()
        start=lines.index("Enabled "+kind+":")+1
        end=start
        while end<len(lines) and lines[end].strip(): end+=1
        return set(" ".join(lines[start:end]).split())
    scope={kind:[section(b,kind) for b in cfg["blocks"]] for kind in ("decoders","encoders","parsers","bsfs","hwaccels")}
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
            require((row["anchor"] in candidates[key]["description"] or any(row["anchor"] in ref for ref in candidates[key]["references"])) and member==Path(path).with_suffix(".o").name,"advisory source path "+key)
            require(re.fullmatch(r"libavcodec/[a-z0-9_-]+\.c",path) is not None and (source/path).is_file(),"source file "+key)
            require(row["function"] in (source/path).read_text(),"named affected function "+key)
            mappings=[]
            for line in logical:
                if not re.search(r"(?<![\w.-])"+re.escape(member)+r"(?![\w.-])",line): continue
                if not re.match(r"^\s*OBJS",line): continue
                m=re.match(r"^\s*OBJS-\$\(CONFIG_([A-Z0-9_]+)\)\s*\+=",line)
                require(m is not None,"unconditional or unrecognized object mapping "+member)
                mappings.append(m.group(1))
            require(row["expected_mapping"] in mappings,"expected source mapping "+key)
            for flag in mappings:
                name,kind=flag.rsplit("_",1)
                if kind.lower()+"s" in scope:
                    require(all(name.lower() not in b for b in scope[kind.lower()+"s"]),"enabled object mapping "+flag)
                else:
                    # CBS_JPEG is an internal configure flag, not a public codec list.
                    # Do not infer disabled state from public lists; require exact member absence below.
                    require(flag=="CBS_JPEG" and member=="cbs_jpeg.o","unexpected internal mapping "+flag)
            check_absence(member,inventories)
            results.append(dict(id=key,path=path,member=member,source_blob=git(source,"hash-object",path),
                mappings=sorted(set(mappings)),status="SELECTED_AFFECTED_SOURCE_MEMBER_ABSENT_4_ABIS",
                scope="Exact named affected source member only; not proof for other components or product libraries."))
        require(all("shorten" not in b for b in scope["decoders"]),"Shorten decoder enabled")
        require("demux_audio(" in (source/"libavformat/ty.c").read_text(),"TY source identity")
        require("CONFIG_TY_DEMUXER" in (source/"libavformat/Makefile").read_text(),"TY mapping")
        require(all("huffyuv" not in b for b in scope["encoders"]),"Huffyuv enabled")
        require(set(ABIS)=={"armeabi-v7a","arm64-v8a","x86","x86_64"},"architecture scope")
        # Each distinct member must independently fail when inserted into each inventory.
        mutations=0
        for member in sorted({r["member"] for r in results}):
            for inventory in inventories:
                bad=inventories.copy()
                bad[inventory]=set(bad[inventory])|{member}
                try: check_absence(member,bad)
                except ValueError: mutations+=1
                else: raise RuntimeError("mutation escaped "+member)
        # Exact library boundary, not member basename: options.o and other names can collide.
        for block in cfg["blocks"]:
            require(set(block.split("Libraries:",1)[1].split("\n\n",1)[0].split())==set(LIBS),"built libraries")
            require(not block.split("Programs:",1)[1].split("\n\n",1)[0].strip(),"standalone programs")
            for kind in ("filters","demuxers","muxers","protocols"):
                require(not section(block,kind),"unexpected "+kind)
        require(all(set(r["link_inputs_sha256"])=={"ffmpeg_jni.cc.o","libavcodec.a","libavutil.a","libswresample.a"} for r in old["rows"]),"exact link inputs")
        lib_results=[]
        for row in plan["excluded_libraries"]:
            key,path=row["id"],row["path"]
            record=candidates[key]
            require(record["status"]=="UNTRIAGED" and re.fullmatch(r"libav(?:filter|format)/[a-zA-Z0-9_./-]+\.c",path) and ".." not in Path(path).parts,"library path")
            require(row["anchor"] in record["description"] and (source/path).is_file(),"advisory library reference "+key)
            lib_results.append(dict(id=key,path=path,source_path_present=(source/path).is_file(),status="NAMED_AFFECTED_LIBRARY_NOT_IN_EXACT_LINK_INPUTS"))
        fixed=[]
        for row in plan["fixes"]:
            key,path=row["id"],row["path"]
            require(candidates[key]["status"]=="UNTRIAGED","fix state "+key)
            require(git(source,"hash-object",path)==row["blob"],"exact source blob "+key)
            body=(source/path).read_text()
            if key=="CVE-2026-107677":
                require(any(row["fix"] in u for u in candidates[key]["references"]),"cited avstring fix")
                fn=body.split("char *av_strireplace(",1)[1].split("\n}",1)[0]
                require(re.search(r"if \(!fromlen\)\s*return av_strdup\(str\);",fn) and fn.index("if (!fromlen)")<fn.index("while ((pstr2"),"empty search guard")
            elif key=="CVE-2026-30999":
                require(row["source"]=="https://ffmpeg.org/security.html" and any("tools/zmqsend.c" in u for u in candidates[key]["references"]),"official fix mapping")
                require("char *src_buf = NULL, *recv_buf;" in body and "av_freep(&src_buf);" in body,"standalone caller cleanup fix")
                require(git(source,"hash-object","libavutil/bprint.c")=="540eb0cc571d4e8ab5ffaab90f8b7f8aafbd56b6","shared API source identity")
            else: raise ValueError("unknown fix")
            fixed.append(dict(row,status="CITED_FIX_PRESENT_IN_PINNED_SOURCE"))
        absent=[]
        for row in plan["absent_paths"]:
            key,path,fn=row["id"],row["path"],row["function"]
            record=candidates[key]
            require(record["status"]=="UNTRIAGED" and row["anchor"] in record["description"],"absent path advisory "+key)
            require(not (source/path).exists(),"affected path exists "+path)
            found=subprocess.run(["git","-C",str(source),"grep","-n","-w",fn,"--","libavcodec","libavutil"],capture_output=True,text=True)
            require(found.returncode==1 and not found.stdout and not found.stderr,"affected function present or grep failed "+fn)
            if "flag" in row:
                require("CONFIG_"+row["flag"] not in make,"feature mapping exists "+row["flag"])
            if key=="CVE-2026-125254":
                require(not (source/"libavcodec/vvc").exists() and all("vvc" not in b for b in scope["decoders"]),"VVC decoder scope")
            absent.append(dict(row,status="NAMED_AFFECTED_PATH_AND_FUNCTION_ABSENT"))
        print(f"PASS {len(lib_results)} named excluded-library scopes, {len(fixed)} source fixes and {len(absent)} named absent paths/functions")
        print("PASS TY/Shorten combined path, Huffyuv encoder and four target architecture scope")
        output.parent.mkdir(parents=True,exist_ok=True)
        output.write_text(json.dumps(dict(candidate=CANDIDATE,source_triage_sha256=TRIAGE_SHA,source_linked_sha256=LINKED_SHA,
            rows=results,library_dispositions=lib_results,fix_dispositions=fixed,absent_path_dispositions=absent,distinct_members=len({r["member"] for r in results}),negative_checks=mutations,
            retained_open=plan["retained_open"],security_admission="OPEN",
            limits="Manually selected explicit affected source-file mapping, exact source/configuration and static archive member inventories; not general call-graph or all-vulnerability proof."),indent=2)+"\n")
        print(f"PASS {len(results)} selected advisory member exclusions, {len({r['member'] for r in results})} distinct members, {mutations} negative checks; security OPEN")
        for row in results: print(row["id"],row["member"],",".join(row["mappings"]))
        for row in lib_results+fixed+absent: print(row["id"],row["status"])
if __name__=="__main__":
    main(*map(Path,sys.argv[1:]))
