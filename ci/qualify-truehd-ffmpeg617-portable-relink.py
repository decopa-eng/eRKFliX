#!/usr/bin/env python3
"""Create and test an isolated relink-material archive; not a release or license clearance."""
import copy
import gzip
import hashlib
import io
import json
import os
import re
import shlex
import shutil
import subprocess
import sys
import tarfile
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
ABIS=("armeabi-v7a","arm64-v8a","x86","x86_64")
FILES=("ffmpeg_jni.cc.o","libavcodec.a","libavutil.a","libswresample.a")
CANDIDATE="64f08760e20e4b48b5278f1cc1f8829f3c198f5c"
NDK_VERSION="26.1.10909125"
SCOPE=json.loads((ROOT/"docs/project/evidence/truehd-ffmpeg617-path-comparison.json").read_text())
EXPECTED={r["abi"]:(r["qualified_path_inputs"],r["qualified_output_sha256"]) for r in SCOPE["rows"]}

def require(ok,msg):
    if not ok: raise ValueError(msg)
def digest(p):
    with p.open("rb") as f: return hashlib.file_digest(f,"sha256").hexdigest()
def tool_paths(ndk):
    b=ndk/"toolchains/llvm/prebuilt/linux-x86_64/bin"
    return {n:digest(b/n) for n in ("clang++","llvm-strip","ld.lld")}
def validate_manifest(m):
    require(m["candidate"]==CANDIDATE and m["security_admission"]=="OPEN" and m["ndk_version"]==NDK_VERSION,"bundle scope")
    require(len(m["rows"])==4 and {r["abi"] for r in m["rows"]}==set(ABIS),"ABI inventory")
    for r in m["rows"]:
        hashes,output=EXPECTED[r["abi"]]
        require(r["output_sha256"]==output and r["input_sha256"]==hashes,"historical input/output identities")
        a=r["argv"]
        require(a[0]=="@NDK@/toolchains/llvm/prebuilt/linux-x86_64/bin/clang++","compiler identity")
        require(a.count("-o")==1 and a[a.index("-o")+1]=="libffmpegJNI.so" and "-shared" in a,"link output")
        require(all(a.count("inputs/"+n)==1 for n in FILES),"exact link input arguments")
        require(not any(x in {"&&",";",":","|","||",">","<"} or x.startswith("@") and not x.startswith("@NDK@/") or "\n" in x or "\0" in x for x in a),"unexpected shell or response-file token")
        for x in a:
            require(not re.search(r"(?<![A-Za-z0-9_@])/(?!/)",x.replace("@NDK@/","NDK/")),"unbound absolute path "+x)
        require(not any(x.endswith((".c",".cc",".cpp")) for x in a),"compile input not allowed")

def capture(work,ndk,abi):
    build=work/("jni-"+abi)
    cache=(build/"CMakeCache.txt").read_text()
    ninja=re.search(r"(?m)^CMAKE_MAKE_PROGRAM:FILEPATH=(.+)$",cache)
    require(ninja is not None,"Ninja path")
    commands=subprocess.check_output([ninja.group(1),"-C",str(build),"-t","commands","ffmpegJNI"],text=True).splitlines()
    links=[shlex.split(x) for x in commands if " -shared " in x and " -o libffmpegJNI.so " in x]
    require(len(links)==1,"unique Ninja link command "+abi)
    argv=links[0]
    if argv[:2]==[":","&&"] and argv[-2:]==["&&",":"]: argv=argv[2:-2]
    src=work/"ffmpeg/android-libs"/abi
    inputs={FILES[0]:build/"CMakeFiles/ffmpegJNI.dir/ffmpeg_jni.cc.o",**{n:src/n for n in FILES[1:]}}
    hashes,output=EXPECTED[abi]
    require({n:digest(p) for n,p in inputs.items()}==hashes,"exact build inputs "+abi)
    require(digest(work/"candidate"/(abi+".so"))==output,"exact build output "+abi)
    normalized=[]
    for arg in argv:
        if Path(arg).name in FILES:
            p=Path(arg)
            require((build/p).resolve()==inputs[p.name].resolve(),"unexpected link input path "+arg)
            arg="inputs/"+p.name
        else:
            arg=arg.replace(str(ndk),"@NDK@")
        require(str(work) not in arg,"unbound original build path")
        normalized.append(arg)
    return dict(abi=abi,input_sha256=hashes,output_sha256=output,argv=normalized),inputs

def check_files(base,row):
    d=base/row["abi"]/"inputs"
    require(d.is_dir() and {p.name for p in d.iterdir()}==set(FILES),"bundle input set")
    require(all((d/n).is_file() and not (d/n).is_symlink() and digest(d/n)==row["input_sha256"][n] for n in FILES),"bundle input identity")

def main(work,ndk,output):
    require(SCOPE["security_admission"]=="OPEN","source scope")
    require({n for _,n in __import__("socket").if_nameindex()}=={"lo"},"isolated network")
    require(ndk.name==NDK_VERSION,"NDK directory identity")
    output.mkdir(parents=True,exist_ok=True)
    stage=output/"stage"; stage.mkdir()
    m=dict(schema=1,candidate=CANDIDATE,ndk_version=NDK_VERSION,tool_hashes=tool_paths(ndk),security_admission="OPEN",rows=[],
        limits="Isolated link-only material. Requires exact NDK, separate complete source and license reconciliation; no application distribution approval.")
    for abi in ABIS:
        row,inputs=capture(work,ndk,abi)
        m["rows"].append(row)
        d=stage/abi/"inputs";d.mkdir(parents=True)
        for n,p in inputs.items(): shutil.copyfile(p,d/n)
        check_files(stage,row)
    validate_manifest(m)
    (stage/"manifest.json").write_text(json.dumps(m,indent=2)+"\n")
    archive=output/"relink-material.tar.gz"
    with archive.open("wb") as raw,gzip.GzipFile(filename="",fileobj=raw,mode="wb",mtime=0) as gz,tarfile.open(fileobj=gz,mode="w|",format=tarfile.PAX_FORMAT) as tar:
        for p in sorted(stage.rglob("*")):
            if not p.is_file(): continue
            info=tarfile.TarInfo(p.relative_to(stage).as_posix()); info.size=p.stat().st_size; info.mode=0o644
            with p.open("rb") as f: tar.addfile(info,f)
    expected={"manifest.json"}|{f"{a}/inputs/{n}" for a in ABIS for n in FILES}
    relocated=output/"relocated";relocated.mkdir()
    with tarfile.open(archive,"r:gz") as tar:
        members=tar.getmembers()
        require(len(members)==17 and {i.name for i in members}==expected and all(i.isfile() for i in members),"archive exact inventory")
        tar.extractall(relocated,filter="data")
    shutil.rmtree(stage)
    # Original work is unavailable at its original path. The replay uses only extracted objects and NDK.
    moved=work.with_name(work.name+"-quarantined")
    require(not moved.exists(),"quarantine exists")
    work.rename(moved)
    require(not work.exists(),"original work still accessible at original path")
    replay=json.loads((relocated/"manifest.json").read_text())
    require(replay==m,"archive manifest")
    validate_manifest(replay)
    require(tool_paths(ndk)==m["tool_hashes"],"tool identity")
    reports=[]
    for row in replay["rows"]:
        abi=row["abi"]; check_files(relocated,row)
        cwd=relocated/abi
        argv=[x.replace("@NDK@",str(ndk)) for x in row["argv"]]
        subprocess.run(argv,cwd=cwd,check=True)
        lib=cwd/"libffmpegJNI.so"
        subprocess.run([str(ndk/"toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip"),"--strip-unneeded",str(lib)],check=True)
        require(digest(lib)==row["output_sha256"],"relocated link output "+abi)
        check_files(relocated,row)
        reports.append(dict(abi=abi,output_sha256=digest(lib),output_bytes=lib.stat().st_size,input_sha256=row["input_sha256"]))
        print("PASS relocated link-only",abi,digest(lib),flush=True)
        lib.unlink()
    negatives=0
    for mutate in (lambda x:x.update(security_admission="PASS"),lambda x:x["rows"].pop(),
                   lambda x:x["rows"][0]["input_sha256"].update({"libavcodec.a":"0"*64}),
                   lambda x:x["rows"][0].update(output_sha256="0"*64),
                   lambda x:x["rows"][0]["argv"].append("unexpected.cc"),
                   lambda x:x["rows"][0]["argv"].append("@response.rsp")):
        bad=copy.deepcopy(m);mutate(bad)
        try: validate_manifest(bad)
        except ValueError: negatives+=1
        else: raise RuntimeError("invalid bundle manifest accepted")
    victim=relocated/ABIS[0]/"inputs"/FILES[0]
    with victim.open("ab") as f:f.write(b"mutation")
    try: check_files(relocated,m["rows"][0])
    except ValueError: negatives+=1
    else: raise RuntimeError("mutated object accepted")
    require(negatives==7,"negative count")
    receipt=dict(candidate=CANDIDATE,security_admission="OPEN",archive_sha256=digest(archive),archive_bytes=archive.stat().st_size,
        archive_members=17,link_inputs=16,rows=reports,tool_hashes=m["tool_hashes"],negative_checks=negatives,
        limits="Temporary isolated material archive; verified relocation and exact stripped output. No object archive or ELF published; not complete corresponding source, licensing or product acceptance.")
    (output/"relink-receipt.json").write_text(json.dumps(receipt,indent=2)+"\n")
    (output/"relink-manifest.json").write_text(json.dumps(m,indent=2)+"\n")
    print("PASS 16 native inputs, 4 relocated exact outputs, 7 negative checks",flush=True)
    print("PASS relink archive",receipt["archive_bytes"],receipt["archive_sha256"],flush=True)

if __name__=="__main__":
    main(*[Path(x).resolve() for x in sys.argv[1:]])
