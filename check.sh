#!/usr/bin/env bash
# Runs every check with short output. Use before each commit.
#   ./check.sh        unit tests, debug build, lint errors
#   ./check.sh stop   also stops the Gradle daemon afterwards (frees about 3 GB)
cd "$(dirname "$0")/App" || exit 1
log=$(mktemp)
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --console=plain -q >"$log" 2>&1
status=$?
if [ $status -eq 0 ]; then
  tests=$(grep -ho '<testcase ' app/build/test-results/testDebugUnitTest/*.xml | wc -l)
  echo "OK: $tests tests passed, app built, no lint errors"
  echo "APK: App/app/build/outputs/apk/debug/app-debug.apk"
else
  echo "FAILED:"
  grep -E '^e: |error:|Error:| FAILED|AssertionError|went wrong|^> ' "$log" | sort -u | head -30
  echo "Full log: $log"
fi
[ "$1" = stop ] && ./gradlew --stop >/dev/null
exit $status
