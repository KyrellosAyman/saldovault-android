"""Reproduce the fixed dual-model decision with the existing transcript scorer."""
import json
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT.parents[2] / "scripts"))
from score_speech_comparison import normalize, distance, self_test

self_test()
reports = {engine: json.loads((ROOT / file).read_text(encoding="utf-8")) for engine, file in
           (("whisper", "baseline-01.json"), ("moonshine", "arabic-control-01.json"), ("dual", "candidate-01.json"))}
for report in reports.values():
    if len(report["runs"]) != 10:
        raise ValueError("Missing native outputs")
for rows in zip(*(p["runs"] for p in reports.values()), strict=True):
    for field in ("file", "reference", "group", "audioSeconds"):
        if len({r[field] for r in rows}) != 1:
            raise ValueError("Mismatched paired fixture: " + field)

results = {}
for engine, report in reports.items():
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
b, a, c = (results[k] for k in ("whisper", "moonshine", "dual"))
mixed = ("codeswitch", "codeswitch-validation")
checks = {
    "allNativeRunnersPassed": all(json.loads((ROOT / name).read_text(encoding="utf-8"))["all_passed"] for name in ("baseline-runner-01.json", "arabic-control-runner-01.json", "candidate-runner-01.json")),
    "nonemptyCompletedSelectedOutputs": all(r["transcript"].strip() for p in reports.values() for r in p["runs"]) and all(r["reportedLineComplete"] is True for k in ("moonshine", "dual") for r in reports[k]["runs"]),
    "mixedThreeFewerThanCurrent": sum(b["groups"][g]["wordEdits"]-c["groups"][g]["wordEdits"] for g in mixed) >= 3,
    "neitherMixedGroupWorseThanCurrent": all(c["groups"][g]["wordEdits"] <= b["groups"][g]["wordEdits"] for g in mixed),
    "arabicAndEnglishNotWorseThanCurrent": all(c["groups"][g]["wordEdits"] <= b["groups"][g]["wordEdits"] for g in ("arabic", "english")),
    "retainMoonshineMixedBenefit": sum(c["groups"][g]["wordEdits"] for g in mixed) <= sum(a["groups"][g]["wordEdits"] for g in mixed),
    "retainMoonshineArabicBenefit": c["groups"]["arabic"]["wordEdits"] <= a["groups"]["arabic"]["wordEdits"],
    "inferenceWithin125Percent": c["inferenceMs"] <= b["inferenceMs"]*1.25,
}
output = dict(models=results, checks=checks, firstComparisonQualifies=all(checks.values()),
              decision="eligible for repeat, not adoption" if all(checks.values()) else "reject this routing variant",
              scope="single-run prerecorded public diagnostics; not financial-field, streaming-partial or hardware acceptance")
(ROOT / "decision.json").write_text(json.dumps(output, indent=2)+"\n", encoding="utf-8")
print(json.dumps({"checks": checks, "decision": output["decision"]}, indent=2))
