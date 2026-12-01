#!/usr/bin/env bash
set -euo pipefail
package=com.saldovault.app
[[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
[[ $(adb shell getprop ro.product.cpu.abi | tr -d '\r') == x86_64 ]]
if adb shell pm list packages "$package" | grep -Fq "package:$package"; then
  echo 'Holdings check requires a fresh disposable emulator' >&2
  exit 1
fi
adb install --no-incremental qa/debug/*x86_64*.apk
adb install --no-incremental -t qa/instrumentation/*.apk
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable
timeout 360s adb shell am instrument -w -r -e class "$package.ManualHoldingsPageTest" "$package.test/$package.VaultTestRunner" | tee holdings-ui.log
grep -Fqx 'OK (1 test)' holdings-ui.log
