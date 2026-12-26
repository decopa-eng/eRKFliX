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
            refs={};masks={}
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

    require(len(configs)==8 and len(rows)>=16,"comparison scope")
    r=dict(security_admission="OPEN",reference_source_files=count,compiler_rows=compiler_rows,reference_configurations=configs,rows=rows,limits="Reference objects from explicit recipe-derived flags, exact source and pinned NDK. Exact byte matches are local machine-code evidence; relocations, layout and optimization can prevent matches. Relocation-masked matches are only candidates with declared 4-byte relocation fields ignored, not proof of relocated target semantics. No whole TLS timing or all call-site proof, no native code execution.")
    (out/"tls-reference-code.json").write_text(json.dumps(r,indent=2)+"\n")
    print("TLS_CODE "+json.dumps(r,separators=(",",":")),flush=True)
    print("PASS reference ASM contrast and published executable byte comparison; security OPEN",flush=True)
if __name__=="__main__":main(*map(Path,sys.argv[1:]))
