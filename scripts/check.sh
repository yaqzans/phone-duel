#!/bin/bash
# Tests, lint and APK in one go, then a short summary. Pass "quick" to only compile and check the screens.
cd "$(dirname "$0")/.."
export GRADLE_USER_HOME="$(pwd -W)/.gradle-home"
if [ "$1" = quick ]; then set -- testDebugUnitTest --tests '*ScreensTest*'; else set -- testDebugUnitTest lintDebug assembleRelease; fi
SECONDS=0
./gradlew --console=plain --continue "$@" > runs/build.log 2>&1; R=$?; echo "exit $R in ${SECONDS}s"
grep -E "^e: |FAILED|What went wrong|^BUILD" -A1 runs/build.log | head -30
grep -ho '<testsuite [^>]*' app/build/test-results/testDebugUnitTest/*.xml | sed -E 's/.*name="[^"]*\.([A-Za-z]+)" tests="([0-9]+)".*failures="([0-9]+)" errors="([0-9]+)".*/\1 tests=\2 fail=\3 err=\4/'
grep -ho '<failure message="[^"]*' app/build/test-results/testDebugUnitTest/*.xml | cut -c1-6000 | sed 's/&#10;/\n/g' | head -60
exit $R
