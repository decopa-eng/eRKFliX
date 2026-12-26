#!/usr/bin/env python3
"""Offline replay of historical verified Sigstore bundles using a fetched trusted-root snapshot."""
import hashlib,json,os,socket,subprocess,sys,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]; E=ROOT/"docs/project/evidence"
ARCHIVE=E/"libmpv151-retained/17898300127.zip"
REPO="midasvo/libmpv-android"; REPO_ID="1457164377"
COMMIT="c876346b5cc502f9acd40ae8ff372d8f68881d8f"
SUBJECTS={"libmpv-1.5.1-sources.tar.xz":"4480cf34c93d1bab8178e033126d6b0af73b587bf95b92b653b159b98eba43ec","libmpv-1.5.1.aar":"2f95b27f170ed73d443872d5227f77b33e752df9bafe3fd306db1790d5a7f2da"}
def require(ok,msg):
    if not ok:raise ValueError(msg)
def digest(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def main(work,out):
    require(digest(ARCHIVE)=="3d44e3a510046e4e0089f2ea0b64c4c5d3e85bbd560ac076d597b29df060f704","retained ZIP")
    interfaces={name for _,name in socket.if_nameindex()}
    require(interfaces=={"lo"},"network isolation: "+str(sorted(interfaces)))
    print("NETWORK_NAMESPACE "+json.dumps(sorted(interfaces)),flush=True)
    root=work/"trusted_root.jsonl"
    require(root.is_file() and 0<root.stat().st_size<4*1024*1024,"trusted root snapshot")
    out.mkdir(exist_ok=True)
    # Only the bundle from the retained verified historical output is used.
    # It is revalidated by gh against the independently acquired trust root.
    rows=[]
    env={k:v for k,v in os.environ.items() if k not in {"GH_TOKEN","GITHUB_TOKEN","GH_ENTERPRISE_TOKEN","GITHUB_ENTERPRISE_TOKEN"}}
    with zipfile.ZipFile(ARCHIVE) as z:
        for name,expected in SUBJECTS.items():
            subject=work/name;require(digest(subject)==expected,"subject identity")
            original=json.loads(z.read(name+".attestation.json"))
            require(len(original)==1,"one historical entry")
            bundle=work/(name+".bundle.jsonl")
            bundle.write_text(json.dumps(original[0]["attestation"]["bundle"],separators=(",",":"))+"\n")
            cmd=["gh","attestation","verify",str(subject),"--repo",REPO,"--signer-workflow",REPO+"/.github/workflows/publish.yaml","--source-ref","refs/tags/v1.5.1","--source-digest",COMMIT,"--predicate-type","https://slsa.dev/provenance/v1","--bundle",str(bundle),"--custom-trusted-root",str(root),"--format","json"]
            result=subprocess.run(cmd,env=env,capture_output=True,timeout=90)
            require(result.returncode==0,"offline verify "+name+": "+result.stderr.decode(errors="replace")[-2000:])
            verified=json.loads(result.stdout);require(len(verified)==1,"one verified entry")
            vr=verified[0]["verificationResult"]
            cert=vr["signature"]["certificate"]
            require(str(cert["sourceRepositoryIdentifier"])==REPO_ID,"immutable repository ID")
            st=vr["statement"]
            require(st["predicateType"]=="https://slsa.dev/provenance/v1" and {Path(x["name"]).name:x["digest"]["sha256"] for x in st["subject"]}==SUBJECTS,"signed subjects")
            dest=out/(name+".offline.json");dest.write_bytes(result.stdout)
            rows.append(dict(subject=name,sha256=expected,repo_id=REPO_ID,bundle_sha256=digest(bundle),verification_output_sha256=digest(dest),result="PASS"))
            print("OFFLINE_VERIFIED "+json.dumps(rows[-1],separators=(",",":")),flush=True)
            if name.endswith(".aar"):
                bad=work/"changed.aar";bad.write_bytes(b"not the signed artifact")
                checks=[("different_subject",str(subject),str(bad)),("wrong_source_digest",COMMIT,"0"*40),("wrong_signer_workflow",REPO+"/.github/workflows/publish.yaml",REPO+"/.github/workflows/nonexistent.yaml")]
                for label,old,new in checks:
                    rejected=subprocess.run([new if v==old else v for v in cmd],env=env,capture_output=True,timeout=90)
                    require(rejected.returncode!=0,label+" accepted")
                    print("OFFLINE_NEGATIVE "+label+" rejected",flush=True)
    (out/"trusted_root.jsonl").write_bytes(root.read_bytes())
    r=dict(schema=1,security_admission="OPEN",network_interfaces=sorted(interfaces),trusted_root_sha256=digest(root),rows=rows,negative_cases=3,limits="Offline replay from historical bundle with freshly acquired trust-root snapshot and exact subject bytes. Trust roots may rotate or be revoked; no current revocation check offline. No source-to-binary or vulnerability acceptance.")
    (out/"offline-replay.json").write_text(json.dumps(r,indent=2)+"\n")
    print("OFFLINE_REPLAY "+json.dumps(r,separators=(",",":")),flush=True)
if __name__=="__main__":main(*map(Path,sys.argv[1:]))
