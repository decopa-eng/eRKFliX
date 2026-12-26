#!/usr/bin/env python3
"""Compare bounded Mbed TLS constant-time functions with reference objects, without executing native code."""
import hashlib,json,os,re,subprocess,sys,tarfile,tempfile,zipfile
from pathlib import Path,PurePosixPath
ROOT=Path(__file__).resolve().parents[1]; E=ROOT/"docs/project/evidence"
PREFIX="libmpv-1.5.1-sources/buildscripts/deps/mbedtls/"
TARGETS={"armeabi-v7a":"armv7a-linux-androideabi26","arm64-v8a":"aarch64-linux-android26","x86":"i686-linux-android26","x86_64":"x86_64-linux-android26"}
NAMES=("mbedtls_ct_memcmp","mbedtls_ct_memcpy_if","mbedtls_ct_memcpy_offset","mbedtls_ct_memmove_left","mbedtls_ct_zeroize_if")
def require(ok,msg):
    if not ok:raise ValueError(msg)
def sha(b):return hashlib.sha256(b).hexdigest()
def digest(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def run(*args):return subprocess.check_output(args,text=True)
def sym(p,kind):
    out={}
    for l in run("readelf",kind,"--wide",str(p)).splitlines():
        a=l.split()
        if len(a)>=8 and a[0].endswith(":") and a[0][:-1].isdigit() and a[3]=="FUNC" and a[6].isdigit() and a[7].split("@")[0] in NAMES:
            n=a[7].split("@")[0]
            require(n not in out,"duplicate function "+n)
            out[n]=(int(a[1],16),int(a[2]),int(a[6]))
    return out
def sections(p):
    out={}
    for l in run("readelf","-SW",str(p)).splitlines():
        m=re.match(r"^\s*\[\s*(\d+)\]\s+(\S+)\s+\S+\s+([0-9a-fA-F]+)\s+([0-9a-fA-F]+)\s+([0-9a-fA-F]+)\s+\S+\s+(\S+)",l)
        if m:out[int(m[1])]=(m[2],int(m[3],16),int(m[4],16),int(m[5],16),m[6])
    return out
def code(p,s,abi):
    value,size,idx=s;name,addr,off,extent,flags=sections(p)[idx]
    if abi=="armeabi-v7a":value&=~1
    require("X" in flags and 0<size<=100000 and addr<=value and value+size<=addr+extent,"function extent")
    data=p.read_bytes();start=off+value-addr
    require(start+size<=len(data),"file extent")
    return data[start:start+size]
def executable_hits(p,needle):
    data=p.read_bytes();hits=[]
    for name,addr,off,size,flags in sections(p).values():
        if "X" not in flags or not size:continue
        require(off+size<=len(data),"section file extent")
        i=data.find(needle,off,off+size)
        while i>=0:
            hits.append(hex(addr+i-off));require(len(hits)<=10000,"hit bound")
            i=data.find(needle,i+1,off+size)
    return hits
def relocation_mask(obj,symbol,abi,raw):
    value,size,idx=symbol
    sec,addr,_,_,_=sections(obj)[idx]
    require(abi in {"x86","x86_64"} and addr==0,"relocatable text section")
    supported={"R_386_PC32","R_386_PLT32","R_386_GOTPC","R_386_GOT32","R_386_GOTOFF","R_386_GOT32X","R_X86_64_PC32","R_X86_64_PLT32","R_X86_64_GOTPCREL","R_X86_64_GOTPCRELX","R_X86_64_REX_GOTPCRELX"}
    offsets=set();records=[];unknown=[];current=None
    for line in run("readelf","-rW",str(obj)).splitlines():
        m=re.match(r"Relocation section '([^']+)'",line)
        if m:current=m[1];continue
        if current not in {".rel"+sec,".rela"+sec}:continue
        p=line.split()
        if len(p)<3 or not re.fullmatch(r"[0-9a-fA-F]+",p[0]):continue
        off=int(p[0],16)
        if not value<=off<value+size:continue
        if p[2] not in supported or off+4>value+size:
            unknown.append(line.strip());continue
        at=off-value
        require(not offsets.intersection(range(at,at+4)),"overlapping relocation")
        offsets.update(range(at,at+4));records.append(dict(offset=at,type=p[2],record=line.strip()))
    return offsets,records,unknown
def masked_equal(candidate,reference,mask):
    return len(candidate)==len(reference) and all(a==b for i,(a,b) in enumerate(zip(candidate,reference)) if i not in mask)
def masked_hits(p,reference,mask):
    if not mask or len(reference)-len(mask)<32 or len(mask)*4>len(reference):return []
    spans=[];start=0
    for i in sorted(mask):
        if i>start:spans.append((start,i))
        start=i+1
    if start<len(reference):spans.append((start,len(reference)))
    a,b=max(spans,key=lambda x:x[1]-x[0])
    if b-a<8:return []
    data=p.read_bytes();hits=[]
    for name,addr,off,size,flags in sections(p).values():
        if "X" not in flags or not size:continue
        pos=data.find(reference[a:b],off,off+size)
        while pos>=0:
            begin=pos-a
            if begin>=off and begin+len(reference)<=off+size and masked_equal(data[begin:begin+len(reference)],reference,mask):
                hits.append(hex(addr+begin-off));require(len(hits)<=10000,"masked hit bound")
            pos=data.find(reference[a:b],pos+1,off+size)
    return hits
def signed32(raw):
    require(len(raw)==4,"relocation field width")
    return int.from_bytes(raw,"little",signed=True)
def read_section_bytes(p,idx,value,size):
    name,addr,off,n,flags=sections(p)[idx]
    require(0<size<=64 and addr<=value and value+size<=addr+n,"reference data extent")
    data=p.read_bytes();start=off+value-addr
    require(start+size<=len(data),"reference file extent")
    return data[start:start+size],name,flags
def read_constant(p,value,size):
    candidates=[idx for idx,(_,addr,_,n,flags) in sections(p).items() if "A" in flags and "W" not in flags and "X" not in flags and addr<=value and value+size<=addr+n]
    require(len(candidates)==1,"published constant section")
    raw,name,flags=read_section_bytes(p,candidates[0],value,size)
    return raw,name
def all_symbols(obj):
    result={}
    for line in run("readelf","-sW",str(obj)).splitlines():
        a=line.split()
        if len(a)>=8 and a[0].endswith(":") and a[0][:-1].isdigit() and a[6].isdigit():
            result[int(a[0][:-1])]=(int(a[1],16),int(a[6]),a[7])
    return result
def instruction_map(p,start,size):
    lines=run("objdump","-d","-w","-M","intel",f"--start-address={start}",f"--stop-address={start+size}",str(p)).splitlines()
    result=[]
    for l in lines:
        m=re.match(r"^\s*([0-9a-f]+):\s*((?:[0-9a-f]{2}\s+)+)\s*(\S.*)$",l)
        if m:result.append(dict(address=int(m[1],16),raw=bytes.fromhex(m[2]),text=m[3].strip()))
    require(result,"no disassembly")
    return result
def containing(instructions,field):
    rows=[r for r in instructions if r["address"]<=field and field+4<=r["address"]+len(r["raw"])]
    require(len(rows)==1,"field instruction extent")
    row=rows[0]
    require(field+4==row["address"]+len(row["raw"]),"field not terminal")
    return row
def memory_width(ins):
    sizes={"BYTE":1,"WORD":2,"DWORD":4,"QWORD":8,"XMMWORD":16,"YMMWORD":32,"ZMMWORD":64}
    m=re.findall(r"\b(BYTE|WORD|DWORD|QWORD|XMMWORD|YMMWORD|ZMMWORD) PTR \[",ins)
    require(len(m)==1,"memory operand width: "+ins)
    return sizes[m[0]]
def prove_got_spill(instructions,got_add,access,reg):
    # Bounded intra-function CFG and direct frame-slot writes. Assumes ABI-conforming
    # input pointers do not alias private callee stack storage; no arbitrary memory-alias proof.
    nodes={x["address"]:x for x in instructions}
    require(len(nodes)==len(instructions),"duplicate instruction addresses")
    ordered=sorted(nodes)
    for a,b in zip(ordered,ordered[1:]):
        require(a+len(nodes[a]["raw"])==b,"instruction coverage gap")
    successors={a:set() for a in ordered}
    for a in ordered:
        ins=nodes[a]["text"];mn=ins.split()[0];fall=a+len(nodes[a]["raw"])
        if mn.startswith("ret"):continue
        if mn.startswith("j"):
            m=re.match(r"j\w+\s+([0-9a-f]+)\b",ins)
            require(m and int(m[1],16) in nodes,"indirect or out-of-range branch")
            successors[a].add(int(m[1],16))
            if mn in {"jmp","jmpq"}:continue
        require(fall in nodes,"fallthrough outside candidate")
        successors[a].add(fall)
    def reachable(start,graph,blocked=None):
        seen=set();pending=[start]
        while pending:
            a=pending.pop()
            if a==blocked or a in seen:continue
            seen.add(a);pending.extend(graph[a]-seen)
        return seen
    reverse={a:set() for a in ordered}
    for a,targets in successors.items():
        for b in targets:reverse[b].add(a)
    store=got_add["address"]+len(got_add["raw"])
    require(store in nodes,"spill store")
    pattern=r"mov\s+DWORD PTR \[esp\+(0x[0-9a-f]+)\],"+re.escape(reg)
    m=re.fullmatch(pattern,nodes[store]["text"]);require(m,"GOT spill store")
    slot=int(m[1],16)
    at=access["address"];k=ordered.index(at);require(k>0,"reload predecessor")
    load=ordered[k-1]
    m=re.fullmatch(r"mov\s+(\w+),DWORD PTR \[esp\+(0x[0-9a-f]+)\]",nodes[load]["text"])
    require(m and int(m[2],16)==slot and re.search(r"\["+re.escape(m[1])+r"(?:[+-]|\])",access["text"]),"GOT reload and access register")
    require(reverse[at]=={load},"access can bypass reload")
    require(reverse[store]=={got_add["address"]},"spill store can bypass GOT initialization")
    require(load in reachable(ordered[0],successors) and load not in reachable(ordered[0],successors,store),"spill does not dominate reload")
    relevant=reachable(store,successors)&reachable(load,reverse)
    require(store in relevant and load in relevant,"missing path")
    widths={"BYTE":1,"WORD":2,"DWORD":4,"QWORD":8,"XMMWORD":16,"YMMWORD":32,"ZMMWORD":64}
    for a in sorted(relevant-{store,load}):
        ins=nodes[a]["text"];mn=ins.split()[0];args=ins[len(mn):].strip();dest=args.split(",",1)[0]
        require(not mn.startswith(("call","push","pop","ret","enter","leave","xchg","stos","movs ")),"stack or implicit write on path: "+ins)
        require(dest not in {"esp","sp","spl"},"stack pointer write: "+ins)
        if "[esp" in dest:
            # Non-writing flag checks are permitted. Other direct writes require a known disjoint extent.
            if mn in {"cmp","test"}:continue
            mm=re.fullmatch(r"(BYTE|WORD|DWORD|QWORD|XMMWORD|YMMWORD|ZMMWORD) PTR \[esp(?:\+(0x[0-9a-f]+))?\]",dest)
            require(mm,"unbounded direct stack write: "+ins)
            off=int(mm[2],16) if mm[2] else 0
            require(off+widths[mm[1]]<=slot or slot+4<=off,"overlapping GOT spill write")
    return dict(spill_offset=slot,store_offset=store-ordered[0],reload_offset=load-ordered[0],reload_register=m[1],relevant_instruction_count=len(relevant),scope="direct CFG dominance, fixed ESP, disjoint explicit frame-slot writes; assumes ABI-conforming nonaliasing caller pointers")
def relocation_semantics(obj,symbol,f,abi,hit,records):
    start,size,idx=symbol;target=int(hit,16)
    ref_ins=instruction_map(obj,start,size);actual_ins=instruction_map(f,target,size)
    syms=all_symbols(obj);results=[];got=None;got_reg=None;got_add=None
    for record in records:
        off=record["offset"];kind=record["type"];p=start+off;q=target+off
        row=dict(offset=off,type=kind,status="OPEN")
        try:
            ri=containing(ref_ins,p);ai=containing(actual_ins,q)
            require(ri["address"]-start==ai["address"]-target and len(ri["raw"])==len(ai["raw"]) and ri["raw"][:-4]==ai["raw"][:-4],"instruction prefix mismatch")
            old=signed32(ri["raw"][-4:]);new=signed32(ai["raw"][-4:])
            row.update(reference_instruction=ri["text"],published_instruction=ai["text"],reference_field=old,published_field=new)
            fields=record["record"].split()
            index=int(fields[1],16)>>(8 if abi=="x86" else 32)
            if kind=="R_386_GOTPC":
                require(got is None and "_GLOBAL_OFFSET_TABLE_" in fields,"GOT symbol")
                require(re.match(r"add\s+\w+,",ri["text"]) and re.match(r"add\s+\w+,",ai["text"]),"GOTPC add")
                base=new+q-old
                bases={int(m,16) for m in re.findall(r"\(PLTGOT\)\s+0x([0-9a-fA-F]+)",run("readelf","-dW",str(f)))}
                bases.update(addr for name,addr,_,_,_ in sections(f).values() if name in {".got",".got.plt"})
                require(base in bases,"GOT base does not match ELF metadata")
                k=actual_ins.index(ai);before=actual_ins[max(0,k-4):k]
                reg=re.match(r"add\s+(\w+),",ai["text"])[1]
                pop=[x for x in before if re.fullmatch(r"pop\s+"+re.escape(reg),x["text"])]
                require(len(pop)==1,"PIC pop register")
                j=actual_ins.index(pop[0]);require(j>0,"PIC call")
                call=actual_ins[j-1]
                require(call["raw"][0]==0xe8 and len(call["raw"])==5 and signed32(call["raw"][1:])==0 and call["address"]+5==pop[0]["address"],"PIC call-next")
                require(pop[0]["address"]+new==base,"PIC runtime GOT arithmetic")
                got=base;got_reg=reg;got_add=ai
                row.update(status="GOT_BASE_AND_PIC_SEQUENCE_MATCH",target=hex(got),base_register=got_reg)
            elif kind in {"R_386_GOTOFF","R_X86_64_PC32"}:
                require(index in syms,"reference relocation symbol")
                value,section,name=syms[index];width=memory_width(ri["text"])
                require(width==memory_width(ai["text"]),"operand width")
                if kind=="R_386_GOTOFF":
                    require(got is not None,"GOTOFF without established GOT base")
                    if not re.search(r"\["+re.escape(got_reg)+r"(?:[+-]|\])",ai["text"]):
                        proof=prove_got_spill(actual_ins,got_add,ai,got_reg)
                        row["register_spill_proof"]=proof
                        # Mutate only the analyzed instruction representation, never the publisher ELF.
                        for label,offset,modified in (
                            ("overlap",proof["store_offset"],"mov DWORD PTR [esp+0x18],eax"),
                            ("wrong_reload",proof["reload_offset"],"mov edi,DWORD PTR [esp+0x18]")):
                            bad=[{**x,"text":modified} if x["address"]==target+offset else x for x in actual_ins]
                            try:prove_got_spill(bad,got_add,ai,got_reg)
                            except ValueError:continue
                            raise RuntimeError("bad spill accepted: "+label)
                        row["spill_negative_cases"]=2
                    source_target=value+old;actual_target=got+new
                else:
                    require(abi=="x86_64" and "[rip" in ri["text"] and "[rip" in ai["text"],"PC32 RIP memory operand")
                    require(len(fields)>=7 and fields[-2] in {"+","-"},"RELA addend")
                    addend=int(fields[-1],16)*(1 if fields[-2]=="+" else -1)
                    source_target=value+addend+4;actual_target=q+4+new
                ref_data,ref_sec,flags=read_section_bytes(obj,section,source_target,width)
                require("A" in flags and "W" not in flags and "X" not in flags,"reference constant flags")
                actual_data,actual_sec=read_constant(f,actual_target,width)
                require(ref_data==actual_data,"constant bytes mismatch")
                row.update(status="CONSTANT_BYTES_MATCH",reference_symbol=name,reference_section=ref_sec,published_section=actual_sec,target=hex(actual_target),width=width,constant_sha256=sha(ref_data))
            else:raise ValueError("unhandled relocation "+kind)
        except ValueError as exc:
            row["reason"]=str(exc)
            if kind=="R_386_GOTOFF" and got is not None and "register_spill_proof" not in row:
                # Conditional constant check, explicitly not a proof of register reaching definition.
                try:
                    width=memory_width(ri["text"])
                    ref_data,ref_sec,flags=read_section_bytes(obj,section,value+old,width)
                    require("A" in flags and "W" not in flags and "X" not in flags,"reference constant flags")
                    raw,sec=read_constant(f,got+new,width)
                    require(raw==ref_data,"conditional constant bytes mismatch")
                    row.update(conditional_got_constant_match=True,conditional_target=hex(got+new),width=width,constant_sha256=sha(raw))
                except ValueError as err:row["conditional_reason"]=str(err)
                # Preserve the complete bounded instruction sequence, relative to the candidate start.
                row["register_trace"]=[dict(offset=x["address"]-target,instruction=x["text"]) for x in actual_ins]
        results.append(row)
    return results
def extract(source,root):
    seen=set();total=0
    with tarfile.open(source,"r|xz") as t:
        for m in t:
            if not m.name.startswith(PREFIX):continue
            name=m.name[len(PREFIX):];p=PurePosixPath(name)
            if not p.parts or p.parts[0] not in {"include","library","3rdparty"} or not m.isfile():continue
            require(not p.is_absolute() and ".." not in p.parts and name not in seen and m.size<=8*1024*1024,"source path")
            total+=m.size;require(total<100*1024*1024,"source bytes")
            seen.add(name);dest=root.joinpath(*p.parts);dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(t.extractfile(m).read())
    require(len(seen)>100,"source scope")
    require(digest(root/"library/constant_time.c")=="1a573edd420fece73f996b70cdf6bb58a05a468e434a6ac0c562df592048d3c6","source identity")
    require(digest(root/"library/constant_time_impl.h")=="1604a64abb499acb1fae17c9739b0b2d6e56cb93cd0c7e6fa65d087826ce5587","header identity")
    require(digest(root/"include/mbedtls/mbedtls_config.h")=="5e764050064db3196da809e857d3948bd26cb8a3577a6737835160403487785b","config identity")
    return len(seen)
def main(source,aar,ndk,out):
    require(digest(source)=="4480cf34c93d1bab8178e033126d6b0af73b587bf95b92b653b159b98eba43ec","source archive")
    require(digest(aar)=="2f95b27f170ed73d443872d5227f77b33e752df9bafe3fd306db1790d5a7f2da","AAR")
    require(ndk.name=="30.0.16248370","NDK revision")
    require("Pkg.Revision = 30.0.16248370" in (ndk/"source.properties").read_text(),"NDK properties")
    bin=ndk/"toolchains/llvm/prebuilt/linux-x86_64/bin"
    prior=json.loads((E/"libmpv151-xml-provider-receipt.json").read_text())
    expected={r["path"]:r["sha256"] for r in prior["elf"]["rows"]}
    out.mkdir();rows=[];configs=[];compiler_rows=[]
    with tempfile.TemporaryDirectory() as tmp,zipfile.ZipFile(aar) as z:
        work=Path(tmp);src=work/"src";count=extract(source,src)
        cfg=src/"include/mbedtls/mbedtls_config.h";original=cfg.read_bytes()
        # Reproduce only the published entropy configuration adjustment; no upstream build scripts executed.
        changed,n=re.subn(rb'(?m)^([ \t]*)(?://[ \t]*)?#define[ \t]+MBEDTLS_PLATFORM_DEV_RANDOM[^\r\n]*$',rb'\1#define MBEDTLS_PLATFORM_DEV_RANDOM "/dev/urandom"',original)
        require(n==1,"entropy config line")
        noasm,n=re.subn(rb'(?m)^([ \t]*)#define[ \t]+MBEDTLS_HAVE_ASM\b[^\r\n]*$',rb'\1/* MBEDTLS_HAVE_ASM disabled for contrast */',changed)
        require(n==1,"ASM config line")
        for abi,driver in TARGETS.items():
            cc=bin/(driver+"-clang");version=run(str(cc),"--version")
            compiler_rows.append(dict(abi=abi,driver=driver,version=version.splitlines()[0],sha256=digest(cc.resolve())))
            # Explicit reference flags from selected Makefile. Not a claim of exact historical argv.
            flags=["-Wall","-Wextra","-Wformat=2","-Wno-format-nonliteral","-I"+str(src/"library"),"-I"+str(src/"include"),"-D_FILE_OFFSET_BITS=64","-fPIC","-fpic","-O2"]
            refs={};masks={};objects={};object_symbols={}
            for mode,config in (("ASM_DEFAULT",changed),("ASM_DISABLED",noasm)):
                cfg.write_bytes(config)
                macros=run(str(cc),*flags,"-dM","-E",str(src/"library/constant_time.c"))
                active=set(re.findall(r"(?m)^#define (MBEDTLS_CT_[A-Z0-9_]+)\b",macros))
                require(("MBEDTLS_CT_ASM" in active)==(mode=="ASM_DEFAULT"),"preprocessor ASM predicate")
                configs.append(dict(abi=abi,mode=mode,ct_macros=sorted(active),config_sha256=sha(config)))
                obj=work/(abi+"-"+mode+".o")
                subprocess.check_call([str(cc),*flags,"-c",str(src/"library/constant_time.c"),"-o",str(obj)])
                syms=sym(obj,"-s");require("mbedtls_ct_memcmp" in syms and "mbedtls_ct_memcpy_if" in syms,"reference symbols")
                refs[mode]={n:code(obj,s,abi) for n,s in syms.items()}
                objects[mode]=obj;object_symbols[mode]=syms
                if abi in {"x86","x86_64"}:
                    masks[mode]={n:relocation_mask(obj,syms[n],abi,raw) for n,raw in refs[mode].items() if n in {"mbedtls_ct_memcpy_if","mbedtls_ct_memcpy_offset"}}
            cfg.write_bytes(original)
            for lib in ("libmpv.so","libavformat.so"):
                path=f"jni/{abi}/{lib}";data=z.read(path);require(sha(data)==expected[path],"native identity")
                f=work/(abi+"-"+lib);f.write_bytes(data);actual=sym(f,"--dyn-syms")
                for name in sorted(set(refs["ASM_DEFAULT"]) & set(refs["ASM_DISABLED"])):
                    a=refs["ASM_DEFAULT"][name];b=refs["ASM_DISABLED"][name]
                    ah=executable_hits(f,a);bh=executable_hits(f,b)
                    export=code(f,actual[name],abi) if name in actual else None
                    rows.append(dict(abi=abi,library=lib,name=name,asm_bytes=len(a),noasm_bytes=len(b),asm_sha256=sha(a),noasm_sha256=sha(b),reference_sequences_distinct=a!=b,asm_matches=ah,noasm_matches=bh,export_present=export is not None,export_equals_asm=export==a,export_equals_noasm=export==b))
                    if abi in {"x86","x86_64"} and name in {"mbedtls_ct_memcpy_if","mbedtls_ct_memcpy_offset"}:
                        row=rows[-1];row["relocation_comparison"]={}
                        for mode,ref in (("ASM_DEFAULT",a),("ASM_DISABLED",b)):
                            mask,rel,unknown=masks[mode][name]
                            eligible=not unknown and bool(mask) and len(ref)-len(mask)>=32 and len(mask)*4<=len(ref)
                            hits=masked_hits(f,ref,mask) if eligible else []
                            # Reject an altered unmasked byte, and accept a changed masked byte in the comparator.
                            if eligible:
                                idx=next(i for i in range(len(ref)) if i not in mask)
                                bad=bytearray(ref);bad[idx]^=1;require(not masked_equal(bad,ref,mask),"unmasked mutation")
                                bad=bytearray(ref);bad[min(mask)]^=1;require(masked_equal(bad,ref,mask),"masked mutation")
                            row["relocation_comparison"][mode]=dict(eligible=eligible,masked_bytes=len(mask),records=rel,unknown=unknown,hits=hits,export_matches=bool(eligible and export is not None and masked_equal(export,ref,mask)))
                            if mode=="ASM_DEFAULT" and eligible and len(hits)==1:
                                row["relocation_semantics"]=relocation_semantics(objects[mode],object_symbols[mode][name],f,abi,hits[0],rel)

    require(len(configs)==8 and len(rows)>=16,"comparison scope")
    r=dict(security_admission="OPEN",reference_source_files=count,compiler_rows=compiler_rows,reference_configurations=configs,rows=rows,limits="Reference objects from explicit recipe-derived flags, exact source and pinned NDK. Exact byte matches are local machine-code evidence; relocations, layout and optimization can prevent matches. Relocation-masked matches are only candidates with declared 4-byte relocation fields ignored, not proof of relocated target semantics. Selected relocation target checks compare actual GOT base/PIC sequence and referenced immutable constant bytes; unresolved targets remain OPEN. No whole TLS timing or all call-site proof, no native code execution.")
    (out/"tls-reference-code.json").write_text(json.dumps(r,indent=2)+"\n")
    print("TLS_CODE "+json.dumps(r,separators=(",",":")),flush=True)
    print("PASS reference ASM contrast and published executable byte comparison; security OPEN",flush=True)
if __name__=="__main__":main(*map(Path,sys.argv[1:]))
