"""Research only: evaluate pinned Silero ONNX on generated speech and non-speech.

No personal media, microphone, network inference, or product dependencies.
Synthetic cases are smoke evidence, not film-dialogue accuracy.
"""
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import time
import wave

import numpy as np
import onnxruntime as ort

MODEL_BLOB = "5c410bd6007678b51ae10154497ee4ad553864c2"
RATE = 16000
FRAME = 512
CONTEXT = 64


def speech(work, lang, text):
    source = work / (lang + ".wav")
    converted = work / (lang + "-16k.wav")
    subprocess.run(["espeak-ng", "-v", lang, "-s", "155", "-w", str(source), text], check=True)
    subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", "-i", str(source),
                    "-ar", str(RATE), "-ac", "1", "-c:a", "pcm_s16le", str(converted)], check=True)
    with wave.open(str(converted)) as f:
        assert (f.getframerate(), f.getnchannels(), f.getsampwidth()) == (RATE, 1, 2)
        signal = np.frombuffer(f.readframes(f.getnframes()), dtype="<i2").astype(np.float32) / 32768
    assert RATE <= len(signal) <= 20 * RATE
    return signal


def main():
    model, work = Path(sys.argv[1]), Path(sys.argv[2])
    work.mkdir(parents=True, exist_ok=True)
    raw = model.read_bytes()
    assert len(raw) == 1250932
    assert hashlib.sha1(b"blob " + str(len(raw)).encode() + b"\0" + raw).hexdigest() == MODEL_BLOB
    options = ort.SessionOptions()
    options.intra_op_num_threads = 1
    options.inter_op_num_threads = 1
    session = ort.InferenceSession(str(model), sess_options=options, providers=["CPUExecutionProvider"])
    assert {x.name for x in session.get_inputs()} == {"input", "state", "sr"}
    assert len(session.get_outputs()) == 2

    def measure(signal):
        # Independent clip -> independent state. Only complete frames are evaluated.
        state = np.zeros((2, 1, 128), dtype=np.float32)
        context = np.zeros((1, CONTEXT), dtype=np.float32)
        values = []
        start = time.perf_counter()
        for i in range(0, len(signal) - FRAME + 1, FRAME):
            block = np.concatenate((context, signal[i:i + FRAME].reshape(1, FRAME)), axis=1)
            probability, state = session.run(None, {
                "input": block, "state": state, "sr": np.array(RATE, dtype=np.int64)
            })
            assert state.shape == (2, 1, 128) and np.isfinite(state).all()
            assert probability.size == 1
            p = float(probability.item())
            assert 0 <= p <= 1
            values.append(p)
            context = block[:, -CONTEXT:].copy()
        assert values
        return {
            "frames": len(values),
            "speech_fraction_at_0_5": float(np.mean(np.array(values) >= 0.5)),
            "mean_probability": float(np.mean(values)),
            "wall_seconds": time.perf_counter() - start,
        }

    en = speech(work, "en", "The lights are on. Please open the window. We will meet at the station tomorrow.")
    tr = speech(work, "tr", "Işıkları aç. Pencereyi kapat. Yarın istasyonda buluşacağız.")
    seconds = 5
    t = np.arange(RATE * seconds, dtype=np.float32) / RATE
    tone = 0.10 * np.sin(2 * np.pi * 440 * t)
    music = 0.035 * (np.sin(2 * np.pi * 220 * t) + np.sin(2 * np.pi * 277.18 * t) +
                     np.sin(2 * np.pi * 329.63 * t))
    mix_t = np.arange(len(en), dtype=np.float32) / RATE
    mixed = np.clip(en + 0.02 * np.sin(2 * np.pi * 330 * mix_t), -1, 1)
    results = {name: measure(signal.astype(np.float32)) for name, signal in (
        ("silence", np.zeros(RATE * seconds)), ("sine", tone), ("synthetic_chord", music),
        ("synthetic_en", en), ("synthetic_tr", tr), ("synthetic_en_mixed_tone", mixed))}
    report = {"model_sha256": hashlib.sha256(raw).hexdigest(), "model_bytes": len(raw),
              "onnxruntime": ort.__version__, "numpy": np.__version__, "results": results,
              "limits": "Generated speech only; no human/film/Android evidence."}
    (work / "vad-report.json").write_text(json.dumps(report, indent=2) + "\n")
    print(json.dumps(report, indent=2))
    for name in ("silence", "sine", "synthetic_chord"):
        assert results[name]["speech_fraction_at_0_5"] <= 0.15, name
    for name in ("synthetic_en", "synthetic_tr", "synthetic_en_mixed_tone"):
        assert results[name]["speech_fraction_at_0_5"] >= 0.25, name
    print("PASS preliminary synthetic VAD discrimination; not model admission")


if __name__ == "__main__":
    main()
