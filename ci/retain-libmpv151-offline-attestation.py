#!/usr/bin/env python3
"""Retain exact offline cryptographic replay evidence and its trusted-root snapshot."""
import base64,hashlib,io,json,stat,subprocess,sys,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1];E=ROOT/"docs/project/evidence"
R=json.loads((E/"libmpv151-offline-attestation-receipt.json").read_text());A=R["artifact"]
def require(ok,msg):
    if not ok:raise ValueError(msg)
def sha(b):return hashlib.sha256(b).hexdigest()
def verify(raw):
    require(R["security_admission"]=="OPEN" and len(raw)==A["bytes"] and sha(raw)==A["sha256"],"archive identity")
    replay=R["replay"]
    require(replay["network_interfaces"]==["lo"] and replay["negative_cases"]==3 and len(replay["rows"])==2,"replay scope")
    names={"trusted_root.jsonl","offline-replay.json"}|{r["subject"]+".offline.json" for r in replay["rows"]}
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        require(len(z.infolist())==4 and set(z.namelist())==names,"inventory")
        require(sum(i.file_size for i in z.infolist())<4*1024*1024 and all(not i.is_dir() and stat.S_IFMT(i.external_attr>>16) in (0,stat.S_IFREG) for i in z.infolist()),"entry bounds")
        require(z.testzip() is None,"CRC")
        require(json.loads(z.read("offline-replay.json"))==replay,"replay receipt")
        roots=z.read("trusted_root.jsonl")
        require(sha(roots)==replay["trusted_root_sha256"] and all(isinstance(json.loads(l),dict) for l in roots.splitlines() if l.strip()),"root snapshot")
        for r in replay["rows"]:
            data=z.read(r["subject"]+".offline.json")
            require(sha(data)==r["verification_output_sha256"],"output identity")
            obj=json.loads(data);require(len(obj)==1,"output scope")
            require(str(obj[0]["verificationResult"]["signature"]["certificate"]["sourceRepositoryIdentifier"])==r["repo_id"]=="1457164377","repository identity")
    print("PASS original four entries, exact trust-root snapshot and two verified outputs; admission OPEN",flush=True)
def main():
    acquire=sys.argv[1:]==["--acquire"];require(acquire or not sys.argv[1:],"usage")
    if acquire:
        base="repos/decopa-eng/eRKVision/actions/"
        a=json.loads(subprocess.check_output(["gh","api",base+"artifacts/"+str(A["id"])]))
        r=json.loads(subprocess.check_output(["gh","api",base+"runs/"+str(R["run"])]))
        require(r["head_sha"]==R["commit"] and r["conclusion"]=="success","run")
        require(a["id"]==A["id"] and not a["expired"] and a["size_in_bytes"]==A["bytes"] and a["digest"]=="sha256:"+A["sha256"] and a["workflow_run"]["id"]==R["run"] and a["workflow_run"]["head_sha"]==R["commit"],"artifact metadata")
        raw=subprocess.check_output(["gh","api",base+"artifacts/"+str(A["id"])+"/zip"])
    else:raw=(E/"libmpv151-retained"/f'{A["id"]}.zip').read_bytes()
    verify(raw)
    for bad in (raw[:-1],raw+b"x"):
        try:verify(bad)
        except ValueError:continue
        raise RuntimeError("bad archive accepted")
    print("PASS two archive mutations",flush=True)
    if acquire:
        enc=base64.b64encode(raw).decode();parts=[enc[i:i+2048] for i in range(0,len(enc),2048)]
        for i,p in enumerate(parts):print(f"REPLAY_CHUNK {i} {len(parts)} {p}")
if __name__=="__main__":main()
