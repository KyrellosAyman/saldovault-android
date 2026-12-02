#!/usr/bin/env bash
set -euo pipefail

workdir="${1:?expected workflow working directory}"
pkg=com.saldovault.app
main=("$workdir"/owner-test/*x86_64*debug.apk)
test_suite=("$workdir"/owner-test/*androidTest.apk)
test "${#main[@]}" -eq 1 && test -f "${main[0]}"
test "${#test_suite[@]}" -eq 1 && test -f "${test_suite[0]}"
adb install -t "${main[0]}"
adb install -t "${test_suite[0]}"
suite=com.saldovault.app.test/com.saldovault.app.VaultTestRunner
log="$(mktemp)"
adb logcat -s SawtInAppTest DownloadManager > "$log" &
logger=$!
trap 'kill "$logger" 2>/dev/null || true; tail -80 "$log"; rm -f -- "$log"' EXIT
result="$(mktemp)"
adb shell am instrument -w -e runSawtInApp true \
    -e class com.saldovault.app.speech.SawtInAppSmokeTest "$suite" | tee "$result"
grep -Eq 'OK \(1 test\)' "$result"

if [[ ! -s "$workdir/sawt-qa/manifest.json" ]]; then
    echo "Model installation passed. Verified voice fixtures are unavailable, so offline speech was not tested." >&2
    exit 1
fi
adb shell "run-as $pkg mkdir -p no_backup/sawt-qa"
for input in "$workdir"/sawt-qa/*; do
    name="$(basename -- "$input")"
    adb shell -T "run-as $pkg sh -c 'cat > no_backup/sawt-qa/$name'" < "$input"
done
adb shell am instrument -w -e runSawtOwnerSmoke true \
    -e class com.saldovault.app.speech.SawtOwnerSmokeTest "$suite" | tee "$result"
grep -Eq 'OK \(1 test\)' "$result"
