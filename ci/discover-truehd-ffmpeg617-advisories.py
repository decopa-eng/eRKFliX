#!/usr/bin/env python3
"""Read-only upstream advisory discovery for the exact FFmpeg candidate.
Discovery is not applicability assessment or release acceptance.
"""
import datetime
import hashlib
import json
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

COMMIT = "64f08760e20e4b48b5278f1cc1f8829f3c198f5c"
CPE = "cpe:2.3:a:ffmpeg:ffmpeg:6.1.7:*:*:*:*:*:*:*"
OSV = "https://api.osv.dev/v1/query"
NVD = "https://services.nvd.nist.gov/rest/json/cves/2.0"
MAX_BYTES = 32 * 1024 * 1024
MAX_PAGES = 20
ROOT = Path(__file__).resolve().parents[1]
CVE = re.compile(r"CVE-[0-9]{4}-[0-9]{4,}")

def require(ok, msg):
    if not ok:
        raise ValueError(msg)

def fetch(url, body=None):
    payload = json.dumps(body).encode() if body is not None else None
    for attempt in range(3):
        try:
            req = urllib.request.Request(url, data=payload, headers={
                "User-Agent": "eRKVISION-FFmpeg-advisory-discovery/1",
                "Accept": "application/json", "Content-Type": "application/json"})
            with urllib.request.urlopen(req, timeout=45) as response:
                require(response.status == 200 and response.geturl().startswith("https://"), "unexpected response")
                raw = response.read(MAX_BYTES + 1)
            require(len(raw) <= MAX_BYTES, "response size limit")
            result = json.loads(raw)
            require(isinstance(result, dict), "expected JSON object")
            return raw, result
        except urllib.error.HTTPError as e:
            if e.code not in (429, 500, 502, 503, 504) or attempt == 2:
                raise
        except (TimeoutError, urllib.error.URLError):
            if attempt == 2:
                raise
        time.sleep(8 * (attempt + 1))
    raise RuntimeError("request failed")

def osv_pages(get):
    token = None
    tokens = set()
    rows = {}
    for i in range(MAX_PAGES):
        body = {"commit": COMMIT}
        if token:
            body["page_token"] = token
        page = get(OSV, body, f"osv-{i:02}")
        require(not (set(page) - {"vulns", "next_page_token"}), "unexpected OSV fields")
        vulns = page.get("vulns", [])
        require(isinstance(vulns, list), "OSV records")
        for row in vulns:
            key = row["id"]
            require(isinstance(key, str) and key and key not in rows, "duplicate/invalid OSV id")
            aliases = row.get("aliases", [])
            require(isinstance(aliases, list) and all(isinstance(x, str) for x in aliases), "OSV aliases")
            rows[key] = dict(id=key, aliases=aliases, withdrawn=row.get("withdrawn"), modified=row.get("modified"))
        token = page.get("next_page_token")
        if not token:
            return rows
        require(isinstance(token, str) and token not in tokens, "repeated OSV page token")
        tokens.add(token)
    raise ValueError("OSV pagination limit")

def nvd_pages(get):
    start = 0
    total = None
    rows = {}
    for i in range(MAX_PAGES):
        params = urllib.parse.urlencode({"cpeName": CPE, "isVulnerable": "", "noRejected": "",
                                        "startIndex": start, "resultsPerPage": 200})
        page = get(NVD + "?" + params, None, f"nvd-{i:02}")
        count, index, reported = (page[k] for k in ("resultsPerPage", "startIndex", "totalResults"))
        require(type(count) is int and type(index) is int and type(reported) is int
                and index == start and reported >= 0 and count >= 0, "NVD page counters")
        if total is None:
            total = reported
        require(total == reported, "NVD total changed during retrieval")
        entries = page["vulnerabilities"]
        require(isinstance(entries, list) and len(entries) == count and start + count <= total, "NVD page length")
        for item in entries:
            row = item["cve"]
            key = row["id"]
            require(CVE.fullmatch(key) and key not in rows, "duplicate/invalid CVE")
            rows[key] = dict(id=key, status=row.get("vulnStatus"), modified=row.get("lastModified"))
        start += count
        if start == total:
            require(len(rows) == total, "incomplete NVD inventory")
            return rows
        require(count > 0, "NVD pagination stalled")
    raise ValueError("NVD pagination limit")

def summarize(osv, nvd, reviewed):
    ids = set(nvd)
    other = []
    for key, row in osv.items():
        aliases = {x for x in [key, *row["aliases"]] if CVE.fullmatch(x)}
        ids.update(aliases)
        if not aliases:
            other.append(key)
    return dict(security_admission="OPEN", cve_candidates=sorted(ids),
                already_selected_review=sorted(ids & reviewed),
                untriaged_cve_candidates=sorted(ids - reviewed),
                non_cve_osv_candidates=sorted(other),
                limits="Feed matches are discovery leads, not confirmed vulnerabilities, completeness, exploitability, or security clearance. Empty results do not establish safety. Stock and libmpv FFmpeg excluded.")

def self_test():
    calls = []
    def good_osv(url, body, name):
        calls.append(body.copy())
        return {"vulns":[{"id":"OSV-A","aliases":["CVE-2026-12345"]}], "next_page_token":"next"} if len(calls)==1 else {"vulns":[{"id":"OSV-B"}]}
    osv = osv_pages(good_osv)
    require(calls[1]["page_token"] == "next" and len(osv)==2, "OSV pagination")
    def good_nvd(url, body, name):
        i = int(urllib.parse.parse_qs(urllib.parse.urlsplit(url).query)["startIndex"][0])
        return {"resultsPerPage":1,"startIndex":i,"totalResults":2,"vulnerabilities":[{"cve":{"id":f"CVE-2026-{12345+i}"}}]}
    nvd = nvd_pages(good_nvd)
    s = summarize(osv, nvd, {"CVE-2026-12345"})
    require(s["untriaged_cve_candidates"] == ["CVE-2026-12346"] and s["non_cve_osv_candidates"]==["OSV-B"] and s["security_admission"]=="OPEN", "alias union")
    checks = [
        lambda: osv_pages(lambda *_: {"next_page_token":"repeat"}),
        lambda: osv_pages(lambda *_: {"vulns":[{"id":"X"},{"id":"X"}]}),
        lambda: osv_pages(lambda *_: {"error":"unavailable"}),
        lambda: nvd_pages(lambda *_: {"resultsPerPage":0,"startIndex":0,"totalResults":1,"vulnerabilities":[]}),
        lambda: nvd_pages(lambda *_: {"resultsPerPage":1,"startIndex":2,"totalResults":1,"vulnerabilities":[]}),
        lambda: nvd_pages(lambda *_: {"resultsPerPage":2,"startIndex":0,"totalResults":2,"vulnerabilities":[{"cve":{"id":"CVE-2026-12345"}}]*2}),
    ]
    for check in checks:
        try:
            check()
        except ValueError:
            continue
        raise RuntimeError("invalid feed response accepted")
    require(summarize({}, {}, set())["security_admission"]=="OPEN", "empty inventory falsely closed")
    print("PASS pagination, alias union, empty-result OPEN and six negative checks")

def main(out):
    out.mkdir(parents=True, exist_ok=True)
    manifest = []
    def get(url, body, name):
        raw, page = fetch(url, body)
        path = out / (name + ".json")
        path.write_bytes(raw)
        manifest.append(dict(file=path.name, sha256=hashlib.sha256(raw).hexdigest(), bytes=len(raw)))
        # NVD anonymous rate limit; stay below five requests per rolling 30 seconds.
        if name.startswith("nvd-"):
            time.sleep(7)
        return page
    reviewed = json.loads((ROOT/"docs/project/evidence/truehd-ffmpeg617-advisory-review.json").read_text())
    require(reviewed["candidate"] == COMMIT and reviewed["security_admission"] == "OPEN", "candidate identity")
    known = {r["id"] for r in reviewed["rows"]}
    results, errors = {}, {}
    for name, query in (("osv", osv_pages), ("nvd", nvd_pages)):
        try:
            results[name] = query(get)
        except Exception as e:
            errors[name] = f"{type(e).__name__}: {e}"
    s = summarize(results.get("osv", {}), results.get("nvd", {}), known)
    s.update(candidate=COMMIT, cpe=CPE, retrieved_utc=datetime.datetime.now(datetime.timezone.utc).isoformat(),
             feeds={name:{"status":"COMPLETE","records":len(rows)} for name,rows in results.items()},
             errors=errors, pages=manifest, complete=not errors)
    for name in errors:
        s["feeds"][name] = {"status":"FAILED_OR_INCOMPLETE"}
    (out/"discovery.json").write_text(json.dumps(s, indent=2)+"\n")
    print(json.dumps({k:v for k,v in s.items() if k!="pages"}, indent=2))
    require(not errors, "one or more feed queries incomplete; review evidence")

if __name__ == "__main__":
    self_test()
    if len(sys.argv)>1:
        main(Path(sys.argv[1]))
