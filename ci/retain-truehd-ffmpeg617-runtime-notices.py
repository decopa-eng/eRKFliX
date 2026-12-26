#!/usr/bin/env python3
"""Preserve exact upstream notice bytes and Maven metadata, not NDK binaries."""
import base64,gzip,hashlib,io,json,sys,tarfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
E=ROOT/"docs/project/evidence"
RECEIPT=E/"truehd-ffmpeg617-runtime-notice-expanded-receipt.json"
ARCHIVE=E/"ffmpeg617-licenses/ndk-r26b-publisher-notices.tar.gz"
RECEIPT_BLOB="9d908bed5f1388c0f251d4c932c97b864f083154"
def require(ok,msg):
    if not ok:raise ValueError(msg)
def sha(b):return hashlib.sha256(b).hexdigest()
def plan():
    raw=RECEIPT.read_bytes()
    require(hashlib.sha1(b"blob "+str(len(raw)).encode()+b"\0"+raw).hexdigest()==RECEIPT_BLOB,"receipt identity")
    r=json.loads(raw)
    require(r["ndk_revision"]=="26.1.10909125" and r["license_admission"]==r["security_admission"]==r["distribution_admission"]=="OPEN","scope")
    expected={"ndk/"+x["path"]:(x["sha256"],x["bytes"]) for x in r["notices"]}
    expected["maven/stock.pom"]=(r["pom_sha256"],None)
    require(len(expected)==4,"exact four files")
    return expected,r
def validate(data,expected):
    require(len(data)<=1000000,"archive size")
    with tarfile.open(fileobj=io.BytesIO(data),mode="r:gz") as t:
        rows=t.getmembers()
        require(len(rows)==len(expected) and {m.name for m in rows}==set(expected),"archive paths")
        for m in rows:
            digest,size=expected[m.name]
            require(m.isfile() and 0<m.size<=1000000 and (size is None or size==m.size),"member size")
            raw=t.extractfile(m).read()
            require(sha(raw)==digest,"exact member bytes "+m.name)
            raw.decode("utf-8")
    return len(rows)
def pack(ndk,pom,expected,r):
    require(ndk.name==r["ndk_revision"],"NDK directory")
    base=ndk/"toolchains/llvm/prebuilt/linux-x86_64/bin"
    require(all(sha((base/n).read_bytes())==d for n,d in r["tool_hashes"].items()),"exact tool identities")
    buf=io.BytesIO()
    with gzip.GzipFile(fileobj=buf,filename="",mtime=0,mode="wb") as g,tarfile.open(fileobj=g,mode="w|",format=tarfile.PAX_FORMAT) as t:
        for name in sorted(expected):
            p=pom if name=="maven/stock.pom" else ndk/name.removeprefix("ndk/")
            raw=p.read_bytes()
            info=tarfile.TarInfo(name);info.size=len(raw);info.mode=0o644
            t.addfile(info,io.BytesIO(raw))
    return buf.getvalue()
def main():
    expected,r=plan()
    acquire=sys.argv[1:2]==["--acquire"]
    require(len(sys.argv)==4 if acquire else len(sys.argv)==1,"usage")
    data=pack(Path(sys.argv[2]),Path(sys.argv[3]),expected,r) if acquire else ARCHIVE.read_bytes()
    count=validate(data,expected)
    # Mutate expected identity and inventory, not gzip trailing data (which can be ignored).
    for bad in (dict(expected,**{"maven/stock.pom":("0"*64,None)}),{k:v for k,v in expected.items() if k!="maven/stock.pom"}):
        try:validate(data,bad)
        except ValueError:continue
        raise RuntimeError("bad receipt accepted")
    print(f"PASS {count} exact original notice/POM files; archive {len(data)} bytes SHA256 {sha(data)}; two negative checks; admission OPEN",flush=True)
    if acquire:
        enc=base64.b64encode(data).decode()
        parts=[enc[i:i+2048] for i in range(0,len(enc),2048)]
        for i,p in enumerate(parts):print(f"NOTICE_CHUNK {i} {len(parts)} {p}")
if __name__=="__main__":main()
