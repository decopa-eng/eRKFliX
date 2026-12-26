#!/usr/bin/env python3
"""Generate only synthetic, bounded audio packets; no external media or downloads."""
import hashlib,json,subprocess,sys
from pathlib import Path
from fractions import Fraction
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
cases=[("ac3-stereo","ac3","ac3",2,192,1536),("ac3-surround","ac3","ac3",6,448,1536),("eac3-stereo","eac3","eac3",2,192,1536),("eac3-surround","eac3","eac3",6,448,1536),("mp3-stereo","libmp3lame","mp3",2,192,1152),("aac-stereo","aac","aac",2,192,1024),("flac-stereo","flac","flac",2,0,1024),("dts-stereo","dca","dts",2,768,512),("alac-stereo","alac","alac",2,0,4096),("mlp-stereo","mlp","mlp",2,0,40),("truehd-stereo","truehd","truehd",2,0,40)]
rows=[]
for name,encoder,codec,channels,kbps,samples in cases:
    path=out/(name+(".m4a" if codec=="alac" else "."+codec))
    cmd=["ffmpeg","-nostdin","-v","error","-f","lavfi","-i","sine=frequency=997:sample_rate=48000:duration="+("0.7" if codec=="alac" else "0.5"),"-ac",str(channels),"-c:a",encoder]
    if kbps: cmd+=["-b:a",f"{kbps}k"]
    if codec=="flac": cmd+=["-frame_size",str(samples)]
    if codec in ("dts","mlp","truehd"): cmd+=["-strict","-2"]
    if codec=="mp3": cmd+=["-write_xing","0","-id3v2_version","0"]
    run(cmd+["-f",{"aac":"adts","alac":"ipod"}.get(codec,codec),str(path)])
    # Raw TrueHD/MLP may not autodetect on a short synthetic stream.
    probe=["ffprobe","-v","error"]+(["-f",codec] if codec in ("mlp","truehd") else [])
    info=json.loads(run(probe+["-select_streams","a:0","-show_streams","-show_packets","-of","json",str(path)]))
    stream=info["streams"][0]
    assert (stream["codec_name"],int(stream["sample_rate"]),int(stream["channels"]))==(codec,48000,channels),stream
    extra=None
    if codec=="alac":
        meta=json.loads(run(probe+["-select_streams","a:0","-show_streams","-show_data","-of","json",str(path)]))["streams"][0]
        # ffprobe hex dump: offset, hex words, two spaces, printable ASCII.
        data=bytes.fromhex("".join(line.split(":",1)[1].strip().split("  ",1)[0] for line in meta["extradata"].splitlines() if line.strip()))
        assert len(data)==int(meta["extradata_size"])==36 and data[:12]==bytes.fromhex("00000024616c616300000000")
        assert int.from_bytes(data[12:16],"big")==samples and data[21]==channels and int.from_bytes(data[-4:],"big")==48000
        (out/(name+"-extra.bin")).write_bytes(data)
        extra=dict(bytes=len(data),sha256=sha(data))
    raw=path.read_bytes()
    packets=info["packets"][:6]
    assert len(packets)==6
    prior_end=-1
    entries=[]
    for i,pkt in enumerate(packets):
        pos,size=int(pkt["pos"]),int(pkt["size"])
        assert int(pkt["duration"])*Fraction(stream["time_base"])*48000==samples, (name,i,pkt)
        assert pos>=0 and 8<=size<=4096 and pos>=prior_end and pos+size<=len(raw)
        data=raw[pos:pos+size]; prior_end=pos+size
        (out/f"{name}-{i}.bin").write_bytes(data)
        entries.append(dict(index=i,offset=pos,bytes=size,sha256=sha(data),samples=samples))
    rows.append(dict(name=name,codec=codec,channels=channels,sample_rate=48000,samples_per_frame=samples,source_sha256=sha(raw),extradata=extra,packets=entries))
(evidence/"compressed-fixtures.json").write_text(json.dumps(rows,indent=2)+"\n")
(evidence/"fixture-toolchain.txt").write_bytes(run(["ffmpeg","-version"])+run(["ffprobe","-version"]))
print("PASS eleven generated codec configurations and 66 bounded packets")
