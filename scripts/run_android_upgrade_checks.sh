#!/usr/bin/env bash
# This runner owns a disposable emulator and uses a fresh CI key for both APKs.
set -euo pipefail
shopt -s globstar nullglob
app=(qa/**/*x86_64*debug*.apk)
test=(qa/**/*androidTest*.apk)
release=(qa/**/*x86_64*release*.apk)
[[ ${#app[@]} == 1 && ${#test[@]} == 1 && ${#release[@]} == 1 ]]
old="qa/baseline/SaldoVault-0.1.0-dev.24-x86_64-EMULATOR-TEST.apk"
echo "6fee2627d221d4c1f542b2893fd90dad6bad51c4c5e32bde09772d3d162f33b7  $old" | sha256sum -c
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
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
run_method() {
  timeout 165s adb shell am instrument -w -r -e class "$pkg.$1#$2" "$runner" | tee "$work/$2.log"
  grep -Eq '^OK [(]1 test[)]' "$work/$2.log"
}
app_identity() {
  adb shell dumpsys package "$pkg" | awk '/firstInstallTime=|userId=/{print $1}'
}
adb install "$work/old.apk"
adb install -t "$work/test.apk"
run_method PublishedUpgradeFixtureTest seedPublishedWalletThroughItsUi
old_identity=$(app_identity)
[[ -n "$old_identity" ]]
adb install -r "$work/new.apk"
[[ "$old_identity" == "$(app_identity)" ]]
run_method PublishedUpgradeReadbackTest readPublishedWalletAfterUpdate
# This same-code release install is a separate smoke probe for minified startup.
adb install -r "$work/minified.apk"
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
