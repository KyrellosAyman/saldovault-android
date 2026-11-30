#!/usr/bin/env bash
# Runs only on a disposable test emulator.
set -euo pipefail
shopt -s globstar nullglob
app=(qa/**/*x86_64*debug*.apk)
test=(qa/**/*androidTest*.apk)
[[ ${#app[@]} == 1 && ${#test[@]} == 1 ]]
adb install "${app[0]}"
adb install -t "${test[0]}"
runner=com.saldovault.app.test/com.saldovault.app.VaultTestRunner
run_suite() {
  local suite="$1" output="$2" tests="$3"
  adb shell am instrument -w -r -e class "com.saldovault.app.$suite" "$runner" | tee "$output"
  grep -Eq "^OK [(]$tests test(s)?[)]" "$output"
}
run_suite DatabaseKeyRecoveryTest key-recovery-test.log 7
run_suite ManualAssetsPersistenceTest holdings-test.log 18
run_suite ConfirmTransferTest transfer-test.log 8
run_suite HomeDashboardVisualPhase dashboard-test.log 1
