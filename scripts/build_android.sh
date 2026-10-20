#!/usr/bin/env bash
set -euo pipefail
sdk_dir="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [[ -z "$sdk_dir" ]]; then
  echo "Set ANDROID_SDK_ROOT to your Android SDK directory." >&2
  exit 1
fi
export PATH="$sdk_dir/cmake/3.22.1/bin:$PATH"
cd "$(dirname "$0")/.."
exec ./gradlew "$@"
