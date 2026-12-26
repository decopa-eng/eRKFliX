#!/usr/bin/env python3
"""Reconcile eight exact-commit XML records and bounded source/ELF API leads."""
import hashlib,json,re,sys,tarfile,zipfile,subprocess
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1];E=ROOT/"docs/project/evidence"
PREFIX="libmpv-1.5.1-sources/"
XML="buildscripts/deps/libxml2/"
MAP={
"CVE-2026-137067":("valid.c",["xmlValidatePopElement","xmlCtxtReset","xmlTextReaderSetup","xmlReaderNewMemory"],"VALID"),
"CVE-2026-137068":("xmlreader.c",["xmlTextReaderSetup","xmlReaderNewMemory","xmlReaderNewFile","xmlReaderNewIO","xmlReaderNewDoc","xmlTextReaderRead"],"READER"),
"CVE-2026-137069":("xmlreader.c",["xmlTextReaderSetup","xmlReaderNewMemory","xmlReaderNewFile","xmlReaderNewIO","xmlReaderNewDoc"],"READER"),
"CVE-2026-137072":("xmlreader.c",["xmlTextReaderCurrentDoc","xmlTextReaderClose","xmlValidatePopElement"],"VALID"),
"CVE-2026-137073":("xmlreader.c",["xmlReaderNewWalker","xmlTextReaderClose"],"READER"),
"CVE-2026-137075":("buf.c",["xmlBufferAddHead","xmlBufferCreate","xmlBufferAdd"],"CORE"),
"CVE-2026-137082":("parser.c",["xmlParseStartTag2","xmlCtxtReset","xmlCtxtReadMemory","xmlCtxtReadFile","xmlCtxtReadIO","xmlCtxtReadDoc","xmlSAXUserParseMemory"],"SAX1"),
"CVE-2026-156182":("xmlregexp.c",["xmlRegExecPushStringInternal","xmlRegExecPushString2","xmlRegexpCompile"],"REGEXP")}
# These are named path/API leads; not a complete call graph or proof of reachability.
EXTRA={"xmlReaderForMemory","xmlReaderForFile","xmlReaderForIO","xmlReaderForDoc","xmlReaderWalker","xmlReadMemory","xmlReadFile","xmlParseChunk","xmlCreatePushParserCtxt","xmlCtxtUseOptions","XML_PARSE_DTDVALID"}
def require(ok,msg):
    if not ok:raise ValueError(msg)
def sha(b):return hashlib.sha256(b).hexdigest()
def digest(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def main(source,libs,out):
    require(digest(source)=="4480cf34c93d1bab8178e033126d6b0af73b587bf95b92b653b159b98eba43ec","exact source")
    zpath=E/"libmpv151-retained/17896620481.zip"
    require(digest(zpath)=="6176ae9e3138cdaec3c12bc2e72aeab07b07abad50f62fda4553cbb4a4f400d3","exact raw commit evidence")
    receipt=json.loads((E/"libmpv151-commit-discovery-receipt.json").read_text())
    row=next(x for x in receipt["rows"] if x["name"]=="libxml2")
    require(set(row["new_ids"])==set(MAP) and row["commit"]=="96498992efa48d52b0e8b83058bd88dbdaf153c1","eight candidate IDs")
    with zipfile.ZipFile(zpath) as z:
        raw=z.read("libxml2-00.json")
        require(sha(raw)==row["files"][0]["sha256"],"raw response identity")
        records={v["id"]:v for v in json.loads(raw)["vulns"]}
    require(set(MAP)<=set(records),"candidate record set")
    names=set(n for _,ns,_ in MAP.values() for n in ns)|EXTRA
    pat=re.compile(rb"\b(?:"+b"|".join(n.encode() for n in sorted(names))+rb")\b")
    wanted={XML+v[0] for v in MAP.values()}|{XML+"include/libxml/parser.h",XML+"meson.build",XML+"meson_options.txt"}
    found={};leads=[];scanned=0;skipped=[]
    with tarfile.open(source,"r|xz") as t:
        for m in t:
            if not m.isfile() or not m.name.startswith(PREFIX):continue
            n=m.name[len(PREFIX):]
            if n in wanted:
                require(n not in found and m.size<8000000,"metadata size")
                found[n]=t.extractfile(m).read()
            if n.startswith(XML) or Path(n).suffix.lower() not in {".c",".h",".cc",".cpp",".hpp",".rs",".kt",".java",".m",".mm"}:continue
            if m.size>8*1024*1024:skipped.append(n);continue
            data=t.extractfile(m).read();scanned+=1
            hits=sorted({x.decode() for x in pat.findall(data)})
            if hits:leads.append(dict(path=n,sha256=sha(data),tokens=hits))
    require(set(found)==wanted,"affected source inventory")
    header=found[XML+"include/libxml/parser.h"].decode()
    features={n:int(re.search(r"\bXML_WITH_"+n+r"\s*=\s*(\d+)",header).group(1)) for n in ("VALID","REGEXP","SAX1","READER")}
    require(features=={"VALID":11,"REGEXP":22,"SAX1":8,"READER":5},"feature enum")
    rows=[]
    for id,(path,apis,feat) in MAP.items():
        v=records[id]
        desc=v.get("details",v.get("summary",""))
        require(isinstance(desc,str) and desc,"description")
        rows.append(dict(id=id,description=desc,references=[x["url"] for x in v.get("references",[])],affected_path=path,source_sha256=sha(found[XML+path]),api_leads=apis,feature_lead=feat,
            source_status="AFFECTED_PATH_PRESENT_REVIEW_REQUIRED",product_applicability="OPEN"))
    old=E/"libmpv151-retained/17872348128.zip"
    require(digest(old)=="0eceb91cf790df8e71144308abc1f45ba554f2f1c539b94865fa7df895c7e1fa","original publisher evidence")
    with zipfile.ZipFile(old) as z:expected={x["name"]:x["sha256"] for x in json.loads(z.read("native-inventory.json"))}
    binary=[]
    for path,h in sorted(expected.items()):
        f=libs/Path(path).relative_to("jni");require(digest(f)==h,"exact ELF")
        defined=set();undefined=set()
        for line in subprocess.check_output(["readelf","--dyn-syms","--wide",str(f)],text=True).splitlines():
            fields=line.split()
            if len(fields)>=8 and fields[0].endswith(":"):
                n=fields[7].split("@")[0]
                if n in names:(undefined if fields[6]=="UND" else defined).add(n)
        binary.append(dict(path=path,defined=sorted(defined),undefined=sorted(undefined)))
    require(len(binary)==40 and all(len(r["description"])>0 for r in rows),"scope")
    result=dict(security_admission="OPEN",rows=rows,feature_enum=features,source_files_scanned=scanned,oversize_skipped=skipped,source_token_leads=leads,binary_rows=binary,limits="Raw source token references outside libxml2 include tests, comments and disabled paths; not a call graph. Dynamic exports/imports cannot exclude internal code. No exploit execution or applicability closure.")
    (out/"xml-candidates.json").write_text(json.dumps(result,indent=2)+"\n")
    print("XML_SCOPE "+json.dumps(result,separators=(",",":")),flush=True)
    print("PASS eight raw advisory records, exact affected source paths and 40 native API inventories; security OPEN")
if __name__=="__main__":main(*map(Path,sys.argv[1:]))
