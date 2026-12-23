# Multitrack media validation and source review — 2026-12-23

Scope: VID-POL-001; personal Android phone/TV use, no WebView. This research does not claim native Android or candidate-provider playback.

## Candidate review

The current FMHY Streaming wiki retains the original starred aggregator inventory (37 named 4K sites and one P-Stream fork group, excluding numbered mirrors; Flixer and Hexa are listed as 1080p). Basement and Aether are listed separately under forks and are children of the counted group. FMHY's grading page lists 1080p support for Vumeto, ArrowTV/Cinezo and Nexa, whereas the main list advertises 4K. This need not be a contradiction (1080p capability does not establish a maximum); neither page proves rendered 2160p.

- Nexa: recent developer/community statements claim native phone and TV apps. No independent APK inspection or third-party native playback test.
- P-Stream: public documentation explicitly defines a native target. This confirms the architectural distinction, not a working eRKFliX adapter.
- RiveStream: indexed documentation mentions both embed and stream/download API capabilities. The full current documentation returned inaccessible in the research tool. Do not equate an embed API with a direct media contract or conclude that no other API exists.
- No additional FMHY provider admitted; independent native 2160p count remains 0/38.

Public references:
- https://github.com/fmhy/FMHY/wiki/Streaming
- https://github.com/fmhy/FMHY/wiki/Stream-Site-Grading
- https://thingfoil.github.io/providers/essentials/targets/
- https://watch.rivestream.app/embed/docs
- https://www.reddit.com/r/InternetPiracy/comments/1yk01em/nexamovapps_4k_moviesshowsanime_apps/

## Executed synthetic multitrack test

FFmpeg 7.1.5-0+deb13u1, local temporary directory. Four seconds of 3840x2160 H.264 video, 24 fps nominal, two AAC audio tracks (440 Hz and 880 Hz test tones, tagged tur and eng), one synthetic Turkish subtitle cue. Repackaged into MKV, MP4, HLS VOD with alternate audio, and DASH with distinct audio adaptation sets.

| Format | Probed size | Audio tags | Decoded tone frequencies | Seek-frame decode | Embedded subtitle |
| --- | --- | --- | --- | --- | --- |
| MKV | 3840x2160 | tur, eng | 440, 880 Hz | PASS | 1 |
| MP4 | 3840x2160 | tur, eng | 440, 880 Hz | PASS | 1 |
| HLS | 3840x2160 | tur, eng | 440, 880 Hz | PASS | Not packaged |
| DASH | 3840x2160 | tur, eng | 440, 880 Hz | PASS | Not packaged |

Each audio stream was independently decoded to mono 48 kHz PCM for one second starting at 1 second. Positive zero crossings verified distinct tone frequencies within 5 Hz. A separate seek to 2 seconds decoded one video frame in each format. FFprobe reported SRT and WebVTT cue start 0.500 seconds, duration 2.000 seconds. Embedded subtitles were decoded back to SRT successfully in MKV/MP4; start was 0.521 seconds in both packaged outputs (21 ms offset). No subtitle rendering or interactive track switching was performed.

Initial DASH packaging used one audio adaptation set for both language tracks. Both streams were reported as tur despite distinct frequencies. Repackaging with one adaptation set per audio stream restored correct language labels. This is a local packaging finding, not a claim that all DASH sources exhibit the problem.

## Reproduction

Run in a fresh temporary directory with Python 3, FFmpeg and FFprobe. These commands use only generated media.

```python
import subprocess as s
import json, pathlib, struct

def run(*args):
    return s.check_output(args, stderr=s.STDOUT).decode()

base = ['ffmpeg', '-v', 'error', '-y']
pathlib.Path('sample.srt').write_text(
    '1\n00:00:00,500 --> 00:00:02,500\nTurkce test\n', encoding='utf8')
run(*base, '-f','lavfi','-i','color=c=blue:size=3840x2160:rate=24',
    '-f','lavfi','-i','sine=frequency=440:sample_rate=48000',
    '-f','lavfi','-i','sine=frequency=880:sample_rate=48000',
    '-i','sample.srt','-t','4','-map','0:v','-map','1:a',
    '-map','2:a','-map','3:s','-c:v','libx264','-threads','4',
    '-preset','ultrafast','-g','24','-pix_fmt','yuv420p',
    '-c:a','aac','-c:s','srt','-metadata:s:a:0','language=tur',
    '-metadata:s:a:1','language=eng','-metadata:s:s:0','language=tur',
    'sample.mkv')
run(*base,'-i','sample.mkv','-map','0','-c','copy','-c:s','mov_text',
    '-movflags','+faststart','sample.mp4')
run(*base,'-i','sample.srt','sample.vtt')
run(*base,'-i','sample.mp4','-map','0:v:0','-map','0:a:0','-map','0:a:1',
    '-c','copy','-f','hls','-hls_time','1','-hls_playlist_type','vod',
    '-var_stream_map','v:0,agroup:audio a:0,agroup:audio,language:tur,default:yes a:1,agroup:audio,language:eng',
    '-master_pl_name','master.m3u8','stream_%v.m3u8')
run(*base,'-i','sample.mp4','-map','0:v:0','-map','0:a:0','-map','0:a:1',
    '-c','copy','-f','dash','-seg_duration','1','-adaptation_sets',
    'id=0,streams=0 id=1,streams=1 id=2,streams=2','sample.mpd')
for f in ['sample.mkv','sample.mp4','master.m3u8','sample.mpd']:
    streams=json.loads(run('ffprobe','-v','error','-show_streams','-of','json',f))['streams']
    v=[x for x in streams if x['codec_type']=='video']
    a=[x for x in streams if x['codec_type']=='audio']
    assert (v[0]['width'],v[0]['height'])==(3840,2160)
    assert [x.get('tags',{}).get('language') for x in a]==['tur','eng']
    for i, expected in enumerate([440,880]):
        pcm=s.check_output([*base,'-ss','1','-i',f,'-t','1',
            '-map',f'0:a:{i}','-ac','1','-ar','48000','-f','s16le','-'])
        samples=struct.unpack('<'+'h'*(len(pcm)//2),pcm)
        hz=sum(samples[j-1]<=0<samples[j] for j in range(1,len(samples)))/(len(samples)/48000)
        assert abs(hz-expected)<5
    progress=run('ffmpeg','-v','error','-ss','2','-i',f,'-map','0:v:0',
        '-frames:v','1','-f','null','-','-progress','pipe:1')
    assert 'frame=1' in progress
    print(f, 'PASS')
for f in ['sample.srt','sample.vtt']:
    print(run('ffprobe','-v','error','-show_entries',
        'stream=codec_name,codec_type:packet=pts_time,duration_time','-of','compact',f))
for f in ['sample.mkv','sample.mp4']:
    assert 'Turkce test' in run('ffmpeg','-v','error','-i',f,'-map','0:s:0','-f','srt','-')
```

The reproduction block consolidates the executed commands and adds an explicit language-tag assertion. It is not a separate CI run.

## Outstanding gates

The current local environment has FFmpeg, FFprobe and Java but adb, gradle and sdkmanager were not found on PATH, and /dev/kvm was absent. No Android SDK/runtime tests, actual rendered frames, provider network stream, hardware decoder measurement or 120-second playback result. No application or APK is introduced in this commit.

Next useful step: acquire a usable Android SDK/device test path and use authorized reference assets to prove native Media3 rendering; continue source contract verification independently. Avoid repeating short FFmpeg-only decoding tests as if they close the Android or provider gate.
