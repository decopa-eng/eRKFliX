#!/usr/bin/env python3
"""Recover exact remaining advisory descriptions and individual priority labels."""
import hashlib
import json
import sys
import zipfile
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
ZIP_SHA="5994903682c94848484d66276beb4a6ea9619b6dda4a46c9174eeadd6d65bbe4"
CANDIDATE="64f08760e20e4b48b5278f1cc1f8829f3c198f5c"
def require(ok,msg):
    if not ok: raise ValueError(msg)
def main(archive,output):
    require(archive.stat().st_size==49360 and hashlib.sha256(archive.read_bytes()).hexdigest()==ZIP_SHA,"triage archive identity")
    with zipfile.ZipFile(archive) as z:
        require(len(z.namelist())==3 and set(z.namelist())=={"triage.json","source-run.json","source-artifact.json"},"archive entries")
        triage=json.loads(z.read("triage.json"))
    ledger=json.loads((ROOT/"docs/project/evidence/truehd-ffmpeg617-advisory-discovery-ledger.json").read_text())
    require(triage["candidate"]==ledger["candidate"]==CANDIDATE and triage["security_admission"]==ledger["security_admission"]=="OPEN","candidate identity")
    rows={r["id"]:r for r in triage["rows"]}
    require(len(rows)==len(triage["rows"])==len(ledger["rows"])==230 and set(rows)=={r["id"] for r in ledger["rows"]},"exact IDs")
    remaining=[]
    for row in ledger["rows"]:
        original=rows[row["id"]]
        if row["disposition"]=="UNTRIAGED":
            require(original["status"]=="UNTRIAGED" and original["priority"] in ("P2_UNCLASSIFIED","P3_OTHER_COMPONENT_HINT"),"unexpected unresolved record")
            remaining.append(original)
        else:
            require(row["priority"]==original["priority"],"reviewed priority mismatch")
    counts={p:sum(r["priority"]==p for r in remaining) for p in ("P2_UNCLASSIFIED","P3_OTHER_COMPONENT_HINT")}
    require(counts=={"P2_UNCLASSIFIED":15,"P3_OTHER_COMPONENT_HINT":100},"remaining group counts")
    remaining.sort(key=lambda r:(r["priority"],r["id"]))
    output.parent.mkdir(parents=True,exist_ok=True)
    output.write_text(json.dumps(dict(candidate=CANDIDATE,source_artifact=17892906692,source_sha256=ZIP_SHA,security_admission="OPEN",counts=counts,rows=remaining),indent=2)+"\n")
    for row in remaining:
        print("REMAINING "+json.dumps({"id":row["id"],"priority":row["priority"],"description":row["description"],"references":row["references"]},ensure_ascii=True,separators=(",",":")))
    print("PASS 115 unresolved descriptions and exact individual priorities recovered; no disposition changed")
if __name__=="__main__":
    main(*map(Path,sys.argv[1:]))
