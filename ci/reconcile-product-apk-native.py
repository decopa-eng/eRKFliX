#!/usr/bin/env python3
"""Bind historical APK bytes to publisher native inventory and list notice candidates."""
import hashlib,json,re,shutil,sys,tempfile,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
ABIS=("armeabi-v7a","arm64-v8a","x86","x86_64")
def require(ok,msg):
    if not ok:raise ValueError(msg)
def digest(f):return hashlib.file_digest(f,"sha256").hexdigest()
def classify(actual,expected):
    return "EXACT_PUBLISHER_BYTES" if actual==expected else "DIFFERENT_BYTES_REVIEW_REQUIRED"
def main(package,out):
    retained=ROOT/"docs/project/evidence/libmpv151-retained/17872348128.zip"
    with retained.open("rb") as f:require(digest(f)=="0eceb91cf790df8e71144308abc1f45ba554f2f1c539b94865fa7df895c7e1fa","publisher evidence")
    with zipfile.ZipFile(retained) as z:
        publisher={x["name"].replace("jni/","lib/",1):x for x in json.loads(z.read("native-inventory.json"))}
    require(len(publisher)==40,"publisher count")
    with package.open("rb") as f:require(digest(f)=="574c862d34679007a58f29ab42bc5a42eb50a20e4a767409ae99ec5d5206d445","exact package archive")
    with zipfile.ZipFile(package) as bundle:
        expected={f"{role}/{role}-libre-{abi}-debug.apk" for role in ("phone","tv") for abi in ABIS}
        require(len(bundle.namelist())==len(set(bundle.namelist())),"bundle duplicates")
        require(bundle.read("SOURCE-QUALIFICATION.txt").decode().splitlines()==["f125ec6bc9fefd0cddf7fe9590702477cebdc6ad","51848057672"],"exact application source qualification")
        checks={}
        for line in bundle.read("SHA256SUMS.txt").decode().splitlines():
            h,n=line.split(maxsplit=1);n=n.removeprefix("*").removeprefix("./")
            require(n not in checks and re.fullmatch("[a-f0-9]{64}",h),"checksum row")
            checks[n]=h
        require(set(checks)==expected,"exact eight checksums")
        footprint=json.loads(bundle.read("APK-FOOTPRINT-COMPARISON.json"))
        require(footprint["successor_source"]=="f125ec6bc9fefd0cddf7fe9590702477cebdc6ad","footprint source")
        sizes={r["apk"]:r["successor"]["apk_bytes"] for r in footprint["measurements"]}
        require(len(footprint["measurements"])==8 and set(sizes)==expected and all(r["successor_sha256"]==checks[r["apk"]] for r in footprint["measurements"]),"footprint identity")
        rows=[]
        for name in sorted(expected):
            abi=next(a for a in ABIS if name.endswith(f"-{a}-debug.apk"))
            # Match audited exact APK length and stream into a disposable file.
            require(0<bundle.getinfo(name).file_size==sizes[name]<=512*1024*1024,"exact APK footprint")
            with tempfile.TemporaryFile() as raw:
                with bundle.open(name) as member:shutil.copyfileobj(member,raw,1024*1024)
                require(raw.tell()==sizes[name],"streamed APK size")
                raw.seek(0);require(digest(raw)==checks[name],"APK identity "+name)
                raw.seek(0)
                with zipfile.ZipFile(raw) as apk:
                    names=apk.namelist()
                    require(len(names)==len(set(names)),"APK duplicate entries")
                    libs=[i for i in apk.infolist() if re.fullmatch(r"lib/[^/]+/[^/]+\.so",i.filename)]
                    require(libs and all(i.filename.startswith("lib/"+abi+"/") for i in libs),"ABI inventory")
                    actual={}
                    for i in libs:
                        with apk.open(i) as f:actual[i.filename]={"sha256":digest(f),"bytes":i.file_size}
                    wanted={k:v for k,v in publisher.items() if k.startswith("lib/"+abi+"/")}
                    require(len(wanted)==10,"publisher ABI inventory")
                    comparison=[]
                    for k,v in sorted(wanted.items()):
                        a=actual.get(k)
                        comparison.append(dict(path=k,publisher_sha256=v["sha256"],apk_sha256=a["sha256"] if a else None,status=classify(a["sha256"],v["sha256"]) if a else "MISSING_REVIEW_REQUIRED"))
                    notices=[n for n in names if not n.endswith("/") and re.search(r"(^|[/_.-])(license|licence|notice|copying|third[-_]?party|oss[-_]?licenses?)([/_.-]|$)",n,re.I)]
                    notice_records=[]
                    for n in sorted(notices):
                        with apk.open(n) as f:notice_records.append(dict(path=n,bytes=apk.getinfo(n).file_size,sha256=digest(f)))
                    rows.append(dict(apk=name,sha256=checks[name],abi=abi,native=actual,libmpv_comparison=comparison,notice_path_candidates=notice_records))
    require(len(rows)==8 and sum(len(r["libmpv_comparison"]) for r in rows)==80,"comparison count")
    counts={}
    for r in rows:
        for c in r["libmpv_comparison"]:counts[c["status"]]=counts.get(c["status"],0)+1
    require(classify("a","b")=="DIFFERENT_BYTES_REVIEW_REQUIRED" and classify("a","a")=="EXACT_PUBLISHER_BYTES","comparison self-test")
    receipt=dict(schema=1,source="f125ec6bc9fefd0cddf7fe9590702477cebdc6ad",package_artifact=17873423724,security_admission="OPEN",license_admission="OPEN",distribution_admission="OPEN",counts=counts,rows=rows,
        limits="Exact historical debug APK inventory only. Hash differences are review leads, not vulnerabilities. Name-based notice candidates are not complete notice content or license acceptance. No install, build or publication.")
    out.parent.mkdir(parents=True,exist_ok=True)
    out.write_text(json.dumps(receipt,indent=2)+"\n")
    print("APK_INVENTORY "+json.dumps(receipt,separators=(",",":")),flush=True)
    print("PASS eight exact historical APK inventories; 80 publisher comparison rows; admission OPEN",flush=True)
if __name__=="__main__":main(*map(Path,sys.argv[1:]))
