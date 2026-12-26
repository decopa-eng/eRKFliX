#!/usr/bin/env python3
"""Inventory publisher metadata and the exact NDK driver's implicit link inputs."""
import hashlib,json,re,shlex,subprocess,sys,tempfile,zipfile
from pathlib import Path
from xml.etree import ElementTree as ET
ROOT=Path(__file__).resolve().parents[1]
E=ROOT/"docs/project/evidence"
ZIP=E/"ffmpeg617-retained/17894496785.zip"
ZIP_SHA="4e1ad0927d837897830f75b4c2bec07915d8d48e778a191c8e281f32ad511640"
AAR_SHA="dfc726c8bc9d9db02e15b160f886a03bdd6dd51e88ba2de89aa74caf5e8cd181"
ABIS=("armeabi-v7a","arm64-v8a","x86","x86_64")
def require(ok,msg):
    if not ok: raise ValueError(msg)
def digest(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def parse_pom(raw):
    require(len(raw)<65536 and b"<!DOCTYPE" not in raw and b"<!ENTITY" not in raw,"POM bounded XML")
    x=ET.fromstring(raw); ns={"m":"http://maven.apache.org/POM/4.0.0"}
    def t(p):return x.findtext(p,namespaces=ns)
    require((t("m:groupId"),t("m:artifactId"),t("m:version"),t("m:packaging"))==("org.jellyfin.media3","media3-ffmpeg-decoder","1.9.0+1","aar"),"POM coordinates")
    licenses=[(a.findtext("m:name",namespaces=ns),a.findtext("m:url",namespaces=ns)) for a in x.findall("m:licenses/m:license",ns)]
    require(licenses==[("GNU General Public License v3.0","https://www.gnu.org/licenses/gpl-3.0.txt")],"publisher license declaration changed")
    deps=sorted((a.findtext("m:groupId",namespaces=ns),a.findtext("m:artifactId",namespaces=ns),a.findtext("m:version",namespaces=ns),a.findtext("m:scope",namespaces=ns)) for a in x.findall("m:dependencies/m:dependency",ns))
    require(deps==[("androidx.media3","media3-decoder","1.9.0","compile"),("androidx.media3","media3-exoplayer","1.9.0","compile")],"POM dependencies")
    return dict(licenses=licenses,dependencies=deps,scm=t("m:scm/m:url"))
def main(ndk,pom,module,aar,out):
    require({n for _,n in __import__("socket").if_nameindex()}=={"lo"},"network isolation")
    require(ndk.name=="26.1.10909125" and re.search(r"(?m)^Pkg.Revision\s*=\s*26\.1\.10909125\s*$",(ndk/"source.properties").read_text()),"NDK revision")
    require(digest(ZIP)==ZIP_SHA and digest(aar)==AAR_SHA,"exact historical evidence and AAR")
    with zipfile.ZipFile(ZIP) as z:
        m=json.loads(z.read("relink-manifest.json"))
        symbols={a:z.read(a+"-prestrip.nm").decode() for a in ABIS}
    require(m["security_admission"]=="OPEN","historical admission")
    base=ndk/"toolchains/llvm/prebuilt/linux-x86_64"
    require({n:digest(base/"bin"/n) for n in m["tool_hashes"]}==m["tool_hashes"],"exact historical driver/linker/strip")
    publisher=parse_pom(pom.read_bytes())
    module_status="NOT_PUBLISHED_HTTP_404"
    module_sha=None
    if module.is_file():
        mod=json.loads(module.read_text())
        require((mod["component"]["group"],mod["component"]["module"],mod["component"]["version"])==("org.jellyfin.media3","media3-ffmpeg-decoder","1.9.0+1"),"module coordinates")
        file_records=[f for v in mod["variants"] for f in v.get("files",[]) if f["name"].endswith(".aar")]
        require(file_records and all(f.get("sha256")==AAR_SHA and f["size"]==aar.stat().st_size for f in file_records),"module AAR identity")
        module_sha=digest(module)
        module_status="VERIFIED"
    else:
        require(module.with_suffix(".http-status").read_text().strip()=="404","missing module without HTTP 404 evidence")
    notices=[]
    for p in sorted({*ndk.glob("NOTICE*"),*base.glob("NOTICE*"),*ndk.glob("LICENSE*"),*base.glob("LICENSE*")}):
        if p.is_file():
            data=p.read_bytes();require(0<len(data)<8000000,"notice size");data.decode("utf-8")
            notices.append(dict(path=p.relative_to(ndk).as_posix(),bytes=len(data),sha256=digest(p)))
    require(any(x["path"]=="NOTICE" for x in notices),"NDK root notice missing")
    rows=[]
    for r in m["rows"]:
        abi=r["abi"]; require(abi in ABIS,"ABI")
        with tempfile.TemporaryDirectory() as d:
            cwd=Path(d);(cwd/"inputs").mkdir()
            for n in r["input_sha256"]:(cwd/"inputs"/n).touch()
            argv=[a.replace("@NDK@",str(ndk)) for a in r["argv"]]
            proc=subprocess.run([argv[0],"-###",*argv[1:]],cwd=cwd,capture_output=True,text=True,check=True)
            lines=[shlex.split(s) for s in proc.stderr.splitlines() if s.lstrip().startswith('"') and 'ld.lld' in s]
            require(len(lines)==1,"unique driver link command "+abi)
            args=lines[0]
            require(Path(args[0]).resolve()==(base/"bin/ld.lld").resolve(),"driver linker")
            search=[Path(x[2:]) for x in args if x.startswith("-L") and len(x)>2]
            archives=[]
            scripts=[]
            def resolve(name):
                matches=[p/name for p in search if (p/name).is_file()]
                require(matches,"runtime archive not resolved "+name)
                return matches[0]
            def record(p):
                require(p.is_file() and p.resolve().is_relative_to(ndk.resolve()),"runtime path")
                item=dict(path=p.relative_to(ndk).as_posix(),sha256=digest(p),bytes=p.stat().st_size)
                if item not in archives:archives.append(item)
            atomic_candidates=[]
            crt=[]
            static=False
            for x in args:
                if x in ("-Bstatic","--static","-static"):static=True;continue
                if x in ("-Bdynamic","--dynamic"):static=False;continue
                if x=="-lc++" and static:
                    p=resolve("libc++.a")
                    raw=p.read_bytes()
                    if raw.startswith(b"!<arch>\n"):
                        record(p)
                    else:
                        require(len(raw)<65536,"C++ linker script bound")
                        body=raw.decode("utf-8")
                        # NDK version-specific libc++.a is an INPUT/GROUP script.
                        body=re.sub(r"/\*.*?\*/","",body,flags=re.S).strip()
                        match=re.fullmatch(r"(?:INPUT|GROUP)\s*\(([^()]*)\)\s*",body)
                        require(match is not None,"unknown libc++ linker script")
                        tokens=match.group(1).split()
                        require(tokens and all(t in {"-lc++_static","-lc++abi","-lunwind","-landroid_support","libc++_static.a","libc++abi.a","libunwind.a","libandroid_support.a"} for t in tokens),"unexpected C++ linker script token")
                        for t in tokens:record(resolve("lib"+t[2:]+".a" if t.startswith("-l") else t))
                        scripts.append(dict(path=p.relative_to(ndk).as_posix(),sha256=digest(p),tokens=tokens))
                    continue
                if x=="-l:libunwind.a":
                    record(resolve("libunwind.a"))
                    continue
                if x=="-latomic":
                    candidates=[p/n for p in search for n in (("libatomic.a",) if static else ("libatomic.so","libatomic.a")) if (p/n).is_file()]
                    require(candidates,"atomic search candidates")
                    for p in candidates:
                        require(p.resolve().is_relative_to(ndk.resolve()),"atomic candidate path")
                        item=dict(path=p.relative_to(ndk).as_posix(),sha256=digest(p),bytes=p.stat().st_size)
                        if item not in atomic_candidates:atomic_candidates.append(item)
                    continue
                if x.endswith(".o") and Path(x).is_absolute() and Path(x).is_relative_to(ndk):
                    p=Path(x)
                    require(p.is_file() and p.resolve().is_relative_to(ndk.resolve()),"CRT path")
                    item=dict(path=p.relative_to(ndk).as_posix(),sha256=digest(p),bytes=p.stat().st_size)
                    if item not in crt:crt.append(item)
                    continue
                if x.startswith("-l") and not x.startswith("-l:"):
                    name="lib"+x[2:]+".a"
                    if name not in {"libc++_static.a","libc++abi.a","libunwind.a","libandroid_support.a"}:continue
                    record(resolve(name))
                elif x.endswith(".a") and Path(x).is_absolute() and Path(x).is_relative_to(ndk):
                    record(Path(x))
            print("DRIVER_RUNTIME",abi,json.dumps({"arguments":[x for x in args if x.startswith("-l") or x in ("-Bstatic","-Bdynamic")],"scripts":scripts}),flush=True)
            require(any(Path(x["path"]).name in {"libc++_static.a","libc++.a"} for x in archives),"resolved static libc++")
            require(any(Path(x["path"]).name=="libunwind.a" for x in archives),"explicit unwind archive")
            require(atomic_candidates and crt,"atomic and CRT driver inventory")
            names=[s.split()[0] for s in symbols[abi].splitlines() if s.split()]
            examples=sorted(set(s for s in names if s.startswith(("_ZNSt6__ndk1","_ZNKSt6__ndk1","__cxa_","_Unwind_"))))
            rows.append(dict(abi=abi,driver_runtime_archives=archives,driver_linker_scripts=scripts,atomic_search_candidates=atomic_candidates,crt_objects=crt,defined_runtime_symbol_hints=len(examples),examples=examples[:12]))
            print("PASS driver runtime inventory",abi,len(archives),len(examples),flush=True)
    require(len(rows)==4 and {r["abi"] for r in rows}==set(ABIS),"four ABIs")
    for bad in (pom.read_bytes().replace(b"1.9.0+1",b"1.9.0+2"),pom.read_bytes().replace(b"GNU General Public License v3.0",b"Apache License")):
        try:parse_pom(bad)
        except ValueError:continue
        raise RuntimeError("bad POM accepted")
    rec=dict(schema=1,license_admission="OPEN",distribution_admission="OPEN",security_admission="OPEN",
        pom_sha256=digest(pom),module_sha256=module_sha,module_status=module_status,publisher=publisher,aar_sha256=AAR_SHA,ndk_revision=ndk.name,
        tool_hashes=m["tool_hashes"],notices=notices,rows=rows,negative_checks=2,
        limits="Current exact driver -### dry run of retained command with placeholder input paths, not a new link or archive-member extraction proof. Atomic search candidates are not an actual linker selection receipt. Historical symbol hints are not complete provenance. Notice inventory not final combined-product coverage; publisher POM declaration not final license election.")
    out.mkdir(parents=True,exist_ok=True)
    (out/"runtime-notice.json").write_text(json.dumps(rec,indent=2)+"\n")
    print("RUNTIME_RECEIPT "+json.dumps(rec,separators=(",",":")),flush=True)
    print("PASS publisher POM, module availability, four driver inventories and two negative checks; admission OPEN",flush=True)
if __name__=="__main__":main(*[Path(s).resolve() for s in sys.argv[1:]])
