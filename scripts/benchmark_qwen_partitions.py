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


def read_partial(rows, folder, manifest_hash):
    provenance = load(folder / "provenance.json")
    if (provenance.get("repository"), provenance.get("revision"), provenance.get("runtime"),
        provenance.get("manifestSha256")) != (QWEN, QWEN_REVISION, "qwen-asr 0.0.6", manifest_hash):
        raise ValueError("The retained QwenCleo output uses different inputs or weights")
    names = {row["file"] for row in rows}
    data = {}
    with (folder / "qwen-progress.jsonl").open(encoding="utf-8") as stream:
        for line in stream:
            if not line.endswith("\n"):
                break  # The cancelled runner may have stopped writing its last row.
            result = json.loads(line)
            name = result.pop("file")
            if name not in names or name in data or not isinstance(result["text"], str):
                raise ValueError(f"Invalid retained QwenCleo transcript: {name}")
            data[name] = result
    return provenance, data


def run_partition(inputs, rows, output, manifest_hash, number, retained):
    subset = rows[number::PARTS]
    previous, cached = read_partial(rows, retained, manifest_hash)
    data = {row["file"]: cached[row["file"]] for row in subset if row["file"] in cached}
    missing = [row for row in subset if row["file"] not in data]
    print(f"Retained {len(cached)} of {len(rows)} clips; partition {number} resumes {len(missing)}", flush=True)
    if missing:
        model, provenance = snapshot(QWEN, pinned_revision=QWEN_REVISION)
        provenance.update(runtime="qwen-asr 0.0.6", manifestSha256=manifest_hash)
        if provenance != previous:
            raise ValueError("The restored model differs from the original QwenCleo run")
        data.update(run_qwen(inputs, missing, model, output, threads=min(4, os.cpu_count() or 1)))
    if set(data) != {row["file"] for row in subset}:
        raise ValueError(f"Output identities differ for QwenCleo partition {number}")
    save(output / "provenance.json", previous)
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
    parser.add_argument("--resume", type=Path)
    args = parser.parse_args()
    if args.partition is not None and not args.resume:
        parser.error("--partition requires --resume")
    rows = checked_inputs(args.inputs)
    digest = file_hash(args.inputs / "manifest.json")
    args.output.mkdir(parents=True, exist_ok=False)
    if args.merge:
        merge_partitions(rows, args.merge, args.output, digest)
    else:
        run_partition(args.inputs, rows, args.output, digest, args.partition, args.resume)


if __name__ == "__main__":
    main()
