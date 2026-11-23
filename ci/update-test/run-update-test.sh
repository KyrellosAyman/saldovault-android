#!/usr/bin/env bash
# v5 - real in-place update test on a booted emulator. Fail-closed on every step.
# Old APK installed -> fixtures seeded via in-process Room/SQLCipher instrumentation
# -> in-place update (adb install -r) -> fixtures verified, no reseed, no data wipe,
# no key access, stock runner (no onboarding bypass). Screenshots are device-level
# evidence only: MainActivity is never launched, so no app-UI claims are made.
set -euo pipefail

PKG=com.saldovault.app
TEST_PKG=com.saldovault.app.test
RUNNER="${TEST_PKG}/androidx.test.runner.AndroidJUnitRunner"
: "${OLD_APK:?path to old (dev11) APK}" "${NEW_APK:?path to new APK}" "${TEST_APK:?path to androidTest APK}" "${OUT_DIR:?artifact output dir}"
: "${EXPECTED_OLD_VERSION_CODE:=11}" "${EXPECTED_NEW_VERSION_CODE:=25}"
APKSIGNER="${APKSIGNER_BIN:-apksigner}"
mkdir -p "$OUT_DIR"

echo "== device =="
adb wait-for-device
while [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" != "1" ]; do sleep 2; done
ABI=$(adb shell getprop ro.product.cpu.abi | tr -d '\r')
SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
echo "ABI=$ABI SDK=$SDK" | tee "$OUT_DIR/device.txt"

cert_digest() { # $1=apk -> fails on any verifier error, prints the signer cert SHA-256
  local out
  if ! out=$("$APKSIGNER" verify --print-certs "$1" 2>&1); then
    echo "FAIL: apksigner verify errored on $1"; echo "$out"; exit 1
  fi
  if echo "$out" | grep -q "DOES NOT VERIFY"; then
    echo "FAIL: signature does not verify on $1"; echo "$out"; exit 1
  fi
  echo "$out" | grep 'Signer #1 certificate SHA-256 digest:' | head -1 | awk '{print $NF}'
}

echo "== signer parity (all three APKs must share the run-scoped ephemeral CI cert) =="
OLD_CERT=$(cert_digest "$OLD_APK")
NEW_CERT=$(cert_digest "$NEW_APK")
TEST_CERT=$(cert_digest "$TEST_APK")
{ echo "old:  $OLD_CERT"; echo "new:  $NEW_CERT"; echo "test: $TEST_CERT"; } | tee "$OUT_DIR/certs.txt"
[ -n "$OLD_CERT" ] && [ "$OLD_CERT" = "$NEW_CERT" ] && [ "$NEW_CERT" = "$TEST_CERT" ] || { echo "FAIL: signer mismatch across APKs"; exit 1; }

pm_meta() { adb shell dumpsys package "$PKG" | grep -E 'versionCode|versionName|firstInstallTime|lastUpdateTime' | tr -d '\r'; }

run_test() { # $1=method $2=tag ; fail closed on runner errors and crashes
  local method
  method="$1"
  local tag
  tag="$2"
  local out
  out="$OUT_DIR/instrument-$tag.txt"
  adb logcat -c
  set +e
  adb shell am instrument -w -e class "${PKG}.CiUpdateFixtureTest#${method}" "$RUNNER" >"$out" 2>&1
  set -e
  adb logcat -d >"$OUT_DIR/logcat-$tag.txt"
  cat "$out"
  grep -q "OK (1 test)" "$out" || { echo "FAIL: instrumentation did not report OK for $method"; exit 1; }
  grep -q "INSTRUMENTATION_STATUS_CODE: 0" "$out" || { echo "FAIL: missing success status for $method"; exit 1; }
  if grep -qE "FAILURES|INSTRUMENTATION_FAILED|FATAL EXCEPTION" "$out" "$OUT_DIR/logcat-$tag.txt"; then
    echo "FAIL: failures or crash during $method"; exit 1
  fi
}

echo "== install OLD (expect versionCode $EXPECTED_OLD_VERSION_CODE) =="
adb install "$OLD_APK" | tee "$OUT_DIR/install-old.txt"
grep -qi success "$OUT_DIR/install-old.txt" || { echo "FAIL: old install failed"; exit 1; }
pm_meta | tee "$OUT_DIR/pm-old.txt"
pm_meta | grep -q "versionCode=$EXPECTED_OLD_VERSION_CODE " || { echo "FAIL: unexpected old versionCode"; exit 1; }
adb install "$TEST_APK" | tee "$OUT_DIR/install-test.txt"
grep -qi success "$OUT_DIR/install-test.txt" || { echo "FAIL: test APK install failed"; exit 1; }

echo "== seed fixtures on OLD build =="
run_test seedCiFixtures seed
# Device-level evidence only (no app UI was launched):
adb exec-out screencap -p >"$OUT_DIR/screen-device-after-seed.png"

echo "== in-place update to NEW (expect versionCode $EXPECTED_NEW_VERSION_CODE) =="
set +e
adb install -r "$NEW_APK" >"$OUT_DIR/install-update.txt" 2>&1
set -e
cat "$OUT_DIR/install-update.txt"
grep -qi success "$OUT_DIR/install-update.txt" || { echo "FAIL: CI in-place update refused (a CI-observed installer error; it does NOT identify the phone-side refusal cause)"; exit 1; }
pm_meta | tee "$OUT_DIR/pm-new.txt"
pm_meta | grep -q "versionCode=$EXPECTED_NEW_VERSION_CODE " || { echo "FAIL: unexpected new versionCode"; exit 1; }

echo "== verify fixtures on NEW build (no reseed) =="
run_test verifyCiFixturesAfterUpdate verify
# Device-level evidence only (no app UI was launched):
adb exec-out screencap -p >"$OUT_DIR/screen-device-after-verify.png"

echo "PASS: in-place update preserved the encrypted wallet and every fixture field" | tee "$OUT_DIR/PASS.txt"
