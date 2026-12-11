"""Stage pinned, public real speech for the saved-audio Android release gate."""
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tarfile
import tempfile

out = Path(sys.argv[1])
out.mkdir(parents=True, exist_ok=False)
manifest = {}


def sha(data):
    return hashlib.sha256(data).hexdigest()


def fetch(url, path):
    subprocess.run(["curl", "--fail", "--location", "--silent", "--show-error", "--retry", "2", "--max-time", "240", "--output", str(path), url], check=True)


def stage(name, source, expected, reference):
    if sha(source.read_bytes()) != expected:
        raise ValueError(f"Fixture source hash mismatch: {name}")
    target = out / f"{name}.pcm"
    subprocess.run(["ffmpeg", "-v", "error", "-nostdin", "-i", str(source), "-ac", "1", "-ar", "16000", "-f", "s16le", str(target)], check=True)
    data = target.read_bytes()
    if not 32000 <= len(data) <= 3840000 or len(data) % 2:
        raise ValueError("Invalid PCM fixture")
    manifest[name] = {"pcmSha256": sha(data), "sourceSha256": expected, "reference": reference}


# Reuse the predeclared public provenance, not clips selected by inference results.
proof = Path("docs/evidence/dev13")
mixed_doc = json.loads((proof / "codeswitch-eg-provenance.json").read_text())
arabic_doc = json.loads((proof / "fleurs-ar-eg-provenance.json").read_text())
with tempfile.TemporaryDirectory() as work:
    work = Path(work)
    for index, clip in enumerate(mixed_doc["files"]):
        mixed_path = work / clip["sourceFile"]
        fetch(f"https://huggingface.co/datasets/Perle-ai/ASR_Code_Switch/resolve/{mixed_doc['revision']}/data/egyptian_arabic_english/audio/{clip['sourceFile']}", mixed_path)
        stage("mixed" + (str(index) if index else ""), mixed_path, clip["sourceSha256"], clip["reference"])
    archive = work / "arabic.tar.gz"
    fetch(f"https://huggingface.co/datasets/google/fleurs/resolve/{arabic_doc['revision']}/data/ar_eg/audio/test.tar.gz", archive)
    wanted = {clip["file"]: (index, clip) for index, clip in enumerate(arabic_doc["files"])}
    with tarfile.open(archive, "r|gz") as data:
        for item in data:
            name = Path(item.name).name
            if item.isfile() and name in wanted:
                index, clip = wanted.pop(name)
                source = work / name
                source.write_bytes(data.extractfile(item).read())
                stage("arabic" + (str(index) if index else ""), source, clip["sourceSha256"], clip["reference"])
                if not wanted:
                    break
    if wanted:
        raise ValueError("Pinned Arabic clip missing")
stage("english", Path("third_party/whisper.cpp/bindings/go/samples/jfk.wav"),
      "59dfb9a4acb36fe2a2affc14bacbee2920ff435cb13cc314a08c13f66ba7860e",
      "And so my fellow Americans ask not what your country can do for you ask what you can do for your country")
(out / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
