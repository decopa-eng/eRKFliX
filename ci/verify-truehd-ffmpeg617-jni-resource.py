#!/usr/bin/env python3
"""Summarize matched host trials without pretending to measure Android performance."""
import json, re, statistics, sys
from pathlib import Path
p=Path(sys.argv[1])
rows=[]
for trial in range(1,5):
    for variant in ("baseline","hardened"):
        s=(p/f"{trial}-{variant}.txt").read_text()
        assert not re.search(r"WARNING in native method|Exception|AssertionError",s)
        phases=[tuple(map(int,x)) for x in re.findall(r"(?m)^PASS resource samples=(\d+) rounds=(\d+) cpu_ns=(\d+) wall_ns=(\d+)$",s)]
        assert [(x[0],x[1]) for x in phases]==[(160,20000),(1024,20000),(4096,20000)]
        assert all(c>0 and w>0 for _,_,c,w in phases)
        rss,user,system,elapsed=map(float,(p/f"{trial}-{variant}.time").read_text().split())
        assert rss>0 and user>=0 and system>=0 and elapsed>0
        rows.append(dict(trial=trial,variant=variant,peak_rss_kib=int(rss),process_user_s=user,process_system_s=system,process_elapsed_s=elapsed,phases=[dict(samples=n,rounds=k,cpu_ns=c,wall_ns=w) for n,k,c,w in phases]))
summary=[]
for i,n in enumerate((160,1024,4096)):
    b=[x["phases"][i]["cpu_ns"]/20000 for x in rows if x["variant"]=="baseline"]
    h=[x["phases"][i]["cpu_ns"]/20000 for x in rows if x["variant"]=="hardened"]
    summary.append(dict(samples=n,baseline_median_cpu_ns_per_packet=statistics.median(b),hardened_median_cpu_ns_per_packet=statistics.median(h),paired_cpu_delta_percent=[100*(y/x-1) for x,y in zip(b,h)]))
rss={v:statistics.median(x["peak_rss_kib"] for x in rows if x["variant"]==v) for v in ("baseline","hardened")}
report=dict(schema=1,rows=rows,summary=summary,median_process_peak_rss_kib=rss,security_admission="OPEN",limits="Linux x86_64 JDK21 interpreted CheckJNI model, no sanitizer or assembly, valid preallocated mono G.711 inputs, same host FFmpeg archives, peak RSS whole process, not isolated native heap or Android CPU/RAM; no performance threshold or release acceptance")
(p/"resource-comparison.json").write_text(json.dumps(report,indent=2)+"\n")
print(json.dumps(dict(summary=summary,median_process_peak_rss_kib=rss)))
print("PASS eight matched host processes, 24 timed phases with exact PCM and sentinel gates")
