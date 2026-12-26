#!/usr/bin/env python3
"""Preserve exact historical attestation verification output and validate its statement scope."""
import base64,hashlib,io,json,stat,subprocess,sys,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1];E=ROOT/"docs/project/evidence"
RPATH=E/"libmpv151-publisher-provenance-receipt.json"
R_BLOB="09d04983d929ee1511739b61870afb0a6feb428e"
def require(ok,msg):
    if not ok:raise ValueError(msg)
def sha(b):return hashlib.sha256(b).hexdigest()
def load_receipt():
    raw=RPATH.read_bytes()
    require(hashlib.sha1(b"blob "+str(len(raw)).encode()+b"\0"+raw).hexdigest()==R_BLOB,"receipt identity")
    return json.loads(raw)
R=load_receipt();A=R["artifact"];P=R["publisher"]
def check_statement(st,subject):
    require(st["predicateType"]==P["predicate"],"predicate type")
    expected={x["name"]:x["sha256"] for x in P["verified_subjects"]}
    actual={Path(x["name"]).name:x["digest"]["sha256"] for x in st["subject"]}
    require(len(actual)==len(st["subject"]) and actual==expected and subject in actual,"exact two subjects")
def verify(raw):
    require(R["security_admission"]=="OPEN" and len(raw)==A["bytes"] and sha(raw)==A["sha256"],"archive identity")
    expected={"tls-compiler-scope.json"}|{x["name"]+".attestation.json" for x in P["verified_subjects"]}
    rows=[]
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        require(len(z.infolist())==len(expected) and set(z.namelist())==expected,"exact inventory")
        require(sum(i.file_size for i in z.infolist())<=4*1024*1024,"expanded size")
        for i in z.infolist():
            require(not i.is_dir() and stat.S_IFMT(i.external_attr>>16) in (0,stat.S_IFREG),"regular entries")
        require(z.testzip() is None,"CRC")
        require(json.loads(z.read("tls-compiler-scope.json"))==R["tls"],"TLS receipt")
        for s in P["verified_subjects"]:
            name=s["name"];data=z.read(name+".attestation.json")
            result=json.loads(data)
            require(isinstance(result,list) and result,"verified entries")
            for v in result:
                vr=v["verificationResult"];st=vr["statement"]
                check_statement(st,name)
                require(isinstance(v["attestation"]["bundle"],dict) and v["attestation"]["bundle"],"bundle")
            rows.append(dict(subject=name,sha256=s["sha256"],output_sha256=sha(data),verified_entries=len(result)))
    print("RETAINED_ATTESTATIONS "+json.dumps(rows,separators=(",",":")),flush=True)
    print("PASS exact three JSON entries, TLS receipt and two subject statements",flush=True)
    return rows
def main():
    acquire=sys.argv[1:]==["--acquire"];require(acquire or not sys.argv[1:],"usage")
    if acquire:
        base="repos/decopa-eng/eRKVision/actions/"
        a=json.loads(subprocess.check_output(["gh","api",base+"artifacts/"+str(A["id"])]))
        r=json.loads(subprocess.check_output(["gh","api",base+"runs/"+str(R["run"])]))
        require(r["id"]==R["run"] and r["head_sha"]==R["commit"] and r["conclusion"]=="success","source run")
        require(a["id"]==A["id"] and not a["expired"] and a["size_in_bytes"]==A["bytes"] and a["digest"]=="sha256:"+A["sha256"] and a["workflow_run"]["id"]==R["run"] and a["workflow_run"]["head_sha"]==R["commit"],"artifact metadata")
        raw=subprocess.check_output(["gh","api",base+"artifacts/"+str(A["id"])+"/zip"])
    else:raw=(E/"libmpv151-retained"/f'{A["id"]}.zip').read_bytes()
    verify(raw)
    for bad in (raw[:-1],raw+b"x"):
        try:verify(bad)
        except ValueError:continue
        raise RuntimeError("bad archive accepted")
    synthetic={"predicateType":P["predicate"],"subject":[{"name":x["name"],"digest":{"sha256":x["sha256"]}} for x in P["verified_subjects"]]}
    check_statement(synthetic,P["verified_subjects"][0]["name"])
    for bad in ({**synthetic,"predicateType":"wrong"}, {**synthetic,"subject":synthetic["subject"][:1]}, {**synthetic,"subject":[{"name":x["name"],"digest":{"sha256":"0"*64}} for x in P["verified_subjects"]]}):
        try:check_statement(bad,P["verified_subjects"][0]["name"])
        except ValueError:continue
        raise RuntimeError("bad statement accepted")
    print("PASS five negative cases; offline archive integrity, not cryptographic replay; admission OPEN")
    if acquire:
        enc=base64.b64encode(raw).decode();parts=[enc[i:i+2048] for i in range(0,len(enc),2048)]
        for i,p in enumerate(parts):print(f"ATTEST_CHUNK {i} {len(parts)} {p}")
if __name__=="__main__":main()
