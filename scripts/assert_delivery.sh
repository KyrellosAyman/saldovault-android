#!/usr/bin/env bash
# SaldoVault static delivery gate (local, no CI): asserts a candidate APK is
# deliverable through the NORMAL Android package installer. Run on the EXACT
# bytes to be published. Fail-closed: any failed check exits non-zero.
# Usage: assert_delivery.sh <apk> <build-tools-dir>
set -euo pipefail
APK="$1"; BT="$2"
PINNED_CERT_SHA256="b6af7857c15aa29a99601f219fcfeac29b91fffaddae812a4d0af35b10deb35e"
EXP_PKG="com.saldovault.app"

fail() { echo "GATE-FAIL: $1" >&2; exit 1; }

[ -f "$APK" ] || fail "APK not found: $APK"
command -v "$BT/aapt2" >/dev/null || fail "aapt2 missing"
command -v "$BT/apksigner" >/dev/null || fail "apksigner missing"
command -v "$BT/zipalign" >/dev/null || fail "zipalign missing"

# 1. testOnly must not be true (the dev25 incident): absence and false both pass.
XML=$("$BT/aapt2" dump xmltree --file AndroidManifest.xml "$APK" 2>/dev/null)
printf '%s' "$XML" | grep -q 'testOnly(0x01010272)=true' && fail "android:testOnly=true present"

# 2. Package identity + SDK window.
BADGE=$("$BT/aapt2" dump badging "$APK" 2>/dev/null)
printf '%s' "$BADGE" | head -1 | grep -q "name='$EXP_PKG'" || fail "package name mismatch"
printf '%s' "$BADGE" | grep -q "minSdkVersion:'28'" || fail "minSdk drift"
printf '%s' "$BADGE" | grep -q "targetSdkVersion:'36'" || fail "targetSdk drift"
printf '%s' "$BADGE" | grep -q "native-code: 'arm64-v8a'" || echo "GATE-NOTE: no arm64-v8a native-code line (ok only for x86_64 proxy builds)"

# 3. 16KB page-size alignment.
"$BT/zipalign" -c -P 16 -v 4 "$APK" >/dev/null 2>&1 || fail "zipalign 16KB verification failed"

# 4. Signature: must verify with the pinned owner certificate.
VERIFY=$("$BT/apksigner" verify --verbose --print-certs "$APK" 2>&1)
printf '%s' "$VERIFY" | grep -q '^Verifies' || fail "apksigner does not verify"
printf '%s' "$VERIFY" | grep -q 'Verified using v3 scheme (APK Signature Scheme v3): true' || fail "v3 scheme missing"
printf '%s' "$VERIFY" | grep -qi "certificate SHA-256 digest: $PINNED_CERT_SHA256" || fail "signer cert is NOT the pinned owner cert"
printf '%s' "$VERIFY" | grep -q 'Number of signers: 1' || fail "unexpected signer count"

sha256sum "$APK"
echo "GATE-PASS: $APK"
