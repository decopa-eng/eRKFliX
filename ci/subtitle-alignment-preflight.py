"""Independent host preflight for exact known-offset UI fixture.
Diagnostic only: same documented scoring gates, no Android acceptance."""
import hashlib
import json
import pathlib
import re
import subprocess
import sys
import numpy as np
import onnxruntime as ort

root=pathlib.Path(sys.argv[1])
model=pathlib.Path(sys.argv[2])
assert hashlib.sha256(model.read_bytes()).hexdigest()=="59892301a48e373121ff29ef512598b4e5ff7ebba1a461e05d490fb3c21b354b"
opts=ort.SessionOptions()
opts.intra_op_num_threads=1
opts.inter_op_num_threads=1
session=ort.InferenceSession(str(model),sess_options=opts,providers=["CPUExecutionProvider"])
def timestamp(text):
    h,m,s,ms=map(int,re.split("[:,]",text))
    return ((h*60+m)*60+s)*1000+ms
cues=[(timestamp(a),timestamp(b)) for a,b in re.findall(r"^(\d{2}:\d{2}:\d{2},\d{3}) --> (\d{2}:\d{2}:\d{2},\d{3})$", (root/"erkvision-known-offset.srt").read_text(),re.M)]
assert len(cues)==6

def inspect(file,start):
    raw=subprocess.check_output(["ffmpeg","-nostdin","-v","error","-i",str(file),"-map","0:a:0","-ss",str(start/1000),"-t","40","-ac","1","-ar","16000","-f","s16le","-"])
    signal=np.frombuffer(raw,dtype="<i2").astype(np.float32)/32768
    assert len(signal)==640000, len(signal)
    state=np.zeros((2,1,128),np.float32)
    context=np.zeros((1,64),np.float32)
    scores=[]
    for i in range(0,len(signal),512):
        frame=signal[i:i+512]
        block=np.concatenate((context,frame.reshape(1,512)),axis=1)
        score,state=session.run(None,{"input":block,"state":state,"sr":np.array(16000,dtype=np.int64)})
        assert state.shape==(2,1,128) and np.isfinite(state).all()
        value=float(score.item())
        assert 0<=value<=1
        scores.append(value)
        context=block[:,-64:].copy()
    speech=[]
    first=None
    for i,score in enumerate(scores+[0.0]):
        if score>=0.5:
            if first is None:first=i
        elif first is not None:
            if i-first>=5:speech.append((first*32,i*32))
            first=None
    relative=[(a-start,b-start) for a,b in cues if start<=a<b<=start+40000]
    centers=np.arange(400)*100+50
    def raster(intervals):
        return np.array([any(a<=x<b for a,b in intervals) for x in centers],dtype=bool)
    a,b=raster(relative),raster(speech)
    na,nb=int(a.sum()),int(b.sum())
    def runs(mask):return int(np.count_nonzero(mask & ~np.r_[False,mask[:-1]]))
    values=[]
    for shift in range(-50,51):
        i=np.arange(max(0,-shift),min(400,400-shift))
        values.append(float(2*np.count_nonzero(a[i]&b[i+shift])/(na+nb)) if na+nb else 0.0)
    best=int(np.argmax(values))
    peak=values[best]
    rival=max(v for n,v in enumerate(values) if abs(n-best)>=5)
    margin=peak-rival
    eligible=30<=na<=300 and 30<=nb<=300 and runs(a)>=3 and runs(b)>=3 and peak>=0.62 and margin>=0.08 and 0<best<100
    return {"input":file.name,"window_start_ms":start,"subtitle_bins":na,"speech_bins":nb,"subtitle_runs":runs(a),"speech_runs":runs(b),"delay_ms":(best-50)*100,"overlap":peak,"margin":margin,"eligible":eligible}

results=[inspect(root/name,start) for name in ("speech.wav","erkvision-known-offset.mp4") for start in (0,10000)]
report={"model_sha256":hashlib.sha256(model.read_bytes()).hexdigest(),"results":results,"limits":"Independent Python host scoring of synthetic fixture; not actual Android or UI acceptance."}
(root/"host-alignment-report.json").write_text(json.dumps(report,indent=2)+"\n")
print(json.dumps(report,indent=2))
# Gate the actual intended origin window, do not require a proposal from an
# arbitrary later/clipped window. A rejected fixture is actionable evidence.
origin=next(r for r in results if r["input"].endswith(".mp4") and r["window_start_ms"]==0)
assert origin["eligible"] and 1100<=origin["delay_ms"]<=1900,origin
print("PASS independent encoded origin fixture known-offset confidence")
