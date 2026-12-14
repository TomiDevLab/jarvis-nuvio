#!/usr/bin/env bash
# Emulator smoke runner: APKs are built before the emulator starts
# (dexing next to a running emulator OOM-killed the runner).
set +e
NAME="${1:-phone}"
if [ "$NAME" = "tv" ]; then
  adb shell wm size 1920x1080
  adb shell wm density 320
fi
APP_APK=$(find app/build/outputs/apk/full/debug -name "*x86_64*.apk" | head -1)
[ -z "$APP_APK" ] && APP_APK=$(find app/build/outputs/apk/full/debug -name "*universal*.apk" | head -1)
TEST_APK=$(find app/build/outputs/apk/androidTest/full/debug -name "*.apk" | head -1)
echo "APP_APK=$APP_APK TEST_APK=$TEST_APK"
adb install -r -t "$APP_APK" > smoke-install.log 2>&1; echo "install app: $?"
adb install -r -t "$TEST_APK" >> smoke-install.log 2>&1; echo "install test: $?"
cat smoke-install.log
adb shell am instrument -w -e class com.nuvio.tv.smoke.JarvisSmokeTest,com.nuvio.tv.smoke.UpdateDialogTapTest \
  com.tomidevlab.nuviojarvis.test/androidx.test.runner.AndroidJUnitRunner > smoke-instrument.log 2>&1
cat smoke-instrument.log
CODE=1
grep -q "^OK (" smoke-instrument.log && CODE=0
if [ "$CODE" -ne 0 ]; then
  grep -E "INSTRUMENTATION|FAILURES|AssertionError|Exception|Error:|Caused by|No known|died|Unable|not found|INSTALL" smoke-instrument.log smoke-install.log | head -8 | while IFS= read -r line; do
    echo "::error title=smoke-$NAME::${line:0:300}"
  done
  tail -8 smoke-instrument.log | while IFS= read -r line; do
    echo "::error title=smoke-$NAME-tail::${line:0:300}"
  done
fi
mkdir -p "smoke-$NAME"
adb pull /sdcard/Android/data/com.tomidevlab.nuviojarvis/files/smoke "smoke-$NAME/device" || true
cp smoke-install.log smoke-instrument.log smoke-build.log "smoke-$NAME/" || true
exit $CODE
# trigger smoke after test compile fix
