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
  timeout "${4:-180}s" adb shell am instrument -w -r "${@:5}" -e class "com.saldovault.app.$suite" "$runner" | tee "$output" || return 1
  grep -Eq "^OK [(]$tests test(s)?[)]" "$output"
}
run_restore_boundary() {
  local stage="$1" label="ci-restore-$1" client ready=false
  local phase=com.saldovault.app.RestoreStagingPhase
  timeout 120s adb shell am instrument -w -r -e evaluationLabel "$label" -e commitStage "$stage" \
    -e class "$phase#prepareRestoreAtCommitBoundary" "$runner" >"restore-$stage-prepare.log" 2>&1 &
  client=$!
  for _ in {1..90}; do
    if adb shell run-as com.saldovault.app test -s "files/qa-clean01-$label-ready.json"; then ready=true; break; fi
    if ! kill -0 "$client" 2>/dev/null; then break; fi
    sleep 1
  done
  adb shell am force-stop com.saldovault.app || return 1
  wait "$client" || true
  cat "restore-$stage-prepare.log"
  [[ $ready == true ]] || return 1
  timeout 90s adb shell am instrument -w -r -e evaluationLabel "$label" -e commitStage "$stage" \
    -e class "$phase#verifyRecoveryInNewProcess" "$runner" | tee "restore-$stage-verify.log" || return 1
  grep -Eq '^OK [(]1 test[)]' "restore-$stage-verify.log"
}
run_sms_emulator() {
  local prefix=SmsDeviceFlowTest sender=+15551234567
  local body='Paid EGP 250 with debit card ending 4821 at LocalCafe QA'
  run_suite "$prefix#deniedHistoryDoesNotReadOrPost" sms-denied.log 1 || return 1
  adb shell pm grant com.saldovault.app android.permission.READ_SMS || return 1
  adb shell pm grant com.saldovault.app android.permission.RECEIVE_SMS || return 1
  run_suite "$prefix#prepareReceiverFixture" sms-prepare.log 1 || return 1
  adb emu sms send "$sender" "$body" || return 1
  run_suite "$prefix#verifyFirstPlatformMessageWasCaptured" sms-delivery.log 1 || return 1
  adb emu sms send "$sender" "$body" || return 1
  run_suite "$prefix#verifyDuplicateAndReadOnlyProviderImport" sms-duplicate.log 1
}
run_fresh_install_recovery() (
  local package=com.saldovault.app prefix=SecondDeviceRecoveryPhase
  local transfer source_key
  transfer=$(mktemp -d) || return 1
  finish_fixture() {
    adb shell cmd connectivity airplane-mode disable || true
    adb shell svc wifi enable || true
    adb shell svc data enable || true
    rm -rf -- "$transfer"
  }
  trap finish_fixture EXIT
  adb shell cmd connectivity airplane-mode enable || return 1
  adb shell svc wifi disable || return 1
  adb shell svc data disable || return 1
  run_suite "$prefix#exportSyntheticArchiveForCleanReleaseInstallation" clean-recovery-export.log 1 || return 1
  for file in second-device.svbackup source-key-check.aes; do
    adb exec-out run-as "$package" cat "files/qa-second-device/$file" >"$transfer/$file" || return 1
    [[ -s $transfer/$file ]] || return 1
  done
  source_key=$(adb shell run-as "$package" cat files/qa-second-device/source-key.sha256 | tr -d '\r') || return 1
  [[ $source_key =~ ^[a-f0-9]{64}$ ]] || return 1
  adb uninstall "$package.test" || return 1
  adb uninstall "$package" || return 1
  adb install --no-incremental "${app[0]}" || return 1
  adb install --no-incremental -t "${test[0]}" || return 1
  adb shell run-as "$package" mkdir -p files/qa-second-device || return 1
  for file in second-device.svbackup source-key-check.aes; do
    adb shell -T "run-as $package sh -c 'cat > files/qa-second-device/$file'" <"$transfer/$file" || return 1
  done
  run_suite "$prefix#recoverOnFreshInstallWithIndependentKey" clean-recovery-restore.log 1 180 -e sourceKeyHash "$source_key" || return 1
  adb shell am force-stop "$package" || return 1
  run_suite "$prefix#verifyRecoveryAfterProcessRestart" clean-recovery-cold.log 1 180 -e sourceKeyHash "$source_key"
)
run_real_voice_regression() (
  pkg=com.saldovault.app
  [[ -s qa/voice-regression/manifest.json ]] || return 1
  adb shell run-as "$pkg" mkdir -p files/voice-regression || return 1
  for input in qa/voice-regression/*; do
    name=$(basename "$input")
    [[ "$name" =~ ^(english|arabic[12]?|mixed[12]?)\.pcm$|^manifest\.json$ ]] || return 1
    adb shell -T "run-as $pkg sh -c 'cat > files/voice-regression/$name'" < "$input" || return 1
  done
  # The test must call the real offline decoder, not an online provider.
  trap 'adb shell svc wifi enable || true; adb shell svc data enable || true' EXIT
  adb shell svc wifi disable || return 1
  adb shell svc data disable || return 1
  run_suite VoiceSavedAudioRegressionTest real-speech-regression.log 7 1400 || return 1
)
failed=0
run_suite ManualAssetsPersistenceTest holdings-test.log 20 || failed=1
run_suite GoldGroupsUiTest gold-groups.log 1 || failed=1
run_suite AdaptiveInterfaceTest adaptive-interface.log 1 || failed=1
run_suite 'ManualHoldingsPageTest#goldNameFollowsWeightAndKaratWithoutANameField' gold-editor.log 1 || failed=1
# Run the regression before long feature suites; capture actual speech failures.
run_real_voice_regression || failed=1
run_suite DiaryDraftIntegrationTest diary-cleanup-test.log 6 240 || failed=1
adb shell pm clear com.saldovault.app
run_suite VoiceReviewScreenTest voice-review-ui.log 1 240 || failed=1
adb shell pm clear com.saldovault.app
run_suite 'speech.SpeechDecodeIsolationTest' speech-worker-test.log 4 180 || failed=1
run_suite DatabaseKeyRecoveryTest key-recovery-test.log 8 || failed=1
run_suite LedgerOrganizationPersistenceTest ledger-organization-test.log 4 || failed=1
run_suite UpdateProtocolTest update-protocol-test.log 3 || failed=1
run_suite LedgerOrganizationUiTest ledger-organization-ui-test.log 1 || failed=1
run_suite "DriveFolderContractTest#existingPrivateNamedFolderReusedAndSharedFolderRejected" private-drive-folder-test.log 1 || failed=1
run_suite ConfirmTransferTest transfer-test.log 9 || failed=1
run_suite ReportPdfTest pdf-test.log 2 || failed=1
run_suite SplitTemplatePersistenceTest split-template-test.log 2 || failed=1
run_suite ReimbursementPersistenceTest reimbursement-test.log 2 || failed=1
run_suite RecurringFundingTest recurrence-funding-test.log 8 420 || failed=1
run_suite HomeDashboardVisualPhase dashboard-test.log 1 || failed=1
mkdir -p dashboard-screens
for mode in en-light en-dark ar-light ar-dark; do
  for panel in home chart; do
    adb exec-out run-as com.saldovault.app cat "files/qa-home-dashboard/$mode-$panel.png" > "dashboard-screens/$mode-$panel.png" || failed=1
  done
done
adb shell pm clear com.saldovault.app
run_suite ReimbursementPageTest reimbursement-ui-test.log 1 || failed=1
run_suite PortableFeaturesTest portable-backup-test.log 40 540 || failed=1
run_suite 'BackupControlsTest#generatedKeyRequiresFullConfirmationInEnglishAndArabic' recovery-key-ui-test.log 1 180 || failed=1
run_suite 'BackupControlsTest#settingsOffersDriveAndEncryptedFilesWhenAmountsAreHidden' drive-entry-ui-test.log 1 180 || failed=1
run_suite RestoreJsonStrictTypesTest restore-types-test.log 11 || failed=1
run_restore_boundary before || failed=1
run_restore_boundary after || failed=1
run_suite LedgerStressPhase wallet-scale-test.log 15 600 || failed=1
run_suite 'AccessibilityDesignTest#pageAndSectionTitlesExposeHeadingSemantics' bilingual-heading-test.log 1 420 || failed=1
run_suite SpeechBoundaryTest offline-vad-test.log 1 || failed=1
run_suite VoiceNoteCaptureTest voice-note-limit-test.log 2 420 || failed=1
run_suite VoiceLanguageModeTest voice-language-selection-test.log 1 175 || failed=1
run_fresh_install_recovery || failed=1
run_sms_emulator || failed=1
exit "$failed"

