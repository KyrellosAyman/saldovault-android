"""Stage one pinned public PCM fixture per benchmark group."""
import hashlib
import json
from pathlib import Path
import re
import sys
import wave


def main(source, destination):
    original = (source / "manifest.json").read_bytes()
    expected = "37f2b4b2af33204da7b37e97bac0acb5f6e8dfbd5f590667623e87fc90b5360f"
    if hashlib.sha256(original).hexdigest() != expected:
        raise ValueError("Unexpected benchmark manifest")
    destination.mkdir()
    manifest = {}
    for row in json.loads(original)["rows"]:
        group = f'{row["source"]}/{row["cohort"]}'
        if group in manifest:
            continue
        name = row["file"]
        if not re.fullmatch(r"[a-zA-Z0-9-]+\.wav", name):
            raise ValueError("Invalid public fixture path")
        with wave.open(str(source / name), "rb") as audio:
            if (audio.getframerate(), audio.getnchannels(), audio.getsampwidth()) != (16000, 1, 2):
                raise ValueError("Expected PCM16 mono at 16 kHz")
            payload = audio.readframes(audio.getnframes())
        if hashlib.sha256(payload).hexdigest() != row["pcmSha256"]:
            raise ValueError("Wrong public audio")
        pcm = f"{len(manifest)}.pcm"
        (destination / pcm).write_bytes(payload)
        manifest[group] = {"group": group, "pcm": pcm, "arabic": row["source"] != "english"}
    if len(manifest) != 6:
        raise ValueError("Missing language group")
    (destination / "manifest.json").write_text(json.dumps(list(manifest.values())), encoding="utf-8")


if __name__ == "__main__":
    main(*map(Path, sys.argv[1:]))
