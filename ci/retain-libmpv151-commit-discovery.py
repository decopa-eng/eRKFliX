#!/usr/bin/env python3
"""Reconcile raw exact-commit responses with the successful discovery receipt."""
import base64,hashlib,io,json,subprocess,sys,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1];E=ROOT/"docs/project/evidence"
R=json.loads((E/"libmpv151-commit-discovery-receipt.json").read_text());A=R["artifact"]
def require(ok,msg):
    if not ok:raise ValueError(msg)
def sha(b):return hashlib.sha256(b).hexdigest()
def verify(raw):
    require(R["security_admission"]=="OPEN" and len(raw)==A["bytes"] and sha(raw)==A["sha256"],"archive identity")
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        d=json.loads(z.read("commit-discovery.json"))
        require(d["rows"]==R["rows"] and d["summary"]==R["summary"],"receipt")
        files=[f for r in d["rows"] for f in r["files"]]
        require(len(files)==11 and len(z.namelist())==12 and len(set(z.namelist()))==12 and set(z.namelist())=={"commit-discovery.json"}|{f["file"] for f in files},"inventory")
        require(sum(x.file_size for x in z.infolist())<16*1024*1024,"expanded size")
        for r in d["rows"]:
            ids=set()
            require(r["tag_check"]["status"]=="MATCH" and r["tag_check"]["observed"]==r["commit"],"tag match")
            for f in r["files"]:
                data=z.read(f["file"]);require(len(data)==f["bytes"] and sha(data)==f["sha256"],"page identity")
                for v in json.loads(data).get("vulns",[]):ids.add(v["id"]);ids.update(v.get("aliases",[]))
            require(sorted(ids)==r["osv_ids"] and sorted(ids-set(r["previous_ids"]))==r["new_ids"],"IDs")
        require(z.testzip() is None and sum(len(r["new_ids"]) for r in d["rows"])==8,"CRC or new count")
    print("PASS 11 commit responses, 11 tag matches, 8 new candidate pairs; security OPEN")
def main():
    acquire=sys.argv[1:]==["--acquire"];require(acquire or not sys.argv[1:],"usage")
    if acquire:
        base="repos/decopa-eng/eRKVision/actions/"
        a=json.loads(subprocess.check_output(["gh","api",base+"artifacts/"+str(A["id"])]))
        require(a["id"]==A["id"] and not a["expired"] and a["digest"]=="sha256:"+A["sha256"] and a["workflow_run"]["id"]==R["run"] and a["workflow_run"]["head_sha"]==R["commit"],"artifact metadata")
        raw=subprocess.check_output(["gh","api",base+"artifacts/"+str(A["id"])+"/zip"])
    else:raw=(E/"libmpv151-retained"/f'{A["id"]}.zip').read_bytes()
    verify(raw)
    for bad in (raw[:-1],raw+b"x"):
        try:verify(bad)
        except ValueError:continue
        raise RuntimeError("bad archive accepted")
    print("PASS two negative byte cases")
    if acquire:
        enc=base64.b64encode(raw).decode();parts=[enc[i:i+2048] for i in range(0,len(enc),2048)]
        for i,p in enumerate(parts):print(f"COMMIT_CHUNK {i} {len(parts)} {p}")
if __name__=="__main__":main()
