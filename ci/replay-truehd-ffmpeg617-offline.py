#!/usr/bin/env python3
"""Replay historical advisory verifiers with network disconnected after Git acquisition."""
import copy
import hashlib
import json
import socket
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
E=ROOT/"docs/project/evidence"
PLAN=E/"truehd-ffmpeg617-offline-replay.json"
LEDGER=E/"truehd-ffmpeg617-advisory-discovery-ledger.json"
RETAIN=E/"ffmpeg617-retained"
CANDIDATE="64f08760e20e4b48b5278f1cc1f8829f3c198f5c"

def require(ok,msg):
    if not ok: raise ValueError(msg)
def sha(b): return hashlib.sha256(b).hexdigest()
def git(root,*args):
    return subprocess.check_output(["git","-C",str(root),*args],text=True).strip()
def blob(path):
    return git(ROOT,"hash-object",str(path))
def check_equal(actual,expected,name):
    require(actual==expected,"receipt bytes differ "+name)
def load(p): return json.loads(p.read_text())
def archive_member(a,name):
    with zipfile.ZipFile(RETAIN/f"{a}.zip") as z:
        return z.read(name)
def bind(history,step):
    git(history,"checkout","--detach",step["commit"])
    require(git(history,"rev-parse","HEAD")==step["commit"],"historical commit")
    require(git(history,"hash-object",step["script"])==step["blob"],"historical verifier blob")
    require(not git(history,"status","--porcelain"),"historical checkout dirty")
def run(history,step,args):
    bind(history,step)
    # Suppress bytecode files so subsequent checkout remains clean.
    subprocess.run([sys.executable,"-B",str(history/step["script"]),*map(str,args)],check=True)
def reconcile(ledger,triage,prior,outputs):
    require(ledger["candidate"]==triage["candidate"]==CANDIDATE and ledger["security_admission"]=="OPEN","ledger admission")
    rows=ledger["rows"]; ids={r["id"] for r in triage["rows"]}
    require(len(ids)==len(rows)==len({r["id"] for r in rows})==230,"ledger unique ID count")
    require(ids=={r["id"] for r in rows},"ledger exact IDs")
    expected={r["id"]:r["status"] for r in prior["rows"] if r["id"] in ids}
    for name,receipt in outputs.items():
        if not name.startswith("batch"): continue
        items=[]
        for field in ("rows","shared_dispositions","absent_path_dispositions","library_dispositions","fix_dispositions"):
            items.extend(receipt.get(field,[]))
        if "tool_disposition" in receipt: items.append(receipt["tool_disposition"])
        for r in items:
            require(r["id"] not in expected and r["id"] in ids,"duplicate/outside disposition "+r["id"])
            expected[r["id"]]=r["status"]
    require(len(expected)==230 and expected=={r["id"]:r["disposition"] for r in rows},"ledger disposition reconciliation")
    require({r["id"]:r["priority"] for r in rows}=={r["id"]:r["priority"] for r in triage["rows"]},"ledger priority reconciliation")
    require(set(ledger["prior_selected_outside_union"])=={r["id"] for r in prior["rows"]}-ids,"outside union")
    require(ledger["counts"]["scoped_dispositions"]==230 and ledger["counts"]["untriaged"]==0,"ledger counters")

def main(history,source,out):
    require({name for _,name in socket.if_nameindex()}=={"lo"},"network namespace must contain only loopback")
    require(git(source,"rev-parse","HEAD")==CANDIDATE and not git(source,"status","--porcelain"),"exact source")
    plan=load(PLAN)
    require(plan["candidate"]==CANDIDATE and plan["security_admission"]=="OPEN" and len(plan["steps"])==8,"plan identity")
    require(blob(LEDGER)==plan["ledger_blob"] and blob(E/"truehd-ffmpeg617-retention-manifest.json")==plan["retention_manifest_blob"],"retained metadata identity")
    subprocess.run([sys.executable,"-B",str(ROOT/"ci/retain-truehd-ffmpeg617-evidence.py")],check=True)
    out.mkdir(parents=True,exist_ok=True)
    run(history,plan["prior"],[source])
    prior=load(history/"docs/project/evidence/truehd-ffmpeg617-advisory-review.json")
    outputs={}; records=[]
    for step in plan["steps"]:
        name=step["name"]; target=out/(name+".json")
        require(not target.exists(),"stale output")
        args=[RETAIN/f"{a}.zip" for a in step["inputs"]]
        if name.startswith("batch"): args.append(source)
        args.append(target)
        run(history,step,args)
        actual=target.read_bytes(); expected=archive_member(step["artifact"],step["receipt"])
        check_equal(actual,expected,name)
        receipt=json.loads(actual)
        require(receipt["security_admission"]=="OPEN","false admission")
        outputs[name]=receipt
        records.append(dict(name=name,commit=step["commit"],script_blob=step["blob"],artifact=step["artifact"],receipt=step["receipt"],sha256=sha(actual),bytes=len(actual)))
        print("PASS exact historical receipt",name,sha(actual),flush=True)
    ledger=load(LEDGER)
    reconcile(ledger,outputs["triage"],prior,outputs)
    count=sum(v["negative_checks"] for k,v in outputs.items() if k.startswith("batch"))
    require(count==1260 and outputs["linked-replay"]["new_negative_checks"]==112,"historical negative count")
    negative=0
    for step in plan["steps"]:
        expected=archive_member(step["artifact"],step["receipt"])
        try: check_equal(expected+b" ",expected,step["name"])
        except ValueError: negative+=1
        else: raise RuntimeError("mutated receipt accepted")
    for mutate in (lambda x:x.update(security_admission="PASS"),lambda x:x["rows"].pop(),
                   lambda x:x["rows"][0].update(disposition="UNTRIAGED"),lambda x:x["rows"][0].update(priority="UNKNOWN")):
        bad=copy.deepcopy(ledger); mutate(bad)
        try: reconcile(bad,outputs["triage"],prior,outputs)
        except ValueError: negative+=1
        else: raise RuntimeError("mutated ledger accepted")
    require(negative==12,"negative test count")
    (out/"offline-replay.json").write_text(json.dumps(dict(candidate=CANDIDATE,network_interfaces=["lo"],receipts=records,
        ledger_records=230,prior_selected_outside_union=3,historical_member_negatives=count,historical_additional_linked_negatives=112,
        new_negative_checks=negative,security_admission="OPEN",
        limits="Offline replay after exact Git acquisition; no current feed query, native compile, new applicability assessment or distribution acceptance."),indent=2)+"\n")
    print("PASS eight byte-identical receipts, 230 ledger dispositions, 12 new mutation checks; security OPEN")

if __name__=="__main__":
    main(*[Path(x).resolve() for x in sys.argv[1:]])
