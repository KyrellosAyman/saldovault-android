"""Reproduce this diagnostic decision using the unchanged repository scorer."""
import json
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT.parents[2] / "scripts"))
from score_speech_comparison import normalize, distance, self_test

self_test()
reports = [json.loads((ROOT / name).read_text(encoding="utf-8"))
           for name in ("baseline-01.json", "candidate-01.json")]
baseline, candidate = reports
if any(len(report["runs"]) != 10 or "failure" in report for report in reports):
    raise ValueError("Missing or failed native outputs")
for left, right in zip(baseline["runs"], candidate["runs"], strict=True):
    for field in ("file", "reference", "group", "audioSeconds"):
        if left[field] != right[field]:
            raise ValueError("Mismatched paired fixture: " + field)

results = {}
for engine, report in zip(("whisper", "moonshine"), reports, strict=True):
    groups = {}
    for run in report["runs"]:
        words = normalize(run["reference"]).split()
        if not words:
            raise ValueError("Empty reference")
        group = groups.setdefault(run["group"], {"referenceWords": 0, "wordEdits": 0, "elapsedMs": 0})
        group["referenceWords"] += len(words)
        group["wordEdits"] += distance(words, normalize(run["transcript"]).split())
        group["elapsedMs"] += run["elapsedMs"]
    results[engine] = dict(groups=groups, inferenceMs=sum(r["elapsedMs"] for r in report["runs"]),
                           loadMs=report["loadMs"], pssAfterLoadKb=report["pssAfterLoadKb"],
                           largestRecordedPssKb=max(r["pssKb"] for r in report["runs"]))
b, c = results["whisper"], results["moonshine"]
mixed = ("codeswitch", "codeswitch-validation")
checks = {
    "allOutputsNonemptyAndCandidateLinesComplete": all(r["transcript"].strip() for p in reports for r in p["runs"]) and all(r["reportedLineComplete"] is True for r in candidate["runs"]),
    "mixedAtLeastThreeFewerWordEdits": sum(b["groups"][g]["wordEdits"] - c["groups"][g]["wordEdits"] for g in mixed) >= 3,
    "neitherMixedGroupWorse": all(c["groups"][g]["wordEdits"] <= b["groups"][g]["wordEdits"] for g in mixed),
    "readArabicNotWorse": c["groups"]["arabic"]["wordEdits"] <= b["groups"]["arabic"]["wordEdits"],
    "englishNotWorse": c["groups"]["english"]["wordEdits"] <= b["groups"]["english"]["wordEdits"],
    "inferenceWithin125Percent": c["inferenceMs"] <= b["inferenceMs"] * 1.25,
}
output = dict(models=results, checks=checks, firstComparisonQualifies=all(checks.values()),
              decision="eligible for repeat, not adoption" if all(checks.values()) else "reject default replacement",
              eos="not exposed; line completion is not EOS", scope="single-run public diagnostic clips; no financial-field, streaming-partial or hardware acceptance")
(ROOT / "decision.json").write_text(json.dumps(output, indent=2) + "\n", encoding="utf-8")
print(json.dumps({"checks": checks, "decision": output["decision"]}, indent=2))
