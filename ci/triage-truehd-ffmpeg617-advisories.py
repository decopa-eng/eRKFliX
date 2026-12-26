#!/usr/bin/env python3
"""Prioritize captured advisory records for manual source-level applicability review."""
import hashlib
import json
import re
import sys
import zipfile
from pathlib import Path

CANDIDATE = "64f08760e20e4b48b5278f1cc1f8829f3c198f5c"
ZIP_SHA = "9427268d1058a75ad3c01bf6f3b49406b3853c3cf769abe958e9e12940c96105"
ROOT = Path(__file__).resolve().parents[1]
ACTIVE = re.compile(r"\b(?:aac|ac-?3|e-?ac-?3|alac|flac|dca|dts|mlp|truehd|mp[23]|mpeg audio|mpegaudio|pcm|g\.711|a-law|mu-law|mulaw|alaw|audio decoder|audio parser|swresample|libavutil|bitstream reader|bit reader|get_bits|avpacket|av_packet|avcodec|libavcodec)\b", re.I)
OTHER = re.compile(r"\b(?:video decoder|video encoder|video filter|demuxer|muxer|encoder|protocol|libavformat|libavfilter|libswscale|libavdevice|bitstream filter|subtitle|h\.?26[45]|hevc|av1|vp[89]|mpeg-?[124] video|vvc|jpeg|png|tiff|gif)\b", re.I)
SOURCE_PATH = re.compile(r"\b(?:libavcodec|libavutil|libswresample|libavformat|libavfilter|libswscale|libavdevice)/[A-Za-z0-9_./+-]+", re.I)

def require(ok, msg):
    if not ok:
        raise ValueError(msg)

def sha(data):
    return hashlib.sha256(data).hexdigest()

def priority(description):
    active = sorted({m.group(0).lower() for m in ACTIVE.finditer(description)})
    other = sorted({m.group(0).lower() for m in OTHER.finditer(description)})
    # Shared library wording is intentionally conservative. Never auto-exclude.
    return ("P1_AUDIO_OR_SHARED" if active else "P3_OTHER_COMPONENT_HINT" if other else "P2_UNCLASSIFIED"), active, other

def triage(records, known):
    rows = []
    for key in sorted(records):
        cve = records[key]
        desc = " ".join(d["value"] for d in cve.get("descriptions", []) if d.get("lang") == "en")
        group, active, other = priority(desc)
        paths = sorted(set(SOURCE_PATH.findall(desc)))
        rows.append(dict(id=key, priority="PREVIOUS_SELECTED_REVIEW" if key in known else group,
                         discovery_priority=group, active_hints=active, other_hints=other, source_path_hints=paths,
                         description=desc, published=cve.get("published"), modified=cve.get("lastModified"),
                         references=[r["url"] for r in cve.get("references",[]) if isinstance(r.get("url"),str)],
                         status="PREVIOUS_SELECTED_DISPOSITION" if key in known else "UNTRIAGED"))
    return rows

def self_test():
    require(priority("AAC decoder in libavcodec")[0]=="P1_AUDIO_OR_SHARED","active")
    require(priority("libavutil and video decoder")[0]=="P1_AUDIO_OR_SHARED","shared precedence")
    require(priority("HEVC video decoder")[0]=="P3_OTHER_COMPONENT_HINT","other")
    require(priority("buffer error")[0]=="P2_UNCLASSIFIED","unknown")
    rows=triage({"CVE-2026-12345":{"descriptions":[{"lang":"en","value":"AV1 decoder"}]}},set())
    require(rows[0]["status"]=="UNTRIAGED","must not auto-exclude")
    require(triage({"CVE-2026-12345":{}},{"CVE-2026-12345"})[0]["status"]=="PREVIOUS_SELECTED_DISPOSITION","previous")
    print("PASS six prioritization and no-auto-closure assertions")

def main(archive, output):
    require(archive.stat().st_size==75048 and sha(archive.read_bytes())==ZIP_SHA,"exact discovery ZIP")
    with zipfile.ZipFile(archive) as z:
        require(len(z.namelist())==4 and set(z.namelist())=={"discovery.json","osv-00.json","nvd-00.json","nvd-01.json"},"exact discovery archive members")
        d=json.loads(z.read("discovery.json"))
        require(d["candidate"]==CANDIDATE and d["complete"] is True and d["security_admission"]=="OPEN" and not d["errors"],"discovery identity")
        require(d["feeds"]=={"osv":{"status":"COMPLETE","records":0},"nvd":{"status":"COMPLETE","records":230}},"feed counts")
        require(len(d["pages"])==3 and {p["file"] for p in d["pages"]}=={"osv-00.json","nvd-00.json","nvd-01.json"},"page manifest")
        for p in d["pages"]:
            raw=z.read(p["file"])
            require(len(raw)==p["bytes"] and sha(raw)==p["sha256"],"raw page identity")
        osv=json.loads(z.read("osv-00.json"))
        require(not osv.get("vulns") and not osv.get("next_page_token"),"OSV count")
        records={}
        start=0
        for name in ("nvd-00.json","nvd-01.json"):
            page=json.loads(z.read(name))
            require(page["startIndex"]==start and page["totalResults"]==230 and page["resultsPerPage"]==len(page["vulnerabilities"]),"NVD pagination")
            for item in page["vulnerabilities"]:
                cve=item["cve"]
                key=cve["id"]
                require(re.fullmatch(r"CVE-[0-9]{4}-[0-9]{4,}",key) and key not in records,"unique CVE")
                records[key]=cve
            start+=page["resultsPerPage"]
        require(len(records)==start==230 and sorted(records)==d["cve_candidates"],"exact discovery CVEs")
    register=json.loads((ROOT/"docs/project/evidence/truehd-ffmpeg617-advisory-review.json").read_text())
    require(register["candidate"]==CANDIDATE and register["security_admission"]=="OPEN","review identity")
    known={r["id"] for r in register["rows"]}
    require(sorted(set(records)&known)==d["already_selected_review"] and sorted(set(records)-known)==d["untriaged_cve_candidates"],"review overlap")
    rows=triage(records,known)
    groups={g:sum(r["priority"]==g for r in rows) for g in ("P1_AUDIO_OR_SHARED","P2_UNCLASSIFIED","P3_OTHER_COMPONENT_HINT","PREVIOUS_SELECTED_REVIEW")}
    require(sum(groups.values())==230 and groups["PREVIOUS_SELECTED_REVIEW"]==8 and sum(r["status"]=="UNTRIAGED" for r in rows)==222,"triage accounting")
    output.parent.mkdir(parents=True,exist_ok=True)
    output.write_text(json.dumps(dict(candidate=CANDIDATE,source_run=51898306554,source_artifact=17892737110,
        source_zip_sha256=ZIP_SHA,groups=groups,rows=rows,security_admission="OPEN",
        limits="Keyword prioritization only; P3 is NOT an exclusion or proof of non-applicability. P1 includes shared-library wording. Missing descriptions and ambiguous cases remain untriaged. Prior selected dispositions retain their original bounded evidence."),indent=2)+"\n")
    print("PASS exact raw feeds and all 230 candidates, 222 untriaged")
    print(json.dumps(groups,sort_keys=True))
    # Print a bounded list of priority candidates with descriptions for immediate manual review.
    for row in rows:
        if row["priority"]=="P1_AUDIO_OR_SHARED":
            print(row["id"]+" "+row["description"][:600].replace("\n"," "))

if __name__=="__main__":
    self_test()
    if len(sys.argv)>1:
        main(Path(sys.argv[1]),Path(sys.argv[2]))
