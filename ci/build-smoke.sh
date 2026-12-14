#!/usr/bin/env bash
set +e
./gradlew :app:assembleFullDebugAndroidTest :app:assembleFullDebug \
  --max-workers=1 --no-parallel -Dorg.gradle.jvmargs='-Xmx8192m -XX:MaxMetaspaceSize=1024m' -Dkotlin.daemon.jvmargs='-Xmx2048m' \
  --stacktrace > smoke-build.log 2>&1
CODE=$?
tail -60 smoke-build.log
if [ "$CODE" -ne 0 ]; then
  grep -E "^e: |FAILED|error:|OutOfMemory|What went wrong|Execution failed" smoke-build.log | tail -8 | while IFS= read -r line; do
    echo "::error title=smoke-build::${line:0:300}"
  done
fi
find app/build/outputs/apk -name "*.apk" -exec ls -lh {} \; || true
exit $CODE
