"""Replay the frozen public fixture in Android and check the output identities."""
import argparse
import json
from pathlib import Path
import wave

from benchmark_voice_models import checked_inputs, file_hash, summarize


def stage(inputs, output, rows):
    output.mkdir(parents=True, exist_ok=False)
    manifest = []
    for item in rows:
        name = item["file"].removesuffix(".wav") + ".pcm"
        with wave.open(str(inputs / item["file"])) as audio:
            (output / name).write_bytes(audio.readframes(audio.getnframes()))
        language = {"read-arabic": "ar", "english": "en"}.get(item["source"], "auto")
        manifest.append({"file": name, "sha256": item["pcmSha256"],
                         "group": item["source"], "reference": item["reference"],
                         "preferredLanguage": language})
    (output / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False) + "\n", encoding="utf-8")


def score(inputs, rows, result):
    report = json.loads((result / "voice-accuracy.json").read_text(encoding="utf-8"))
    expected = {row["file"].removesuffix(".wav") + ".pcm": row for row in rows}
    outputs = {}
    for run in report["runs"]:
        name = run["file"]
        row = expected[name]
        if (run["sha256"], run["reference"]) != (row["pcmSha256"], row["reference"]):
            raise ValueError(f"Android fixture identity mismatch: {name}")
        baseline_path = "selected" if row["source"] in ("english", "read-arabic") else "automatic"
        if run["model"] == baseline_path:
            if row["file"] in outputs:
                raise ValueError(f"Duplicate Android result: {name}")
            outputs[row["file"]] = {"text": run["transcript"] if run["complete"] else "",
                                    "error": None if run["complete"] else "Incomplete",
                                    "elapsedSeconds": run["elapsedMs"] / 1000}
    metrics = summarize(rows, outputs)
    for name, data in {
        "metrics.json": metrics,
        "outputs.json": outputs,
        "provenance.json": {"runtime": "dev31 Android", "manifestSha256": file_hash(inputs / "manifest.json"),
                            "androidSdk": report["sdk"], "androidAbi": report["abi"]},
    }.items():
        (result / name).write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(metrics, indent=2))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=("stage", "score"))
    parser.add_argument("inputs", type=Path)
    parser.add_argument("location", type=Path)
    args = parser.parse_args()
    rows = checked_inputs(args.inputs)
    if args.command == "stage":
        stage(args.inputs, args.location, rows)
    else:
        score(args.inputs, rows, args.location)


if __name__ == "__main__":
    main()
