"""Independent UHD source playback probe, only on a disposable CI Android emulator."""
import json
import os
from pathlib import Path
import runpy
import subprocess
import time

assert os.environ.get("CI") == "true" and os.environ.get("ANDROID_SERIAL") == "emulator-5554"
phone = runpy.run_path(str(Path(__file__).with_name("phone-profile-smoke.py")), run_name="phone_helpers")
adb, until, visible, tap = (phone[k] for k in ("adb", "until", "visible", "tap"))
package = phone["PACKAGE"]
root = Path(os.environ["RUNNER_TEMP"])
evidence = Path("evidence")
evidence.mkdir(exist_ok=True)

def command(args, timeout):
    return subprocess.run(args, check=True, timeout=timeout, capture_output=True, text=True)

def fixture(case, codec, encoder, pixel, options):
    # Encode a short moving test pattern; remux repeated segments to a long,
    # independently probed asset. No copyrighted content or external sources.
    short = root / (case + "-segment.mp4")
    video = root / ("erkvision-" + case + ".mp4")
    command(["ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
             "-f", "lavfi", "-i", "testsrc2=size=3840x2160:rate=24", "-t", "5",
             "-an", "-pix_fmt", pixel, "-c:v", encoder, "-threads", "2", *options,
             str(short)], 240)
    command(["ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
             "-stream_loop", "29", "-i", str(short), "-c", "copy", "-movflags", "+faststart",
             str(video)], 90)
    probe = json.loads(command(["ffprobe", "-v", "error", "-select_streams", "v:0",
               "-show_entries", "stream=codec_name,width,height,pix_fmt,color_transfer,color_space,color_primaries,avg_frame_rate,nb_frames:format=duration",
               "-of", "json", str(video)], 30).stdout)
    stream = probe["streams"][0]
    assert (stream["codec_name"], stream["width"], stream["height"], stream["pix_fmt"]) == (codec, 3840, 2160, pixel)
    assert stream["avg_frame_rate"] == "24/1"
    assert float(probe["format"]["duration"]) >= 145
    assert int(stream["nb_frames"]) >= 3480
    if pixel == "yuv420p10le":
        assert (stream["color_transfer"], stream["color_space"], stream["color_primaries"]) == ("smpte2084", "bt2020nc", "bt2020")
    (evidence / (case + "-fixture.json")).write_text(json.dumps(probe, indent=2))
    return video

def run_case(case, codec, encoder, pixel, options, mime):
    path = fixture(case, codec, encoder, pixel, options)
    remote = "/sdcard/Download/" + path.name
    baseline = phone["fresh_two_profiles"]()
    target = baseline["activeId"]
    adb("shell", "mkdir", "-p", "/sdcard/Download")
    adb("push", str(path), remote, timeout=120)
    adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
        "-d", "file://" + remote, check=False)
    started = time.monotonic()
    phone["choose_video"](path.name)
    until(lambda: visible("İlk görüntü alındı · Video boyutu: 3840 × 2160"),
          case + " first frame and player UHD dimensions", seconds=90)
    first_observed = time.monotonic()
    print(case, "UI selection to first-frame observation seconds", round(first_observed-started, 2), flush=True)
    tap("Video tanılaması", scroll=False)
    labels = ["Seçili video türü: " + mime,
              "Seçili parça çözünürlüğü: 3840 × 2160",
              "Oynatıcının bildirdiği video boyutu: 3840 × 2160"]
    if pixel == "yuv420p10le":
        labels.append("Kaynak renk aktarımı: PQ (ST 2084)")
    for label in labels:
        phone["dialog_find"](lambda tree: label if any(n.get("text") == label for n in tree.iter("node")) else None)
    with (evidence / (case + "-diagnostics.png")).open("wb") as out:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=out, check=True, timeout=15)
    tap("Tamam", scroll=False)
    samples = []
    def position():
        record = phone["local_record"](target)
        value = record["positionMs"] if record else 0
        if not samples or samples[-1]["position_ms"] != value:
            samples.append({"elapsed_seconds": round(time.monotonic()-first_observed, 3), "position_ms": value})
            (evidence / (case + "-progress.json")).write_text(json.dumps(samples, indent=2))
        return value
    # No seek, speed change, direct state writes or synthetic first-frame injection.
    until(lambda: position() >= 120_000, case + " actual saved progress >=120 seconds", seconds=240)
    assert len([x for x in samples if x["position_ms"] > 0]) >= 5
    positive = [x["position_ms"] for x in samples if x["position_ms"] > 0]
    assert positive == sorted(positive)
    assert time.monotonic() - first_observed >= 100, "Unexpected playback progress acceleration"
    tap("Kapat ve konumu kaydet", scroll=False)
    until(lambda: visible("Aile profilleri"), case + " normal close")
    assert phone["snapshot"]()["profiles"] == baseline["profiles"]
    print("PASS UHD source playback", case, "first frame, source/reported dimensions, progressing position", flush=True)

def run():
    cases = [
        ("uhd-avc-sdr", "h264", "libx264", "yuv420p", ["-preset", "ultrafast", "-crf", "27", "-g", "48", "-bf", "0"], "video/avc"),
        ("uhd-hevc-pq", "hevc", "libx265", "yuv420p10le",
         ["-preset", "ultrafast", "-crf", "28", "-color_primaries", "bt2020", "-color_trc", "smpte2084",
          "-colorspace", "bt2020nc", "-x265-params", "pools=2:frame-threads=2:keyint=48:bframes=0:repeat-headers=1"],
         "video/hevc"),
    ]
    failures = []
    for case, *params in cases:
        try:
            run_case(case, *params)
        except Exception as error:
            failures.append(case)
            print("FAIL UHD source playback", case, type(error).__name__, str(error)[:1500], flush=True)
        finally:
            with (evidence / (case + "-final.png")).open("wb") as out:
                subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=out, check=False, timeout=15)
            adb("shell", "am", "force-stop", package, check=False)
            adb("shell", "rm", "-f", "/sdcard/Download/erkvision-" + case + ".mp4", check=False)
    assert not failures, "UHD cases failed: " + ", ".join(failures)

if __name__ == "__main__":
    run()
