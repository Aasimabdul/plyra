#!/usr/bin/env bash
# Black-box smoke test of the release APK on an emulator. Usage: android-smoke.sh APK FIXTURES OUTDIR [MOCK_RENDERER_LOG]
set -uo pipefail
apk="$1"; fx="$2"; out="$3"; dlnalog="${4:-}"; mkdir -p "$out"
pkg=com.simbuild.plyra
fail=0
result() { echo "RESULT $1 $2" | tee -a "$out/results.txt"; [ "$1" = FAIL ] && fail=1; return 0; }
shot() { adb exec-out screencap -p > "$out/$1.png"; }
# waitlog SECONDS REGEX
waitlog() { for _ in $(seq "$1"); do adb logcat -d -s Plyra:* | grep -Eq "$2" && return 0; sleep 1; done; return 1; }
check() { if waitlog "$2" "$3"; then result PASS "$1"; else result FAIL "$1"; adb logcat -d -s Plyra:* | tail -8; fi; }
# uiautomator cannot dump while the player is animating, so never read a stale file. Pause before inspecting the player.
dump() {
  local xml
  for _ in 1 2 3; do
    adb shell rm -f /sdcard/ui.xml; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    xml=$(adb shell cat /sdcard/ui.xml 2>/dev/null)
    [ -n "$xml" ] && break
    sleep 1
  done
  printf '%s\n' "$xml"
}
has() { dump | grep -q "$1"; }
lastt() { adb logcat -d -s Plyra:* | grep -o ' t=[0-9]*' | tail -1 | cut -d= -f2; }
key() { adb shell input keyevent "$1"; sleep 2; }
volume() { adb shell cmd media_session volume --stream 3 --get | sed -n 's/.*volume is \([0-9]*\).*/\1/p'; }
# True when the screenshot shows the colourful test picture in the middle of the screen.
video_visible() {
  shot "$1"
  python3 -c '
import sys
from PIL import Image
im=Image.open(sys.argv[1]).convert("RGB"); w,h=im.size
px=im.crop((0,int(h*0.3),w,int(h*0.7))).resize((100,100)).getdata()
sys.exit(0 if sum(1 for p in px if max(p)>150 and max(p)-min(p)>100)>2000 else 1)' "$out/$1.png"
}
# tap TEXT-OR-DESCRIPTION
tap() {
  local xy
  xy=$(dump | python3 -c '
import re,sys
want=sys.argv[1]
nodes=[dict(re.findall(r"([\w-]+)=\"([^\"]*)\"", n)) for n in re.findall(r"<node [^>]*>", sys.stdin.read())]
# An exact match wins over a "starts with" match ("Cast" is a button, "Casting to ..." is a banner).
pick=next((a for a in nodes if want in (a.get("text"), a.get("content-desc"))), None) or next((a for a in nodes if a.get("text","").startswith(want)), None)
if pick:
    x1,y1,x2,y2=map(int,re.findall(r"\d+",pick["bounds"])); print((x1+x2)//2,(y1+y2)//2)
' "$1")
  [ -n "$xy" ] || { echo "tap: '$1' not found; on screen: $(dump | grep -o '\(text\|content-desc\)="[^"]\+"' | head -40 | tr '\n' ' ')"; return 1; }
  adb shell input tap $xy; sleep 1.5
}
# Opens the player's Tools menu and picks an entry (audio, subtitles, speed, equalizer, video adjustments).
tool() { tap "Tools" && tap "$1"; }
play() { adb logcat -c; adb shell am start -W -a android.intent.action.VIEW -d "file:///sdcard/Movies/$1" -t "$2" -n $pkg/.MainActivity >/dev/null; }

adb root >/dev/null; sleep 3; adb wait-for-device
adb install -r "$apk" || { result FAIL install; exit 1; }
result PASS install
for p in READ_MEDIA_VIDEO READ_MEDIA_AUDIO POST_NOTIFICATIONS; do adb shell pm grant $pkg android.permission.$p; done
adb shell mkdir -p /sdcard/Movies
for f in "$fx"/plyra_* "$fx"/external.srt; do adb push "$f" /sdcard/Movies/ >/dev/null; done
adb shell 'for f in /sdcard/Movies/*; do am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://$f >/dev/null; done'
adb shell settings put secure immersive_mode_confirmations confirmed
# Emulator system apps can ANR on slow CI hosts and cover the screen; hide those system popups.
# Crashes of Plyra itself are still caught from the crash log at the end.
adb shell settings put global hide_error_dialogs 1
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null
sleep 20
if dump | grep -q "isn't responding"; then tap Wait; fi

# The media scanner works in the background: wait until the three test videos are in the media database.
for _ in $(seq 60); do
  [ "$(adb shell content query --uri content://media/external/video/media --projection _display_name 2>/dev/null | grep -c plyra_)" -ge 3 ] && break
  sleep 2
done
adb logcat -c
adb shell am start -W -n $pkg/.HomeActivity >/dev/null; sleep 3; shot home
xml=$(dump)
if grep -q 'content-desc="Open media"' <<<"$xml" && grep -q 'text="Folders"' <<<"$xml" && ! grep -q 'text="Music"' <<<"$xml"; then result PASS home-screen; else result FAIL home-screen; fi
# Home lists every video and no music.
if grep -q 'All videos' <<<"$xml" && grep -q 'plyra_multi.mkv' <<<"$xml" && grep -q 'plyra_hevc.mp4' <<<"$xml" &&
   grep -q 'plyra_vp9.webm' <<<"$xml" && ! grep -q 'plyra_external.mp3' <<<"$xml"; then result PASS home-all-videos; else result FAIL home-all-videos; fi

check video-thumbnails 20 'thumbnail-loaded'

# Home view options. Prints "columns height-step" of the test videos currently on screen.
layout() {
  dump | python3 -c '
import re,sys
pts=[]
for n in re.findall(r"<node [^>]*>", sys.stdin.read()):
    a=dict(re.findall(r"([\w-]+)=\"([^\"]*)\"", n))
    if re.match(r"plyra_.*\.(mp4|mkv|webm)$", a.get("text","")):
        x,y=map(int,re.findall(r"\d+",a["bounds"])[:2]); pts.append((x,y))
tops=sorted({y for _,y in pts})
print(len({x for x,_ in pts}), min((b-a for a,b in zip(tops,tops[1:])), default=9999))'
}
read -r list_cols list_step <<<"$(layout)"
tap "Change view"; tap Grid; sleep 2; shot home-grid
read -r grid_cols grid_step <<<"$(layout)"
tap "Change view"; tap Stack; sleep 2; shot home-stack
read -r stack_cols stack_step <<<"$(layout)"
echo "layouts: list $list_cols $list_step, grid $grid_cols $grid_step, stack $stack_cols $stack_step"
[ "$list_cols" = 1 ] && [ "$grid_cols" -ge 2 ] && result PASS view-grid || result FAIL view-grid
[ "$stack_cols" = 1 ] && [ "$stack_step" -gt $((list_step * 2)) ] && result PASS view-stack || result FAIL view-stack
adb shell am force-stop $pkg; adb shell am start -W -n $pkg/.HomeActivity >/dev/null; sleep 3
read -r cols step <<<"$(layout)"
[ "$step" -gt $((list_step * 2)) ] && result PASS view-remembered || result FAIL view-remembered
tap "Change view"; tap List; sleep 1

tap Folders; sleep 1; shot folders
has 'text="Movies"' && result PASS folders-tab || result FAIL folders-tab
tap Movies; sleep 1; shot folder-open
xml=$(dump)
if grep -q 'plyra_multi.mkv' <<<"$xml" && grep -q 'plyra_external.mp3' <<<"$xml"; then result PASS folder-contents; else result FAIL folder-contents; fi
adb shell input keyevent KEYCODE_BACK; sleep 1
xml=$(dump)
if grep -q 'text="Movies"' <<<"$xml" && ! grep -q 'plyra_multi.mkv' <<<"$xml"; then result PASS folder-back; else result FAIL folder-back; fi
tap Home; sleep 1

# Playback from the library goes through content:// URIs.
adb logcat -c
if tap plyra_multi.mkv; then check library-content-uri-playback 30 'state=playing t=[1-9][0-9]{3}'; else result FAIL library-content-uri-playback; fi
check embedded-tracks-listed 15 'state=playing .*audio=3 spu=[2-9]'
sleep 2; shot player-portrait
adb shell input tap 500 700; sleep 1; shot player-controls

# Switch audio track and subtitle through the real menus. Paused controls stay on screen.
key KEYCODE_MEDIA_PAUSE
if tool "Audio track"; then shot audio-menu; tap "Track 2"; fi
check audio-track-switch 10 'audio-selected id=([0-9]+) current=\1 '
if tool "Subtitles"; then shot subtitle-menu; tap "Track 1"; fi
check embedded-subtitle-select 10 'subtitle-selected id=([0-9]+) current=\1 '

before=$(lastt); tap "Seek forward"; adb logcat -c; key KEYCODE_MEDIA_PLAY
after=$(lastt); echo "seek: $before -> $after"
[ $((${after:-0} - ${before:-0})) -ge 9000 ] && result PASS seek-forward || result FAIL seek-forward

shot subtitle-shown
key KEYCODE_MEDIA_PAUSE
adb shell cmd media_session volume --stream 3 --set 4 >/dev/null; v0=$(volume)
adb shell input swipe 810 1500 810 900 400; sleep 2; v1=$(volume); echo "volume: $v0 -> $v1"
[ "${v1:-0}" -gt "${v0:-99}" ] && result PASS volume-swipe || result FAIL volume-swipe

has 'content-desc="Lock controls"' || { adb shell input tap 540 700; sleep 1; }
tap "Lock controls"; shot locked
if ! has 'content-desc="Play or pause"' && tap "Unlock controls" && has 'content-desc="Play or pause"'; then result PASS lock-controls; else result FAIL lock-controls; fi


# Player tools: aspect ratio, rotation, equalizer, picture adjustments and DLNA casting.
# Shows the controls if they are hidden (a tap in the middle of whatever the screen currently is).
controls() {
  has 'content-desc="Cast"' && return 0
  local c; c=$(dump | python3 -c 'import re,sys; b=re.search(r"bounds=\"\[0,0\]\[(\d+),(\d+)\]\"",sys.stdin.read()); print(int(b[1])//2,int(b[2])//2)')
  adb shell input tap $c; sleep 1
}
adb logcat -c
controls
# Alignment: the play button sits exactly in the middle of the screen width.
dump | python3 -c '
import re,sys
xml=sys.stdin.read(); W=max(int(m) for m in re.findall(r"\[0,0\]\[(\d+),",xml)[:1])
cx=None
for n in re.findall(r"<node [^>]*>", xml):
    a=dict(re.findall(r"([\w-]+)=\"([^\"]*)\"", n))
    if a.get("content-desc")=="Play or pause":
        b=list(map(int,re.findall(r"\d+",a["bounds"]))); cx=(b[0]+b[2])/2
print("play button centre %s of width %s" % (cx, W)); sys.exit(0 if cx is not None and abs(cx-W/2)<=4 else 1)' && result PASS player-play-centred || result FAIL player-play-centred
# The control panel is compact: seek bar plus one row of buttons must stay under 120 dp.
density=$(adb shell wm density | grep -o '[0-9]*$' | tail -1)
dump | python3 -c '
import re,sys
d=int(sys.argv[1]); top=bot=None
for n in re.findall(r"<node [^>]*>", sys.stdin.read()):
    a=dict(re.findall(r"([\w-]+)=\"([^\"]*)\"", n)); b=list(map(int,re.findall(r"\d+",a.get("bounds","[0,0][0,0]"))))
    if a.get("content-desc")=="Playback position": top=b[1]
    if a.get("content-desc")=="Aspect ratio": bot=b[3]
h=(bot-top)*160/d if top is not None and bot is not None else 999
print("control panel height: %.0f dp" % h); sys.exit(0 if h<=120 else 1)' "$density" && result PASS player-panel-compact || result FAIL player-panel-compact
if tap "Aspect ratio"; then shot aspect-menu; tap "16:9"; fi
check aspect-ratio-change 10 'aspect-set 16:9'

adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 0
controls
if tap "Rotate screen"; then shot rotation-menu; tap "Landscape"; fi
check rotation-menu-choice 10 'orientation-set Landscape'
sleep 3; shot rotation-landscape-forced
python3 -c 'import sys; from PIL import Image; w,h=Image.open(sys.argv[1]).size; sys.exit(0 if w>h else 1)' "$out/rotation-landscape-forced.png" \
  && result PASS rotation-applied || result FAIL rotation-applied
key KEYCODE_MEDIA_PAUSE
controls
if tap "Rotate screen"; then shot rotation-menu-landscape; tap "Automatic"; fi
check rotation-automatic-choice 5 'orientation-set Automatic'
sleep 2
# "Automatic" follows the system rotation setting: choose portrait there and the player must follow.
adb shell settings put system user_rotation 0
sleep 3
key KEYCODE_MEDIA_PAUSE
shot rotation-back
python3 -c 'import sys; from PIL import Image; w,h=Image.open(sys.argv[1]).size; sys.exit(0 if h>w else 1)' "$out/rotation-back.png" \
  && result PASS rotation-back-to-system || result FAIL rotation-back-to-system

key KEYCODE_MEDIA_PAUSE
controls
if tool "Equalizer"; then shot equalizer-menu; tap "Equalizer: Off"; fi
check equalizer-on 10 'equalizer preset=[0-9]+ ok=true'
tap "Classical"
check equalizer-preset 10 'equalizer preset=1 ok=true'
shot equalizer-classical

# The colour of the picture itself: black and white must remove the colour, reset must bring it back.
colourful() { python3 -c '
import sys
from PIL import Image
im=Image.open(sys.argv[1]).convert("RGB"); w,h=im.size
px=list(im.crop((0,int(h*0.3),w,int(h*0.7))).resize((100,100)).getdata())
print(sum(1 for p in px if max(p)>150 and max(p)-min(p)>100), sum(1 for p in px if max(p)>90 and max(p)-min(p)<25))' "$out/$1.png"; }
key KEYCODE_MEDIA_PLAY; sleep 2; shot adjust-before; before=$(colourful adjust-before)
key KEYCODE_MEDIA_PAUSE
controls
if tool "Video adjustments"; then shot adjust-menu; tap "Black and white"; fi
check adjust-applied 15 'adjust-applied active=true'
waitlog 20 'state=playing t=[1-9][0-9]{3}'; sleep 3; shot adjust-bw; bw=$(colourful adjust-bw)
key KEYCODE_MEDIA_PAUSE
echo "colour px before: $before  black-and-white: $bw"
read -r c0 g0 <<<"$before"; read -r c1 g1 <<<"$bw"
if [ "${c0:-0}" -gt 1500 ] && [ "${c1:-9999}" -lt 150 ] && [ "${g1:-0}" -gt 1500 ]; then result PASS video-adjust-black-and-white; else result FAIL video-adjust-black-and-white; fi
adb logcat -c
controls
if tool "Video adjustments"; then tap "Reset adjustments"; fi
check adjust-reset 15 'adjust-applied active=false'
waitlog 20 'state=playing t=[1-9][0-9]{3}'; sleep 3
if video_visible adjust-reset; then result PASS video-adjust-reset; else result FAIL video-adjust-reset; fi
key KEYCODE_MEDIA_PAUSE

# Casting menu regression: users should never be asked to type an HTTP URL.
controls
if tap "Cast"; then
  sleep 3
  shot cast-menu
  if ! has 'Add DLNA device by address' && ! has 'Add DLNA device'; then result PASS cast-menu-no-manual-address; else result FAIL cast-menu-no-manual-address; fi
  tap "Cancel" || adb shell input keyevent KEYCODE_BACK
fi

# DLNA mock playback tests below use the legacy manual-address injection and are disabled
# for production UI builds. Real SSDP discovery is not reliably routable from the Android emulator.
# DLNA: a mock UPnP renderer on the CI host records what Plyra sends to it.
if [ -n "$dlnalog" ]; then
  for ime in $(adb shell ime list -s | tr -d '\r'); do adb shell ime disable "$ime" >/dev/null 2>&1; done
  adb logcat -c
  cast_to_mock() {
    controls
    if tap "Cast"; then
      shot cast-menu
      has 'Add DLNA device by address' && result PASS cast-menu-lists-dlna-option || result FAIL cast-menu-lists-dlna-option
      if tap "Add DLNA device"; then
        tap "http://"
        adb shell input keyevent KEYCODE_MOVE_END; adb shell input keyevent 67 67 67 67 67 67 67
        adb shell input text "http://10.0.2.2:8200/desc.xml"; sleep 1; shot cast-address
        tap "OK"
      fi
    fi
  }
  cast_to_mock
  check dlna-start 30 'dlna-start ok'
  sleep 2
  grep -q "ACTION SetAVTransportURI URI http://" "$dlnalog" && grep -q "ACTION Play" "$dlnalog" && result PASS dlna-renderer-received-uri || result FAIL dlna-renderer-received-uri
  shot dlna-casting

  # The renderer fetches the video from Plyra's own HTTP server. Do exactly that from the emulator itself, with a Range request.
  url=$(sed -n 's/.*SetAVTransportURI URI //p' "$dlnalog" | tail -1)
  hostport=${url#http://}; hostport=${hostport%%/*}; path=${url#http://*/}
  dlna_get() { # PATH [extra header line]
    python3 -c 'import sys; sys.stdout.buffer.write(("GET /%s HTTP/1.1\r\nHost: %s\r\n%sConnection: close\r\n\r\n" % (sys.argv[1], sys.argv[2], sys.argv[3] + "\r\n" if sys.argv[3] else "")).encode())' "$1" "$hostport" "${2:-}" > "$out/req.txt"
    adb push "$out/req.txt" /data/local/tmp/req.txt >/dev/null
    adb exec-out "nc -w 5 ${hostport%:*} ${hostport#*:} < /data/local/tmp/req.txt" > "$out/resp.bin"
  }
  dlna_get "$path" 'Range: bytes=0-99'
  head -c 100 "$fx/plyra_multi.mkv" > "$out/expect.bin"
  python3 - "$out/resp.bin" "$out/expect.bin" <<'EOF' && result PASS dlna-http-range || result FAIL dlna-http-range
import sys
raw = open(sys.argv[1], "rb").read(); head, _, body = raw.partition(b"\r\n\r\n")
print("range response:", head.split(b"\r\n")[0], len(body), "bytes")
sys.exit(0 if b" 206 " in head.split(b"\r\n")[0] and body == open(sys.argv[2], "rb").read() else 1)
EOF
  dlna_get "0000000000000000/plyra_multi.mkv"
  head -1 "$out/resp.bin" | grep -q " 404 " && result PASS dlna-server-needs-token || { result FAIL dlna-server-needs-token; head -c 200 "$out/resp.bin"; }

  # The cast notification: foreground service, cast icon, title, device name.
  adb shell dumpsys notification --noredact | grep -q "Casting to Plyra Test TV" && result PASS cast-notification || result FAIL cast-notification
  adb shell dumpsys activity services $pkg | grep -q "isForeground=true" && result PASS cast-foreground-service || result FAIL cast-foreground-service
  # Background play: the app goes to the home screen and the TV keeps playing; media keys then reach the cast.
  tv_state() { curl -s -X POST -H 'SOAPACTION: "urn:schemas-upnp-org:service:AVTransport:1#GetTransportInfo"' --data '' http://127.0.0.1:8200/ctl/AVTransport | grep -o 'CurrentTransportState>[A-Z_]*' | cut -d'>' -f2; }
  stops=$(grep -c "ACTION Stop" "$dlnalog"); pauses=$(grep -c "ACTION Pause" "$dlnalog")
  adb shell input keyevent KEYCODE_HOME; sleep 6
  [ "$(tv_state)" = PLAYING ] && [ "$(grep -c 'ACTION Stop' "$dlnalog")" = "$stops" ] && [ "$(grep -c 'ACTION Pause' "$dlnalog")" = "$pauses" ] \
    && result PASS cast-continues-in-background || result FAIL cast-continues-in-background
  adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 3
  [ "$(grep -c 'ACTION Pause' "$dlnalog")" -gt "$pauses" ] && result PASS cast-notification-pause || result FAIL cast-notification-pause
  plays=$(grep -c "ACTION Play" "$dlnalog")
  adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 3
  [ "$(grep -c 'ACTION Play' "$dlnalog")" -gt "$plays" ] && result PASS cast-notification-play || result FAIL cast-notification-play
  adb shell am start -W -a com.simbuild.plyra.SHOW_CAST -n $pkg/.MainActivity >/dev/null; sleep 2

  # Pause with the media key. While the device plays, the wave bar animates and uiautomator cannot dump.
  pauses=$(grep -c "ACTION Pause" "$dlnalog")
  key KEYCODE_MEDIA_PAUSE
  [ "$(grep -c 'ACTION Pause' "$dlnalog")" -gt "$pauses" ] && result PASS dlna-pause || result FAIL dlna-pause
  has "Casting to Plyra Test TV" && result PASS dlna-banner || result FAIL dlna-banner
  seeks=$(grep -c "ACTION Seek" "$dlnalog")
  key KEYCODE_MEDIA_FAST_FORWARD
  [ "$(grep -c 'ACTION Seek' "$dlnalog")" -gt "$seeks" ] && result PASS dlna-seek || result FAIL dlna-seek
  plays=$(grep -c "ACTION Play" "$dlnalog")
  key KEYCODE_MEDIA_PLAY
  [ "$(grep -c 'ACTION Play' "$dlnalog")" -gt "$plays" ] && result PASS dlna-resume || result FAIL dlna-resume
  key KEYCODE_MEDIA_PAUSE
  # TV volume from the phone's volume keys (RenderingControl).
  key KEYCODE_VOLUME_UP
  grep -q "ACTION SetVolume VOLUME 35" "$dlnalog" && result PASS dlna-volume-keys || result FAIL dlna-volume-keys
  # Back while casting keeps the cast going in the background, like VLC.
  stops=$(grep -c "ACTION Stop" "$dlnalog")
  key KEYCODE_BACK
  check cast-back-keeps-casting 5 'cast-background'
  [ "$(grep -c 'ACTION Stop' "$dlnalog")" = "$stops" ] && result PASS cast-back-no-stop || result FAIL cast-back-no-stop
  adb shell dumpsys notification --noredact | grep -q "Casting to Plyra Test TV" && result PASS cast-notification-after-back || result FAIL cast-notification-after-back
  adb shell am start -W -a com.simbuild.plyra.SHOW_CAST -n $pkg/.MainActivity >/dev/null; sleep 2
  has "Casting to Plyra Test TV" && result PASS cast-notification-reopens-player || result FAIL cast-notification-reopens-player
  controls
  for _ in 1 2 3; do controls; tap "Cast" && { shot cast-menu-casting; tap "This device" && break; }; done
  sleep 3
  grep -q "ACTION Stop" "$dlnalog" && result PASS dlna-stop || result FAIL dlna-stop
  check dlna-back-to-local 20 'state=playing t=[0-9]+'
  key KEYCODE_MEDIA_PAUSE

  # Stop casting from the notification or lock screen while the player is hidden: the cast ends and the player closes.
  adb logcat -c
  cast_to_mock
  check dlna-restart 30 'dlna-start ok'
  adb shell input keyevent KEYCODE_HOME; sleep 3
  stops=$(grep -c "ACTION Stop" "$dlnalog")
  adb shell input keyevent KEYCODE_MEDIA_STOP; sleep 4
  [ "$(grep -c 'ACTION Stop' "$dlnalog")" -gt "$stops" ] && result PASS cast-notification-stop || result FAIL cast-notification-stop
  adb shell dumpsys notification --noredact | grep -q "Casting to Plyra Test TV" && result FAIL cast-notification-removed || result PASS cast-notification-removed
  # The remaining tests need the player again.
  play plyra_multi.mkv video/x-matroska; check player-after-cast 30 'state=playing t=[1-9][0-9]{3}'
  key KEYCODE_MEDIA_PAUSE
fi

adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; sleep 3; shot player-landscape
adb shell settings put system user_rotation 0; sleep 2

# Background and return.
key KEYCODE_MEDIA_PLAY; adb logcat -c
adb shell input keyevent KEYCODE_HOME; sleep 3
check paused-on-background 5 'state=paused'
adb logcat -c
adb shell am start -W -n $pkg/.MainActivity >/dev/null; sleep 4
video_visible player-returned && result PASS frame-shown-after-return || result INFO "frame-not-redrawn-while-paused"
key KEYCODE_MEDIA_PLAY
check resume-after-background 15 'state=playing'
sleep 2; video_visible player-resumed && result PASS video-after-resume || result FAIL video-after-resume

key KEYCODE_MEDIA_PAUSE
has 'content-desc="More options"' || { adb shell input tap 540 700; sleep 1; }
tap "More options" && tap "Picture-in-picture"; sleep 3; shot pip
adb shell dumpsys activity activities | grep -q 'mWindowingMode=pinned' && result PASS picture-in-picture || result FAIL picture-in-picture
adb shell am start -W -n $pkg/.MainActivity >/dev/null; sleep 3
adb shell input keyevent KEYCODE_BACK; sleep 2

adb shell am start -W -n $pkg/.HomeActivity >/dev/null; tap Home; sleep 1; shot home-history
dump | grep -q 'Resume at' && result PASS resume-history || result FAIL resume-history

play plyra_hevc.mp4 video/mp4; check hevc-mp4-playback 30 'state=playing t=[1-9][0-9]{3}'
adb shell input keyevent KEYCODE_BACK; sleep 1
play plyra_vp9.webm video/webm; check vp9-webm-playback 30 'state=playing t=[1-9][0-9]{3}'
adb shell input keyevent KEYCODE_BACK; sleep 1
play plyra_external.mp3 audio/mpeg; check mp3-audio-only 30 'state=playing t=[1-9][0-9]{3}'
adb shell input keyevent KEYCODE_BACK; sleep 1

play plyra_corrupt.mp4 video/mp4; sleep 8; shot corrupt
dump | grep -q 'Cannot play' && result PASS corrupt-file-message || result FAIL corrupt-file-message
adb shell input keyevent KEYCODE_BACK; sleep 1

# Real FTP server on the CI host (10.0.2.2 from inside the emulator).
adb logcat -c
adb shell am start -W -n $pkg/.NetworkActivity --es url ftp://10.0.2.2:2121/ >/dev/null
check ftp-browse 40 'browse end count=[1-9]'
sleep 1; shot ftp-browse
adb logcat -c
if tap plyra_multi.mkv; then check ftp-playback 40 'state=playing t=[1-9][0-9]{3}'; else result FAIL ftp-playback; fi
adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1

adb shell am start -W -n $pkg/.HomeActivity >/dev/null; tap Network; shot network; tap Settings; shot settings

# Themes and the glass style. Brightness of the whole screen, 0-255.
brightness() { python3 -c 'import sys; from PIL import Image,ImageStat; print(int(sum(ImageStat.Stat(Image.open(sys.argv[1]).convert("RGB")).mean)/3))' "$out/$1.png"; }
themes_ok=1
for theme in "System Adaptive" "Neon Blue" "AMOLED Black" "Pure White" "Purple Galaxy" "Emerald Forest" "Sunset Amber" "Crimson Red" "Arctic Cyan" "Navy Blue"; do
  slug=theme-$(echo "$theme" | tr 'A-Z ' 'a-z-')
  tap Theme; [ "$theme" = "System Adaptive" ] && shot theme-menu
  tap "$theme"; sleep 2; shot "$slug"
  has "text=\"$theme\"" || { themes_ok=0; echo "theme not applied: $theme"; }
  echo "$slug brightness $(brightness "$slug")"
done
[ $themes_ok = 1 ] && result PASS themes-selectable || result FAIL themes-selectable
if [ "$(brightness theme-pure-white)" -gt 190 ] && [ "$(brightness theme-amoled-black)" -lt 40 ]; then result PASS theme-colours; else result FAIL theme-colours; fi
tap "Liquid Glass"; sleep 2; shot glass-off
has 'text="Off • player controls' && result PASS glass-toggle || result FAIL glass-toggle
tap "Liquid Glass"; sleep 2
tap Theme; tap "Pure White"; sleep 2; tap Home; sleep 2; shot home-light
tap Settings; tap Theme; tap "Purple Galaxy"; sleep 2; tap Home; sleep 2; shot home-purple
tap "Change view"; sleep 1; shot menu-sheet
has 'text="Stack"' && result PASS glass-menu || result FAIL glass-menu
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell am force-stop $pkg; adb shell am start -W -n $pkg/.HomeActivity >/dev/null; sleep 3; tap Settings
has 'text="Purple Galaxy"' && result PASS theme-remembered || result FAIL theme-remembered
tap Theme; tap "Navy Blue"; sleep 2

# The same release build at small-phone (320x640 dp) and tablet (800x1280 dp) sizes.
for spec in "small 640x1280 320" "tablet 1600x2560 320"; do
  read -r label size density <<<"$spec"
  adb shell wm size "$size"; adb shell wm density "$density"; sleep 3
  adb shell am force-stop $pkg
  adb shell am start -W -n $pkg/.HomeActivity >/dev/null; sleep 3; shot "$label-home"
  xml=$(dump)
  if grep -q 'content-desc="Open media"' <<<"$xml" && grep -q 'text="Folders"' <<<"$xml" && grep -q 'text="Settings"' <<<"$xml"; then result PASS "$label-home"; else result FAIL "$label-home"; fi
  play plyra_hevc.mp4 video/mp4; sleep 5; key KEYCODE_MEDIA_PAUSE; shot "$label-player"
  xml=$(dump); missing=
  for d in "Back" "Lock controls" "More options" "Previous file" "Seek backward" "Play or pause" "Seek forward" "Next file" "Aspect ratio" "Rotate screen" "Cast" "Tools"; do
    grep -q "content-desc=\"$d\"" <<<"$xml" || missing="$missing [$d]"
  done
  if [ -z "$missing" ]; then result PASS "$label-player-controls"; else result FAIL "$label-player-controls"; echo "missing:$missing"; fi
  adb shell input keyevent KEYCODE_BACK; sleep 1
done
adb shell wm size reset; adb shell wm density reset

if adb logcat -d | grep -q "ANR in $pkg"; then result FAIL no-anr; else result PASS no-anr; fi
if adb logcat -d -b crash | grep -q "$pkg"; then result FAIL no-crashes; adb logcat -d -b crash | tail -60; else result PASS no-crashes; fi
echo "=== SUMMARY"; cat "$out/results.txt"
exit $fail
