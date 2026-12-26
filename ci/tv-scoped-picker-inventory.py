#!/usr/bin/env python3
"""Inspect actual Android TV picker handlers. No launch, permission grant or media access."""
import json
import os
import re
import subprocess
from pathlib import Path

def adb(*args):
    result=subprocess.run(["adb","-s","emulator-5554",*args],capture_output=True,text=True,timeout=30)
    return {"exit":result.returncode,"stdout":result.stdout.strip(),"stderr":result.stderr.strip()}

def checked(*args):
    result=adb(*args)
    if result["exit"]:
        raise RuntimeError(str(result))
    return result["stdout"]

def classify(output):
    lines=output.splitlines()
    components=[s.strip() for s in lines if re.fullmatch(r"[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+",s.strip())]
    if len(components)>1:
        return "ambiguous",components
    if not components:
        if "No activity found" in output or not output.strip():
            return "absent",components
        return "unknown",components
    package,activity=components[0].split("/",1)
    if package=="com.android.tv.frameworkpackagestubs" or "DocumentsStub" in activity:
        return "known_stub",components
    if package=="android" and ("ResolverActivity" in activity or "ChooserActivity" in activity):
        return "resolver_only",components
    return "candidate_unverified",components

assert os.environ.get("CI")=="true" and os.environ.get("ANDROID_SERIAL")=="emulator-5554"
assert checked("shell","getprop","ro.kernel.qemu")=="1"
assert checked("shell","getprop","sys.boot_completed")=="1"
assert "feature:android.software.leanback" in checked("shell","pm","list","features")
rows=[]
# Shell-level inventory only. The app's package visibility and actual result grant
# must be verified separately before a new route can be admitted.
for action,category,mime in [
    ("android.intent.action.OPEN_DOCUMENT","android.intent.category.OPENABLE","*/*"),
    ("android.intent.action.OPEN_DOCUMENT","android.intent.category.OPENABLE","video/*"),
    ("android.intent.action.GET_CONTENT","android.intent.category.OPENABLE","video/*"),
    ("android.provider.action.PICK_IMAGES",None,"video/*"),
    ("android.intent.action.PICK",None,"video/*"),
    ("android.intent.action.OPEN_DOCUMENT_TREE",None,None),
]:
    args=["-a",action]
    if category: args+=["-c",category]
    if mime: args+=["-t",mime]
    resolution=adb("shell","cmd","package","resolve-activity","--brief",*args)
    inventory=adb("shell","cmd","package","query-activities","--brief",*args)
    status,components=classify(resolution["stdout"])
    if resolution["exit"] and status!="absent":
        status="query_failed"
    row=dict(action=action,category=category,mime=mime,status=status,components=components,
        resolution=resolution,inventory=inventory)
    rows.append(row)
    print(action,mime,status,components,flush=True)
report=dict(image=os.environ["TV_IMAGE"],sdk=checked("shell","getprop","ro.build.version.sdk"),
    abi=checked("shell","getprop","ro.product.cpu.abi"),
    fingerprint=checked("shell","getprop","ro.build.fingerprint"),rows=rows,
    limitation="Shell resolver inventory only; no app visibility, chooser launch, user selection, URI grant, decoding or hardware proof.")
assert len(rows)==6
Path("evidence/tv-picker-inventory.json").write_text(json.dumps(report,indent=2)+"\n")
assert all(r["status"] not in ("query_failed","unknown","ambiguous") for r in rows), "Unrecognized resolver response; inspect retained evidence"
print("PASS six exact TV picker resolver probes; candidates require runtime qualification")
