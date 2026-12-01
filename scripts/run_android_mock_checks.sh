#!/usr/bin/env bash
# Runs fake Google endpoints and public offline speech only on a disposable emulator.
set -euo pipefail
shopt -s nullglob
pkg=com.saldovault.app
[[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
[[ $(adb shell getprop ro.product.cpu.abi | tr -d '\r') == x86_64 ]]
if adb shell pm list packages "$pkg" | grep -Fq "package:$pkg"; then
  echo 'Mock checks require a fresh disposable emulator' >&2
  exit 1
fi
app=(qa/debug/*x86_64*.apk)
test=(qa/instrumentation/*.apk)
[[ ${#app[@]} == 1 && ${#test[@]} == 1 ]]
adb install --no-incremental "${app[0]}"
adb install --no-incremental -t "${test[0]}"
runner="$pkg.test/$pkg.VaultTestRunner"
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable
[[ $(adb shell settings get global airplane_mode_on | tr -d '\r') == 1 ]]
run_suite() {
  local label="$1" tests="$2" test_filter="$3"
  timeout 600s adb shell am instrument -w -r "${@:4}" -e class "$test_filter" "$runner" | tee "mock-$label.log" || return 1
  grep -Eq "^OK [(]$tests test(s)?[)]" "mock-$label.log"
}
failed=0
adb shell pm clear "$pkg"
wav=third_party/whisper.cpp/bindings/go/samples/jfk.wav
echo "59dfb9a4acb36fe2a2affc14bacbee2920ff435cb13cc314a08c13f66ba7860e  $wav" | sha256sum -c
adb shell run-as "$pkg" mkdir -p files
adb shell -T "run-as $pkg sh -c 'cat > files/jfk-vendored.wav'" < "$wav"
run_suite speech-inference 1 "$pkg.BundledSpeechPhase#apkAssetTranscribesOfflineWithoutInstalledRecognitionFile" -e publicAudioFixture vendored || failed=1
run_suite local-file-picker 1 "$pkg.AndroidBackupFilePickerTest" || failed=1
adb shell pm clear "$pkg"
adb shell settings put system font_scale 1.4
accessibility="$pkg.AccessibilityDesignTest"
accessibility_methods=()
for method in pageAndSectionTitlesExposeHeadingSemantics primaryPagesHaveNamedActionsAndToggleStates navigationAndPeriodWordsStayWhole calendarDatesHaveSeparate48dpTouchAreas; do
  accessibility_methods+=("$accessibility#$method")
done
filter=$(IFS=,; echo "${accessibility_methods[*]}")
run_suite accessibility-large-text 4 "$filter" || failed=1
adb shell cmd window user-rotation lock 1
run_suite accessibility-landscape 1 "$accessibility#navigationAndPeriodWordsStayWhole" -e qaLandscape true || failed=1
adb shell cmd window user-rotation free
adb shell settings put system font_scale 1.0
exit "$failed"
