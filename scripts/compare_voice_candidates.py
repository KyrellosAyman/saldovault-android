"""Compare engines scored on the same clips and bound what rerouting could achieve."""
import argparse
import json
from pathlib import Path

from benchmark_voice_models import checked_inputs, file_hash, summarize
from score_speech_comparison import distance, normalize


def compare(rows, engines):
    scores = {name: summarize(rows, outputs) for name, outputs in engines.items()}
    oracle = {}
    for row in rows:
        name = row["file"]
        reference = normalize(row["reference"]).split()
        choices = [runs[name] for runs in engines.values()
                   if name in runs and not runs[name].get("error") and normalize(runs[name]["text"])]
        if choices:
            oracle[name] = min(choices, key=lambda run: distance(reference, normalize(run["text"]).split()))
    return {"engines": scores, "wholeClipOracle": summarize(rows, oracle)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", type=Path)
    parser.add_argument("results", type=Path, nargs="+")
    args = parser.parse_args()
    rows = checked_inputs(args.inputs)
    digest = file_hash(args.inputs / "manifest.json")
    engines = {}
    for path in args.results:
        evidence = json.loads((path / "provenance.json").read_text(encoding="utf-8"))
        if evidence["manifestSha256"] != digest or path.name in engines:
            raise ValueError(f"Different fixture set or duplicate engine: {path}")
        engines[path.name] = json.loads((path / "outputs.json").read_text(encoding="utf-8"))
    print(json.dumps(compare(rows, engines), indent=2))


if __name__ == "__main__":
    main()
