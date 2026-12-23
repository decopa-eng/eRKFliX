# Premium audio requirements and feasibility — 2026-12-23

Owner requirement: advanced audio quality, including Dolby Atmos, is important alongside real 4K and fully native playback. VID-POL-001 remains in force: personal household use, phone and Android TV, no WebView, no unnecessary backend.

## Audio targets

| Format | Target | Status |
| --- | --- | --- |
| E-AC-3 JOC (Dolby Digital Plus Atmos) | Preserve immersive metadata on compatible route | Not tested |
| TrueHD Atmos | Preserve lossless object-based bitstream on compatible route | Not tested |
| DTS:X | Preserve compatible object-based bitstream | Not tested |
| DTS-HD MA | Lossless multichannel, compatible passthrough | Not tested |
| TrueHD | Lossless channel-based playback/passthrough | Local codec test only |
| E-AC-3, AC-3, DTS core | Multichannel | Local codec test only |
| FLAC, LPCM | Lossless or uncompressed | Local codec test only |
| AAC, Opus | Broad device compatibility | Local codec test only |

Do not label ordinary E-AC-3 or TrueHD as Atmos merely from the base codec. Do not label DTS core as DTS:X or DTS-HD MA. A channel count is not an object-audio indicator. Separate the source format, selected input track, decoded output and actual receiver format.

## Android TV implementation approach

Start with Media3's existing audio capabilities and sink. Detect actual routed device and compatible combinations of encoding, sample rate and channel mask; on API 29+ use direct playback checks with version-appropriate routing APIs, and on API 33+ prefer AudioManager.getDirectPlaybackSupport for current routing. Re-evaluate when the route changes. Use platform decoding when appropriate; prefer encoded passthrough for compatible AVR/soundbar when it preserves the original format. Offload is not synonymous with passthrough. No custom decoder or second player is justified yet.

DD+ Atmos may work via ARC when the complete chain supports it. TrueHD Atmos and DTS-HD MA over TV return audio normally require eARC. eARC alone does not establish TV/app codec support. On phones prefer device-compatible decoding and preserve spatial audio only when actually supported. Keep audio-track language preferences and quality selection independently configurable. Prefer a compatible alternative track when the selected format is unsupported; expose PCM fallback rather than falsely reporting Atmos. Do not silently upmix stereo or downconvert an original Atmos stream while still labeling the output Atmos. No unconditional 7.1 or 24-bit output claim.

### Required evidence

- For each available source, record actual audio codec/profile, channels/layout, language, sample rate and bitrate (when known), independently of 2160p video.
- For immersive audio, identify source metadata and actual receiver indication; source metadata alone does not prove immersive rendering.
- Test genuine authorized Atmos (DD+ and TrueHD), DTS:X and DTS-HD MA fixtures on compatible equipment when available. Ordinary synthetic channel-based tones cannot establish these features.
- Test 5.1/7.1 mapping, audio/video sync, switching tracks, seek, 120 s stability, HDMI route change and fallback, and verify soundbar/AVR input status where applicable.
- Record device model, OS, app/Media3 version, selected format, routed output, passthrough or decode mode, receiver format, display and playback metrics. Unknowns remain unknown.
- No source is required to supply every audio format; quality-aware ranking applies only to supported available tracks.

## Executed local codec validation

FFmpeg 7.1.5-0+deb13u1, Python 3. Synthetic two-second 48 kHz 16-bit PCM reference tones; each channel has a distinct frequency. Each test encoded an audio-only Matroska file and decoded it to 16-bit PCM, checking reported channel count, sample rate and nonempty output. For lossless configurations the decoded bytes must exactly match reference bytes. These are software codec tests, not Android, HDMI, immersive audio, or actual acoustic channel-mapping tests.

| Codec | Channels | Decoded samples/channel | PCM byte equality |
| --- | --- | ---: | --- |
| AAC LC | 6 | 97280 | No |
| AC-3 | 6 | 96768 | No |
| E-AC-3 | 6 | 96768 | No |
| DTS core | 6 | 96256 | No |
| TrueHD | 6 | 96000 | Yes |
| FLAC | 6 | 96000 | Yes |
| Opus | 6 | 96000 | No |
| PCM s16le | 6 | 96000 | Yes |
| FLAC | 8 | 96000 | Yes |
| PCM s16le | 8 | 96000 | Yes |
| Opus | 8 | 96000 | No |

All 11 configurations passed these limited checks after correction. The initial Opus 5.1(side) encode with mapping family 1 failed (invalid channel layout); explicit side-to-back channel relabeling into 5.1 corrected the fixture. This does not establish preserved speaker positions on real equipment. AAC and PCM Matroska probe did not report a channel layout; do not infer an exact speaker map solely from channel count. Lossy decoded lengths may include codec padding. TrueHD and DTS encoders were experimental; the TrueHD fixture has no Atmos object metadata. No 24-bit or high sample-rate test yet.

Reproduce in a fresh local directory:
```python
import subprocess as sp, json

def run(*args):
    return sp.check_output(args, stderr=sp.PIPE)
def ff(*args):
    return run('ffmpeg','-v','error','-y',*args)
def pcm(file):
    return ff('-i',file,'-map','0:a:0','-c:a','pcm_s16le','-f','s16le','-')
for layout,n in [('5.1(side)',6),('7.1',8)]:
    name=f'ref{n}.wav'
    tones='|'.join(f'0.08*sin(2*PI*{100+50*i}*t)' for i in range(n))
    ff('-f','lavfi','-i',f'aevalsrc={tones}:s=48000:d=2:c={layout}','-c:a','pcm_s16le',name)
    ref=pcm(name)
    configs=[('aac',['-b:a','384k']),('ac3',['-b:a','640k']),('eac3',['-b:a','768k']),
        ('dca',['-strict','experimental','-b:a','1411k']),('truehd',['-strict','experimental']),
        ('flac',[]),('libopus',['-af','channelmap=map=FL-FL|FR-FR|FC-FC|LFE-LFE|SL-BL|SR-BR:channel_layout=5.1',
        '-b:a','384k','-mapping_family','1']),('pcm_s16le',[])] if n==6 else [
        ('flac',[]),('pcm_s16le',[]),('libopus',['-b:a','512k','-mapping_family','1'])]
    for codec,opts in configs:
        out=f'{codec}-{n}.mka'
        ff('-i',name,'-c:a',codec,*opts,out)
        stream=json.loads(run('ffprobe','-v','error','-select_streams','a:0','-show_streams','-of','json',out))['streams'][0]
        dec=pcm(out)
        assert stream['channels']==n and stream['sample_rate']=='48000' and len(dec)>0
        if codec in ('flac','truehd','pcm_s16le'): assert dec==ref
        print(out,stream['codec_name'],stream.get('channel_layout'),len(dec)//(n*2),dec==ref)
```

## Public technical references

- https://developer.android.com/training/tv/playback/audio-capabilities
- https://developer.android.com/reference/android/media/AudioFormat
- https://developer.android.com/reference/kotlin/androidx/media3/exoplayer/audio/AudioCapabilities
- https://developer.android.com/reference/androidx/media3/exoplayer/audio/DefaultAudioSink
- https://developer.android.com/media/media3/exoplayer/supported-formats
- https://developer.apple.com/streaming/examples/ (official HLS Atmos example catalog; not played in this run)
- https://developer.apple.com/streaming/hls-authoring-specification-for-apple-devices.html
- https://www.hdmi.org/spec21sub/enhancedaudioreturnchannel
- https://nvidia.custhelp.com/app/answers/detail/a_id/5305/kw/blank%20screen/related/1

## Open blockers

Local environment: ffmpeg and ffprobe present, adb, gradle and sdkmanager not found on PATH; ANDROID_HOME empty; /dev/kvm absent. GitHub repository runner inventory request was rejected by the connector's allowed-endpoint policy; runner status is unknown, not zero. No cross-project runner is assumed authorized. No Android runtime, AVR or soundbar test, provider stream or verified Atmos output. Prior candidate native playback remains 0/38; premium audio capability for all candidates remains unverified. No app implementation or APK in this commit.
