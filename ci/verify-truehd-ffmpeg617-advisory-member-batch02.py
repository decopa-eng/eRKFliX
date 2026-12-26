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
    plan=json.loads((ROOT/"docs/project/evidence/truehd-ffmpeg617-advisory-member-review-batch02.json").read_text())
    require(plan["candidate"]==CANDIDATE and plan["security_admission"]=="OPEN" and len(plan["rows"])==29,"batch identity")
    require(len({r["id"] for r in plan["rows"]})==29,"unique selected IDs")
    prior=json.loads((ROOT/"docs/project/evidence/truehd-ffmpeg617-advisory-member-review-batch01.json").read_text())
    require(not {r["id"] for r in prior["rows"]} & {r["id"] for r in plan["rows"]+plan["shared"]},"batch overlap")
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
            require(path in candidates[key]["description"] and member==Path(path).with_suffix(".o").name,"advisory source path "+key)
            require(re.fullmatch(r"libavcodec/[a-z0-9_-]+\.c",path) is not None and (source/path).is_file(),"source file "+key)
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
                require(kind.lower()+"s" in scope and all(name.lower() not in b for b in scope[kind.lower()+"s"]),"enabled object mapping "+flag)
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
        # Independently verify the five manually researched shared/source dispositions.
        shared=plan["shared"]
        expected={"CVE-2023-50008","CVE-2025-25468","CVE-2025-25469","CVE-2026-107678","CVE-2026-125224"}
        require(len(shared)==5 and {r["id"] for r in shared}==expected,"shared review identity")
        for row in shared:
            require(candidates[row["id"]]["status"]=="UNTRIAGED","shared candidate state")
            if "blob" in row:
                require(git(source,"hash-object",row["path"])==row["blob"],"shared source identity")
        color=(source/"libavfilter/vf_colorcorrect.c").read_text()
        color=color.split("static av_cold void uninit(AVFilterContext *ctx)",1)[1].split("\n}",1)[0]
        require("av_freep(&s->uhistogram);" in color and "av_freep(&s->vhistogram);" in color,"colorcorrect fix missing")
        require(all(not section(b,"filters") for b in cfg["blocks"]),"unexpected filters")
        require(not (source/"libavformat/iamf_parse.c").exists() and not (source/"libavutil/iamf.c").exists(),"IAMF source present")
        require("iamf" not in (source/"libavformat/Makefile").read_text().lower() and "iamf" not in (source/"libavutil/Makefile").read_text().lower(),"IAMF mapping present")
        enc=(source/"libavutil/encryption_info.c").read_text().split("void av_encryption_init_info_free(AVEncryptionInitInfo *info)",1)[1].split("\n}",1)[0]
        require("while (info)" in enc and "AVEncryptionInitInfo *next = info->next;" in enc and "info = next;" in enc and "av_encryption_init_info_free(" not in enc,"iterative encryption free fix missing")
        vorbis=(source/"libavcodec/vorbis_parser.c").read_text()
        require(any(line.startswith("OBJS =") and "vorbis_parser.o" in line for line in logical),"unconditional Vorbis member expected")
        guard=vorbis.split("#if CONFIG_VORBIS_PARSER",1)[1].split("#endif /* CONFIG_VORBIS_PARSER */",1)[0]
        require("static int vorbis_parse(" in guard and "const AVCodecParser ff_vorbis_parser" in guard and "static int vorbis_parse(" not in vorbis.split("#if CONFIG_VORBIS_PARSER",1)[0],"Vorbis guard")
        require(all("vorbis" not in s for s in scope["parsers"]),"Vorbis parser enabled")
        vorbis_symbols={}
        for abi in ABIS:
            symbols=[line.split()[0] for line in (work/f"{abi}-prestrip.nm").read_text().splitlines() if line.strip()]
            require(not any(re.fullmatch(r"(?:vorbis_parse|ff_vorbis_parser)(?:\\..*)?",s) for s in symbols),"affected registered Vorbis symbol present "+abi)
            vorbis_symbols[abi]={"archive_member_present":"vorbis_parser.o" in inventories[abi,"avcodec"],"public_helpers":[s for s in symbols if s.startswith("av_vorbis_parse_")]}
        print("PASS five bounded shared/source dispositions; Vorbis registered parser absent, public helpers not excluded")
        print(json.dumps(vorbis_symbols,sort_keys=True))
        output.parent.mkdir(parents=True,exist_ok=True)
        output.write_text(json.dumps(dict(candidate=CANDIDATE,source_triage_sha256=TRIAGE_SHA,source_linked_sha256=LINKED_SHA,
            rows=results,shared_dispositions=shared,vorbis_evidence=vorbis_symbols,distinct_members=len({r["member"] for r in results}),negative_checks=mutations,
            security_admission="OPEN",
            limits="Manually selected explicit affected source-file mapping, exact source/configuration and static archive member inventories; not general call-graph or all-vulnerability proof."),indent=2)+"\n")
        print(f"PASS {len(results)} selected advisory member exclusions, {len({r['member'] for r in results})} distinct members, {mutations} negative checks; security OPEN")
        for row in results: print(row["id"],row["member"],",".join(row["mappings"]))
if __name__=="__main__":
    main(*map(Path,sys.argv[1:]))
