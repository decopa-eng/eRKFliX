#!/usr/bin/env python3
"""Dated candidate discovery, not vulnerability applicability or a complete SBOM."""
import datetime,hashlib,json,re,sys,time,urllib.request,urllib.error,urllib.parse,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
E=ROOT/"docs/project/evidence"
REGISTER=E/"libmpv151-component-review-register.json"
BLOB="f1f7cc358b55323e359befc56842264d5d9f5840"
ZIP_SHA="0eceb91cf790df8e71144308abc1f45ba554f2f1c539b94865fa7df895c7e1fa"
# Named public repository/tag leads where publisher generic pURLs lack an OSV ecosystem.
# These are query coordinates, not independent confirmation of built source.
GIT={
"mpv":("https://github.com/mpv-player/mpv.git","v0.42.0"),
"ffmpeg":("https://github.com/FFmpeg/FFmpeg.git","n9.1"),
"libplacebo":("https://code.videolan.org/videolan/libplacebo.git","v7.387.0"),
"libass":("https://github.com/libass/libass.git","0.17.5"),
"lua":("https://github.com/lua/lua.git","v5.2.4"),
"curl":("https://github.com/curl/curl.git","curl-8_24_0"),
"mbedtls":("https://github.com/Mbed-TLS/mbedtls.git","v3.6.8"),
"freetype":("https://gitlab.freedesktop.org/freetype/freetype.git","VER-2-15-0"),
"fontconfig":("https://gitlab.freedesktop.org/fontconfig/fontconfig.git","2.18.4"),
"fribidi":("https://github.com/fribidi/fribidi.git","v1.0.18"),
"harfbuzz":("https://github.com/harfbuzz/harfbuzz.git","15.2.0"),
"libunibreak":("https://github.com/adah1972/libunibreak.git","libunibreak_8_0"),
"dav1d":("https://code.videolan.org/videolan/dav1d.git","1.5.5"),
"libxml2":("https://gitlab.gnome.org/GNOME/libxml2.git","v2.15.4"),
}
# Explicit candidate CPE coordinates; no assertion of complete vendor aliases or dictionary coverage.
CPE={"ffmpeg":("ffmpeg","ffmpeg"),"curl":("haxx","curl"),"mbedtls":("arm","mbed_tls")}
def require(ok,msg):
    if not ok:raise ValueError(msg)
def sha(b):return hashlib.sha256(b).hexdigest()
def fetch(url,payload=None,delay=0):
    data=json.dumps(payload).encode() if payload is not None else None
    req=urllib.request.Request(url,data=data,headers={"Accept":"application/json","Content-Type":"application/json","User-Agent":"eRKVISION-dependency-inventory/1"})
    for attempt in range(3):
        try:
            with urllib.request.urlopen(req,timeout=50) as r:
                raw=r.read(32*1024*1024+1)
                require(0<len(raw)<=32*1024*1024,"response size")
                obj=json.loads(raw)
                require(isinstance(obj,dict),"response object")
                return raw,obj
        except (urllib.error.HTTPError,urllib.error.URLError,TimeoutError) as exc:
            if attempt==2:raise
            time.sleep(max(delay,2**attempt))
def query(row):
    n=row["name"];p=row.get("purl","")
    if p.startswith("pkg:cargo/") or p.startswith("pkg:maven/"):
        return {"package":{"purl":p}}
    if n in GIT:
        repo,tag=GIT[n]
        return {"package":{"ecosystem":"GIT","name":repo},"version":tag}
    return None
def collect(out):
    raw=REGISTER.read_bytes()
    require(hashlib.sha1(b"blob "+str(len(raw)).encode()+b"\0"+raw).hexdigest()==BLOB,"register identity")
    reg=json.loads(raw)
    require(reg["security_admission"]=="OPEN" and len(reg["rows"])==24,"register scope")
    zraw=(E/"libmpv151-retained/17872348128.zip").read_bytes()
    require(sha(zraw)==ZIP_SHA,"publisher evidence")
    import io
    with zipfile.ZipFile(io.BytesIO(zraw)) as z:bom=json.loads(z.read("sbom.json"))
    by={x["bom-ref"]:x for x in bom["components"]}
    require(len(by)==24 and all(all(r.get(k)==by[r["bom-ref"]].get(k) for k in ("name","version","purl")) for r in reg["rows"]),"publisher identity")
    out.mkdir(parents=True,exist_ok=False)
    files=[]
    def save(name,raw):
        (out/name).write_bytes(raw)
        files.append(dict(file=name,bytes=len(raw),sha256=sha(raw)))
    rows=[]
    for r in reg["rows"]:
        q=query(r);ids=set();pages=0;seen=set()
        row=dict(ref=r["bom-ref"],name=r["name"],version=r["version"],osv_query=q,nvd_query=None,nvd_ids=[],status="UNTRIAGED")
        if q:
            req=q.copy()
            while True:
                raw,data=fetch("https://api.osv.dev/v1/query",req)
                save(f"osv-{len(rows):02}-{pages:02}.json",raw)
                require(set(data)<= {"vulns","next_page_token"} and isinstance(data.get("vulns",[]),list),"OSV schema")
                for v in data.get("vulns",[]):
                    require(isinstance(v.get("id"),str) and v["id"],"OSV id")
                    ids.add(v["id"]);ids.update(v.get("aliases",[]))
                pages+=1
                token=data.get("next_page_token")
                if not token:break
                require(token not in seen and pages<20,"OSV pagination")
                seen.add(token);req={**q,"page_token":token}
            row.update(osv_status="QUERY_COMPLETED",osv_pages=pages,osv_ids=sorted(ids))
        else:row.update(osv_status="NO_MAPPED_QUERY",osv_pages=0,osv_ids=[])
        if r["name"] in CPE:
            vendor,product=CPE[r["name"]]
            cpe=f"cpe:2.3:a:{vendor}:{product}:{r['version']}:*:*:*:*:*:*:*"
            row["nvd_query"]=cpe;offset=0;total=None;cv=set();page=0
            while True:
                time.sleep(7)
                url="https://services.nvd.nist.gov/rest/json/cves/2.0?"+urllib.parse.urlencode(dict(cpeName=cpe,isVulnerable="",noRejected="",resultsPerPage=200,startIndex=offset))
                raw,data=fetch(url,delay=7);save(f"nvd-{len(rows):02}-{page:02}.json",raw)
                require(data["startIndex"]==offset and type(data["totalResults"]) is int,"NVD page")
                if total is None:total=data["totalResults"]
                require(data["totalResults"]==total,"NVD changed during pagination")
                items=data["vulnerabilities"];require(isinstance(items,list),"NVD records")
                for item in items:
                    cid=item["cve"]["id"];require(re.fullmatch(r"CVE-\d{4}-\d{4,}",cid) and cid not in cv,"NVD duplicate/invalid id");cv.add(cid)
                offset+=len(items);page+=1
                if offset==total:break
                require(items and offset<total and page<20,"NVD pagination")
            row.update(nvd_ids=sorted(cv),nvd_pages=page,nvd_status="QUERY_COMPLETED")
        else:row.update(nvd_status="NO_MAPPED_QUERY",nvd_pages=0)
        row["candidate_ids"]=sorted(set(row["osv_ids"])|set(row["nvd_ids"]))
        rows.append(row)
        print("COMPONENT "+json.dumps(row,separators=(",",":")),flush=True)
    require(len(rows)==24 and sum(r["osv_status"]=="QUERY_COMPLETED" for r in rows)==22 and sum(r["nvd_status"]=="QUERY_COMPLETED" for r in rows)==3,"query scope")
    rec=dict(schema=1,source="publisher libmpv 1.5.1",register_blob=BLOB,observed_utc=datetime.datetime.now(datetime.timezone.utc).isoformat(),security_admission="OPEN",rows=rows,files=files,
        limits="OSV exact package/version or named Git tag query and three candidate NVD CPE queries. Git tag recognition, CPE dictionary coverage, source identity and applicability not established by empty responses. Two components have no mapped OSV query. No security clearance.")
    (out/"discovery.json").write_text(json.dumps(rec,indent=2)+"\n")
    print("DISCOVERY_SUMMARY "+json.dumps(dict(rows=len(rows),osv_queries=22,nvd_queries=3,raw_pages=len(files),unique_ids=len({i for r in rows for i in r["candidate_ids"]}),component_id_pairs=sum(len(r["candidate_ids"]) for r in rows),security_admission="OPEN"),separators=(",",":")),flush=True)
if __name__=="__main__":collect(Path(sys.argv[1]))
