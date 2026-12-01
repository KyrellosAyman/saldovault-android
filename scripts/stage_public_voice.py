"""Freeze independently selected public audio before running any recognizer."""
import argparse
import csv
import hashlib
import json
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path, PurePosixPath
import re
import subprocess
import tarfile
from tempfile import TemporaryDirectory
from urllib.parse import quote
import wave

import imageio_ffmpeg

PERLE = "1cc5950241e02500c43e39e8f37cce93c2dca5fb"
FLEURS = "70bb2e84b976b7e960aa89f1c648e09c59f894dd"
FFMPEG = imageio_ffmpeg.get_ffmpeg_exe()


def sha(data):
    return hashlib.sha256(data).hexdigest()


def fetch(url, path, *, timeout=210, retries=2, resume=False):
    subprocess.run(["curl", "--fail", "--silent", "--show-error", "--location",
                    "--retry", str(retries), "--connect-timeout", "15", "--max-time", str(timeout),
                    *(["--continue-at", "-"] if resume else []),
                    "--output", str(path), url], check=True)


def immutable(repo, revision, name):
    return f"https://huggingface.co/datasets/{repo}/resolve/{revision}/{quote(name, safe='/')}"


def pick(names, count, seed):
    if len(names) < count:
        raise ValueError("Fixture provider has too few eligible recordings")
    return sorted(names, key=lambda name: sha(f"{seed}:{name}".encode()))[:count]


def stage(output, source, group, cohort, uid, text, expected=None):
    raw = sha(source.read_bytes())
    if expected and raw != expected:
        raise ValueError(f"Publisher checksum differs for {uid}")
    if not re.fullmatch(r"[a-zA-Z0-9-]+", uid) or not text.strip():
        raise ValueError(f"Invalid audio ID or reference: {uid}")
    file = output / f"{group}-{cohort}-{uid}.wav"
    subprocess.run([FFMPEG, "-v", "error", "-nostdin", "-i", str(source),
                    "-map_metadata", "-1", "-ac", "1", "-ar", "16000", "-c:a",
                    "pcm_s16le", str(file)], check=True)
    with wave.open(str(file)) as reader:
        if (reader.getframerate(), reader.getnchannels(), reader.getsampwidth()) != (16000, 1, 2):
            raise ValueError(f"Conversion format differs for {uid}")
        frames = reader.getnframes()
        if not 0 < frames <= 480000:
            raise ValueError(f"Audio length is out of bounds for {uid}")
        pcm = reader.readframes(frames)
    return {"file": file.name, "source": group, "cohort": cohort, "reference": text.strip(),
            "sourceSha256": raw, "pcmSha256": sha(pcm), "audioSeconds": frames / 16000}


def manifest(path):
    return json.loads(path.read_text(encoding="utf-8"))["files"]


def mixed(output, temp, split, group, count, legacy):
    path = f"data/{split}"
    metadata = temp / f"{group}.jsonl"
    fetch(immutable("Perle-ai/ASR_Code_Switch", PERLE, f"{path}/metadata.jsonl"), metadata)
    rows = {}
    for line in metadata.read_text(encoding="utf-8").splitlines():
        row = json.loads(line)
        name = PurePosixPath(row["file_name"]).name
        if name.endswith(".mp3"):
            rows[name] = row["transcript"]
    known = {row["sourceFile"]: row for row in legacy}
    if not known.keys() <= rows.keys():
        raise ValueError("The historical mixed records are absent at the pinned revision")
    candidate = pick(rows.keys() - known.keys(), count, f"saldovault-90-v1:{split}")
    def convert(name, cohort):
        original = temp / name
        fetch(immutable("Perle-ai/ASR_Code_Switch", PERLE, f"{path}/audio/{name}"), original)
        row = known.get(name)
        return stage(output, original, group, cohort, PurePosixPath(name).stem,
                     row["reference"] if row else rows[name], row["sourceSha256"] if row else None)
    with ThreadPoolExecutor(max_workers=6) as pool:
        jobs = [pool.submit(convert, name, "dev31") for name in known]
        jobs += [pool.submit(convert, name, "held-out") for name in candidate]
        return [job.result() for job in jobs]


def read_arabic(output, temp, legacy, count):
    prefix = "data/ar_eg"
    metadata = temp / "arabic-test.tsv"
    fetch(immutable("google/fleurs", FLEURS, f"{prefix}/test.tsv"), metadata)
    rows = {}
    with metadata.open(encoding="utf-8", newline="") as stream:
        for row in csv.reader(stream, delimiter="\t"):
            if len(row) > 2 and row[1].endswith(".wav") and row[2].strip():
                rows[PurePosixPath(row[1]).name] = row[2]
    known = {row["file"]: row for row in legacy}
    selected = set(pick(rows.keys() - known.keys(), count, "saldovault-90-v1:fleurs-ar"))
    wanted = selected | known.keys()
    archive = temp / "arabic-test.tar.gz"
    fetch(immutable("google/fleurs", FLEURS, f"{prefix}/audio/test.tar.gz"), archive)
    results = []
    with tarfile.open(archive, "r|gz") as data:
        for item in data:
            name = PurePosixPath(item.name).name
            if item.isfile() and name in wanted:
                row = known.get(name)
                source = temp / name
                source.write_bytes(data.extractfile(item).read())
                results.append(stage(output, source, "read-arabic", "dev31" if row else "held-out",
                                     PurePosixPath(name).stem, row["reference"] if row else rows[name],
                                     row["sourceSha256"] if row else None))
                wanted.remove(name)
                if not wanted:
                    break
    if wanted:
        raise ValueError(f"Missing pinned FLEURS audio: {sorted(wanted)}")
    return results


def english(output, temp, root):
    archive = temp / "test-clean.tar.gz"
    for mirror in ("https://openslr.trmal.net", "https://www.openslr.org"):
        try:
            fetch(f"{mirror}/resources/12/test-clean.tar.gz", archive, timeout=420, retries=0, resume=True)
        except subprocess.CalledProcessError:
            print(f"LibriSpeech download interrupted on {mirror}; trying the next publisher mirror", flush=True)
        else:
            break
    with archive.open("rb") as stream:
        if hashlib.file_digest(stream, "md5").hexdigest() != "32fa31d27d2e1cad72775fee3f4849a9":
            raise ValueError("LibriSpeech publisher archive checksum failed")
    results = []
    with tarfile.open(archive) as data:
        selected = {}
        for item in sorted(data.getmembers(), key=lambda member: member.name):
            path = PurePosixPath(item.name)
            if item.isfile() and path.suffix == ".flac":
                selected.setdefault(path.stem.split("-")[0], item)
                if len(selected) == 6:
                    break
        if len(selected) != 6:
            raise ValueError("Expected six LibriSpeech speakers")
        for item in selected.values():
            path = PurePosixPath(item.name)
            chapter = path.stem.rsplit("-", maxsplit=1)[0]
            ref = str(path.parent / f"{chapter}.trans.txt")
            texts = dict(line.split(maxsplit=1) for line in data.extractfile(ref).read().decode().splitlines())
            sample = temp / path.name
            sample.write_bytes(data.extractfile(item).read())
            results.append(stage(output, sample, "english", "dev31", path.stem, texts[path.stem]))
    results.append(stage(output, root / "third_party/whisper.cpp/bindings/go/samples/jfk.wav", "english",
                         "dev31", "jfk", "And so my fellow Americans ask not what your country can do for you ask what you can do for your country",
                         "59dfb9a4acb36fe2a2affc14bacbee2920ff435cb13cc314a08c13f66ba7860e"))
    return results


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    root = Path.cwd()
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=False)
    evidence = root / "docs/evidence"
    history = manifest(evidence / "dev13/codeswitch-eg-provenance.json")
    history += manifest(evidence / "dev16/codeswitch-validation-provenance.json")
    legacy_arabic = manifest(evidence / "dev13/fleurs-ar-eg-provenance.json")
    with TemporaryDirectory() as directory:
        temp = Path(directory)
        with ThreadPoolExecutor(max_workers=4) as pool:
            jobs = [
                pool.submit(mixed, output, temp, "egyptian_arabic_english", "egyptian-english", 24, history),
                pool.submit(mixed, output, temp, "saudi_arabic_english", "saudi-english", 24, []),
                pool.submit(read_arabic, output, temp, legacy_arabic, 12),
                pool.submit(english, output, temp, root),
            ]
            all_rows = []
            for job in jobs:
                result = job.result()
                print(f"Verified {len(result)} {result[0]['source']} recordings", flush=True)
                all_rows.extend(result)
    if len(all_rows) != 76 or len({row["file"] for row in all_rows}) != len(all_rows):
        raise ValueError("The frozen comparison requires all 76 named recordings")
    header = {"perleRevision": PERLE, "fleursRevision": FLEURS, "rows": all_rows}
    (output / "manifest.json").write_text(json.dumps(header, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"Frozen {len(all_rows)} public clips, PCM identity recorded", flush=True)


if __name__ == "__main__":
    main()
