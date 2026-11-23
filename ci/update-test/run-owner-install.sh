#!/usr/bin/env bash
# Installs the EXACT owner-signed release APK (digest-pinned by the workflow
# before this runs) on the arm64 emulator and captures Android's real install
# result. Fail-closed: adb rc nonzero, missing Success line, absent package or
# wrong versionCode all fail the job. Read-only against the release.
set -euo pipefail
OUT=owner-install-out
mkdir -p "$OUT"
APK=owner-apk/owner-v25.apk

echo "== host disk =="
df -h / "$HOME" 2>/dev/null | tee "$OUT/df.txt"

echo "== APK identity =="
sha256sum "$APK" | tee "$OUT/apk-sha256.txt"

echo "== device sanity =="
adb shell getprop ro.product.cpu.abi | tee "$OUT/device-abi.txt"
adb shell getprop ro.build.version.release | tee "$OUT/device-android.txt"
adb shell getprop ro.product.model | tee "$OUT/device-model.txt"
set +e
adb shell getconf PAGE_SIZE >"$OUT/device-pagesize.txt" 2>&1
set -e
cat "$OUT/device-pagesize.txt"

echo "== fresh install of exact owner APK =="
set +e
adb install "$APK" >"$OUT/adb-install.txt" 2>&1
rc=$?
set -e
echo "adb install exit=$rc" | tee "$OUT/install-exit.txt"
cat "$OUT/adb-install.txt"

echo "== package state after install (read-only) =="
set +e
adb shell pm path com.saldovault.app >"$OUT/pm-path.txt" 2>&1
pmrc=$?
adb shell dumpsys package com.saldovault.app >"$OUT/dumpsys-package.txt" 2>&1
set -e
echo "pm path exit=$pmrc" | tee -a "$OUT/install-exit.txt"
cat "$OUT/pm-path.txt"
grep -m1 -E 'versionCode' "$OUT/dumpsys-package.txt" | tee "$OUT/versioncode.txt" || true

[ "$rc" -eq 0 ] || { echo "FAIL: adb install rc=$rc (exact error above)"; exit 1; }
grep -q 'Success' "$OUT/adb-install.txt" || { echo "FAIL: no Success line from package manager"; exit 1; }
[ "$pmrc" -eq 0 ] || { echo "FAIL: package not present after install"; exit 1; }
grep -q 'versionCode=25' "$OUT/dumpsys-package.txt" || { echo "FAIL: installed versionCode is not 25"; exit 1; }
echo "PASS: exact owner-signed v25 APK installed; com.saldovault.app versionCode=25 present"
