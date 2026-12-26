#!/usr/bin/env python3
"""Bind raw discovery to the successful log receipt and preserve exact public responses."""
import base64,hashlib,io,json,subprocess,sys,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
E=ROOT/"docs/project/evidence"
R=json.loads((E/"libmpv151-advisory-discovery-receipt.json").read_text())
A=R["artifact"]
def require(ok,msg):
    if not ok:raise ValueError(msg)
def sha(b):return hashlib.sha256(b).hexdigest()
def verify(raw):
    require(R["security_admission"]=="OPEN" and len(raw)==A["bytes"] and sha(raw)==A["sha256"],"archive identity")
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        d=json.loads(z.read("discovery.json"))
        require(d["security_admission"]=="OPEN" and d["register_blob"]==R["register_blob"] and d["rows"]==R["rows"],"exact receipt")
        files=d["files"]
        require(len(files)==25 and len(z.namelist())==26 and len(set(z.namelist()))==26 and set(z.namelist())=={"discovery.json"}|{x["file"] for x in files},"inventory")
        require(sum(x.file_size for x in z.infolist())<32*1024*1024,"expanded size")
        for f in files:
            data=z.read(f["file"]);require(len(data)==f["bytes"] and sha(data)==f["sha256"],"raw page identity")
        for i,row in enumerate(d["rows"]):
            osv=set();nvd=set()
            for k in range(row["osv_pages"]):
                page=json.loads(z.read(f"osv-{i:02}-{k:02}.json"))
                for v in page.get("vulns",[]):osv.add(v["id"]);osv.update(v.get("aliases",[]))
            for k in range(row["nvd_pages"]):
                page=json.loads(z.read(f"nvd-{i:02}-{k:02}.json"))
                nvd.update(x["cve"]["id"] for x in page["vulnerabilities"])
            require(sorted(osv)==row["osv_ids"] and sorted(nvd)==row["nvd_ids"] and sorted(osv|nvd)==row["candidate_ids"],"raw IDs reconciliation "+row["ref"])
        require(z.testzip() is None,"CRC")
    print("PASS 25 raw pages, 24 component rows, 33 candidate IDs; security OPEN",flush=True)
def main():
    acquire=sys.argv[1:]==["--acquire"]
    require(acquire or not sys.argv[1:],"usage")
    if acquire:
        base="repos/decopa-eng/eRKVision/actions/"
        art=json.loads(subprocess.check_output(["gh","api",base+"artifacts/"+str(A["id"])]))
        require(art["id"]==A["id"] and not art["expired"] and art["digest"]=="sha256:"+A["sha256"] and art["workflow_run"]["id"]==R["run"] and art["workflow_run"]["head_sha"]==R["commit"],"artifact metadata")
        raw=subprocess.check_output(["gh","api",base+"artifacts/"+str(A["id"])+"/zip"])
    else:raw=(E/"libmpv151-retained"/f'{A["id"]}.zip').read_bytes()
    verify(raw)
    for bad in (raw[:-1],raw+b"x"):
        try:verify(bad)
        except ValueError:continue
        raise RuntimeError("bad archive accepted")
    print("PASS two byte mutation cases",flush=True)
    if acquire:
        enc=base64.b64encode(raw).decode();parts=[enc[i:i+2048] for i in range(0,len(enc),2048)]
        for i,p in enumerate(parts):print(f"DISCOVERY_CHUNK {i} {len(parts)} {p}")
if __name__=="__main__":main()
