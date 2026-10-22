"""Verify native encoder reuse against the unchanged callback path and a pre-change capture."""
import argparse
import copy
import json
from pathlib import Path


def check(reference, candidate):
    def indexed(report):
        rows = {}
        for row in report["runs"]:
            key = (row["folder"], row["file"], row["mode"])
            if key in rows:
                raise ValueError("Duplicate native observation")
            rows[key] = row
        return rows

    before, after = indexed(reference), indexed(candidate)
    automatic = {key for key in before if key[2] == "auto"}
    callbacks = {(folder, file, "callback") for folder, file, _ in automatic}
    if not automatic or set(after) != set(before) | callbacks:
        raise ValueError("Incomplete or unexpected comparison cases")
    for key, original in before.items():
        actual = after[key]
        if (actual["nativeStatus"], actual["transcript"]) != (original["nativeStatus"], original["transcript"]):
            raise ValueError(f"Native output changed: {key}")
        if key in automatic:
            if original["nativeStatus"] != 0 or not original["transcript"].strip():
                raise ValueError("Reference automatic transcription did not complete")
            callback = after[(key[0], key[1], "callback")]
            if (callback["nativeStatus"], callback["transcript"], callback["encoderRuns"]) != (original["nativeStatus"], original["transcript"], original["encoderRuns"]):
                raise ValueError(f"Unchanged callback path differs: {key}")
            if actual["encoderRuns"] != original["encoderRuns"] - 1:
                raise ValueError(f"Expected exactly one removed encoder pass: {key}")
        elif actual["encoderRuns"] != original["encoderRuns"]:
            raise ValueError(f"A guarded path changed: {key}")
    baseline_ms = sum(before[key]["elapsedMs"] for key in automatic)
    candidate_ms = sum(after[key]["elapsedMs"] for key in automatic)
    if baseline_ms <= 0 or candidate_ms <= 0:
        raise ValueError("Invalid native inference timing")
    return {"automaticClips": len(automatic), "guardedCases": len(before) - len(automatic),
            "exactTranscriptsUnchanged": True, "removedEncoderPasses": len(automatic),
            "referenceInferenceMs": baseline_ms, "candidateInferenceMs": candidate_ms,
            "pairedRunTimeRatio": candidate_ms / baseline_ms,
            "scope": "Native regression and this host run only. Existing transcript errors remain; no financial-field, ARM, latency-percentile or peak-memory acceptance."}


def self_test():
    row = {"folder": "test", "file": "public.wav", "mode": "auto", "nativeStatus": 0,
           "transcript": "عربي English", "encoderRuns": 2, "elapsedMs": 10}
    reference = {"runs": [row]}
    candidate = {"runs": [dict(row, encoderRuns=1), dict(row, mode="callback")]}
    if check(reference, candidate)["removedEncoderPasses"] != 1:
        raise RuntimeError("Valid comparison failed")
    invalid = []
    for key, value in [("transcript", "different"), ("nativeStatus", -1), ("encoderRuns", 2)]:
        changed = copy.deepcopy(candidate);changed["runs"][0][key] = value;invalid.append(changed)
    invalid += [{"runs": candidate["runs"][:1]}, {"runs": candidate["runs"] * 2}]
    for changed in invalid:
        try:
            check(reference, changed)
        except ValueError:
            continue
        raise RuntimeError("Invalid/incomplete native comparison accepted")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("reference", type=Path, nargs="?")
    parser.add_argument("candidate", type=Path, nargs="?")
    parser.add_argument("--output", type=Path)
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    if args.self_test:
        self_test();print("Encoder comparison self-test passed")
    else:
        if args.reference is None or args.candidate is None:
            parser.error("reference and candidate reports are required")
        result = check(json.loads(args.reference.read_text(encoding="utf-8-sig")), json.loads(args.candidate.read_text(encoding="utf-8-sig")))
        content = json.dumps(result, indent=2) + "\n"
        if args.output:
            with args.output.open("x", encoding="utf-8") as output:
                output.write(content)
        print(content, end="")
