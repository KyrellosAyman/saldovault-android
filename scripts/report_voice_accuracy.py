"""Report per-group word error rates using the existing SaldoVault normalization."""
from collections import defaultdict
import json
import math
from pathlib import Path
import sys

from score_speech_comparison import distance, normalize


def summarize(report):
    models = defaultdict(lambda: defaultdict(list))
    for run in report["runs"]:
        models[run["model"]][run["group"]].append(run)
    if not models:
        raise ValueError("No speech results")
    result = {}
    for model, groups in models.items():
        result[model] = {}
        for group, rows in groups.items():
            words = edits = 0
            for row in rows:
                reference = normalize(row["reference"]).split()
                if not reference:
                    raise ValueError("Cannot score an empty reference")
                words += len(reference)
                edits += distance(reference, normalize(row["transcript"]).split())
            elapsed = sorted(row["elapsedMs"] for row in rows)
            incomplete = sum(not row["complete"] for row in rows)
            result[model][group] = {
                "clips": len(rows), "words": words, "edits": edits, "wer": edits / words,
                "incomplete": incomplete,
                "p95Milliseconds": elapsed[math.ceil(0.95 * len(elapsed)) - 1],
                "meetsObservedTarget": incomplete == 0 and edits * 20 <= words,
            }
            finance = [row for row in rows if "expectedFields" in row]
            if finance:
                fields = ("amount", "currency", "kind", "method")
                for key in ("financialFields", "fieldsFromReference"):
                    exact = {field: sum(row[key].get(field) == row["expectedFields"][field] for row in finance)
                             for field in fields}
                    exact["all"] = sum(row[key] == row["expectedFields"] for row in finance)
                    result[model][group][key] = {"correct": exact, "clips": len(finance)}
    return result


print(json.dumps(summarize(json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))), indent=2))
