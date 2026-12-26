#!/usr/bin/env python3
"""Generate only synthetic, bounded audio packets; no external media or downloads."""
import hashlib,json,subprocess,sys
from pathlib import Path
out,evidence=map(Path,sys.argv[1:])
out.mkdir(parents=True,exist_ok=True)
evidence.mkdir(parents=True,exist_ok=True)
def run(args):
    result=subprocess.run(args,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
    if result.returncode:
        sys.stderr.write(result.stderr.decode(errors="replace"))
        raise subprocess.CalledProcessError(result.returncode,args)
    return result.stdout
def sha(b): return hashlib.sha256(b).hexdigest()
cases=[("ac3-stereo","ac3","ac3",2,192,1536),("ac3-surround","ac3","ac3",6,448,1536),("eac3-stereo","eac3","eac3",2,192,1536),("eac3-surround","eac3","eac3",6,448,1536),("mp3-stereo","libmp3lame","mp3",2,192,1152)]
rows=[]
for name,encoder,codec,channels,kbps,samples in cases:
    path=out/(name+"."+codec)
    cmd=["ffmpeg","-nostdin","-v","error","-f","lavfi","-i","sine=frequency=997:sample_rate=48000:duration=0.5","-ac",str(channels),"-c:a",encoder,"-b:a",f"{kbps}k"]
    if codec=="mp3": cmd+=["-write_xing","0","-id3v2_version","0"]
    run(cmd+["-f",codec,str(path)])
    info=json.loads(run(["ffprobe","-v","error","-select_streams","a:0","-show_streams","-show_packets","-of","json",str(path)]))
    stream=info["streams"][0]
    assert (stream["codec_name"],int(stream["sample_rate"]),int(stream["channels"]))==(codec,48000,channels),stream
    raw=path.read_bytes()
    packets=info["packets"][:6]
    assert len(packets)==6
    prior_end=-1
    entries=[]
    for i,pkt in enumerate(packets):
        pos,size=int(pkt["pos"]),int(pkt["size"])
        assert pos>=0 and 8<=size<=4096 and pos>=prior_end and pos+size<=len(raw)
        data=raw[pos:pos+size]; prior_end=pos+size
        (out/f"{name}-{i}.bin").write_bytes(data)
        entries.append(dict(index=i,offset=pos,bytes=size,sha256=sha(data)))
    rows.append(dict(name=name,codec=codec,channels=channels,sample_rate=48000,samples_per_frame=samples,source_sha256=sha(raw),packets=entries))
(evidence/"compressed-fixtures.json").write_text(json.dumps(rows,indent=2)+"\n")
(evidence/"fixture-toolchain.txt").write_bytes(run(["ffmpeg","-version"])+run(["ffprobe","-version"]))
print("PASS five generated codec configurations and 30 bounded packets")
