"""Freeze public mixed-speech calibration and fresh audit clips, disjoint from the original test."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path, PurePosixPath
from tempfile import TemporaryDirectory

from benchmark_voice_models import checked_inputs, file_hash
from score_speech_comparison import normalize
from stage_public_voice import PERLE, fetch, immutable, pick, stage

DATASET = "Perle-ai/ASR_Code_Switch"
COUNTS = {"adaptation": 48, "fresh": 28}
GROUPS = {"egyptian-english": "egyptian_arabic_english", "saudi-english": "saudi_arabic_english"}


def get_samples(temp, name, prefix, excluded_ids, seen_text):
    metadata = temp / (name + ".jsonl")
    fetch(immutable(DATASET, PERLE, prefix + "/metadata.jsonl"), metadata)
    eligible = {}
    for record in metadata.read_text(encoding="utf-8").splitlines():
        row = json.loads(record)
        source = PurePosixPath(row["file_name"]).name
        reference = normalize(row["transcript"])
        if not source.endswith(".mp3") or source[:-4] in excluded_ids or not reference or reference in seen_text:
            continue
        if source in eligible:
            raise ValueError(f"Repeated source ID {source}")
        eligible[source] = row["transcript"]
        seen_text.add(reference)
    result = []
    for cohort, count in COUNTS.items():
        selected = pick(eligible.keys(), count, f"saldovault-v33-{cohort}:{name}")
        result.extend((name, prefix, cohort, source, eligible.pop(source)) for source in selected)
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("previous", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    baseline = checked_inputs(args.previous)
    previous = file_hash(args.previous / "manifest.json")
    seen_text = {normalize(row["reference"]) for row in baseline}
    excluded = {Path(row["file"]).stem.removeprefix(f"{row['source']}-{row['cohort']}-") for row in baseline}
    for cohort in COUNTS:
        (args.output / cohort).mkdir(parents=True, exist_ok=False)
    with TemporaryDirectory() as directory:
        temp = Path(directory)
        samples = []
        for group, split in GROUPS.items():
            samples.extend(get_samples(temp, group, "data/" + split, excluded, seen_text))

        def convert(sample):
            group, prefix, cohort, name, reference = sample
            original = temp / name
            fetch(immutable(DATASET, PERLE, f"{prefix}/audio/{name}"), original)
            return stage(args.output / cohort, original, group, cohort, Path(name).stem, reference)

        with ThreadPoolExecutor(max_workers=10) as pool:
            rows = list(pool.map(convert, samples))
    for field in ("pcmSha256", "sourceSha256"):
        old = {row[field] for row in baseline}
        new = {row[field] for row in rows}
        if old & new or len(new) != len(rows):
            raise ValueError(f"Audio repeated across partitions for {field}")
    for cohort, count in COUNTS.items():
        selected = [row for row in rows if row["cohort"] == cohort]
        if any(sum(row["source"] == group for row in selected) != count for group in GROUPS):
            raise ValueError(f"Incorrect size for {cohort}")
        manifest = {"rows": selected, "perleRevision": PERLE, "excludedManifestSha256": previous}
        (args.output / cohort / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print(f"Froze {len(selected)} {cohort} files", flush=True)


if __name__ == "__main__":
    main()
