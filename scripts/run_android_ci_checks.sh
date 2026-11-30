#!/usr/bin/env bash
# This AVD is owned by the current workflow. Only its synthetic app data is replaced.
set -euo pipefail
[[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
[[ $(adb shell getprop ro.product.cpu.abi | tr -d '\r') == x86_64 ]]
features=0
upgrade=0
scripts/run_android_emulator_checks.sh || features=$?
adb uninstall com.saldovault.app.test
adb uninstall com.saldovault.app
scripts/run_android_upgrade_checks.sh || upgrade=$?
printf 'Feature tests exit %d. Upgrade tests exit %d.\n' "$features" "$upgrade"
[[ $features == 0 && $upgrade == 0 ]]
