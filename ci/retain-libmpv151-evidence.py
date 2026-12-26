#!/usr/bin/env python3
"""Preserve and reconcile the exact historical libmpv evidence, not publisher binaries."""
import base64,hashlib,io,json,re,subprocess,sys,zipfile
from pathlib import Path,PurePosixPath
ROOT=Path(__file__).resolve().parents[1]
E=ROOT/"docs/project/evidence"
RUN=51847742778
ART=17872348128
HEAD="3a3a02d2e1d494594bb1824bba90cdc18b87eaf2"
SHA="0eceb91cf790df8e71144308abc1f45ba554f2f1c539b94865fa7df895c7e1fa"
SIZE=331412
SBOM="df7ff7b85a9723225369a467963990ac3f1fcc28a246050a1abd08a06130039b"
AAR="2f95b27f170ed73d443872d5227f77b33e752df9bafe3fd306db1790d5a7f2da"
SOURCE="4480cf34c93d1bab8178e033126d6b0af73b587bf95b92b653b159b98eba43ec"
def require(ok,msg):
    if not ok: raise ValueError(msg)
def sha(b):return hashlib.sha256(b).hexdigest()
def api(p):return subprocess.check_output(["gh","api","repos/decopa-eng/eRKVision/"+p])
def verify(raw):
    require(len(raw)==SIZE and sha(raw)==SHA,"original evidence identity")
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        entries=z.infolist()
        require(len(entries)==len({i.filename for i in entries}) and 0<len(entries)<=30,"unique evidence paths")
        require(sum(i.file_size for i in entries)<16000000,"expanded size")
        for i in entries:
            p=PurePosixPath(i.filename)
            require(len(p.parts)==1 and not p.is_absolute() and not i.is_dir() and i.file_size<8000000 and p.suffix in {".json",".pom",".txt"},"text evidence only")
            z.read(i).decode("utf-8")
        require(z.testzip() is None,"CRC")
        release=json.loads(z.read("release.json"))
        require(release["id"]==483674338 and release["tag_name"]=="v1.5.1" and not release["draft"],"release")
        assets={a["name"]:a["digest"] for a in release["assets"]}
        require(assets["libmpv-1.5.1.aar"]=="sha256:"+AAR and assets["libmpv-1.5.1-sources.tar.xz"]=="sha256:"+SOURCE and assets["libmpv-1.5.1.cdx.json"]=="sha256:"+SBOM,"release digests")
        bom=json.loads(z.read("sbom.json"))
        require(bom["bomFormat"]=="CycloneDX" and len(bom["components"])==24,"published SBOM scope")
        native=json.loads(z.read("native-inventory.json"))
        require(len(native)==len({r["name"] for r in native})==40 and all(re.fullmatch("[a-f0-9]{64}",r["sha256"]) and r["size"]>0 for r in native),"native identities")
        abis={a["name"].split("/")[1] for a in native}
        require(abis=={"arm64-v8a","armeabi-v7a","x86","x86_64"},"ABIs")
        for abi in abis:require(sum(r["name"].split("/")[1]==abi for r in native)==10,"native per ABI")
        src=json.loads(z.read("source-inventory.json"))
        require(len(src["files"])==30812 and len(src["notice_paths"])==51,"source inventory")
        paths={x["name"] for x in src["files"]}
        require(len(paths)==30812 and set(src["notice_paths"])<=paths,"source path inventory")
        require(all(not PurePosixPath(p).is_absolute() and ".." not in PurePosixPath(p).parts for p in paths),"source paths")
        tag=json.loads(z.read("tag.json"))
        require(tag["object"]["sha"]=="c876346b5cc502f9acd40ae8ff372d8f68881d8f" and not tag["verification"]["verified"],"tag signature status")
        require("D84A55E8003C6AB5" in z.read("signature-packets.txt").decode().upper(),"signature packet key ID")
        # sbom.json was reserialized by the original inventory, not the published asset bytes.
        components=[{k:c[k] for k in ("name","version","purl","group","licenses","bom-ref") if k in c} for c in bom["components"]]
    print("LIBMPV_COMPONENTS "+json.dumps(components,separators=(",",":")),flush=True)
    print(f"PASS libmpv original evidence {len(entries)} text entries, 24 publisher components, 40 native identities, 30812 source files and 51 notice candidates",flush=True)
    return len(entries)
def main():
    acquire=sys.argv[1:]==["--acquire"]
    require(acquire or not sys.argv[1:],"usage")
    if acquire:
        r=json.loads(api("actions/runs/"+str(RUN))); a=json.loads(api("actions/artifacts/"+str(ART)))
        require(r["head_sha"]==HEAD and r["conclusion"]=="success" and r["id"]==RUN,"run identity")
        require(a["id"]==ART and not a["expired"] and a["size_in_bytes"]==SIZE and a["digest"]=="sha256:"+SHA and a["workflow_run"]["id"]==RUN and a["workflow_run"]["head_sha"]==HEAD,"artifact identity")
        raw=api("actions/artifacts/"+str(ART)+"/zip")
    else:raw=(E/"libmpv151-retained"/f"{ART}.zip").read_bytes()
    verify(raw)
    for bad in (raw[:-1],raw+b"x"):
        try:verify(bad)
        except ValueError:continue
        raise RuntimeError("invalid evidence accepted")
    print("PASS two byte mutations; publisher authentication, security and distribution OPEN",flush=True)
    if acquire:
        enc=base64.b64encode(raw).decode();parts=[enc[i:i+2048] for i in range(0,len(enc),2048)]
        for i,p in enumerate(parts):print(f"MPV_CHUNK {i} {len(parts)} {p}")
if __name__=="__main__":main()
