#!/usr/bin/env bash
# Reuse only the exact previously reviewed native speech bytes. No signing keys.
set -euo pipefail
out=${1:?runtime output directory required}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
gh release download v0.1.0-dev.37 --repo "$GITHUB_REPOSITORY" --dir "$work" --pattern 'SaldoVault-0.1.0-dev.37-*-OWNER-TEST.apk'
python3 - "$work" "$out" <<'PY'
import hashlib
import json
from pathlib import Path
import sys
import zipfile

work, out = map(Path, sys.argv[1:])
pins = json.loads(Path("docs/evidence/dev34-native-reuse.json").read_text())["files"]
with zipfile.ZipFile(work / "SaldoVault-0.1.0-dev.37-arm64-v8a-OWNER-TEST.apk") as arm, \
     zipfile.ZipFile(work / "SaldoVault-0.1.0-dev.37-x86_64-OWNER-TEST.apk") as emu:
    for name, pin in pins.items():
        path = Path(name)
        if path.is_absolute() or ".." in path.parts:
            raise ValueError("Unsafe runtime manifest")
        abi = path.parts[0]
        if abi == "assets":
            archive, entry = arm, name
        elif abi in {"arm64-v8a", "x86_64"}:
            archive, entry = (arm if abi == "arm64-v8a" else emu), "lib/" + name
        else:
            raise ValueError("Unexpected runtime input")
        info = archive.getinfo(entry)
        if info.file_size != pin["bytes"]:
            raise ValueError(f"Incorrect input length: {name}")
        data = archive.read(info)
        if hashlib.sha256(data).hexdigest() != pin["sha256"]:
            raise ValueError(f"Incorrect input checksum: {name}")
        target = out / path
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)
print(f"Verified {len(pins)} native runtime inputs against checked-in pins.")
PY

# Host-side deterministic conversion only. No Python runtime ships in Android.
if ! python3 -c 'import numpy' 2>/dev/null; then
    python3 -m venv "$out-python"
    "$out-python/bin/python" -m pip install --only-binary=:all: numpy==2.3.5
    echo "$out-python/bin" >> "${GITHUB_PATH:?}"
fi
