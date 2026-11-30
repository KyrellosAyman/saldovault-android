#!/usr/bin/env bash
# Verify exact signed consumer bytes. This check does not replace install/update testing.
set -euo pipefail
if [[ $# != 4 ]]; then
  echo "Usage: $0 APK BUILD_TOOLS_DIR ABI VERSION_CODE" >&2
  exit 2
fi
exec python3 "$(dirname "$0")/check_apk.py" "$1" --build-tools "$2" --consumer-abi "$3" --version-code "$4"
