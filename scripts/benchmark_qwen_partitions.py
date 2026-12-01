"""Run or reconcile four CPU partitions of the same QwenCleo benchmark."""
import argparse
import json
import os
from pathlib import Path

from benchmark_voice_models import QWEN, QWEN_REVISION, checked_inputs, file_hash, run_qwen, snapshot, summarize

PARTS = 4


def save(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def load(path):
    return json.loads(path.read_text(encoding="utf-8"))


def run_partition(inputs, rows, output, manifest_hash, number):
    model, provenance = snapshot(QWEN, pinned_revision=QWEN_REVISION)
    provenance.update(runtime="qwen-asr 0.0.6", manifestSha256=manifest_hash)
    save(output / "provenance.json", provenance)
    subset = rows[number::PARTS]
    data = run_qwen(inputs, subset, model, output, threads=min(4, os.cpu_count() or 1))
    if set(data) != {row["file"] for row in subset}:
        raise ValueError(f"Output identities differ for QwenCleo partition {number}")
    save(output / "outputs.json", data)


def merge_partitions(rows, folder, output, manifest_hash):
    outputs = {}
    provenance = load(folder / "voice-shard-0" / "provenance.json")
    if (provenance.get("repository"), provenance.get("revision"), provenance.get("manifestSha256")) != (
            QWEN, QWEN_REVISION, manifest_hash):
        raise ValueError("QwenCleo partition provenance differs from the pinned manifest or model")
    for number in range(PARTS):
        part = folder / f"voice-shard-{number}"
        if load(part / "provenance.json") != provenance:
            raise ValueError(f"Provenance differs for partition {number}")
        data = load(part / "outputs.json")
        expected = {row["file"] for row in rows[number::PARTS]}
        if set(data) != expected or set(outputs) & expected:
            raise ValueError(f"Incorrect or duplicate output filenames for partition {number}")
        outputs.update(data)
    summary = summarize(rows, outputs)
    save(output / "outputs.json", outputs)
    save(output / "metrics.json", summary)
    save(output / "provenance.json", provenance)
    print(json.dumps(summary, indent=2), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", type=Path)
    parser.add_argument("output", type=Path)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--partition", type=int, choices=range(PARTS))
    mode.add_argument("--merge", type=Path)
    args = parser.parse_args()
    rows = checked_inputs(args.inputs)
    digest = file_hash(args.inputs / "manifest.json")
    args.output.mkdir(parents=True, exist_ok=False)
    if args.merge:
        merge_partitions(rows, args.merge, args.output, digest)
    else:
        run_partition(args.inputs, rows, args.output, digest, args.partition)


if __name__ == "__main__":
    main()
