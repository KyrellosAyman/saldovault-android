"""Stage licensed public recordings and record the identity of the exact PCM sent to Android."""
import hashlib
import json
import pathlib
import subprocess
import sys
import tarfile
import tempfile

OUTPUT = pathlib.Path(sys.argv[1])
DEV13 = pathlib.Path("docs/evidence/dev13")
DEV16 = pathlib.Path("docs/evidence/dev16")
OUTPUT.mkdir(parents=True, exist_ok=False)
rows = []


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(data):
    return hashlib.sha256(data).hexdigest()


def download(url, path):
    subprocess.run(
        ["curl", "--fail", "--location", "--silent", "--show-error", "--retry", "3",
         "--max-time", "240", "--output", str(path), url],
        check=True,
    )


def stage(group, path, reference, expected_hash):
    assert sha(path.read_bytes()) == expected_hash, f"Publisher bytes changed for {path.name}"
    name = f"{group}-{len(rows):02d}.pcm"
    dest = OUTPUT / name
    subprocess.run(
        ["ffmpeg", "-v", "error", "-nostdin", "-i", str(path), "-ac", "1", "-ar", "16000", "-f", "s16le", str(dest)],
        check=True,
    )
    pcm = dest.read_bytes()
    assert 0 < len(pcm) <= 3_840_000 and len(pcm) % 2 == 0
    rows.append({
        "file": name,
        "sourceFile": path.name,
        "sourceSha256": expected_hash,
        "group": group,
        "reference": reference,
        "sha256": sha(pcm),
        "audioSeconds": len(pcm) / 32000,
    })


with tempfile.TemporaryDirectory() as work:
    temp = pathlib.Path(work)
    for manifest in (DEV13 / "codeswitch-eg-provenance.json", DEV16 / "codeswitch-validation-provenance.json"):
        document = read_json(manifest)
        prefix = f"https://huggingface.co/datasets/Perle-ai/ASR_Code_Switch/resolve/{document['revision']}/data/egyptian_arabic_english/audio/"
        for clip in document["files"]:
            path = temp / clip["sourceFile"]
            download(prefix + path.name, path)
            stage("egyptian-english", path, clip["reference"], clip["sourceSha256"])
    document = read_json(DEV13 / "fleurs-ar-eg-provenance.json")
    archive = temp / "read-arabic.tar.gz"
    download(f"https://huggingface.co/datasets/google/fleurs/resolve/{document['revision']}/data/ar_eg/audio/test.tar.gz", archive)
    wanted = {clip["file"]: clip for clip in document["files"]}
    with tarfile.open(archive, "r|gz") as data:
        for item in data:
            name = pathlib.PurePosixPath(item.name).name
            if item.isfile() and name in wanted:
                clip = wanted.pop(name)
                path = temp / name
                path.write_bytes(data.extractfile(item).read())
                stage("read-arabic", path, clip["reference"], clip["sourceSha256"])
                if not wanted:
                    break
    assert not wanted, f"FLEURS test members missing: {wanted.keys()}"
    (temp / "read-arabic.tar.gz").unlink()
stage(
    "english", pathlib.Path("third_party/whisper.cpp/bindings/go/samples/jfk.wav"),
    "And so my fellow Americans ask not what your country can do for you ask what you can do for your country",
    "59dfb9a4acb36fe2a2affc14bacbee2920ff435cb13cc314a08c13f66ba7860e",
)
(OUTPUT / "manifest.json").write_text(json.dumps(rows, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
