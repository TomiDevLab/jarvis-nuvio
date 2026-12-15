#!/bin/bash
# Jarvis QA: drive the app on an emulator, screenshot every screen.
# Usage: qa.sh <phone|tv> <apk> <outdir>
set -u
MODE=$1; APK=$2; OUT=$3
mkdir -p "$OUT"
PKG=com.tomidevlab.jarvis
adb wait-for-device
# System 'Viewing full screen / Got it' dialog eats the D-pad on emulators.
adb shell settings put secure immersive_mode_confirmations confirmed || true
SIZE=$(adb shell wm size | sed -n 's/.*: \([0-9]*\)x\([0-9]*\)/\1 \2/p' | tail -1)
W=${SIZE% *}; H=${SIZE#* }
echo "screen ${W}x${H} mode=$MODE" | tee "$OUT/log.txt"
shot(){ sleep "${2:-2}"; adb exec-out screencap -p > "$OUT/$1.png"; echo "shot $1" >>"$OUT/log.txt"; }
tap(){ # fractions of width/height
  local x=$(python3 -c "print(int($W*$1))") y=$(python3 -c "print(int($H*$2))")
  adb shell input swipe "$x" "$y" "$x" "$y" 150; sleep "${3:-2}"; }
key(){ adb shell input keyevent "$1"; sleep "${2:-1}"; }
alive(){ adb shell pidof $PKG >/dev/null 2>&1 && echo "alive $1" >>"$OUT/log.txt" || echo "DEAD $1" >>"$OUT/log.txt"; }

adb install -r "$APK" >>"$OUT/log.txt" 2>&1 || { echo INSTALL_FAIL >>"$OUT/log.txt"; exit 1; }
if [ "$MODE" = tv ]; then adb shell am start -n $PKG/casa.nuviofy.tv.NuvioActivity --ez jarvis_qa_tv true; else adb shell am start -n $PKG/casa.nuviofy.tv.NuvioActivity; fi >>"$OUT/log.txt" 2>&1
sleep 12; shot 01-login 1; alive login
if [ "$MODE" = tv ]; then adb shell input tap 1780 260; sleep 2; else tap 0.855 0.268 2; fi
tap 0.12 0.195 2   # dismiss possible ANR 'Wait'
shot 01b-login-after-dialog 1

if [ "$MODE" = phone ]; then
  # Guest button: last pill under QR/code/buttons. Try likely spots, checking
  # whether the bottom menu appeared via screenshot file size change is not
  # reliable, so tap once at the designed position.
  tap 0.50 0.505 3; shot 01c-guest-tap 1; key 20 1; key 20 1; key 20 1; key 23 14
  shot 02-home 4; alive home
  sleep 9; shot 03-home-hero-rotated 1
  # First-run onboarding cards (log tip + Salvos explainer) are modal and eat
  # every tap until dismissed; Back closes each. Without this the menu/poster
  # taps below hit the modal shield and never reach home (2026-12-15 QA).
  key 4 2; key 4 2; shot 03b-onboarding-dismissed 1
  # Bottom menu: Domov Filmy Serialy TV Music YouTube Nastavenia
  tap 0.21 0.965 4; shot 04-filmy 2
  tap 0.36 0.965 4; shot 05-serialy 2
  tap 0.50 0.965 4; shot 06-livetv 2
  tap 0.07 0.965 4; shot 07-domov 2
  # Detail: tap first poster row
  tap 0.18 0.38 5; shot 08-detail 2; alive detail
  # Play button on detail
  tap 0.17 0.305 8; shot 09-play 2; alive play
  key 4 3; shot 10-after-back 1
  key 4 3; key 4 3; key 4 3
  tap 0.07 0.965 4; shot 10b-domov-again 1
  # Music
  tap 0.64 0.965 8; shot 11-music 2; alive music
  tap 0.50 0.30 6; shot 12-music-play 2; alive music-play
  tap 0.86 0.035 3; key 4 3; shot 13-music-back 1
  # YouTube
  tap 0.79 0.965 8; shot 14-youtube 2; alive youtube
  tap 0.50 0.19 8; shot 15-youtube-play 2; alive youtube-play
  key 4 3; shot 16-youtube-back 1
  tap 0.86 0.035 3; shot 16b-youtube-exit 1
  # Play stream selection via QA test addon (deeplink to Big Buck Bunny)
  tap 0.07 0.965 6; shot 16c-test-home 1
  tap 0.18 0.32 6; shot 16c-test-detail 2
  tap 0.15 0.31 10; shot 16d-test-play 2; alive test-play
  key 4 3; key 4 3; shot 16e-test-back 1
  # YouTube playback: 3 known videos via QA deeplink, log must show playing
  for vid in dQw4w9WgXcQ aqz-KE-bpKQ e-ORhEE9VVg; do
    adb shell am start -n $PKG/casa.nuviofy.tv.YouTubeActivity --es jarvis_qa_video $vid >/dev/null 2>&1
    sleep 12; shot 16f-yt-$vid 1
    adb shell input keyevent 4; sleep 2
  done
  adb logcat -d | grep "jarvis-yt" >>"$OUT/log.txt" || echo "no jarvis-yt log" >>"$OUT/log.txt"
  # Settings
  tap 0.07 0.965 4; shot 16g-domov-again 1
  tap 0.93 0.965 4; shot 17-nastavenia 2; alive settings
else
  # TV login: system "Viewing full screen / Got it" dialog covers the QR and
  # eats the D-pad; its button sits at ~0.70,0.34 (2026-12-15 QA missed it).
  tap 0.70 0.34 2
  # Focus starts on Copy; Down x2 -> "Pokracovat bez uctu" (guest), OK.
  key 20 1; key 20 1; key 20 1; shot 02-login-guest-focus 1
  key 23 14; shot 03-home 4; alive home
  sleep 9; shot 04-home-hero-rotated 1
  # Dismiss first-run onboarding cards (log tip + Salvos explainer), as phone.
  key 4 2; key 4 2; shot 04b-onboarding-dismissed 1
  # Explore content with D-pad
  key 20 2; shot 05-home-down 1
  key 22 2; shot 06-home-right 1
  key 23 5; shot 07-detail 2; alive detail
  key 23 8; shot 08-play 2; alive play
  key 4 3; shot 09-after-back 1
  key 4 3; shot 10-home-again 1
  # Play stream selection via QA test addon
  key 20 2; key 23 6; shot 10b-test-detail 2
  key 23 12; shot 10c-test-play 2; alive test-play
  key 4 3; key 4 3; shot 10d-test-back 1
  # Side menu: Left to open, Down through items screenshotting
  key 21 2; shot 11-menu 1
  for i in 1 2 3 4 5 6 7 8 9 10 11; do key 20 1; done
  shot 12-menu-bottom 1
  key 23 8; shot 13-menu-last-open 2; alive menu-last
  key 4 3
  key 21 2
  for i in 1 2 3 4 5 6 7 8 9 10 11; do key 19 1; done
  shot 14-menu-top 1
  for vid in dQw4w9WgXcQ aqz-KE-bpKQ; do
    adb shell am start -n $PKG/casa.nuviofy.tv.YouTubeActivity --es jarvis_qa_video $vid >/dev/null 2>&1
    sleep 12; shot 15-yt-$vid 1
    adb shell input keyevent 4; sleep 2
  done
  adb logcat -d | grep "jarvis-yt" >>"$OUT/log.txt" || echo "no jarvis-yt log" >>"$OUT/log.txt"
fi
adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true
grep -E "FATAL EXCEPTION|AndroidRuntime.*$PKG|signal 11|SIGSEGV" "$OUT/logcat.txt" >>"$OUT/log.txt" || echo "no crash markers" >>"$OUT/log.txt"
ls -la "$OUT" >>"$OUT/log.txt"
cat "$OUT/log.txt"
