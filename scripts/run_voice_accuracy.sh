#!/usr/bin/env bash
set -euo pipefail
expected="${1:-25}"
[[ "$expected" == 25 || "$expected" == 76 ]]
pkg=com.saldovault.app
test_pkg="$pkg.test/$pkg.VaultTestRunner"
adb shell svc data disable
adb shell svc wifi disable
adb install qa/debug/*.apk
adb install qa/instrumentation/*.apk
adb shell run-as "$pkg" mkdir -p files/voice-accuracy
for file in qa/fixtures/*; do
    adb shell -T "run-as $pkg sh -c 'cat > files/voice-accuracy/${file##*/}'" < "$file"
done
mkdir -p qa/results
adb shell am instrument -w -r -e publicFixtureCount "$expected" -e class "$pkg.VoiceAccuracyPhase" "$test_pkg" | tee qa/results/instrumentation.log
adb exec-out run-as "$pkg" cat files/voice-accuracy-result.json > qa/results/voice-accuracy.json
grep -Eq '^OK \(1 test\)' qa/results/instrumentation.log
python3 scripts/report_voice_accuracy.py qa/results/voice-accuracy.json | tee qa/results/metrics.json
adb shell am instrument -w -r -e class "$pkg.VoiceLanguageModeTest" "$test_pkg" | tee qa/results/voice-language-ui.log
grep -Eq '^OK \(1 test\)' qa/results/voice-language-ui.log
