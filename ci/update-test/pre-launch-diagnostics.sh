#!/usr/bin/env bash
# Diagnostics only, called by android-emulator-runner's pre-emulator-launch-script hook.
# The action executes hook lines separately and swallows hook failures, so this script
# must never gate anything; it only persists pre-launch state into the evidence dir.
set -uo pipefail
mkdir -p "$GITHUB_WORKSPACE/update-test-out"
AVD_ROOT="${ANDROID_AVD_HOME:-$HOME/.android/avd}"
{
  echo "== df -h immediately before emulator launch =="
  df -h "$HOME" "$GITHUB_WORKSPACE" "$AVD_ROOT" 2>/dev/null || df -h
  echo "== effective AVD config.ini at $AVD_ROOT/test.avd (incl. disk.dataPartition.size) =="
  cat "$AVD_ROOT/test.avd/config.ini" || true
} | tee "$GITHUB_WORKSPACE/update-test-out/pre-launch-state.txt"
