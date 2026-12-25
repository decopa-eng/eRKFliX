"""Disposable Jellyfin server protocol probe; no product or physical audio claims."""
import array
import json
import math
import os
from pathlib import Path
import subprocess
import sys
import time
from urllib.parse import urlencode, urljoin, urlsplit, parse_qs

assert os.environ.get("CI") == "true"
sys.path.insert(0, str(Path("fixture").resolve()))
import jf

assert jf.URL == "http://localhost:8096"
assert Path(jf.ROOT).resolve().is_relative_to(Path(os.environ["RUNNER_TEMP"]).resolve())
evidence = Path("evidence")
evidence.mkdir(exist_ok=True)

def call(method, path, body=None):
    # Never expose request/response bodies, headers or URLs with access tokens.
    try:
        return jf.request(method, path, body)
    except Exception as exc:
        raise RuntimeError(f"{method} {path.split('?')[0]} failed: {type(exc).__name__}, status={getattr(exc,'code',None)}") from None

login = call("POST", "/Users/AuthenticateByName", {"Username": jf.CREDS["JF_TESTER_USER"], "Pw": jf.CREDS["JF_TESTER_PASS"]})
jf.token = login["AccessToken"]
uid = login["User"]["Id"]
server = call("GET", "/System/Info/Public")
assert server["ProductName"] == "Jellyfin Server" and server["StartupWizardCompleted"]
for attempt in range(60):
    items = call("GET", "/Items?" + urlencode({"userId":uid,"Recursive":"true","IncludeItemTypes":"Movie","Fields":"MediaSources"}))["Items"]
    # Metadata providers are disabled; Jellyfin keeps the generated folder's year suffix.
    (evidence/"fixture-discovery.json").write_text(json.dumps([{"name":i["Name"],"sources":len(i.get("MediaSources") or [])} for i in items],indent=2)+"\n")
    matches = [i for i in items if i["Name"] in ("Tracks Movie", "Tracks Movie (2022)")]
    if len(matches)==1 and len(matches[0].get("MediaSources") or [])==1:
        break
    time.sleep(2)
else:
    raise AssertionError("Synthetic Tracks Movie missing")
item = matches[0]
source = item["MediaSources"][0]
tracks = [s for s in source["MediaStreams"] if s["Type"]=="Audio" and not s.get("IsExternal",False)]
assert len(tracks)==2 and len({s["Index"] for s in tracks})==2
english = next(s for s in tracks if s.get("Language")=="eng")
dutch = next(s for s in tracks if s.get("Language") in ("dut","nld"))
assert english["Codec"]=="aac" and dutch["Codec"]=="ac3" and dutch["Channels"]==6

# Deliberately narrow fixture profile to force an HLS transcode. Not the full app profile.
profile = {
    "Name":"eRKVISION synthetic audio oracle",
    "MaxStreamingBitrate":1000000,
    "DirectPlayProfiles":[],
    "TranscodingProfiles":[{"Type":"Video","Container":"ts","Protocol":"hls","VideoCodec":"h264","AudioCodec":"aac","Context":"Streaming","MaxAudioChannels":"2"}],
    "CodecProfiles":[], "ContainerProfiles":[], "SubtitleProfiles":[]
}
rows=[]
def save():
    (evidence/"transcode-contract.json").write_text(json.dumps({"server_version":server["Version"],"source_tracks":[{"index":s["Index"],"codec":s["Codec"],"channels":s["Channels"],"language":s["Language"]} for s in tracks],"rows":rows,"limits":"host API and host FFmpeg on isolated synthetic HLS; narrow forced profile, not exact Android production request, UI or AVR output"},indent=2)+"\n")
def power(samples, hz):
    # Normalized quadrature correlation, sufficient to distinguish the known tones.
    a=b=0.0
    for i,v in enumerate(samples):
        theta=2*math.pi*hz*i/16000
        a+=v*math.cos(theta)
        b+=v*math.sin(theta)
    return (a*a+b*b)/(len(samples)**2)
try:
    for track, frequency in ((english,440),(dutch,880)):
        index=track["Index"]
        response=call("POST",f"/Items/{item['Id']}/PlaybackInfo",{
            "UserId":uid,"MediaSourceId":source["Id"],"AudioStreamIndex":index,
            "SubtitleStreamIndex":-1,"MaxStreamingBitrate":1000000,"DeviceProfile":profile,
            "EnableDirectPlay":False,"EnableDirectStream":False,"EnableTranscoding":True,
            "AllowVideoStreamCopy":False,"AllowAudioStreamCopy":False,"AutoOpenLiveStream":True
        })
        candidates=[s for s in response.get("MediaSources",[]) if s.get("Id")==source["Id"]]
        row={"requested_index":index,"expected_hz":frequency,"matching_sources":len(candidates)}
        rows.append(row); save()
        assert len(candidates)==1, "Ambiguous matching source"
        chosen=candidates[0]
        url=chosen.get("TranscodingUrl")
        assert isinstance(url,str) and url, "No HLS transcode URL"
        absolute=urljoin(jf.URL+"/",url)
        parsed=urlsplit(absolute)
        assert parsed.scheme=="http" and parsed.hostname in ("localhost","127.0.0.1") and parsed.port==8096 and not parsed.username and not parsed.password
        query=parse_qs(parsed.query)
        audio_indices=[v for k,values in query.items() if k.lower()=="audiostreamindex" for v in values]
        requested_rows=[s for s in chosen.get("MediaStreams",[]) if s.get("Type")=="Audio" and not s.get("IsExternal",False) and s.get("Index")==index]
        row.update({"response_default_index":chosen.get("DefaultAudioStreamIndex"),"url_audio_indices":audio_indices,"requested_embedded_rows":len(requested_rows),"session_present":bool(response.get("PlaySessionId"))})
        save()
        # Output is raw PCM only. Never log FFmpeg stderr or the authenticated URL.
        result=subprocess.run(["ffmpeg","-nostdin","-v","error","-headers",f"X-Emby-Token: {jf.token}\r\n","-i",absolute,"-map","0:a:0","-vn","-t","3","-ac","1","-ar","16000","-f","s16le","-"],capture_output=True,timeout=90)
        assert result.returncode==0, f"HLS PCM decode failed (exit {result.returncode})"
        samples=array.array("h",result.stdout)
        if sys.byteorder!="little": samples.byteswap()
        assert len(samples)>=32000
        samples=samples[8000:]
        p440,p880=power(samples,440),power(samples,880)
        expected,other=(p440,p880) if frequency==440 else (p880,p440)
        row.update({"pcm_samples":len(samples),"power_440":round(p440,2),"power_880":round(p880,2),"observed_hz":440 if p440>p880 else 880,"tone_pass":expected>10000 and expected>10*other,"current_guard_accepts":chosen.get("DefaultAudioStreamIndex")==index and len(requested_rows)==1})
        save()
        assert row["tone_pass"], "HLS payload did not contain requested tone"
        print(f"PASS actual HLS requested index={index} observed_hz={row['observed_hz']} server_default={row['response_default_index']} current_guard_accepts={row['current_guard_accepts']}")
finally:
    save()
assert len(rows)==2 and all(r.get("tone_pass") for r in rows)
assert all(r["current_guard_accepts"] for r in rows), "Actual server metadata differs from current application admission guard"
print("PASS real Jellyfin HLS requested audio and current response guard for both tracks")
