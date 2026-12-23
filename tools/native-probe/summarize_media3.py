"""Summarize one isolated Media3 EventLogger session; no device claim by itself."""
import argparse
import json
import re
from pathlib import Path

EVENT = re.compile(r'EventLogger:\s+(\w+) \[eventTime=(\d+(?:\.\d+)?), mediaPos=(\d+(?:\.\d+)?)(.*)\]$')
SAFE = re.compile(r'^[\w./+\-]+$')


def fields(payload):
    return dict(re.findall(r'\b(mimeType|codecs|res|channels|sample_rate|bitrate|language|w|h)=([^,\s\]]+)', payload))


def summarize(lines):
    out = {"event_count": 0, "first_frame_event_s": None, "video_sizes": [],
           "video_formats": [], "audio_formats": [], "video_decoders": [],
           "audio_decoders": [], "reported_dropped_frames": 0,
           "drop_events": 0, "buffering_events_after_first_frame": 0,
           "player_errors": 0, "max_observed_media_position_s": None,
           "session_time_reset": False, "native_4k_observation": False,
           "device_gate": "UNVERIFIED", "hdr_output": "UNVERIFIED",
           "immersive_audio_output": "UNVERIFIED"}
    last_time = -1.0
    size = None
    saw_4k = False
    for line in lines:
        # Ignore multiline track inventories and arbitrary messages.
        m = EVENT.search(line.rstrip())
        if not m:
            if re.search(r'EventLogger:\s+playerFailed \[', line):
                out['player_errors'] += 1
            continue
        kind, t, pos, tail = m.groups()
        t, pos = float(t), float(pos)
        if t < last_time:
            out['session_time_reset'] = True
        last_time = t
        out['event_count'] += 1
        out['max_observed_media_position_s'] = max(out['max_observed_media_position_s'] or 0, pos)
        data = fields(tail)
        if kind == 'videoSize' and data.get('w','').isdigit() and data.get('h','').isdigit():
            size = [int(data['w']), int(data['h'])]
            if size not in out['video_sizes']:
                out['video_sizes'].append(size)
        elif kind == 'renderedFirstFrame':
            if out['first_frame_event_s'] is None:
                out['first_frame_event_s'] = t
            if size == [3840, 2160]:
                saw_4k = True
        elif kind in ('videoInputFormat','audioInputFormat'):
            fmt = {k:v for k,v in data.items() if SAFE.fullmatch(v)}
            target = out['video_formats' if kind.startswith('video') else 'audio_formats']
            if fmt and fmt not in target:
                target.append(fmt)
        elif kind in ('videoDecoderInitialized','audioDecoderInitialized'):
            decoder = tail.rsplit(',', 1)[-1].strip()
            target = out['video_decoders' if kind.startswith('video') else 'audio_decoders']
            if SAFE.fullmatch(decoder) and decoder not in target:
                target.append(decoder)
        elif kind == 'droppedFrames':
            value = tail.rsplit(',', 1)[-1].strip()
            if value.isdigit():
                out['drop_events'] += 1
                out['reported_dropped_frames'] += int(value)
        elif kind == 'state' and tail.endswith(', BUFFERING') and out['first_frame_event_s'] is not None:
            out['buffering_events_after_first_frame'] += 1
        elif kind == 'playerFailed':
            out['player_errors'] += 1
    out['native_4k_observation'] = bool(saw_4k and out['video_decoders'] and not out['session_time_reset'] and not out['player_errors'])
    # This is a log observation, not authentication or full playback proof.
    return out


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('log', type=Path, help='Single isolated EventLogger capture')
    args = parser.parse_args()
    with args.log.open(encoding='utf-8', errors='replace') as f:
        print(json.dumps(summarize(f), indent=2, ensure_ascii=True))


if __name__ == '__main__':
    main()
