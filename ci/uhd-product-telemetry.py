"""Bounded product-path UHD SDR playback and actual renderer telemetry.

Two synthetic 120s sources; require natural saved progress >=60s, normal close
and product-process release summaries. Not physical display or hardware proof.
"""
import argparse
import json
import os
import re
import hashlib
from pathlib import Path
import runpy
import subprocess
import time

assert os.environ.get("CI") == "true" and os.environ.get("ANDROID_SERIAL") == "emulator-5554"
phone = runpy.run_path(str(Path(__file__).with_name("phone-profile-smoke.py")), run_name="phone_helpers")
adb = phone["adb"]
root = Path(os.environ["RUNNER_TEMP"])
evidence = Path("evidence")
evidence.mkdir(exist_ok=True)
package = phone["PACKAGE"]

CASES = (
    ("uhd-avc8-sdr", "h264", "libx264", "yuv420p", 3840, 2160, False),
    ("uhd-hevc8-sdr", "hevc", "libx265", "yuv420p", 3840, 2160, False),
)

def command(args, timeout):
    return subprocess.run(args, check=True, timeout=timeout, capture_output=True, text=True)

def fixture(case, codec, encoder, pixel, width, height, pq):
    short = root / (case + "-segment.mp4")
    video = root / ("erkvision-" + case + ".mp4")
    transfer, space, primaries = ("smpte2084", "bt2020nc", "bt2020") if pq else ("bt709", "bt709", "bt709")
    encoder_args = ["-preset", "ultrafast", "-crf", "28"]
    if codec == "hevc":
        encoder_args += ["-x265-params", "pools=2:frame-threads=2:keyint=48:bframes=0:repeat-headers=1"]
    else:
        encoder_args += ["-g", "48", "-bf", "0"]
    command(["ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
             "-f", "lavfi", "-i", f"testsrc2=size={width}x{height}:rate=24", "-t", "5",
             "-an", "-pix_fmt", pixel, "-c:v", encoder, "-threads", "2", *encoder_args,
             "-color_primaries", primaries, "-color_trc", transfer, "-colorspace", space, str(short)], 240)
    duration = 120
    command(["ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
             "-stream_loop", str(duration // 5 - 1), "-i", str(short), "-c", "copy", "-movflags", "+faststart", str(video)], 60)
    probe = json.loads(command(["ffprobe", "-v", "error", "-select_streams", "v:0",
        "-show_entries", "stream=codec_name,codec_tag_string,profile,level,width,height,pix_fmt,color_transfer,color_space,color_primaries,avg_frame_rate,nb_frames,bit_rate:format=duration,size,bit_rate",
        "-of", "json", str(video)], 30).stdout)
    stream = probe["streams"][0]
    assert (stream["codec_name"], stream["width"], stream["height"], stream["pix_fmt"]) == (codec, width, height, pixel)
    assert (stream["color_transfer"], stream["color_space"], stream["color_primaries"]) == (transfer, space, primaries)
    assert stream["avg_frame_rate"] == "24/1" and int(stream["nb_frames"]) == duration * 24
    assert abs(float(probe["format"]["duration"]) - duration) <= 0.1
    with video.open("rb") as f:
        probe["sha256"] = hashlib.file_digest(f, "sha256").hexdigest()
    (evidence / (case + "-fixture.json")).write_text(json.dumps(probe, indent=2))
    short.unlink()
    return video

def capture(case, stage):
    # Only synthetic dedicated emulator data. Capture immediately after an
    # app error/first frame, before force-stop or subsequent case resets it.
    for name, args in (
        ("logcat", ("logcat", "-d", "-v", "threadtime")),
        ("codec", ("shell", "dumpsys", "media.codec")),
        ("display", ("shell", "dumpsys", "display")),
    ):
        try:
            result = adb(*args, check=False, timeout=45)
            (evidence / f"{case}-{stage}-{name}.txt").write_text(
                f"exit={result.returncode}\n" + result.stdout + "\n" + result.stderr)
        except Exception as error:
            (evidence / f"{case}-{stage}-{name}.txt").write_text("CAPTURE_FAILED " + type(error).__name__)
    try:
        with (evidence / f"{case}-{stage}.png").open("wb") as out:
            subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=out, check=False, timeout=20)
    except Exception:
        pass

def telemetry(pid, case):
    # Restrict logs to the exact foreground app process and fixed telemetry tag.
    out = adb("logcat", "-d", "-v", "raw", "--pid=" + pid, "-s", "eRKVISION.Video:I", "*:S").stdout
    (evidence / (case + "-product-telemetry.txt")).write_text(out)
    renderer = re.findall(r"(?m)^renderer_end decoder=([A-Za-z0-9._-]{1,128}) decoder_initializations=(\d+) rendered_buffers=(\d+) dropped_buffers=(\d+) skipped_output_buffers=(\d+) max_consecutive_dropped=(\d+)\s*$",out)
    session = re.findall(r"(?m)^session_end first_observed_buffer_to_frame_ms=(unknown|\d+) post_frame_buffer_events=(unknown|\d+) post_frame_buffer_ms=(unknown|\d+)\s*$",out)
    if not renderer or not session:
        return None
    # A single normal local session is required; do not collapse multiple
    # renderer epochs into a falsely precise per-decoder loss fraction.
    assert len(renderer)==len(session)==1, "Unexpected multiple renderer/session epochs"
    decoder,initializations,rendered,dropped,skipped,maximum=renderer[0]
    initializations,rendered,dropped,skipped,maximum=map(int,(initializations,rendered,dropped,skipped,maximum))
    assert decoder!="unknown" and initializations>=1 and rendered>0 and maximum<=dropped
    startup,events,duration=session[0]
    assert events!="unknown" and duration!="unknown", "Missing post-frame buffer observation"
    return {"decoder":decoder,"decoder_initializations":initializations,"rendered_buffers":rendered,
            "dropped_buffers":dropped,"skipped_output_buffers":skipped,"max_consecutive_dropped":maximum,
            "renderer_dropped_fraction":dropped/(rendered+dropped),
            "first_observed_buffer_to_frame_ms":None if startup=="unknown" else int(startup),
            "post_frame_buffer_events":int(events),"post_frame_buffer_ms":int(duration)}

def run_case(params, result):
    case, codec, encoder, pixel, width, height, pq = params
    path = None
    remote = "/sdcard/Download/erkvision-" + case + ".mp4"
    try:
        result["stage"] = "FIXTURE"
        path = fixture(*params)
        result["stage"] = "HOUSEHOLD"
        baseline = phone["fresh_two_profiles"]()
        target = baseline["activeId"]
        adb("shell", "mkdir", "-p", "/sdcard/Download")
        adb("push", str(path), remote, timeout=120)
        adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file://" + remote, check=False)
        pid = adb("shell", "pidof", package).stdout.strip()
        assert re.fullmatch(r"[1-9][0-9]*",pid), "Expected one main app process"
        adb("logcat", "-c")
        result["stage"] = "DOCUMENT_SELECTION"
        started = time.monotonic()
        phone["choose_video"](path.name)
        result["stage"] = "FIRST_FRAME"
        dimensions = f"{width} × {height}"
        first_label = "İlk görüntü alındı · Video boyutu: " + dimensions
        error_label = "Video açılamadı. Dosya erişimini ve biçimini kontrol edin."
        def observation():
            tree = phone["tree"]()
            if phone["own_visible_text"](tree, error_label):
                return "APP_PLAYBACK_ERROR"
            if phone["own_visible_text"](tree, first_label):
                return "FIRST_FRAME"
            return None
        outcome = phone["until"](observation, case + " actual first frame or explicit app error", seconds=90)
        result["selection_to_observation_seconds"] = round(time.monotonic()-started, 2)
        result["observation"] = outcome
        capture(case, outcome.lower())
        if outcome != "FIRST_FRAME":
            raise AssertionError(outcome)
        result["stage"] = "PROGRESS"
        samples = []
        def position():
            record = phone["local_record"](target)
            value = record.get("positionMs", 0) if record else 0
            assert isinstance(value, int) and value >= 0
            if not samples or samples[-1] != value:
                samples.append(value)
            return value
        phone["until"](lambda: position() >= 60_000, case + " natural saved progress >=60s", seconds=180)
        assert samples == sorted(samples)
        result["positions_ms"] = samples
        result["stage"] = "FORMAT_DIAGNOSTIC"
        phone["tap"]("Video tanılaması", scroll=False)
        labels = ["Seçili video türü: " + ("video/hevc" if codec=="hevc" else "video/avc"),
                  "Seçili parça çözünürlüğü: " + dimensions,
                  "Oynatıcının bildirdiği video boyutu: " + dimensions]
        if pq:
            labels.append("Kaynak renk aktarımı: PQ (ST 2084)")
        for label in labels:
            phone["dialog_find"](lambda tree: label if any(n.get("package")==package and n.get("text")==label for n in tree.iter("node")) else None)
        capture(case, "format")
        phone["tap"]("Tamam", scroll=False)
        result["stage"] = "NORMAL_CLOSE"
        phone["tap"]("Kapat ve konumu kaydet", scroll=False)
        phone["until"](lambda: phone["visible"]("Aile profilleri"), case + " normal close")
        assert phone["snapshot"]()["profiles"] == baseline["profiles"]
        final = phone["local_record"](target)
        assert final and (final.get("positionMs", 0) >= samples[-1] or final.get("watched") is True)
        result["stage"] = "RELEASE_TELEMETRY"
        assert adb("shell", "pidof", package).stdout.strip()==pid, "App process changed during measurement"
        result["telemetry"] = phone["until"](lambda: telemetry(pid,case), case + " actual product release telemetry", seconds=25)
        result["status"] = "PASS_BOUNDED_UHD_PRODUCT_TELEMETRY"
    except Exception as error:
        result["status"] = "FAILED"
        result["failure_type"] = type(error).__name__
        result["failure"] = str(error)[:1200]
    finally:
        capture(case, "final")
        adb("shell", "am", "force-stop", package, check=False)
        adb("shell", "rm", "-f", remote, check=False)
        if path is not None:
            path.unlink(missing_ok=True)

def main():
    assert adb("shell", "getprop", "ro.kernel.qemu").stdout.strip() == "1"
    assert adb("shell", "getprop", "sys.boot_completed").stdout.strip() == "1"
    assert adb("shell", "am", "get-current-user").stdout.strip() == "0"
    assert adb("shell", "getprop", "ro.build.version.sdk").stdout.strip() == "35"
    parser = argparse.ArgumentParser()
    parser.add_argument("--case", choices=[case[0] for case in CASES])
    args = parser.parse_args()
    selected = [case for case in CASES if args.case is None or args.case == case[0]]
    results = []
    for params in selected:
        result = {"case": params[0], "codec": params[1], "pixel_format": params[3], "width": params[4], "height": params[5], "pq_tagged": params[6]}
        run_case(params, result)
        results.append(result)
        print(json.dumps(result, ensure_ascii=False), flush=True)
        (evidence / "diagnostic-results.json").write_text(json.dumps(results, indent=2, ensure_ascii=False))
    assert len(results) == len(selected) and results
    assert all(r["status"] == "PASS_BOUNDED_UHD_PRODUCT_TELEMETRY" for r in results), "One or more product cases failed; inspect stage and retained evidence"

if __name__ == "__main__":
    main()
