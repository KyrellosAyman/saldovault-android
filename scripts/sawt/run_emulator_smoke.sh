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
adb shell "run-as $pkg mkdir -p no_backup/speech-model no_backup/sawt-qa"
adb shell -T "run-as $pkg sh -c 'cat > no_backup/speech-model/sawt-encoder-q8.gguf'" < "$workdir/sawt-model.gguf"
for input in "$workdir"/sawt-qa/*; do
    name="$(basename -- "$input")"
    adb shell -T "run-as $pkg sh -c 'cat > no_backup/sawt-qa/$name'" < "$input"
done
apk_log="$(mktemp)"
adb shell am instrument -w -e runSawtOwnerSmoke true \
    -e class com.saldovault.app.speech.SawtOwnerSmokeTest \
    com.saldovault.app.test/com.saldovault.app.VaultTestRunner | tee "$apk_log"
grep -Eq 'OK \(1 test\)' "$apk_log"
