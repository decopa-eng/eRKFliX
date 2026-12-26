#!/usr/bin/env python3
"""Exact publisher ELF full symbols, named relocations and direct-branch leads."""
import hashlib,json,re,subprocess,sys,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]; E=ROOT/"docs/project/evidence"
NAMES={"xmlHasFeature","xmlParserVersion","xmlReadMemory","xmlCreatePushParserCtxt","xmlNewParserCtxt","xmlFreeParserCtxt","xmlCtxtReset","xmlBufferAddHead","xmlParseChunk","xmlTextReaderSetup","xmlReaderNewMemory","xmlReaderNewWalker","xmlTextReaderRead"}
def require(ok,msg):
    if not ok:raise ValueError(msg)
def digest(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def cmd(*args):return subprocess.check_output(args,text=True)
def main(aar,libs,out):
    require(digest(aar)=="2f95b27f170ed73d443872d5227f77b33e752df9bafe3fd306db1790d5a7f2da","AAR")
    old=E/"libmpv151-retained/17872348128.zip"
    require(digest(old)=="0eceb91cf790df8e71144308abc1f45ba554f2f1c539b94865fa7df895c7e1fa","publisher evidence")
    with zipfile.ZipFile(old) as z:expected={x["name"]:x["sha256"] for x in json.loads(z.read("native-inventory.json"))}
    require(len(expected)==40,"inventory")
    libs.mkdir();out.mkdir()
    rows=[]
    with zipfile.ZipFile(aar) as z:
        for name,h in sorted(expected.items()):
            raw=z.read(name);require(hashlib.sha256(raw).hexdigest()==h,"native hash")
            f=libs/Path(name).relative_to("jni");f.parent.mkdir(parents=True,exist_ok=True);f.write_bytes(raw)
            tables={};selected=[];table=None
            for line in cmd("readelf","-Ws",str(f)).splitlines():
                m=re.match(r"Symbol table '([^']+)' contains (\d+) entries:",line)
                if m:
                    table=m[1];require(table not in tables,"duplicate table");tables[table]=int(m[2]);continue
                p=line.split()
                if table and len(p)>=8 and p[0].endswith(":") and p[0][:-1].isdigit():
                    n=p[7].split("@")[0]
                    if n in NAMES:
                        selected.append(dict(table=table,name=n,value=p[1],size=int(p[2]),type=p[3],bind=p[4],visibility=p[5],section=p[6]))
            require(".dynsym" in tables,"missing dynamic table")
            rel=[];rel_count=0;section=None
            for line in cmd("readelf","-rW",str(f)).splitlines():
                m=re.match(r"Relocation section '([^']+)'",line)
                if m:section=m[1]
                if re.match(r"^\s*[0-9a-fA-F]+\s+[0-9a-fA-F]+\s+R_",line):
                    rel_count+=1
                    hits=sorted(n for n in NAMES if re.search(r"(?<![A-Za-z0-9_])"+n+r"(?![A-Za-z0-9_])",line))
                    if hits:rel.append(dict(section=section,names=hits,record=line.strip()))
            rows.append(dict(path=name,sha256=h,tables=tables,selected_symbols=selected,relocation_records=rel_count,named_relocations=rel))
    # A label-bearing direct branch can demonstrate a specific call in this ELF;
    # no label or relocation is not evidence that statically bound/hidden code is absent.
    direct=[]
    for lib in ("libavformat.so","libmpv.so"):
        f=libs/"x86_64"/lib;caller=None;hits=[]
        with subprocess.Popen(["objdump","-d","-w","--no-show-raw-insn",str(f)],stdout=subprocess.PIPE,text=True) as proc:
            for line in proc.stdout:
                m=re.match(r"^[0-9a-f]+ <([^>]+)>:$",line.strip())
                if m:caller=m[1];continue
                m=re.match(r"^\s*([0-9a-f]+):\s+(callq?|jmpq?)\s+([0-9a-f]+)\s+<([^>]+)>",line)
                if m:
                    label=m[4];name=label.split("@")[0]
                    if name not in NAMES or "+" in label or "-" in label:continue
                    sym=next(r for r in rows if r["path"]==f"jni/x86_64/{lib}")
                    exact=any(s["name"]==name and s["section"]!="UND" and int(s["value"],16)==int(m[3],16) for s in sym["selected_symbols"])
                    hits.append(dict(caller=caller,offset=m[1],branch=m[2],target=label,target_address=m[3],exact_defined_entry=exact))
            require(proc.wait()==0,"objdump")
        direct.append(dict(library=lib,scope="named direct x86_64 branches to symbol entries, excluding interior offsets",branches=hits))
    require(len(rows)==40,"rows")
    r=dict(security_admission="OPEN",rows=rows,direct_branch_leads=direct,limits="Complete reported ELF symbol-table and relocation inventory for named XML APIs. No inference of hidden code absence when stripped. Direct branch labels and exact defined-entry matches are bounded leads, not full control-flow or actual runtime binding.")
    (out/"elf-provider-scope.json").write_text(json.dumps(r,indent=2)+"\n")
    print("ELF_PROVIDER "+json.dumps(r,separators=(",",":")),flush=True)
    print("PASS 40 exact native hashes, full symbol table inventory and named relocations; security OPEN",flush=True)
if __name__=="__main__":main(*map(Path,sys.argv[1:]))
