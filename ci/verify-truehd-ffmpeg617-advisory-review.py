#!/usr/bin/env python3
"""Verify selected advisory dispositions against exact source and actual configure evidence."""
import copy
import hashlib
import importlib.util
import json
import re
import sys
from pathlib import Path

root=Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location("scope",root/"ci/verify-truehd-ffmpeg617-configure-scope.py")
scope=importlib.util.module_from_spec(spec)
spec.loader.exec_module(scope)
expected={"CVE-2025-71475":"VERSION_RANGE_EXCLUDES_CANDIDATE","CVE-2026-66039":"COMPONENT_DISABLED_IN_CONFIGURE","CVE-2026-64835":"COMPONENT_DISABLED_IN_CONFIGURE","CVE-2026-125171":"COMPONENT_DISABLED_IN_CONFIGURE","CVE-2026-125207":"COMPONENT_DISABLED_IN_CONFIGURE","CVE-2026-125072":"FIX_PRESENT_IN_PINNED_SOURCE","CVE-2026-154766":"COMPONENT_DISABLED_IN_CONFIGURE","CVE-2026-154743":"VERSION_RANGE_EXCLUDES_CANDIDATE","CVE-2026-125221":"COMPONENT_DISABLED_IN_CONFIGURE","CVE-2026-125225":"COMPONENT_DISABLED_IN_CONFIGURE","CVE-2026-125214":"COMPONENT_DISABLED_IN_CONFIGURE"}
blobs={"libavcodec/aacdec.c":"55ff3c2862d49fa84a3c02f609bc2bd0ff6e9531","libavcodec/aacdec_template.c":"3b17a23aac1c7043c43b547bab91aebf4c8d4ffe","libavcodec/mpegaudiodec_template.c":"d4ae765f2f4e173ffd128ca6b71c98b5d25f254e","libavcodec/mpegaudiodec_fixed.c":"b5b6822a19b4f2ac21f7918a1ea8c3eaa916a88c","libavcodec/Makefile":"477dcc016b19f5fe017147df6e950951f45c46ab","libavcodec/dcadec.c":"1fee49cf4df47b53d29131a43a0620a702752b95"}
def require(ok, msg):
    if not ok: raise ValueError(msg)
def blob(data):
    return hashlib.sha1(f"blob {len(data)}\0".encode()+data).hexdigest()
def section(block, key):
    lines=block.splitlines()
    start=lines.index(key)+1
    end=start
    while end<len(lines) and lines[end].strip(): end+=1
    return set(" ".join(lines[start:end]).split())
def verify(r, cfg, files):
    scope.verify(cfg)
    require(r["schema"]==1 and r["review_date"]=="2026-12-26" and r["candidate"]==cfg["ffmpeg"],"candidate identity")
    require(r["security_admission"]=="OPEN" and bool(r["remaining"]),"security gate must remain open")
    require(len(r["rows"])==len(expected) and {x["id"]:x["status"] for x in r["rows"]}==expected,"advisory disposition mismatch")
    require(r["source_blobs"]==blobs and set(files)==set(blobs),"source identity inventory")
    for path,data in files.items(): require(blob(data)==blobs[path],"source blob mismatch "+path)
    make=files["libavcodec/Makefile"].decode()
    for flag,obj in [("MP3_DECODER","mpegaudiodec_fixed.o"),("DCA_ENCODER","dcaenc.o"),("FLAC_PARSER","flac_parser.o"),("AAC_ADTSTOASC_BSF","aac_adtstoasc_bsf.o"),("PCM_BLURAY_DECODER","pcm-bluray.o"),("MACE3_DECODER","mace.o"),("MACE6_DECODER","mace.o"),("ADPCM_ADX_DECODER","adxdec.o"),("MPC7_DECODER","mpc7.o"),("INTERPLAY_ACM_DECODER","interplayacm.o"),("AAC_DECODER","aacdec.o")]:
        require(re.search(r"(?m)^OBJS-\$\(CONFIG_"+flag+r"\)\s+\+=\s+"+re.escape(obj)+r"\b",make) is not None,"component mapping "+flag)
    template=files["libavcodec/mpegaudiodec_template.c"].decode()
    start=template.index("static int mp_decode_frame(")
    require(re.search(r"ret = init_get_bits8\(&s->gb, buf \+ HEADER_SIZE, buf_size - HEADER_SIZE\);\s+if \(ret < 0\)\s+return ret;",template[start:start+600]) is not None,"MPEG fix absent")
    for path in ("libavcodec/aacdec.c","libavcodec/aacdec_template.c"):
        require(re.search(r"(?i)\busac\b",files[path].decode()) is None,"unexpected USAC identifier "+path)
    for block in cfg["blocks"]:
        dec=section(block,"Enabled decoders:")
        require({"mp3","flac","aac","dca"}<=dec and not {"mp3adu","mp3adufloat","pcm_bluray","mace3","mace6","adpcm_adx","mpc7","interplay_acm"} & dec,"decoder scope")
        require(not section(block,"Enabled encoders:") and not section(block,"Enabled bsfs:") and not {"flac","adx"} & section(block,"Enabled parsers:"),"excluded component scope")
    require("CHANNEL_ORDER_CODED" in files["libavcodec/dcadec.c"].decode(),"DCA source identity")
r=json.loads((root/"docs/project/evidence/truehd-ffmpeg617-advisory-review.json").read_text())
cfg=json.loads((root/r["scope_record"]).read_text())
files={path:(Path(sys.argv[1])/path).read_bytes() for path in blobs}
verify(r,cfg,files)
for i,change in enumerate([lambda x:x.update(security_admission="PASS"),lambda x:x["rows"].pop(),lambda x:x["rows"][0].update(status="COMPONENT_DISABLED_IN_CONFIGURE"),lambda x:x.update(candidate="0"*40),lambda x:x.update(remaining=[]),lambda x:x["rows"][-1].update(status="FIX_PRESENT_IN_PINNED_SOURCE"),lambda x:x["source_blobs"].pop("libavcodec/aacdec.c")]):
    bad=copy.deepcopy(r);change(bad)
    try: verify(bad,cfg,files)
    except ValueError: continue
    raise RuntimeError("mutation accepted "+str(i))
bad=files.copy();bad["libavcodec/mpegaudiodec_template.c"]+=b"\n"
try: verify(r,cfg,bad)
except ValueError: pass
else: raise RuntimeError("modified source accepted")
print("PASS eleven selected advisory dispositions, exact source scope and eight negative checks; security admission OPEN")
