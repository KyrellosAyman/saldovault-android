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


def stage(group, path, reference, expected_hash, **metadata):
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
        **metadata,
    })


def stage_english(temp):
    archive = temp / "test-clean.tar.gz"
    download("https://www.openslr.org/resources/12/test-clean.tar.gz", archive)
    with archive.open("rb") as stream:
        assert hashlib.file_digest(stream, "md5").hexdigest() == "32fa31d27d2e1cad72775fee3f4849a9"
    with tarfile.open(archive) as data:
        selected = {}
        for item in sorted(data.getmembers(), key=lambda member: member.name):
            path = pathlib.PurePosixPath(item.name)
            if item.isfile() and path.suffix == ".flac":
                speaker = path.stem.split("-")[0]
                selected.setdefault(speaker, item)
                if len(selected) == 6:
                    break
        assert len(selected) == 6
        for item in selected.values():
            path = pathlib.PurePosixPath(item.name)
            chapter = path.stem.rsplit("-", maxsplit=1)[0]
            transcript = str(path.parent / f"{chapter}.trans.txt")
            lines = dict(line.split(maxsplit=1) for line in data.extractfile(transcript).read().decode().splitlines())
            audio = data.extractfile(item).read()
            output = temp / path.name
            output.write_bytes(audio)
            stage("english", output, lines[path.stem], sha(audio), preferredLanguage="en")


def stage_synthetic_finance(temp):
    cases = [
        ([("en-us", "I paid one hundred and twenty five pounds in cash for groceries")], 12500, "EGP"),
        ([("en-gb", "I spent fourteen dollars in cash for parking")], 1400, "USD"),
        ([("en-us", "I bought coffee for eight euros in cash")], 800, "EUR"),
        ([("ar", "دفعت مئة جنيه نقدي للأكل")], 10000, "EGP"),
        ([("ar", "دفعت اثنتا عشرة دولارًا نقدي للبقالة")], 1200, "USD"),
        ([("ar", "دفعت مئتا جنيهًا كاش للبقالة")], 20000, "EGP"),
        ([("ar", "دفعت خمسين جنيه كاش"), ("en-us", "for lunch")], 5000, "EGP"),
        ([("en-us", "I paid"), ("ar", "خمستاشر جنيه"), ("en-us", "in cash for lunch")], 1500, "EGP"),
        ([("ar", "دفعت تلاتين"), ("en-us", "dollars in cash for groceries")], 3000, "USD"),
    ]
    for index, (parts, amount, currency) in enumerate(cases):
        clips = []
        for segment, (voice, phrase) in enumerate(parts):
            wav = temp / f"finance-{index}-{segment}.wav"
            subprocess.run(["espeak-ng", "-v", voice, "-s", "148", "-w", str(wav), phrase], check=True)
            clips.append(wav)
        if len(clips) == 1:
            audio = clips[0]
            language = "ar" if parts[0][0] == "ar" else "en"
        else:
            args = [arg for clip in clips for arg in ("-i", str(clip))]
            audio = temp / f"finance-mixed-{index}.wav"
            subprocess.run(["ffmpeg", "-v", "error", "-nostdin", *args, "-filter_complex",
                            f"concat=n={len(clips)}:v=0:a=1", str(audio)], check=True)
            language = "mixed"
        reference = " ".join(phrase for _, phrase in parts)
        stage(f"synthetic-finance-{language}", audio, reference, sha(audio.read_bytes()), preferredLanguage=language,
              expectedFields={"amount": amount, "currency": currency, "method": "CASH", "kind": "EXPENSE"})


with tempfile.TemporaryDirectory() as work:
    temp = pathlib.Path(work)
    for manifest in (DEV13 / "codeswitch-eg-provenance.json", DEV16 / "codeswitch-validation-provenance.json"):
        document = read_json(manifest)
        prefix = f"https://huggingface.co/datasets/Perle-ai/ASR_Code_Switch/resolve/{document['revision']}/data/egyptian_arabic_english/audio/"
        for clip in document["files"]:
            path = temp / clip["sourceFile"]
            download(prefix + path.name, path)
            stage("egyptian-english", path, clip["reference"], clip["sourceSha256"], preferredLanguage="mixed")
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
                stage("read-arabic", path, clip["reference"], clip["sourceSha256"], preferredLanguage="ar")
                if not wanted:
                    break
    assert not wanted, f"FLEURS test members missing: {wanted.keys()}"
    archive.unlink()
    stage_english(temp)
    stage_synthetic_finance(temp)
stage(
    "english", pathlib.Path("third_party/whisper.cpp/bindings/go/samples/jfk.wav"),
    "And so my fellow Americans ask not what your country can do for you ask what you can do for your country",
    "59dfb9a4acb36fe2a2affc14bacbee2920ff435cb13cc314a08c13f66ba7860e",
    preferredLanguage="en",
)
(OUTPUT / "manifest.json").write_text(json.dumps(rows, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
