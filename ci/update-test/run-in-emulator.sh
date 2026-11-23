#!/usr/bin/env bash
# Single-line-callable driver for android-emulator-runner's script hook: the action
# executes each hook line in its own sh -c, so env setup and the driver call must be
# one process. Resolves apksigner, validates staged APKs, then runs the update test.
set -euo pipefail
export APKSIGNER_BIN="$(ls -d "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -1)"
[ -n "$APKSIGNER_BIN" ] && [ -x "$APKSIGNER_BIN" ] || { echo "FAIL: apksigner not found under $ANDROID_HOME/build-tools"; exit 1; }
export OLD_APK=artifacts/old/old.apk
export NEW_APK=artifacts/new/new.apk
export TEST_APK=artifacts/test/test.apk
export OUT_DIR="$GITHUB_WORKSPACE/update-test-out"
for f in "$OLD_APK" "$NEW_APK" "$TEST_APK"; do
  [ -f "$f" ] || { echo "FAIL: staged APK missing: $f"; exit 1; }
done
exec bash ci/update-test/run-update-test.sh
