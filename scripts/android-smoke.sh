#!/usr/bin/env bash
# Black-box smoke test of the release APK on an emulator. Usage: android-smoke.sh APK FIXTURES OUTDIR
set -uo pipefail
apk="$1"; fx="$2"; out="$3"; mkdir -p "$out"
pkg=com.simbuild.plyra
fail=0
result() { echo "RESULT $1 $2" | tee -a "$out/results.txt"; [ "$1" = FAIL ] && fail=1; return 0; }
shot() { adb exec-out screencap -p > "$out/$1.png"; }
# waitlog SECONDS REGEX
waitlog() { for _ in $(seq "$1"); do adb logcat -d -s Plyra:* | grep -Eq "$2" && return 0; sleep 1; done; return 1; }
check() { if waitlog "$2" "$3"; then result PASS "$1"; else result FAIL "$1"; adb logcat -d -s Plyra:* | tail -8; fi; }
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb exec-out cat /sdcard/ui.xml; }
# tap TEXT-OR-DESCRIPTION
tap() {
  local xy
  xy=$(dump | python3 -c '
import re,sys
want=sys.argv[1]
for n in re.findall(r"<node [^>]*>", sys.stdin.read()):
    a=dict(re.findall(r"([\w-]+)=\"([^\"]*)\"", n))
    if want in (a.get("text"), a.get("content-desc")) or a.get("text","").startswith(want):
        x1,y1,x2,y2=map(int,re.findall(r"\d+",a["bounds"])); print((x1+x2)//2,(y1+y2)//2); break
' "$1")
  [ -n "$xy" ] || { echo "tap: '$1' not found"; return 1; }
  adb shell input tap $xy; sleep 1.5
}
play() { adb logcat -c; adb shell am start -W -a android.intent.action.VIEW -d "file:///sdcard/Movies/$1" -t "$2" -n $pkg/.MainActivity >/dev/null; }

adb root >/dev/null; sleep 3; adb wait-for-device
adb install -r "$apk" || { result FAIL install; exit 1; }
result PASS install
for p in READ_MEDIA_VIDEO READ_MEDIA_AUDIO; do adb shell pm grant $pkg android.permission.$p; done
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

adb logcat -c
adb shell am start -W -n $pkg/.HomeActivity >/dev/null; sleep 3; shot home
dump | grep -q 'Open a file' && result PASS home-screen || result FAIL home-screen
tap Library; sleep 2; shot library
dump | grep -q 'plyra_multi.mkv' && result PASS library-scan || result FAIL library-scan

# Playback from the library goes through content:// URIs.
adb logcat -c
if tap plyra_multi.mkv; then check library-content-uri-playback 30 'state=playing t=[1-9][0-9]{3}'; else result FAIL library-content-uri-playback; fi
check embedded-tracks-listed 15 'state=playing .*audio=3 spu=[2-9]'
sleep 2; shot player-portrait
adb shell input tap 500 700; sleep 1; shot player-controls

# Switch audio track and subtitle through the real menus.
dump | grep -q 'content-desc="Audio track"' || adb shell input tap 500 700
if tap "Audio track"; then shot audio-menu; tap "Track 2" && check audio-track-switch 10 'audio-selected' || result FAIL audio-track-switch; else result FAIL audio-track-switch; fi

adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; sleep 3; shot player-landscape
adb shell settings put system user_rotation 0; sleep 2

# Background and return.
adb shell input keyevent KEYCODE_HOME; sleep 3
check paused-on-background 5 'state=paused'
adb logcat -c
adb shell am start -W -n $pkg/.MainActivity >/dev/null; sleep 2
adb shell input keyevent KEYCODE_MEDIA_PLAY; adb shell input tap 500 700; sleep 1; tap "Play or pause"; sleep 2
check resume-after-background 15 'state=playing'
shot player-resumed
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

if adb logcat -d | grep -q "ANR in $pkg"; then result FAIL no-anr; else result PASS no-anr; fi
if adb logcat -d -b crash | grep -q "$pkg"; then result FAIL no-crashes; adb logcat -d -b crash | tail -60; else result PASS no-crashes; fi
echo "=== SUMMARY"; cat "$out/results.txt"
exit $fail
