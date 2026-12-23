#!/bin/sh
# Drive the player on one device for the player-verify skill (.claude/skills/player-verify).
# POSIX sh; needs `adb` on the PATH and a debug build (run-as) of the phone app on the device.
#
#   pv.sh preflight <serial>                  is the device free, which build, GPU, volume to 0
#   pv.sh save      <serial>                  keep a copy of the app's settings (before a run)
#   pv.sh restore   <serial>                  put that copy back (after a run; stops the app)
#   pv.sh backend   <serial> [exoplayer|mpv]  print, or set (stops the app first)
#   pv.sh play      <serial> <itemId> <Movie|Episode> [start|resume]
#                                             open PlayerActivity on an item (needs adb root)
#   pv.sh mark      <serial>                  start the log at now, as `play` does: before a
#                                             start by hand (the item page, Home, the TV app)
#   pv.sh status    <serial>                  states, reports and errors since `play`, the media
#                                             session, the refresh rate vote, player closes
#   pv.sh pos       <serial>                  the media session's state and position now
#   pv.sh vote      <serial>                  the player surface's refresh rate vote only
#   pv.sh pause|resume|back <serial>          media keys PAUSE and PLAY, the BACK key
#   pv.sh segments  <serial> on|off           fake intro (10-40 s) and outro (60 s-end), or none
#   pv.sh crashes   <serial>                  crashes and ANRs since `play`
#   pv.sh shot      <serial> <file.png>       a screenshot (look at it)
#
# PV_PACKAGE overrides the package (default nl.midasvo.findroid.ce.debug).
# Item ids may be given as the server prints them (32 hex digits): `play` adds the dashes the app
# needs. `play` and `mark` remember the device's clock; `status` and `crashes` read from there.
set -eu

PKG="${PV_PACKAGE:-nl.midasvo.findroid.ce.debug}"
PREFS="shared_prefs/${PKG}_preferences.xml"
# Git Bash rewrites arguments that look like paths (/sdcard, /data) for Windows programs.
export MSYS_NO_PATHCONV=1

usage() { sed -n '2,24p' "$0" | sed 's/^# \{0,1\}//'; exit 1; }
[ $# -ge 2 ] || usage
CMD="$1"
SERIAL="$2"
shift 2

a() { adb -s "$SERIAL" "$@"; }
state_file() { echo "${TMPDIR:-/tmp}/pv-$1-$SERIAL"; }
since() { cat "$(state_file since)" 2>/dev/null || true; }

# The device's log since `play` (all of it when there was no `play`).
applog() {
  s="$(since)"
  # Seconds since the epoch: a time with a space in it would be split by adb's remote shell.
  if [ -n "$s" ]; then a logcat -d -v time -T "$s" "$@"; else a logcat -d -v time "$@"; fi
}

mute() {
  # `cmd media_session volume --set 0` reports success and changes nothing on API 34: use keys.
  i=0
  while [ $i -lt 16 ]; do a shell input keyevent 25; i=$((i + 1)); done
}

volume() {
  a shell dumpsys audio | awk '/^- STREAM_MUSIC/{f=1} f&&/streamVolume/{print $1; exit}'
}

backend_now() {
  v="$(a exec-out run-as "$PKG" cat "$PREFS" 2>/dev/null |
    sed -n 's/.*name="pref_player_backend">\([a-z]*\)<.*/\1/p')"
  echo "${v:-exoplayer (the default)}"
}

vote() {
  # The "HWC layers" table: the layer's name on one line (cut short with [...]), its row with the
  # "Frame Rate (Explicit)" column on the next. Other sections name the layer too, without a vote.
  a shell dumpsys SurfaceFlinger | grep -A1 "^ SurfaceView\[$(echo "$PKG" | cut -c1-14)" |
    grep -v '^--$' || echo "no player SurfaceView on screen"
}

# The media session's position is the one at its last update: add the time since then.
pos() {
  now="$(a shell cat /proc/uptime | awk '{printf "%d", $1 * 1000}')"
  a shell dumpsys media_session | awk -v pkg="package=$PKG" -v now="$now" '
    index($0, pkg) {f=1}
    f && /state=PlaybackState/ {
      match($0, /[{]state=[A-Z_]+/); st = substr($0, RSTART + 7, RLENGTH - 7)
      match($0, /position=-?[0-9]+/); p = substr($0, RSTART + 9, RLENGTH - 9)
      match($0, /speed=[0-9.]+/); sp = substr($0, RSTART + 6, RLENGTH - 6)
      match($0, /updated=[0-9]+/); u = substr($0, RSTART + 8, RLENGTH - 8)
      if (st == "PLAYING") p += (now - u) * sp
      printf "%s at %.1f s\n", st, p / 1000; found = 1; exit
    }
    END { if (!found) print "no media session for the app" }'
}

# To the millisecond: a whole second would let in the last lines of a start a moment before.
mark() { a shell date +%s.%3N | tr -d '\r' >"$(state_file since)"; }

write_prefs() { # write_prefs <file>: the app must be stopped, or it writes its own copy back
  a shell am force-stop "$PKG"
  a exec-in run-as "$PKG" sh -c "cat > $PREFS" <"$1"
}

case "$CMD" in
preflight)
  case "$SERIAL" in
  emulator-*) echo "device: $SERIAL (emulator)" ;;
  *) echo "device: $SERIAL (a real device: use it only if it was named for this task)" ;;
  esac
  echo "android: API $(a shell getprop ro.build.version.sdk | tr -d '\r'), $(a shell getprop ro.product.model)"
  a shell dumpsys package "$PKG" | grep -m2 'versionName\|lastUpdateTime' | sed 's/^ */build: /' ||
    { echo "$PKG is not installed"; exit 1; }
  echo "gpu: $(a shell dumpsys SurfaceFlinger | grep -m1 'GLES:' | sed 's/^ *GLES: //')"
  echo "top: $(a shell dumpsys activity activities | grep -m1 'topResumedActivity' | sed 's/^ *//')"
  if a shell dumpsys media_session | grep -q "package=$PKG"; then
    echo "media session: the app has one now. Someone may be playing: find out before going on"
  fi
  echo "backend: $(backend_now)"
  echo "shell: $(a shell whoami | tr -d '\r') (play needs root: adb -s $SERIAL root)"
  if [ "$(volume)" != "streamVolume:0" ]; then mute; fi
  echo "media volume: $(volume)"
  ;;
save)
  a exec-out run-as "$PKG" cat "$PREFS" >"$(state_file prefs)"
  echo "saved $(grep -c 'name=' "$(state_file prefs)") settings to $(state_file prefs)"
  ;;
restore)
  [ -s "$(state_file prefs)" ] || { echo "nothing saved for $SERIAL"; exit 1; }
  write_prefs "$(state_file prefs)"
  echo "restored the settings from $(state_file prefs); backend: $(backend_now)"
  ;;
backend)
  if [ $# -eq 0 ]; then backend_now; exit 0; fi
  case "$1" in exoplayer | mpv) ;; *) usage ;; esac
  tmp="$(mktemp)"
  a exec-out run-as "$PKG" cat "$PREFS" >"$tmp"
  if grep -q 'name="pref_player_backend"' "$tmp"; then
    sed "s|<string name=\"pref_player_backend\">[a-z]*</string>|<string name=\"pref_player_backend\">$1</string>|" "$tmp" >"$tmp.new"
  else
    sed "s|</map>|    <string name=\"pref_player_backend\">$1</string>\n</map>|" "$tmp" >"$tmp.new"
  fi
  write_prefs "$tmp.new"
  rm -f "$tmp" "$tmp.new"
  echo "backend: $(backend_now)"
  ;;
play)
  [ $# -ge 2 ] || usage
  id="$1"
  case "$id" in
  *-*) ;;
  *) id="$(echo "$id" | sed 's/^\(.\{8\}\)\(.\{4\}\)\(.\{4\}\)\(.\{4\}\)\(.\{12\}\)$/\1-\2-\3-\4-\5/')" ;;
  esac
  from=false
  [ "${3:-resume}" = start ] && from=true
  if [ "$(a shell whoami | tr -d '\r')" != root ]; then
    echo "PlayerActivity is not exported: run 'adb -s $SERIAL root' first (google_apis images)."
    echo "Without root (Android TV and Play Store images, real devices), open the item in the app."
    exit 1
  fi
  if [ "$(volume)" != "streamVolume:0" ]; then mute; fi
  mark
  a shell am start -W -n "$PKG/dev.jdtech.jellyfin.PlayerActivity" \
    --es itemId "$id" --es itemKind "$2" --ez startFromBeginning "$from" | grep -v '^Starting' || true
  ;;
status)
  pid="$(a shell pidof "$PKG" | tr -d '\r' || true)"
  echo "== log since play (app pid ${pid:-none})"
  applog | grep -E "Changed player state|Sending (start|playback stop)|No playback (start|stop)|fps, display|Video stream: tunneling|mpv END_FILE|SegmentInfo.*Skipping|Using fake media segments|[EF]/(PlayerViewModel|MPVPlayer|ExoPlayerImpl|AndroidRuntime)" |
    grep -v "$(printf '\t')" | cut -c1-220 | tail -40 || true
  echo "== media session"
  a shell dumpsys media_session | awk -v pkg="package=$PKG" '
    index($0, pkg) {f=1} f && /state=|description=|queueTitle/ {sub(/^ */, ""); print} f && /queueTitle/ {exit}'
  pos
  echo "== refresh rate vote"
  vote
  echo "== player closed since play: $(applog -b events | grep -c 'wm_finish_activity.*PlayerActivity' || true) time(s)"
  ;;
pos) pos ;;
mark)
  mark
  echo "status and crashes now read the log from here"
  ;;
vote) vote ;;
pause) a shell input keyevent 127 ;;
resume) a shell input keyevent 126 ;;
back) a shell input keyevent 4 ;;
segments)
  case "${1:-}" in
  on) printf 'INTRO,10,40\nOUTRO,60,9999\n' | a exec-in run-as "$PKG" sh -c 'cat > files/fake_segments.txt' ;;
  off) a shell run-as "$PKG" rm -f files/fake_segments.txt ;;
  *) usage ;;
  esac
  s="$(a exec-out run-as "$PKG" cat files/fake_segments.txt 2>/dev/null | tr '\n' ' ' || true)"
  case "$s" in *INTRO*) echo "fake segments: $s" ;; *) echo "fake segments: none" ;; esac
  ;;
crashes)
  applog -b crash
  applog -b events | grep -E "am_crash|am_anr" | grep "$PKG" || echo "no am_crash or am_anr for $PKG"
  ;;
shot)
  [ $# -ge 1 ] || usage
  a exec-out screencap -p >"$1"
  echo "screenshot in $1"
  ;;
*) usage ;;
esac
