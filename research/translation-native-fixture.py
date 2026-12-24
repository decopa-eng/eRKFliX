"""Host-only feasibility probe: exact OPUS Tiny EN->TR model, synthetic dialogue.

No real media or external inference. This validates execution and measures resources,
not translation accuracy or Android compatibility.
"""
import hashlib
import json
import resource
import sys
import time
from pathlib import Path
import numpy as np
import sentencepiece as spm
from ai_edge_litert.interpreter import Interpreter

CASES = (
    "Please close the door.",
    "We will meet at the station tomorrow.",
    "I have not seen him since Monday.",
    "Do not turn off the light!",
    "She bought three tickets for the children.",
    "Where are you going?",
    "Wait here. I will come back.",
    "The water is cold.",
)

def main():
    root, report = map(Path, sys.argv[1:3])
    files = ("model.tflite", "source.spm", "target.spm", "vocab.json", "config.json")
    hashes = {f: hashlib.sha256((root / f).read_bytes()).hexdigest() for f in files}
    cfg = json.loads((root / "config.json").read_text())
    vocab = json.loads((root / "vocab.json").read_text())
    reverse = {v: k for k, v in vocab.items()}
    assert len(reverse) == len(vocab)
    source = spm.SentencePieceProcessor(model_file=str(root / "source.spm"))
    target = spm.SentencePieceProcessor(model_file=str(root / "target.spm"))
    eos, pad, bos = (cfg[k] for k in ("eos_token_id", "pad_token_id", "decoder_start_token_id"))
    unk = vocab["<unk>"]
    load_start = time.perf_counter()
    engine = Interpreter(model_path=str(root / "model.tflite"), num_threads=1)
    signatures = engine.get_signature_list()
    assert {"encode", "prefill", "decode"} <= signatures.keys()
    encode, prefill, decode = (engine.get_signature_runner(k) for k in ("encode", "prefill", "decode"))
    ed, pd, dd = (runner.get_input_details() for runner in (encode, prefill, decode))
    size = int(ed["input_ids"]["shape"][-1])
    assert 1 <= size <= 1024
    caches = [k for k in pd if "kv_cache" in k]
    assert caches and set(caches) <= dd.keys()
    assert sum(int(np.prod(pd[k]["shape"])) * np.dtype(pd[k]["dtype"]).itemsize for k in caches) <= 128 * 1024 * 1024
    load_seconds = time.perf_counter() - load_start

    def tensor(details, key, value):
        spec = details[key]
        return np.asarray(value, dtype=spec["dtype"]).reshape(spec["shape"])

    def translate(text):
        ids = [vocab.get(p, unk) for p in source.encode(text, out_type=str)] + [eos]
        assert 0 < len(ids) <= min(size, 128)
        assert unk not in ids
        inputs = ids + [0] * (size - len(ids))
        mask = np.full(size, -1e9, dtype=np.float32)
        mask[:len(ids)] = 0
        start = time.perf_counter()
        enc = encode(input_ids=tensor(ed, "input_ids", inputs),
                     input_pos=tensor(ed, "input_pos", np.arange(size)),
                     pad_mask=tensor(ed, "pad_mask", mask))
        hidden = enc["output_0"]
        assert np.isfinite(hidden).all()
        state = {k: np.zeros(pd[k]["shape"], dtype=pd[k]["dtype"]) for k in caches}
        token, out, terminated = bos, [], False
        for step in range(64):
            details = pd if step == 0 else dd
            runner = prefill if step == 0 else decode
            result = runner(
                decoder_input_ids=tensor(details, "decoder_input_ids", [token]),
                decoder_input_pos=tensor(details, "decoder_input_pos", [step]),
                encoder_hidden_states=tensor(details, "encoder_hidden_states", hidden),
                pad_mask=tensor(details, "pad_mask", mask), **state)
            logits = result["logits"].reshape(-1)
            assert np.isfinite(logits).all() and len(logits) >= len(vocab)
            token = int(np.argmax(logits))
            state = {k: result[k] for k in caches}
            if token == eos:
                terminated = True
                break
            assert token in reverse and token not in (pad, unk)
            out.append(reverse[token])
        assert terminated and out, "missing EOS or empty translation"
        translation = target.decode(out).strip()
        assert translation and translation.casefold() != text.casefold() and len(translation) <= 512
        assert not any(c in translation for c in ("<unk>", "<pad>", "\x00"))
        return {"source": text, "translation": translation, "input_ids": ids, "output_ids": [vocab[p] for p in out] + [eos],
                "tokens": len(out), "seconds": time.perf_counter() - start}

    rows = [translate(case) for case in CASES]
    repeated = translate(CASES[0])
    assert repeated["translation"] == rows[0]["translation"], "state leaked across cues"
    result = {"revision": "daadff27d04f77a1f37b43ab4983ee50468ea7d7",
              "hashes": hashes, "model_bytes": (root / "model.tflite").stat().st_size,
              "load_seconds": load_seconds,
              "peak_process_rss_kib": resource.getrusage(resource.RUSAGE_SELF).ru_maxrss,
              "runtime": "LiteRT 2.5.0 host CPU one thread", "cases": rows,
              "limits": "Generated text only; execution and repeatability, not semantic quality or target Android performance."}
    report.write_text(json.dumps(result, indent=2, ensure_ascii=False) + "\n")
    print(json.dumps(result, indent=2, ensure_ascii=False))
    print("PASS bounded local translation execution, eight cues and repeated cue state isolation")

if __name__ == "__main__":
    main()
