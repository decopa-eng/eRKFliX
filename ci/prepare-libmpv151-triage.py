#!/usr/bin/env python3
"""Recover exact candidate descriptions and bind publisher source inventory; no code execution."""
import hashlib,json,tarfile,zipfile,sys,re
from pathlib import Path,PurePosixPath
ROOT=Path(__file__).resolve().parents[1];E=ROOT/"docs/project/evidence"
def require(ok,msg):
    if not ok:raise ValueError(msg)
def sha(b):return hashlib.sha256(b).hexdigest()
def main(source,out):
    with source.open("rb") as f:require(hashlib.file_digest(f,"sha256").hexdigest()=="4480cf34c93d1bab8178e033126d6b0af73b587bf95b92b653b159b98eba43ec","source identity")
    orig=E/"libmpv151-retained/17872348128.zip"
    require(sha(orig.read_bytes())=="0eceb91cf790df8e71144308abc1f45ba554f2f1c539b94865fa7df895c7e1fa","provenance")
    with zipfile.ZipFile(orig) as z:inv=json.loads(z.read("source-inventory.json"))
    expect={x["name"]:x["size"] for x in inv["files"]}
    require(len(expect)==30812,"source inventory")
    observed={};notes=[];interesting=[]
    with tarfile.open(source,"r|xz") as tar:
        for m in tar:
            p=PurePosixPath(m.name);require(not p.is_absolute() and ".." not in p.parts,"unsafe source path")
            if not m.isfile():continue
            require(m.name not in observed and expect.get(m.name)==m.size,"source path/size")
            observed[m.name]=m.size
            if m.name in inv["notice_paths"] or re.search(r"(^|/)(config\.h|config_components\.h|config\.mak|config\.log|ffbuild/config\.mak|Cargo\.lock|VERSION|RELEASE|version\.h|build[^/]*\.(sh|py)|CMakeLists\.txt|meson\.build)$",m.name,re.I):
                require(m.size<=8*1024*1024,"bounded source metadata")
                data=tar.extractfile(m).read();r=dict(path=m.name,bytes=m.size,sha256=sha(data))
                if m.name in inv["notice_paths"]:notes.append(r)
                elif re.search(r"config_components\.h$|config\.mak$|config\.log$|config\.h$|Cargo\.lock$|/VERSION$|/RELEASE$|/build[^/]*\.sh$",m.name):
                    interesting.append(r)
    require(observed==expect and len(notes)==51,"exact source/notice inventory")
    disc=E/"libmpv151-retained/17895004259.zip"
    require(sha(disc.read_bytes())=="8c46d958911ee1592465fa605780dd6b2177d363d25da78ce945144473615acd","discovery identity")
    rows=[]
    with zipfile.ZipFile(disc) as z:
        d=json.loads(z.read("discovery.json"))
        for i,r in enumerate(d["rows"]):
            entries={}
            for j in range(r["nvd_pages"]):
                for item in json.loads(z.read(f"nvd-{i:02}-{j:02}.json"))["vulnerabilities"]:
                    c=item["cve"]
                    entries[c["id"]]=dict(id=c["id"],description=next((x["value"] for x in c["descriptions"] if x["lang"]=="en"),""),references=[x["url"] for x in c["references"]],source="NVD",status="UNTRIAGED")
            for j in range(r["osv_pages"]):
                for v in json.loads(z.read(f"osv-{i:02}-{j:02}.json")).get("vulns",[]):
                    for id in [v["id"],*v.get("aliases",[])]:
                        require(id not in entries,"overlapping record requires reconciliation")
                        entries[id]=dict(id=id,description=v.get("details",v.get("summary","")),references=[x["url"] for x in v.get("references",[])],source="OSV",status="UNTRIAGED")
            require(set(entries)==set(r["candidate_ids"]),"candidate ID set")
            for row in entries.values():
                row.update(component=r["name"],version=r["version"])
                rows.append(row)
                print("ADVISORY "+json.dumps(row,separators=(",",":")),flush=True)
    require(len(rows)==33 and len({r["id"] for r in rows})==33,"candidate count")
    print("SOURCE_METADATA "+json.dumps(interesting,separators=(",",":")),flush=True)
    print("NOTICE_METADATA "+json.dumps(notes,separators=(",",":")),flush=True)
    out.mkdir(parents=True,exist_ok=True)
    (out/"triage.json").write_text(json.dumps(dict(rows=rows,notice_files=notes,metadata_candidates=interesting,source_files=len(observed),security_admission="OPEN",limits="Exact published source tar identity and path/size inventory only, no proof of native build configuration or corresponding-source completeness. All advisories remain untriaged."),indent=2)+"\n")
    print("PASS 33 candidate records, 30812 source paths/sizes and 51 notice digests; security OPEN")
if __name__=="__main__":main(*map(Path,sys.argv[1:]))
