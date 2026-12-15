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

music_qa(){
  local prefix=$1 fails=0 any_playing=0
  local want_route=phone want_activity=com.opentune.MainActivity
  if [ "$MODE" = tv ]; then want_route=tv; want_activity=com.opentune.tv.MainActivity; fi
  adb logcat -c >/dev/null 2>&1 || true
  for vid in dQw4w9WgXcQ aqz-KE-bpKQ; do
    adb shell am start -n $PKG/casa.nuviofy.tv.MusicActivity --es jarvis_qa_music $vid >/dev/null 2>&1
    local ok=0 route_ok=0 i
    for i in $(seq 1 40); do
      adb logcat -d 2>/dev/null | grep -q "jarvis-music.*route=$want_route" && route_ok=1
      if adb logcat -d 2>/dev/null | grep -q "jarvis-music.*playing=true id=$vid"; then ok=1; break; fi
      sleep 1
    done
    shot $prefix-music-$vid 1
    if [ "$MODE" = tv ]; then key 22 1; key 20 1; shot $prefix-music-$vid-dpad 1; fi
    local top=$(adb shell dumpsys activity activities 2>/dev/null | grep -m1 -E 'topResumedActivity|ResumedActivity' || true)
    echo "music top activity: $top" >>"$OUT/log.txt"
    case "$top" in *"$want_activity"*) ;; *) route_ok=0 ;; esac
    [ $ok = 1 ] && any_playing=1
    if [ $route_ok = 1 ]; then echo "MUSIC_QA_PASS $vid route=$want_route playing=$ok" >>"$OUT/log.txt"; else echo "MUSIC_QA_FAIL $vid route_ok=$route_ok playing_ok=$ok want=$want_route/$want_activity" >>"$OUT/log.txt"; fails=1; fi
    key 4 2
  done
  adb logcat -d 2>/dev/null | grep "jarvis-music" >>"$OUT/log.txt" || true
  if [ $fails = 0 ] && [ $any_playing = 1 ]; then echo "MUSIC_QA_PASS_ALL" >>"$OUT/log.txt"; else echo "MUSIC_QA_FAIL_ALL any_playing=$any_playing" >>"$OUT/log.txt"; QA_FAILS=$(( ${QA_FAILS:-0} + 1 )); fi
  key 4 2
}
# --- Log-marker assertions (TV Play path) -----------------------------------
# The C core mirrors stdout to logcat and prints "[qa] ..." markers from
# app.c (detail-open / detail-play / stream-chosen / playback-proven /
# deeplink). Screenshots alone cannot prove Play worked: a still frame of a
# spinner, an error card and a paused player look alike, and home row order
# is async so "first poster" is not a known title. Assert on markers, keep
# screenshots as evidence. FAILs make qa.sh exit non-zero at the end.
QA_FAILS=0
marker_count(){ adb logcat -d 2>/dev/null | grep -c -E "$1" || true; }
# wait_marker <regex> <timeout_s> <baseline_count>: 0 when a NEW match appears.
wait_marker(){ local re=$1 t=$2 base=${3:-0} i=0
  while [ $i -lt "$t" ]; do
    [ "$(marker_count "$re")" -gt "$base" ] && return 0
    sleep 1; i=$((i+1))
  done
  [ "$(marker_count "$re")" -gt "$base" ]; }
assert_pass(){ echo "QA-ASSERT PASS $1 ${2:-}" | tee -a "$OUT/log.txt"; }
assert_warn(){ echo "QA-ASSERT WARN $1 ${2:-}" | tee -a "$OUT/log.txt"; }
assert_fail(){ QA_FAILS=$((QA_FAILS+1)); echo "QA-ASSERT FAIL $1 ${2:-}" | tee -a "$OUT/log.txt"; }
# Last matching logcat line, for recording what was actually chosen/opened.
marker_last(){ adb logcat -d 2>/dev/null | grep -E "$1" | tail -1; }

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
  music_qa 16h
  # Settings
  tap 0.07 0.965 4; shot 16g-domov-again 1
  tap 0.93 0.965 4; shot 17-nastavenia 2; alive settings
else
  # TV login: system "Viewing full screen / Got it" dialog covers the QR and
  # eats the D-pad; its button sits at ~0.70,0.34 (2026-12-15 QA missed it).
  tap 0.70 0.34 2
  # Guest is the LAST login pill in every session state (login.c qrN/qrConvidado:
  # 1..4 pills depending on server state) and Down clamps at the bottom, so
  # Down x3 lands on "Pokracovat bez uctu" whether the QR code arrived or not.
  key 20 1; key 20 1; key 20 1; shot 02-login-guest-focus 1
  key 23 14; shot 03-home 4; alive home
  sleep 9; shot 04-home-hero-rotated 1
  # Dismiss first-run onboarding cards (log tip, Salvos, novidades chain):
  # they are modal and eat the D-pad (app.c event priority). Back closes one
  # card at a time; on bare home Back only ARMS exit for 3 s (home.c), so
  # space the presses >3 s apart -- a faster loop would exit the app once
  # the cards run out. 6 presses covers the chain seen on fresh installs.
  for i in 1 2 3 4 5 6; do key 4 4; done
  shot 04b-onboarding-dismissed 1
  # Explore content with D-pad: hero -> first row -> second poster -> detail.
  # Row order/content is whatever the catalogs returned, so this only proves
  # navigation + that OK opens *a* detail and Play is reachable; the strict
  # playback assertion is the test-addon title below.
  base_open=$(marker_count '\[qa\] detail-open')
  key 20 2; shot 05-home-down 1
  key 22 2; shot 06-home-right 1
  key 23 1
  if wait_marker '\[qa\] detail-open' 15 "$base_open"; then
    assert_pass tv-home-ok-detail "$(marker_last '\[qa\] detail-open')"
  else
    assert_warn tv-home-ok-detail "no detail-open marker (focus/cards?)"
  fi
  shot 07-detail 2; alive detail
  base_play=$(marker_count '\[qa\] detail-play')
  key 23 1
  if wait_marker '\[qa\] detail-play' 15 "$base_play"; then
    assert_pass tv-detail-ok-play "$(marker_last '\[qa\] detail-play')"
  else
    assert_warn tv-detail-ok-play "OK on detail did not hit Play"
  fi
  # Arbitrary title may have no/dead sources: give auto-selection a chance,
  # record the outcome, never fail the run on somebody else's addon.
  if wait_marker '\[qa\] playback-proven' 30 0; then
    assert_pass tv-arbitrary-playback "$(marker_last '\[qa\] playback-proven')"
  else
    assert_warn tv-arbitrary-playback "no playback-proven in 30s: $(marker_last '\[qa\] stream-chosen')"
  fi
  shot 08-play 1; alive play
  key 4 3; shot 09-after-back 1
  key 4 3; shot 10-home-again 1
  # --- Deterministic Play test: QA test addon, Big Buck Bunny tt1254207 ---
  # Do NOT navigate by poster position: after the section above, home focus
  # is restored to the previously opened poster (home.c posAplicarTabela),
  # so the old "Down, OK" opened the NEXT row's title, and catalog row order
  # is async anyway. Open the exact title via the IMDb deeplink the manifest
  # actually declares (https://www.imdb.com/title/<id>/; the earlier
  # nuvio-legacy://play/... scheme matches no intent-filter and did nothing).
  # Explicit component avoids a browser/chooser. deeplinkAbrir closes any
  # player/detail left over from above, so the start state is known.
  # Fixture streams (qa/test-addon): dead 2160p CZ (404 on the QA server),
  # playable 1080p EN, playable 720p CZ dabing, playable 480p CZ dabing --
  # full-length files, because the old 10 s clip vs "10 min" runtime was
  # discarded by the duration-fit/warning-clip rules and failovered away
  # even when it played. Expected: dead CZ fails verification/failover,
  # then CZ/SK preference picks 720p CZ over 1080p EN.
  base_dl=$(marker_count '\[qa\] deeplink')
  base_open=$(marker_count '\[qa\] detail-open.*tt1254207')
  adb shell am start -n $PKG/casa.nuviofy.tv.NuvioActivity \
    -a android.intent.action.VIEW \
    -d 'https://www.imdb.com/title/tt1254207/' >>"$OUT/log.txt" 2>&1
  if wait_marker '\[qa\] deeplink' 20 "$base_dl"; then
    assert_pass tv-test-deeplink "$(marker_last '\[qa\] deeplink')"
  else
    assert_fail tv-test-deeplink "deeplink never reached the C core"
  fi
  if wait_marker '\[qa\] detail-open.*tt1254207' 40 "$base_open"; then
    assert_pass tv-test-detail "$(marker_last '\[qa\] detail-open')"
  else
    assert_fail tv-test-detail "Big Buck Bunny detail did not open"
  fi
  shot 10b-test-detail 2; alive test-detail
  # OK must hit Play (initial detail focus). Assert the marker, not pixels.
  base_play=$(marker_count '\[qa\] detail-play.*tt1254207')
  base_proven=$(marker_count '\[qa\] playback-proven')
  base_chosen=$(marker_count '\[qa\] stream-chosen')
  key 23 1
  if wait_marker '\[qa\] detail-play.*tt1254207' 15 "$base_play"; then
    assert_pass tv-test-play "$(marker_last '\[qa\] detail-play')"
  else
    assert_fail tv-test-play "OK on BBB detail did not hit Play (initial focus?)"
    shot 10c-test-play-fail 1
  fi
  # Auto-selection: addon wait (<=10 s cap) + verification + failover from
  # the dead 2160p candidate. If "choose source on Play" is on, a sheet
  # intercepts instead (detail-play manual=1): one OK picks its focused
  # (first/remembered) source. Only press that OK when nothing was chosen
  # and nothing is playing yet -- OK in the player would pause it.
  if ! wait_marker '\[qa\] playback-proven' 60 "$base_proven"; then
    if [ "$(marker_count '\[qa\] stream-chosen')" -le "$base_chosen" ]; then
      echo "no stream chosen in 60s; OK once (source sheet?) " >>"$OUT/log.txt"
      shot 10c-test-sheet-or-stuck 1
      key 23 1
      wait_marker '\[qa\] playback-proven' 45 "$base_proven" || true
    fi
  fi
  if [ "$(marker_count '\[qa\] playback-proven')" -gt "$base_proven" ]; then
    assert_pass tv-test-playback "$(marker_last '\[qa\] playback-proven')"
  else
    assert_fail tv-test-playback "no playback-proven: $(marker_last '\[qa\] stream-chosen')"
  fi
  chosen_line=$(marker_last '\[qa\] stream-chosen')
  echo "chosen: $chosen_line" >>"$OUT/log.txt"
  case "$chosen_line" in
    *"CZ dabing"*|*"SK dabing"*|*"CZ titulky"*|*"SK titulky"*)
      assert_pass tv-test-czsk-preference "$chosen_line" ;;
    "")
      assert_fail tv-test-czsk-preference "no stream was chosen at all" ;;
    *)
      # Ranking (streams.c/fonteregra) is upstream, not in the overlay, and
      # may follow the app/device language (emulator is en-US, guest never
      # picked Slovenčina): record it loudly instead of failing playback.
      assert_warn tv-test-czsk-preference "chosen is not CZ/SK: $chosen_line" ;;
  esac
  # Screenshot while it is actually playing (full-length file, still on),
  # then again 5 s later so the position visibly advanced.
  shot 10c-test-play 1; alive test-play
  sleep 5; shot 10c2-test-playing 1
  key 4 3; key 4 3; shot 10d-test-back 1
  # Side menu: Left walks to column 0, then opens the rail; Left inside the
  # rail is a no-op (menu.c), so repeating it is safe from any column.
  for i in 1 2 3 4 5 6 7 8 9 10; do key 21 1; done
  shot 11-menu 1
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
  music_qa 16
fi
adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true
grep -E "FATAL EXCEPTION|AndroidRuntime.*$PKG|signal 11|SIGSEGV" "$OUT/logcat.txt" >>"$OUT/log.txt" || echo "no crash markers" >>"$OUT/log.txt"
grep -E '\[qa\] (deeplink|detail-open|detail-play|stream-chosen|playback-proven)' "$OUT/logcat.txt" >>"$OUT/log.txt" || echo "no [qa] markers" >>"$OUT/log.txt"
echo "QA-ASSERT summary fails=$QA_FAILS" >>"$OUT/log.txt"
ls -la "$OUT" >>"$OUT/log.txt"
cat "$OUT/log.txt"
# Non-zero when a TV Play assertion failed, so CI shows red instead of a
# green run with screenshots of a spinner. Artifacts/branch push are
# if:always() in jarvis-qa.yml, so evidence is still uploaded.
[ "$QA_FAILS" -eq 0 ]
