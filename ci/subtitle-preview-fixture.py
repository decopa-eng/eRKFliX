"""Independent synthetic known-offset fixture. No film or personal data."""
import array
import math
import pathlib
import subprocess
import sys
import wave

root = pathlib.Path(sys.argv[1])
root.mkdir(parents=True, exist_ok=True)
rate = 16000
total = 50
shift = 1500
sentences = [
    (4000, "Please close the door."),
    (9200, "The train leaves in a few minutes."),
    (15100, "I will come back tomorrow morning."),
    (21300, "Where did you put the keys?"),
    (28400, "We have enough time to finish the work."),
    (34700, "Wait here for me."),
]
signal = array.array("h", [0]) * (total * rate)
cues = []
def stamp(ms):
    return f"{ms//3600000:02}:{ms//60000%60:02}:{ms//1000%60:02},{ms%1000:03}"
for i, (start, text) in enumerate(sentences, 1):
    wav = root / f"phrase-{i}.wav"
    raw = root / f"phrase-{i}.pcm"
    subprocess.run(["espeak-ng","-v","en","-s","150","-w",str(wav),text],check=True)
    subprocess.run(["ffmpeg","-nostdin","-v","error","-y","-i",str(wav),"-ar","16000","-ac","1","-f","s16le",str(raw)],check=True)
    data = array.array("h")
    data.frombytes(raw.read_bytes())
    # Independent energy-based boundary trim of generated utterance, not VAD.
    # The sample placement, not detector output, determines the known offset.
    active = [j for j in range(0,len(data)-159,160)
              if math.sqrt(sum(x*x for x in data[j:j+160])/160) > 150]
    assert active
    left, right = max(0,active[0]-320), min(len(data),active[-1]+480)
    data = data[left:right]
    at = start*16
    assert len(data) >= 8000 and at+len(data)<40*rate
    assert not any(signal[at:at+len(data)])
    signal[at:at+len(data)] = data
    end = start + len(data)//16
    cues.append(f"{i}\n{stamp(start-shift)} --> {stamp(end-shift)}\n{text}\n")
with wave.open(str(root/"speech.wav"),"wb") as f:
    f.setnchannels(1); f.setsampwidth(2); f.setframerate(rate); f.writeframes(signal.tobytes())
(root/"erkvision-known-offset.srt").write_text("\n".join(cues),encoding="utf-8")
subprocess.run(["ffmpeg","-nostdin","-v","error","-y","-f","lavfi","-i","testsrc2=size=640x360:rate=24",
                "-i",str(root/"speech.wav"),"-map","0:v:0","-map","1:a:0","-t",str(total),
                "-c:v","libx264","-preset","veryfast","-pix_fmt","yuv420p","-c:a","aac","-ar","16000",
                "-ac","1","-metadata:s:a:0","language=eng","-movflags","+faststart",
                str(root/"erkvision-known-offset.mp4")],check=True)
print("Independent fixture: 6 generated utterances, +1500 ms target correction, 50s video")
