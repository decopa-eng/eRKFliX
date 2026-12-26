#!/usr/bin/env python3
"""Bounded exact function byte comparisons, not semantic equivalence or full call graph."""
import hashlib,json,re,subprocess,sys,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1];E=ROOT/"docs/project/evidence"
ABIS=("armeabi-v7a","arm64-v8a","x86","x86_64")
NAMES=("xmlHasFeature","xmlReadMemory","xmlCreatePushParserCtxt","xmlParseChunk","xmlFreeParserCtxt","xmlBufferAddHead","xmlCtxtReset","xmlNewParserCtxt")
MARKERS=(b"21504-GITv2.15.4\0",b"21400-GITv2.13.0-1355-g03bcb01c7\0")
def require(ok,msg):
    if not ok:raise ValueError(msg)
def digest(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def symbols(p):
    result={}
    for line in subprocess.check_output(["readelf","--dyn-syms","--wide",str(p)],text=True).splitlines():
        a=line.split()
        if len(a)>=8 and a[0].endswith(":") and a[0][:-1].isdigit() and a[3]=="FUNC" and a[6]!="UND":
            name=a[7].split("@")[0]
            if name in (*NAMES,"FcConfigParseAndLoadFromMemory"):
                require(name not in result,"ambiguous symbol "+name)
                result[name]=(int(a[1],16),int(a[2]))
    return result
def segments(p):
    rows=[]
    for line in subprocess.check_output(["readelf","-lW",str(p)],text=True).splitlines():
        a=line.split()
        if a and a[0]=="LOAD" and "E" in a[6:-1]:
            offset,addr,size=int(a[1],16),int(a[2],16),int(a[4],16)
            require(size>0 and offset+size<=p.stat().st_size,"executable segment range")
            rows.append((offset,addr,size))
    require(rows,"no executable load segment")
    return rows
def function(data,segs,value,size,abi):
    # ARM ELF STT_FUNC may set the Thumb state bit, not part of the file address.
    addr=value & ~1 if abi=="armeabi-v7a" else value
    require(size>=8 and size<=1000000,"function size")
    matches=[o+addr-v for o,v,n in segs if v<=addr and addr+size<=v+n]
    require(len(matches)==1,"symbol not uniquely file-backed")
    return data[matches[0]:matches[0]+size]
def matches(data,segs,needle):
    result=[]
    for off,addr,size in segs:
        i=data.find(needle,off,off+size)
        while i>=0:
            result.append(hex(addr+i-off))
            require(len(result)<=10000,"match count bound")
            i=data.find(needle,i+1,off+size)
    return result
def main(aar,out):
    require(digest(aar)=="2f95b27f170ed73d443872d5227f77b33e752df9bafe3fd306db1790d5a7f2da","AAR")
    prior=json.loads((E/"libmpv151-xml-provider-receipt.json").read_text())
    require(prior["security_admission"]=="OPEN" and len(prior["elf"]["rows"])==40,"prior scope")
    expected={r["path"]:r["sha256"] for r in prior["elf"]["rows"]}
    import tempfile
    rows=[];markers=[];fc=[]
    with tempfile.TemporaryDirectory() as d,zipfile.ZipFile(aar) as z:
        root=Path(d)
        for path,h in sorted(expected.items()):
            data=z.read(path);require(hashlib.sha256(data).hexdigest()==h,"ELF identity")
            f=root/Path(path).relative_to("jni");f.parent.mkdir(parents=True,exist_ok=True);f.write_bytes(data)
            markers.append(dict(path=path,exact_nul_terminated_version_literals={m[:-1].decode():data.count(m) for m in MARKERS}))
        for abi in ABIS:
            mp=root/abi/"libmpv.so";av=root/abi/"libavformat.so"
            a=mp.read_bytes();b=av.read_bytes();syms=symbols(mp);ms=segments(mp);avs=segments(av)
            require(set(NAMES)<=set(syms),"missing source symbol")
            for n in NAMES:
                value,size=syms[n];code=function(a,ms,value,size,abi)
                require(len(code)==size,"function byte extent")
                self_hits=matches(a,ms,code)
                expected_addr=hex(value&~1 if abi=="armeabi-v7a" else value)
                require(expected_addr in self_hits,"positive byte match")
                rows.append(dict(abi=abi,name=n,source_address=expected_addr,bytes=size,sha256=hashlib.sha256(code).hexdigest(),source_match_addresses=self_hits,avformat_exact_match_addresses=matches(b,avs,code)))
            if abi=="x86_64":
                value,size=syms["FcConfigParseAndLoadFromMemory"]
                require(size>0,"caller extent")
                leads=[r for x in prior["elf"]["direct_branch_leads"] if x["library"]=="libmpv.so" for r in x["branches"] if r["caller"].split("@")[0]=="FcConfigParseAndLoadFromMemory"]
                require(len(leads)==3 and all(r["branch"]=="call" and r["exact_defined_entry"] for r in leads),"prior branch count")
                for r in leads:
                    n=r["target"].split("@")[0];offset=int(r["offset"],16);target=int(r["target_address"],16)
                    require(syms[n][0]==target,"target exact symbol entry")
                    require(any(v<=offset and offset+5<=v+size for _,v,size in ms),"call instruction executable segment")
                    within=value<=offset and offset+5<=value+size
                    dis=subprocess.check_output(["objdump","-d","-w","--no-show-raw-insn",f"--start-address={offset}",f"--stop-address={offset+5}",str(mp)],text=True)
                    pattern=rf"(?m)^\s*{offset:x}:\s+callq?\s+{target:x}\s+<{re.escape(r['target'])}>"
                    require(re.search(pattern,dis),"direct call disassembly")
                    fc.append(dict(nearest_label="FcConfigParseAndLoadFromMemory",label_start=hex(value),label_bytes=size,call_offset=hex(offset),target=n,target_address=hex(target),within_exported_symbol_extent=within))
    require(len(rows)==32 and len(markers)==40 and len(fc)==3,"scope")
    result=dict(security_admission="OPEN",function_byte_comparisons=rows,version_literal_inventory=markers,fontconfig_calls=fc,limits="Exact complete exported function byte sequences only. No match does not exclude hidden statically linked code, optimization differences or relocation-dependent bytes. Literal presence is not version or reachability proof. Three x86_64 call targets verified; caller attribution only if instruction is within exported symbol extent.")
    out.mkdir()
    (out/"xml-code-scope.json").write_text(json.dumps(result,indent=2)+"\n")
    print("XML_CODE_SCOPE "+json.dumps(result,separators=(",",":")),flush=True)
    print("PASS 40 native identities, 32 exact byte comparisons, three exact call targets and caller extent checks; security OPEN")
if __name__=="__main__":main(*map(Path,sys.argv[1:]))
