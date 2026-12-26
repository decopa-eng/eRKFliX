#!/usr/bin/env python3
"""Query publisher-recorded exact commits; verify live tag leads separately."""
import datetime,hashlib,json,re,subprocess,sys,concurrent.futures
from pathlib import Path
from importlib.util import spec_from_file_location,module_from_spec
ROOT=Path(__file__).resolve().parents[1];E=ROOT/"docs/project/evidence"
def require(ok,msg):
    if not ok:raise ValueError(msg)
def blob(b):return hashlib.sha1(b"blob "+str(len(b)).encode()+b"\0"+b).hexdigest()
def sha(b):return hashlib.sha256(b).hexdigest()
def resolve_tag(url,tag,commit):
    ref="refs/tags/"+tag
    try:
        p=subprocess.run(["git","ls-remote","--exit-code","--tags",url,ref,ref+"^{}"],capture_output=True,text=True,timeout=30,env={**__import__("os").environ,"GIT_TERMINAL_PROMPT":"0"})
    except subprocess.TimeoutExpired:return dict(status="REMOTE_TIMEOUT",observed=None)
    if p.returncode!=0:return dict(status="REMOTE_ERROR_OR_TAG_ABSENT",observed=None,returncode=p.returncode)
    refs={}
    for line in p.stdout.splitlines():
        fields=line.split()
        require(len(fields)==2 and re.fullmatch("[a-f0-9]{40}",fields[0]) and fields[1] in {ref,ref+"^{}"} and fields[1] not in refs,"remote tag response")
        refs[fields[1]]=fields[0]
    observed=refs.get(ref+"^{}",refs.get(ref))
    return dict(status="MATCH" if observed==commit else "MISMATCH",observed=observed,refs=refs)
def main(out):
    tags=(E/"libmpv151-publisher-tag-commits.txt").read_bytes()
    old=(E/"libmpv151-advisory-discovery-receipt.json").read_bytes()
    require(blob(tags)=="c7eb0f4738208534c816bfaf0c8f0163a3accbfa" and blob(old)=="1b8849b195d09e3b30b635b604ca27ef39b41c6f","input identities")
    prior=json.loads(old)
    require(prior["security_admission"]=="OPEN","admission")
    by={r["name"]:r for r in prior["rows"]}
    entries=[l.split() for l in tags.decode().splitlines() if l and not l.startswith("#")]
    require(len(entries)==11 and len({x[0] for x in entries})==11,"publisher commit count")
    for n,t,c in entries:
        require(re.fullmatch("[a-f0-9]{40}",c) and by[n]["osv_query"]["version"]==t,"exact tag mapping")
    spec=spec_from_file_location("discovery",ROOT/"ci/discover-libmpv151-advisories.py")
    helper=module_from_spec(spec);spec.loader.exec_module(helper)
    out.mkdir(parents=True,exist_ok=False)
    def collect(entry):
        n,t,c=entry;url=by[n]["osv_query"]["package"]["name"]
        remote=resolve_tag(url,t,c)
        page=0;ids=set();seen=set();files=[]
        req={"commit":c}
        while True:
            raw,obj=helper.fetch("https://api.osv.dev/v1/query",req)
            require(set(obj)<={"vulns","next_page_token"} and isinstance(obj.get("vulns",[]),list),"OSV schema")
            name=f"{n}-{page:02}.json";(out/name).write_bytes(raw);files.append(dict(file=name,bytes=len(raw),sha256=sha(raw)))
            for v in obj.get("vulns",[]):
                require(isinstance(v.get("id"),str) and v["id"],"OSV id")
                ids.add(v["id"]);ids.update(v.get("aliases",[]))
            page+=1;token=obj.get("next_page_token")
            if not token:break
            require(token not in seen and page<20,"OSV pagination");seen.add(token);req={"commit":c,"page_token":token}
        previous=set(by[n]["candidate_ids"])
        return dict(name=n,tag=t,commit=c,repository=url,tag_check=remote,osv_ids=sorted(ids),previous_ids=sorted(previous),new_ids=sorted(ids-previous),files=files,applicability="OPEN")
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        rows=list(pool.map(collect,entries))
    for r in rows:print("COMMIT_QUERY "+json.dumps(r,separators=(",",":")),flush=True)
    summary=dict(queries=len(rows),tag_matches=sum(r["tag_check"]["status"]=="MATCH" for r in rows),tag_unverified=sum(r["tag_check"]["status"]!="MATCH" for r in rows),new_component_id_pairs=sum(len(r["new_ids"]) for r in rows),raw_pages=sum(len(r["files"]) for r in rows),security_admission="OPEN")
    (out/"commit-discovery.json").write_text(json.dumps(dict(schema=1,observed_utc=datetime.datetime.now(datetime.timezone.utc).isoformat(),rows=rows,summary=summary,limits="Publisher-recorded commits and live remote tag observations; not independently proven source-to-binary identities. Empty commit query is not clearance. Previous candidates never removed."),indent=2)+"\n")
    print("COMMIT_SUMMARY "+json.dumps(summary,separators=(",",":")),flush=True)
if __name__=="__main__":main(Path(sys.argv[1]))
