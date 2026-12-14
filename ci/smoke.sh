#!/usr/bin/env bash
# Emulator smoke runner: never lose logs/screenshots on failure.
set +e
NAME="${1:-phone}"
if [ "$NAME" = "tv" ]; then
  adb shell wm size 1920x1080
  adb shell wm density 320
fi
./gradlew :app:connectedFullDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.nuvio.tv.smoke.JarvisSmokeTest \
  --max-workers=1 --no-parallel -Dorg.gradle.jvmargs='-Xmx10240m -XX:MaxMetaspaceSize=1024m' -Dkotlin.daemon.jvmargs='-Xmx2048m' \
  --stacktrace > smoke-gradle.log 2>&1
CODE=$?
tail -120 smoke-gradle.log
if [ "$CODE" -ne 0 ]; then
  grep -E "FAILED|error:|OutOfMemory|GC overhead|Dex|What went wrong|Execution failed|AssertionError|No tests" smoke-gradle.log | tail -8 | while IFS= read -r line; do
    echo "::error title=smoke-$NAME::${line:0:300}"
  done
  tail -5 smoke-gradle.log | while IFS= read -r line; do
    echo "::error title=smoke-$NAME-tail::${line:0:300}"
  done
fi
mkdir -p "smoke-$NAME"
adb pull /sdcard/Android/data/com.tomidevlab.nuviojarvis.debug/files/smoke "smoke-$NAME/device" \
  || adb pull /sdcard/Android/data/com.tomidevlab.nuviojarvis/files/smoke "smoke-$NAME/device" \
  || true
cp smoke-gradle.log "smoke-$NAME/" || true
cp -r app/build/reports/androidTests "smoke-$NAME/reports" || true
cp -r app/build/outputs/androidTest-results "smoke-$NAME/results" || true
exit $CODE
