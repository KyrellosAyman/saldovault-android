#!/usr/bin/env python3
"""Extract only pinned, unchanged native speech inputs from the reviewed Dev.34 APKs."""
import argparse
import hashlib
import json
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
APK_HASHES = {
    "arm64-v8a": "9a7ca2033f5f74275ecdf5b0d01b0c5ad56fc04f1a57530ea9fb5da583db27de",
    "x86_64": "2c749c3b9143c1c1742549701d5c02190c486e83078e31cbc1895f34dc28247b",
}


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", type=Path)
    parser.add_argument("runtime", type=Path)
    args = parser.parse_args()
    pins = json.loads((ROOT / "docs/evidence/dev34-native-reuse.json").read_text())["files"]
    for abi, expected in APK_HASHES.items():
        apk = args.inputs / f"app-{abi}-release-unsigned.apk"
        if digest(apk) != expected:
            raise ValueError(f"Unexpected {abi} input APK")
        with ZipFile(apk) as archive:
            for name, pin in pins.items():
                if not name.startswith(f"{abi}/") and not (abi == "arm64-v8a" and name.startswith("assets/")):
                    continue
                data = archive.read(name if name.startswith("assets/") else f"lib/{name}")
                if len(data) != pin["bytes"] or hashlib.sha256(data).hexdigest() != pin["sha256"]:
                    raise ValueError(f"Native input changed: {name}")
                target = args.runtime / name
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(data)
            if abi == "arm64-v8a":
                generated = ROOT / "app/build/generated/speechAssets"
                for name in archive.namelist():
                    if name == "assets/ggml-base-q5_1.bin" or name.startswith("assets/speech-ar/") and name != "assets/speech-ar/manifest.json":
                        target = generated / name.removeprefix("assets/")
                        target.parent.mkdir(parents=True, exist_ok=True)
                        target.write_bytes(archive.read(name))


if __name__ == "__main__":
    main()
