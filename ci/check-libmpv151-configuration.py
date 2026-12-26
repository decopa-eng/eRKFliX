#!/usr/bin/env python3
"""Exact source configuration and published binary symbol leads; no applicability closure."""
import hashlib,json,re,sys,tarfile,zipfile,subprocess
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1];E=ROOT/"docs/project/evidence"
PREFIX="libmpv-1.5.1-sources/"
ABIS=("armeabi-v7a","arm64-v8a","x86","x86_64")
def require(ok,msg):
    if not ok:raise ValueError(msg)
def sha(b):return hashlib.sha256(b).hexdigest()
def digest(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def blob(b):return hashlib.sha1(b"blob "+str(len(b)).encode()+b"\0"+b).hexdigest()
def main(source,aar,out,libs):
    require(digest(source)=="4480cf34c93d1bab8178e033126d6b0af73b587bf95b92b653b159b98eba43ec","source")
    require(digest(aar)=="2f95b27f170ed73d443872d5227f77b33e752df9bafe3fd306db1790d5a7f2da","AAR")
    names={"buildscripts/scripts/libxml2.sh","buildscripts/scripts/mbedtls.sh","buildscripts/deps/libxml2/meson.build","buildscripts/deps/libxml2/meson_options.txt","buildscripts/deps/libxml2/include/libxml/parser.h","buildscripts/deps/libxml2/VERSION","buildscripts/deps/mbedtls/include/mbedtls/mbedtls_config.h","buildscripts/deps/ffmpeg/libavfilter/avfilter.h"}
    found={}
    with tarfile.open(source,"r|xz") as t:
        for m in t:
            if m.name.startswith(PREFIX) and m.name[len(PREFIX):] in names:
                n=m.name[len(PREFIX):];require(m.isfile() and n not in found and m.size<2000000,"source metadata")
                found[n]=t.extractfile(m).read()
    require(set(found)==names,"source files "+str(names-set(found)))
    xml=found["buildscripts/scripts/libxml2.sh"]
    tls=found["buildscripts/scripts/mbedtls.sh"]
    require(blob(xml)=="c46fa9f059c5fc240189941843a0304f49b3e305" and blob(tls)=="53d7dbe730849517438058efc6aafc7d618e02d2","publisher recipes")
    require(b"-Dminimum=true -D{push,reader,sax1,iso8859x,pattern}=enabled" in xml,"minimal recipe")
    require(b"MBEDTLS_PLATFORM_DEV_RANDOM" in tls,"TLS recipe")
    options=found["buildscripts/deps/libxml2/meson_options.txt"].decode()
    meson=found["buildscripts/deps/libxml2/meson.build"].decode()
    # Keep exact option and feature condition lines; do not infer generated config from them alone.
    option_lines=[l.strip() for l in options.splitlines() if re.search(r"minimum|xinclude|output|html",l,re.I)]
    meson_lines=[l.strip() for l in meson.splitlines() if re.search(r"minimum|xinclude|LIBXML_OUTPUT_ENABLED|LIBXML_HTML_ENABLED|LIBXML_XINCLUDE_ENABLED|feature\('output'|feature\('html'",l,re.I)]
    require(option_lines and meson_lines,"option scope")
    header=found["buildscripts/deps/libxml2/include/libxml/parser.h"].decode()
    features={n:int(re.search(r"\bXML_WITH_"+n+r"\s*=\s*(\d+)",header).group(1)) for n in ("OUTPUT","HTML","XINCLUDE","PUSH","READER")}
    require(features=={"OUTPUT":3,"HTML":12,"XINCLUDE":18,"PUSH":4,"READER":5},"feature enum")
    filter_header=found["buildscripts/deps/ffmpeg/libavfilter/avfilter.h"].decode()
    require(re.search(r"typedef struct AVFilter\s*\{\s*(?:/\*.*?\*/\s*)*const char \*name;",filter_header,re.S),"AVFilter name layout")
    disc=E/"libmpv151-retained/17895004259.zip"
    require(digest(disc)=="8c46d958911ee1592465fa605780dd6b2177d363d25da78ce945144473615acd","discovery")
    ranges=[]
    with zipfile.ZipFile(disc) as z:
        d=json.loads(z.read("discovery.json")); i=next(i for i,r in enumerate(d["rows"]) if r["name"]=="libxml2")
        for v in json.loads(z.read(f"osv-{i:02}-00.json"))["vulns"]:
            ranges.append(dict(id=v["id"],affected=v.get("affected",[]),status="OPEN"))
    require({r["id"] for r in ranges}=={"OSV-2021-777","OSV-2024-698"},"XML records")
    old=E/"libmpv151-retained/17872348128.zip"
    require(digest(old)=="0eceb91cf790df8e71144308abc1f45ba554f2f1c539b94865fa7df895c7e1fa","publisher inventory")
    with zipfile.ZipFile(old) as z:expected={x["name"]:x["sha256"] for x in json.loads(z.read("native-inventory.json"))}
    require(len(expected)==40,"native inventory")
    symbols=["xmlHasFeature","xmlXIncludeProcess","xmlXIncludeProcessFlags","xmlAddNextSibling","xmlCharEncCloseFunc","htmlSaveFileFormat","mbedtls_version_check_feature","mbedtls_version_get_number"]
    results=[]
    with zipfile.ZipFile(aar) as z:
        for path,h in sorted(expected.items()):
            raw=z.read(path);require(sha(raw)==h,"native identity")
            target=libs/Path(path).relative_to("jni");target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(raw)
            nm=subprocess.check_output(["readelf","--dyn-syms","--wide",str(target)],text=True)
            defined=set()
            for line in nm.splitlines():
                fields=line.split()
                if len(fields)>=8 and fields[0].endswith(":") and fields[6]!="UND":defined.add(fields[7].split("@")[0])
            hits=sorted(set(symbols)&defined)
            results.append(dict(path=path,sha256=h,defined_target_exports=hits))
    require(len(results)==40,"native scope")
    scope=dict(security_admission="OPEN",xml_ranges=ranges,xml_feature_enum=features,option_lines=option_lines,meson_lines=meson_lines,source_files=[dict(path=k,sha256=sha(v)) for k,v in sorted(found.items())],binary_rows=results,limits="Publisher recipes and exact ELF dynamic exports only; hidden/static functions may be present. No source-to-binary, runtime configuration or timing-safety proof.")
    out.mkdir(parents=True,exist_ok=True)
    (out/"configuration.json").write_text(json.dumps(scope,indent=2)+"\n")
    print("CONFIG_SCOPE "+json.dumps(scope,separators=(",",":")),flush=True)
    print("PASS two XML ranges, exact recipe/feature headers and 40 native identities; security OPEN",flush=True)
if __name__=="__main__":main(*map(Path,sys.argv[1:]))
