#!/usr/bin/env python3
"""Bound publisher Mbed TLS recipe/configuration and exact binary compiler evidence."""
import hashlib,json,re,subprocess,sys,tarfile,zipfile,tempfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1];E=ROOT/"docs/project/evidence"
PREFIX="libmpv-1.5.1-sources/"
TLS="buildscripts/deps/mbedtls/"
FILES={"buildscripts/build.sh":"e9af29618baf1891c042f8d4191c87c28024d1b3","buildscripts/include/path.sh":"5b9839e75d0858c4a184b83fc1b11d55f9196dc0","buildscripts/include/depinfo.sh":"426c6a109bed78bbacfd32b0f7e5c54099024e62","buildscripts/scripts/mbedtls.sh":"53d7dbe730849517438058efc6aafc7d618e02d2",TLS+"library/Makefile":"9e69a6d4c93ac2d5d1f3a937952d4dc005c228aa",TLS+"library/constant_time_impl.h":"afe6bec1903bdb163dfc32d2ecf9ec5e9109fc14",TLS+"library/constant_time.c":"afea99c7ec47c655dfc517f74d7c118ed675548c",TLS+"include/mbedtls/mbedtls_config.h":"6df0ba336f260e9d88f449963a330b04e5417367"}
def require(ok,msg):
    if not ok:raise ValueError(msg)
def digest(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def blob(b):return hashlib.sha1(b"blob "+str(len(b)).encode()+b"\0"+b).hexdigest()
def main(source,aar,out):
    require(digest(source)=="4480cf34c93d1bab8178e033126d6b0af73b587bf95b92b653b159b98eba43ec","source")
    require(digest(aar)=="2f95b27f170ed73d443872d5227f77b33e752df9bafe3fd306db1790d5a7f2da","AAR")
    found={}
    with tarfile.open(source,"r|xz") as t:
        for m in t:
            if m.name.startswith(PREFIX) and m.name[len(PREFIX):] in FILES:
                n=m.name[len(PREFIX):];require(m.isfile() and n not in found and m.size<8000000,"source file")
                found[n]=t.extractfile(m).read()
    require(set(found)==set(FILES),"source inventory")
    file_rows=[dict(path=n,actual_blob=blob(found[n]),upstream_blob=h,exact_upstream_match=blob(found[n])==h,sha256=hashlib.sha256(found[n]).hexdigest()) for n,h in FILES.items()]
    # Publisher source can include patches. The recipe and selected defaults must match the pinned evidence.
    require(all(x["exact_upstream_match"] for x in file_rows if not x["path"].endswith("mbedtls_config.h")),"recipe or constant-time source mismatch")
    cfg=found[TLS+"include/mbedtls/mbedtls_config.h"]
    require(re.search(rb"(?m)^\s*#define\s+MBEDTLS_HAVE_ASM\b",cfg),"source default ASM")
    build=found["buildscripts/build.sh"];dep=found["buildscripts/include/depinfo.sh"];recipe=found["buildscripts/scripts/mbedtls.sh"];make=found[TLS+"library/Makefile"];impl=found[TLS+"library/constant_time_impl.h"]
    require(b"unset CFLAGS CXXFLAGS CPPFLAGS LDFLAGS" in build and b"export CC=$cc_triple-clang" in build and b"local apilvl=26" in build,"publisher compiler setup")
    require(b"v_ndk=30.0.16248370" in dep and b"v_mbedtls=3.6.8" in dep,"pinned versions")
    require(b"make -j$cores no_test" in recipe and b"MBEDTLS_PLATFORM_DEV_RANDOM" in recipe and b"MBEDTLS_HAVE_ASM" not in recipe,"build recipe scope")
    require(re.search(rb"(?m)^CFLAGS\s*\?=\s*-O2\s*$",make),"default optimization")
    require(b"defined(MBEDTLS_HAVE_ASM)" in impl and b"defined(__GNUC__)" in impl and all(x in impl for x in (b"defined(__arm__)",b"defined(__aarch64__)",b"defined(__x86_64__)",b"defined(__i386__)")),"ASM source architecture gates")
    require(all(b"disable-select-optimize" not in found[n] for n in ("buildscripts/build.sh","buildscripts/scripts/mbedtls.sh",TLS+"library/Makefile")),"unexpected explicit optimizer option")
    logs=json.loads((E/"libmpv151-publisher-build-log-receipt.json").read_text())
    require(logs["run"]==49608280276 and logs["head"]=="c876346b5cc502f9acd40ae8ff372d8f68881d8f" and len(logs["native"])==4,"publisher log scope")
    old=json.loads((E/"libmpv151-xml-provider-receipt.json").read_text())
    expected={r["path"]:r["sha256"] for r in old["elf"]["rows"]}
    rows=[]
    with tempfile.TemporaryDirectory() as d,zipfile.ZipFile(aar) as z:
        for entry in logs["native"]:
            abi=entry["abi"]
            for name in ("libmpv.so","libavformat.so"):
                path=f"jni/{abi}/{name}";data=z.read(path);require(hashlib.sha256(data).hexdigest()==expected[path],"binary identity")
                f=Path(d)/name;f.write_bytes(data)
                sections=subprocess.check_output(["readelf","-SW",str(f)],text=True)
                has_comment=bool(re.search(r"\]\s+\.comment\s",sections))
                comment=subprocess.check_output(["readelf","-p",".comment",str(f)],text=True) if has_comment else ""
                compiler=[l.strip() for l in comment.splitlines() if "clang version" in l.lower() or "Android" in l]
                rows.append(dict(path=path,sha256=expected[path],comment_present=has_comment,compiler_comment_lines=compiler,expected_android_clang_marker=any("21.0.0" in l and "16134705" in l for l in compiler),command_line_section=bool(re.search(r"\]\s+\.(?:GCC\.command\.line|llvmcmd)\s",sections))))
    require(len(rows)==8,"ELF compiler scope")
    rec=dict(security_admission="OPEN",source_files=file_rows,source_default_have_asm=True,source_default_optimization="-O2",publisher_ndk="30.0.16248370",publisher_compile_log_scope="abbreviated CC, not complete argv",binary_rows=rows,limits="Pinned source default and publisher recipe evidence, compiler comments and public job logs only; actual per-translation-unit macro and compiler flags are not independently recovered. No timing-safety proof.")
    out.mkdir(parents=True,exist_ok=True)
    (out/"tls-compiler-scope.json").write_text(json.dumps(rec,indent=2)+"\n")
    print("TLS_COMPILER_SCOPE "+json.dumps(rec,separators=(",",":")),flush=True)
    print("PASS eight source files, eight exact ELF compiler inventories; security OPEN")
if __name__=="__main__":main(*map(Path,sys.argv[1:]))
