#!/usr/bin/env bash
# This runner owns a disposable emulator and uses a fresh CI key for both APKs.
set -euo pipefail
[[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
[[ $(adb shell getprop ro.product.cpu.abi | tr -d '\r') == x86_64 ]]
shopt -s globstar nullglob
app=(qa/**/*x86_64*debug*.apk)
test=(qa/**/*androidTest*.apk)
release=(qa/**/*x86_64*release*.apk)
[[ ${#app[@]} == 1 && ${#test[@]} == 1 && ${#release[@]} == 1 ]]
old="qa/baseline/SaldoVault-0.1.0-dev.24-x86_64-EMULATOR-TEST.apk"
echo "6fee2627d221d4c1f542b2893fd90dad6bad51c4c5e32bde09772d3d162f33b7  $old" | sha256sum -c
work=$(mktemp -d)
cleanup() {
  local status=$?
  if (( status != 0 )); then
    # Public CI: report only whether our synthetic app crashed; never dump system logs.
    if adb logcat -b crash -d | grep -q "Process: com.saldovault.app,"; then
      echo "SaldoVault process crashed during upgrade QA." >&2
    fi
  fi
  rm -rf "$work"
}
trap cleanup EXIT
export SALDO_CI_KEY_PASSWORD="$(openssl rand -hex 20)"
keytool -genkeypair -keystore "$work/upgrade.p12" -storetype PKCS12 -alias ci-fixture \
  -keyalg RSA -keysize 2048 -validity 1 -dname CN=SaldoVault-CI-Fixture -storepass:env SALDO_CI_KEY_PASSWORD
tools=$(find "$ANDROID_HOME/build-tools" -name apksigner -type f | sort -V | tail -1)
[[ -x "$tools" ]]
sign() {
  "$tools" sign --ks "$work/upgrade.p12" --ks-key-alias ci-fixture --ks-pass env:SALDO_CI_KEY_PASSWORD \
    --out "$2" "$1"
  "$tools" verify "$2"
}
sign "$old" "$work/old.apk"
sign "${app[0]}" "$work/new.apk"
sign "${test[0]}" "$work/test.apk"
sign "${release[0]}" "$work/minified.apk"
unset SALDO_CI_KEY_PASSWORD
pkg=com.saldovault.app
runner="$pkg.test/$pkg.VaultTestRunner"
app_identity() {
  adb shell dumpsys package "$pkg" | awk '/firstInstallTime=|userId=/{print $1}'
}
adb logcat -b crash -c
adb install --no-incremental "$work/old.apk"
# Avoid a system permission prompt obscuring the legacy UI on API 35.
adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS || true
timeout 380s python3 scripts/seed_published_android_wallet.py
for attempt in 1 2 3; do
  adb root || true
  timeout 15s adb wait-for-device || true
  if [[ $(adb shell id -u | tr -d '\r' || true) == 0 ]]; then break; fi
  sleep 2
done
[[ $(adb shell id -u | tr -d '\r') == 0 ]]
key_digest=$(adb shell sha256sum "/data/user/0/$pkg/no_backup/database-key.v1" | awk '{print $1}')
[[ $key_digest =~ ^[0-9a-f]{64}$ ]]
old_identity=$(app_identity)
[[ -n "$old_identity" ]]
adb install --no-incremental -r "$work/new.apk"
[[ "$old_identity" == "$(app_identity)" ]]
adb install --no-incremental -t "$work/test.apk"
timeout 165s adb shell am instrument -w -r -e legacyKeySha256 "$key_digest" \
  -e class "$pkg.PublishedUpgradeReadbackTest" "$runner" | tee "$work/readback.log"
grep -Eq '^OK [(]1 test[)]' "$work/readback.log"
# This same-code release install is a separate smoke probe for minified startup.
adb install --no-incremental -r "$work/minified.apk"
[[ "$old_identity" == "$(app_identity)" ]]
adb logcat -b crash -c
adb shell am start -W -n "$pkg/.MainActivity" | tee minified-startup-test.log
grep -q 'Status: ok' minified-startup-test.log
for _ in {1..24}; do
  adb shell uiautomator dump /sdcard/saldovault-ci.xml >/dev/null
  adb shell cat /sdcard/saldovault-ci.xml > minified-startup.xml
  if grep -Eq 'SaldoVault|Make entry effortless' minified-startup.xml &&
    ! grep -Eq 'Opening your ledger|Wallet unavailable' minified-startup.xml; then break; fi
  sleep 2
done
grep -Eq 'SaldoVault|Make entry effortless' minified-startup.xml
! grep -Eq 'Wallet unavailable|Opening your ledger' minified-startup.xml
adb logcat -b crash -d > minified-crashes.log
! grep -q "Process: $pkg," minified-crashes.log
