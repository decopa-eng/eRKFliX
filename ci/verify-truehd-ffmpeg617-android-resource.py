#!/usr/bin/env python3
"""Matched Android JNI resource report; no product playback/physical performance claim."""
import json,re,statistics,sys
from pathlib import Path
p=Path(sys.argv[1])
rows=[]
for trial in range(1,5):
    for v in ("baseline","hardened"):
        s=(p/f"{trial}-{v}-runtime.txt").read_text()
        t=(p/f"{trial}-{v}-window.txt").read_text()
        method="actualMatchedValidPcmResource"
        assert re.findall(r"(?m)^INSTRUMENTATION_STATUS: test=(\w+)\s*$",s)==[method]*2
        assert re.findall(r"(?m)^INSTRUMENTATION_STATUS_CODE: (-?\d+)\s*$",s)==["1","0"]
        assert re.search(r"(?m)^INSTRUMENTATION_CODE: -1\s*$",s)
        pat=r"PASS resource pid=(\d+) samples=(\d+) rounds=(\d+) cpu_ns=(\d+) wall_ns=(\d+) pss_before=(\d+) pss_after=(\d+) heap_before=(\d+) heap_after=(\d+)"
        phases=[tuple(map(int,x)) for x in re.findall(pat,t)]
        assert [(x[1],x[2]) for x in phases]==[(160,20000),(1024,20000),(4096,20000)]
        assert len({x[0] for x in phases})==1
        assert all(min(x[3:7])>0 for x in phases)
        rows.append(dict(trial=trial,variant=v,phases=[dict(zip(("pid","samples","rounds","cpu_ns","wall_ns","pss_before_kib","pss_after_kib","native_heap_before_bytes","native_heap_after_bytes"),x)) for x in phases]))
summary=[]
for i,n in enumerate((160,1024,4096)):
    b=[x["phases"][i]["cpu_ns"]/20000 for x in rows if x["variant"]=="baseline"]
    h=[x["phases"][i]["cpu_ns"]/20000 for x in rows if x["variant"]=="hardened"]
    summary.append(dict(samples=n,baseline_median_cpu_ns_per_call=statistics.median(b),hardened_median_cpu_ns_per_call=statistics.median(h),paired_cpu_delta_percent=[100*(y/x-1) for x,y in zip(b,h)]))
report=dict(schema=1,rows=rows,summary=summary,limits="API35 x86_64 4KiB disposable emulator, real Media3 JNI via reflection, mono preallocated G.711 valid packets; process PSS and native allocator snapshots, not peak RAM or physical ARM, playback, leak or security acceptance",security_admission="OPEN")
(p/"android-resource-comparison.json").write_text(json.dumps(report,indent=2)+"\n")
print(json.dumps(summary))
print("PASS eight Android trials and 24 matched phases with exact PCM and sentinel gates")
