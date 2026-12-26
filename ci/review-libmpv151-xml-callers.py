#!/usr/bin/env python3
"""Audit exact publisher XML callers and native symbol-provider boundaries."""
import hashlib,json,re,subprocess,sys,tarfile,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1];E=ROOT/"docs/project/evidence"
PREFIX="libmpv-1.5.1-sources/";XML="buildscripts/deps/libxml2/"
FC="buildscripts/deps/fontconfig/src/fcxml.c";FF="buildscripts/deps/ffmpeg/libavformat/"
ABIS=("armeabi-v7a","arm64-v8a","x86","x86_64")
def require(ok,msg):
    if not ok:raise ValueError(msg)
def sha(b):return hashlib.sha256(b).hexdigest()
def digest(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def blob(b):return hashlib.sha1(b"blob "+str(len(b)).encode()+b"\0"+b).hexdigest()
def main(source,aar,libs,out):
    require(digest(source)=="4480cf34c93d1bab8178e033126d6b0af73b587bf95b92b653b159b98eba43ec","source")
    require(digest(aar)=="2f95b27f170ed73d443872d5227f77b33e752df9bafe3fd306db1790d5a7f2da","AAR")
    baseline=json.loads((E/"libmpv151-xml-candidates-receipt.json").read_text())
    prior={r["path"]:r["sha256"] for r in baseline["source_scope"]["source_token_leads"]}
    wanted=set(prior)|{XML+"parser.c",FF+"avformat.h"}
    found={};leads=[];scanned=0
    token=re.compile(rb"\b(?:xml(?:TextReader|ReaderNew|ReaderFor|ReaderWalker|CtxtRead|CtxtReset|CtxtUseOptions|Buffer|Buf|SAXUserParse|CreatePushParserCtxt|ParseChunk|ReadMemory|FreeParserCtxt)[A-Za-z0-9_]*|XML_PARSE_SAX1)\b")
    with tarfile.open(source,"r|xz") as t:
        for m in t:
            if not m.isfile() or not m.name.startswith(PREFIX):continue
            n=m.name[len(PREFIX):]
            scan=not n.startswith(XML) and Path(n).suffix.lower() in {".c",".h",".cc",".cpp",".hpp",".rs",".kt",".java",".m",".mm"}
            if n not in wanted and not scan:continue
            require(m.size<=32*1024*1024,"source file size "+n)
            data=t.extractfile(m).read()
            if n in wanted:
                require(n not in found,"duplicate source");found[n]=data
            if scan:
                scanned+=1
                hits=sorted({v.decode() for v in token.findall(data)})
                if hits:leads.append(dict(path=n,sha256=sha(data),tokens=hits))
    require(set(found)==wanted and all(sha(found[n])==h for n,h in prior.items()),"previous source identity")
    require(scanned==9210,"expanded scan count")
    require(blob(found[XML+"parser.c"])=="ad6c26bd57f73c743603bd5055d2056bb8a2cdae" and blob(found[FF+"avformat.h"])=="664a291ea4a514234f4a8703673264c6bf9185b6","upstream source blobs")
    require(re.search(rb"typedef struct AVInputFormat\s*\{\s*(?:/\*.*?\*/\s*)*const char \*name;",found[FF+"avformat.h"],re.S),"demuxer name layout")
    fc=found[FC].decode()
    a=fc.index("FcConfigParseAndLoadFromMemoryInternal (");b=fc.index("\nstatic FcBool\n_FcConfigParse (",a);body=fc[a:b]
    require(body.count("xmlCreatePushParserCtxt (")==1 and body.count("XML_ParserFree (p)")==1 and "xmlParseChunk (p," in body and "#  define XML_ParserFree           xmlFreeParserCtxt" in fc,"Fontconfig lifetime")
    require(not re.search(r"\b(?:xmlCtxtReset|xmlCtxtRead\w*|xmlReaderNew\w*|xmlTextReaderSetup)\b",body),"Fontconfig reuse lead")
    parser=found[XML+"parser.c"].decode();a=parser.index("xmlReadMemory(const char");b=parser.index("\n}\n",a);fn=parser[a:b]
    require(fn.count("xmlNewParserCtxt()")==1 and fn.count("xmlFreeParserCtxt(ctxt)")==1 and "xmlCtxtUseOptions(ctxt, options)" in fn and "xmlCtxtReset" not in fn,"xmlReadMemory lifetime")
    calls=[]
    for name in ("dashdec.c","imfdec.c","imf_cpl.c"):
        s=found[FF+name].decode()
        actual=re.findall(r"(?m)^\s*doc\s*=\s*xmlReadMemory\(([^;]+)\);",s)
        require(len(actual)==1 and actual[0].endswith(", NULL, 0") and "xmlFreeDoc(doc);" in s,"FFmpeg XML call "+name)
        calls.append(dict(path=FF+name,options=0,api="xmlReadMemory",free_doc=True,sha256=sha(found[FF+name])))
    old=E/"libmpv151-retained/17872348128.zip"
    require(digest(old)=="0eceb91cf790df8e71144308abc1f45ba554f2f1c539b94865fa7df895c7e1fa","publisher inventory")
    with zipfile.ZipFile(old) as z:expected={x["name"]:x["sha256"] for x in json.loads(z.read("native-inventory.json"))}
    require(len(expected)==40,"native inventory")
    symbols={"xmlHasFeature","xmlReadMemory","xmlNewParserCtxt","xmlFreeParserCtxt","xmlCreatePushParserCtxt","xmlParseChunk","xmlCtxtReset","xmlBufferAddHead","xmlReaderNewMemory","xmlReaderNewWalker","xmlTextReaderSetup","xmlTextReaderRead","FcConfigParseAndLoadFromMemory"}
    libs.mkdir();binary=[]
    with zipfile.ZipFile(aar) as z:
        for path,h in sorted(expected.items()):
            raw=z.read(path);require(sha(raw)==h,"native hash")
            f=libs/Path(path).relative_to("jni");f.parent.mkdir(parents=True,exist_ok=True);f.write_bytes(raw)
            defined=set();undefined=set()
            for line in subprocess.check_output(["readelf","--dyn-syms","--wide",str(f)],text=True).splitlines():
                p=line.split()
                if len(p)>=8 and p[0].endswith(":"):
                    n=p[7].split("@")[0]
                    if n in symbols:(undefined if p[6]=="UND" else defined).add(n)
            needed=sorted(re.findall(r"\(NEEDED\).*?\[([^]]+)\]",subprocess.check_output(["readelf","-d","--wide",str(f)],text=True)))
            binary.append(dict(path=path,sha256=h,defined=sorted(defined),undefined=sorted(undefined),needed=needed))
    result=dict(security_admission="OPEN",source_files_scanned=scanned,source_token_leads=leads,fontconfig_scope=dict(path=FC,new_context=True,free_context=True,no_named_context_reuse_in_function=True),ffmpeg_calls=calls,xmlReadMemory_fresh_context=True,binary_rows=binary,limits="Named caller lifecycle in exact published source, not a whole-program call graph or source-to-binary proof. Dynamic symbols cannot rule out separately linked hidden XML copies.")
    out.mkdir(exist_ok=True)
    (out/"caller-scope.json").write_text(json.dumps(result,indent=2)+"\n")
    print("CALLER_SCOPE "+json.dumps(result,separators=(",",":")),flush=True)
    print("PASS 9210 external source files, three FFmpeg calls, one Fontconfig lifecycle, 40 native identities; security OPEN",flush=True)
if __name__=="__main__":main(*map(Path,sys.argv[1:]))
