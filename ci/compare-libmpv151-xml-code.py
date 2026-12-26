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
def rel_branch_target(addr,raw):
    # Unprefixed relative direct branches only; no indirect/far/prefixed encodings.
    if len(raw)==5 and raw[0] in (0xe8,0xe9):
        return addr+5+int.from_bytes(raw[1:],"little",signed=True)
    if len(raw)==2 and (raw[0]==0xeb or 0x70<=raw[0]<=0x7f or 0xe0<=raw[0]<=0xe3):
        return addr+2+int.from_bytes(raw[1:],"little",signed=True)
    if len(raw)==6 and raw[0]==0x0f and 0x80<=raw[1]<=0x8f:
        return addr+6+int.from_bytes(raw[2:],"little",signed=True)
    return None
def branch_kind(raw):
    if raw[0]==0xe8:return "call"
    if raw[0] in (0xe9,0xeb):return "jump"
    return "conditional"
def branch_self_test():
    cases=[
        (0x1000,bytes.fromhex("e8 fb 0f 00 00"),0x2000,"call"),
        (0x2000,bytes.fromhex("e9 fb ef ff ff"),0x1000,"jump"),
        (0x1000,bytes.fromhex("eb fe"),0x1000,"jump"),
        (0x1000,bytes.fromhex("e8 fa 0f 00 00"),0x1fff,"call"),
        (0x1000,bytes.fromhex("ff d0"),None,None),
        (0x1000,bytes.fromhex("e8 fb 0f 00"),None,None),
        (0x1000,bytes.fromhex("66 e8 fb 0f 00 00"),None,None),
        (0x1000,bytes.fromhex("75 7f"),0x1081,"conditional"),
        (0x1000,bytes.fromhex("0f 84 fa 0f 00 00"),0x2000,"conditional"),
        (0x1000,bytes.fromhex("e2 fe"),0x1000,"conditional"),
        (0x1000,bytes.fromhex("0f 84 fa 0f 00"),None,None),
        (0x1000,bytes.fromhex("0f 85 fa ff ff ff"),0x1000,"conditional"),
    ]
    for addr,raw,expected,kind in cases:
        target=rel_branch_target(addr,raw)
        require(target==expected and (target is None or branch_kind(raw)==kind),"direct branch decoder self-test")
    def file_bytes(data,segs,at,raw):
        return verify_branch_bytes(data,segs,at,raw)
    require(file_bytes(b"\xe8\x00\x00\x00\x00",[(0,0x1000,5)],0x1000,b"\xe8\x00\x00\x00\x00"),"branch file positive")
    require(not file_bytes(b"\xe8\x00\x00\x00\x01",[(0,0x1000,5)],0x1000,b"\xe8\x00\x00\x00\x00"),"branch file mutation")
    require(not file_bytes(b"\xe8\x00\x00\x00\x00",[(0,0x1000,4)],0x1000,b"\xe8\x00\x00\x00\x00"),"branch extent mutation")
    require(not file_bytes(b"\xe8\x00\x00\x00\x00",[(0,0x1000,5),(0,0x1000,5)],0x1000,b"\xe8\x00\x00\x00\x00"),"branch segment ambiguity")
    return len(cases)+4
def verify_branch_bytes(data,segs,at,raw):
    offsets=[o+at-v for o,v,n in segs if v<=at and at+len(raw)<=v+n]
    return len(offsets)==1 and data[offsets[0]:offsets[0]+len(raw)]==raw
def inspect_hidden_feature_branches(p,data,segs,addr,extent,abi):
    # Linear static disassembly only: no guessed native address is executed.
    # A branch to a matched sequence is not proof of runtime reachability,
    # source caller identity or resolved indirect branches.
    require(abi in ("x86","x86_64"),"bounded x86 branch ABI")
    require(len(function(data,segs,addr,extent,abi))==extent,"hidden feature extent")
    rows=[];counts={"call":0,"jump":0,"conditional":0}
    pattern=re.compile(r"^\s*([0-9a-f]+):\s+((?:[0-9a-f]{2}\s+)+)(callq?|j[a-z]+|loop[a-z]*)\s+([0-9a-f]+)(?:\s|$)")
    with subprocess.Popen(["objdump","-d","-w",str(p)],stdout=subprocess.PIPE,text=True) as proc:
        for line in proc.stdout:
            m=pattern.match(line)
            if not m:continue
            at=int(m[1],16);raw=bytes.fromhex(m[2]);target=rel_branch_target(at,raw)
            if target is None:continue
            if abi=="x86":target&=0xffffffff
            require(target==int(m[4],16),"disassembly/relative target disagreement")
            require(verify_branch_bytes(data,segs,at,raw),"branch bytes outside unique executable file extent")
            kind=branch_kind(raw);mn=m[3]
            require((kind=="call" and mn in ("call","callq")) or (kind=="jump" and mn in ("jmp","jmpq")) or (kind=="conditional" and mn not in ("call","callq","jmp","jmpq")),"branch mnemonic/encoding disagreement")
            counts[kind]+=1
            if target!=addr:continue
            rows.append(dict(address=hex(at),target=hex(target),encoding=raw.hex(),mnemonic=mn,kind=kind,within_matched_extent=addr<=at<addr+extent))
        require(proc.wait()==0,"objdump failed")
    require(all(n>0 for n in counts.values()),"missing decoded branch class")
    require(len({r["address"] for r in rows})==len(rows),"duplicate direct branch addresses")
    return dict(abi=abi,library="libavformat.so",matched_address=hex(addr),matched_bytes=extent,decoded_direct_branches=counts,verified_file_backed_branches=sum(counts.values()),exact_entry_branches=rows)
def main(aar,out):
    require(digest(aar)=="2f95b27f170ed73d443872d5227f77b33e752df9bafe3fd306db1790d5a7f2da","AAR")
    prior=json.loads((E/"libmpv151-xml-provider-receipt.json").read_text())
    require(prior["security_admission"]=="OPEN" and len(prior["elf"]["rows"])==40,"prior scope")
    expected={r["path"]:r["sha256"] for r in prior["elf"]["rows"]}
    import tempfile
    rows=[];markers=[];fc=[];hidden=[];self_tests=branch_self_test()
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
            if abi in ("x86","x86_64"):
                feature=next(r for r in rows if r["abi"]==abi and r["name"]=="xmlHasFeature")
                hits=feature["avformat_exact_match_addresses"]
                require(len(hits)==1,"hidden feature byte match not unique")
                hidden.append(inspect_hidden_feature_branches(av,b,avs,int(hits[0],16),feature["bytes"],abi))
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
    previous=json.loads((E/"libmpv151-xml-code-scope-receipt.json").read_text())
    for key in ("function_byte_comparisons","version_literal_inventory","fontconfig_calls"):
        require(result[key]==previous[key],"previous XML scope changed: "+key)
    require(len(hidden)==2,"hidden x86 scope")
    result["hidden_feature_direct_branch_inventory"]=hidden
    result["branch_decoder_self_tests"]=self_tests
    result["branch_inventory_limits"]="Unprefixed relative direct calls, jumps, conditional branches and loop branches from linear objdump disassembly in x86 and x86_64 only; every recognized instruction is checked against its unique executable file extent. No ARM, indirect or prefixed branches, caller function identity, execution or reachability proof."
    out.mkdir()
    (out/"xml-code-scope.json").write_text(json.dumps(result,indent=2)+"\n")
    print("XML_CODE_SCOPE "+json.dumps(result,separators=(",",":")),flush=True)
    print("PASS 40 native identities, 32 prior byte comparisons, three prior call targets, two hidden x86 entry inventories and 16 decoder/file-boundary tests; security OPEN")
if __name__=="__main__":main(*map(Path,sys.argv[1:]))
