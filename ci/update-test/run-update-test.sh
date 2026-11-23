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

cert_digest() { # $1=apk -> fail-closed and LOUD: verifier output persisted per APK,
  # every failure reported on stderr (command substitution cannot swallow evidence)
  local out rc base digest lines bad n
  base=$(basename "$1")
  set +e
  out=$("$APKSIGNER" verify --print-certs "$1" 2>&1)
  rc=$?
  set -e
  printf '%s\n' "$out" > "$OUT_DIR/apksigner-$base.txt"
  echo "apksigner verify exit=$rc for $base (persisted: apksigner-$base.txt)" | tee -a "$OUT_DIR/apksigner-status.txt" >&2
  if [ "$rc" -ne 0 ]; then
    echo "FAIL: apksigner verify errored on $1 (exit $rc); full verifier output:" >&2
    printf '%s\n' "$out" >&2
    return 1
  fi
  if printf '%s\n' "$out" | grep -q "DOES NOT VERIFY"; then
    echo "FAIL: signature does not verify on $1; full verifier output:" >&2
    printf '%s\n' "$out" >&2
    return 1
  fi
  # Signer digest extraction, strict (single-key CI test):
  # - apksigner <37 prints 'Signer #N certificate SHA-256 digest: <hex>';
  #   >=37 prints '<scheme> Signer[ #N]: certificate SHA-256 digest: <hex>'.
  # - Source-stamp cert lines are excluded; only actual signer lines bind.
  # - Every candidate line must end in exactly 64 lowercase hex chars.
  # - Digests are normalized/deduped across schemes; this test is known
  #   single-key, so anything but exactly one unique signer fails LOUDLY.
  set +e
  lines=$(printf '%s\n' "$out" | grep -E '(^|[[:space:]])Signer( #[0-9]+)?:?[[:space:]]+certificate SHA-256 digest:' | grep -vi 'stamp')
  set -e
  if [ -z "$lines" ]; then
    echo "FAIL: no signer SHA-256 digest line in verifier output for $1; full verifier output:" >&2
    printf '%s\n' "$out" >&2
    return 1
  fi
  set +e
  bad=$(printf '%s\n' "$lines" | grep -Ev ':[[:space:]]*[0-9a-f]{64}[[:space:]]*$')
  set -e
  if [ -n "$bad" ]; then
    echo "FAIL: malformed signer SHA-256 digest line in verifier output for $1:" >&2
    printf '%s\n' "$bad" >&2
    return 1
  fi
  digest=$(printf '%s\n' "$lines" | awk '{print $NF}' | sort -u)
  n=$(printf '%s\n' "$digest" | wc -l)
  if [ "$n" -ne 1 ]; then
    echo "FAIL: expected exactly one unique signer cert for $1 (single-key test), found $n:" >&2
    printf '%s\n' "$digest" >&2
    return 1
  fi
  printf '%s\n' "$digest"
}

{ echo "== tool environment (grounds any apksigner/java failure) =="
  echo "APKSIGNER=$APKSIGNER"
  "$APKSIGNER" --version 2>&1 || true
  java -version 2>&1 || echo "java NOT found on PATH"
  echo "JAVA_HOME=${JAVA_HOME:-<unset>}"
  echo "PATH=$PATH"
} | tee "$OUT_DIR/env.txt"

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
  local rc
  adb logcat -c
  set +e
  adb shell am instrument -w -e class "${PKG}.CiUpdateFixtureTest#${method}" "$RUNNER" >"$out" 2>&1
  rc=$?
  set -e
  echo "am instrument exit=$rc for $method (persisted: instrument-$tag.txt)" | tee -a "$OUT_DIR/instrument-status.txt" >&2
  adb logcat -d >"$OUT_DIR/logcat-$tag.txt"
  cat "$out"
  # AndroidJUnitRunner in this configuration emits no INSTRUMENTATION_STATUS_CODE
  # lines (run #7 evidence): an exact standalone "OK (1 test)" line is the
  # definitive pass marker, printed only after the method and all its assertions
  # complete. A zero adb exit is required but never sufficient on its own, and
  # crash/failure signals are rejected here and in the captured logcat.
  [ "$rc" -eq 0 ] || { echo "FAIL: am instrument errored for $method (exit $rc)"; exit 1; }
  grep -Fxq 'OK (1 test)' "$out" || { echo "FAIL: instrumentation did not report OK for $method"; exit 1; }
  if grep -qE "FAILURES|INSTRUMENTATION_FAILED|FATAL EXCEPTION|Process crashed|INSTRUMENTATION_RESULT: shortMsg" "$out" "$OUT_DIR/logcat-$tag.txt"; then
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
