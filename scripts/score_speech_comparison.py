"""Score public fixture transcripts; this does not measure financial-field accuracy."""
import argparse
import json
from pathlib import Path
import unicodedata


def normalize(text):
    text = unicodedata.normalize("NFKC", text).casefold()
    return " ".join("".join(
        " " if unicodedata.category(char)[0] in "PS" else char
        for char in text
        if unicodedata.category(char)[0] != "M" and char != "\u0640"
    ).split())


def distance(reference, hypothesis):
    previous = list(range(len(hypothesis) + 1))
    for i, expected in enumerate(reference, 1):
        current = [i]
        for j, actual in enumerate(hypothesis, 1):
            current.append(min(current[-1] + 1, previous[j] + 1,
                               previous[j - 1] + (expected != actual)))
        previous = current
    return previous[-1]


def score(report):
    models = {}
    for run in report["runs"]:
        expected = normalize(run["reference"]).split()
        actual = normalize(run["transcript"]).split()
        if not expected:
            raise ValueError("An empty reference cannot establish WER")
        row = models.setdefault(run["model"], {"clips": [], "referenceWords": 0, "wordEdits": 0, "incompleteClips": 0})
        if run.get("reachedEOS") is False:
            row["incompleteClips"] += 1
        edits = distance(expected, actual)
        row["referenceWords"] += len(expected)
        row["wordEdits"] += edits
        row["clips"].append({"file": run["file"], "referenceWords": len(expected),
                             "wordEdits": edits, "wer": edits / len(expected),
                             "elapsedMs": run["elapsedMs"], "audioSeconds": run["audioSeconds"],
                             "complete": run.get("reachedEOS") is not False})
    if not models:
        raise ValueError("No completed transcript pairs")
    for row in models.values():
        row["wer"] = row["wordEdits"] / row["referenceWords"]
    return {"sourceScope": report["scope"], "sdk": report["sdk"], "abi": report["abi"],
            "normalization": "Unicode NFKC, casefold, remove combining marks and Arabic tatweel, replace punctuation/symbols with spaces, collapse whitespace. No number-word conversion or Arabic spelling unification.",
            "scope": "Small public sample comparison only; no held-out financial-field or natural-diary acceptance. WER is not financial accuracy or a confidence score.",
            "models": models}


def self_test():
    if normalize("الـ Task، جَدِيدة!") != "ال task جديدة":
        raise RuntimeError("Arabic/mixed-script normalization failed")
    for reference, hypothesis, expected in [([], [], 0), (["a"], [], 1),
                                            ([], ["a"], 1), (["a"], ["b"], 1),
                                            (["a", "b"], ["a", "b"], 0),
                                            (["a", "b"], ["b"], 1)]:
        if distance(reference, hypothesis) != expected:
            raise RuntimeError("Edit distance failed")
    sample = {"scope": "test", "sdk": 36, "abi": "test", "runs": [
        {"model": "m", "reference": "a b", "transcript": "a c", "file": "x", "elapsedMs": 1, "audioSeconds": 2},
        {"model": "m", "reference": "d", "transcript": "d", "file": "y", "elapsedMs": 1, "audioSeconds": 2}]}
    if score(sample)["models"]["m"]["wer"] != 1 / 3:
        raise RuntimeError("Corpus weighting failed")
    sample["runs"][0]["reachedEOS"] = False
    if score(sample)["models"]["m"]["incompleteClips"] != 1:
        raise RuntimeError("Truncated generation concealed")
    sample["runs"][0]["reference"] = ""
    try:
        score(sample)
    except ValueError:
        pass
    else:
        raise RuntimeError("Empty reference accepted")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("report", nargs="?", type=Path)
    parser.add_argument("--output", type=Path)
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    if args.self_test:
        self_test()
        print("Speech comparison scorer self-test passed")
    else:
        if args.report is None:
            parser.error("report is required")
        result = json.dumps(score(json.loads(args.report.read_text(encoding="utf-8-sig"))), indent=2, ensure_ascii=False) + "\n"
        if args.output:
            with args.output.open("x", encoding="utf-8") as output:
                output.write(result)
        else:
            print(result, end="")
