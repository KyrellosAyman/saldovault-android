"""Compare a reference-free word vote and an optimistic word-level oracle."""
import argparse
from collections import Counter, defaultdict
import json
from pathlib import Path

from benchmark_voice_models import checked_inputs, file_hash, summarize
from score_speech_comparison import normalize

FAMILIES = {
    "cohere-q5": "cohere", "cohere-q8": "cohere", "sawt-q8": "cohere",
    "medium-int8": "whisper", "turbo-eg-int8": "whisper", "dev31-android": "whisper",
}


def align(anchor, words):
    """Assign another transcript's words to anchor positions and intervening gaps."""
    rows = [list(range(len(words) + 1))]
    for i, original in enumerate(anchor, 1):
        row = [i]
        for j, word in enumerate(words, 1):
            row.append(min(rows[-1][j] + 1, row[-1] + 1, rows[-1][j - 1] + (original != word)))
        rows.append(row)
    i, j = len(anchor), len(words)
    slots = [None] * i
    gaps = [[] for _ in range(i + 1)]
    while i or j:
        if i and j and rows[i][j] == rows[i - 1][j - 1] + (anchor[i - 1] != words[j - 1]):
            slots[i - 1] = words[j - 1]
            i, j = i - 1, j - 1
        elif i and rows[i][j] == rows[i - 1][j] + 1:
            i -= 1
        else:
            gaps[i].append(words[j - 1])
            j -= 1
    return slots, [tuple(reversed(gap)) for gap in gaps]


def vote(original, alternatives):
    families = defaultdict(set)
    for engine, choice in alternatives.items():
        families[FAMILIES.get(engine, engine)].add(choice)
    support = Counter(next(iter(group)) for group in families.values() if len(group) == 1)
    for choice in sorted(support, key=lambda value: -support[value]):
        rivals = [count for value, count in support.items() if value != choice]
        if choice != original and support[choice] >= 2 and support[choice] > max(rivals, default=0):
            return choice
    return original


def consensus(options, preferred):
    anchor = options[preferred]
    aligned = {name: align(anchor, words) for name, words in options.items()}
    sentence = []
    for i in range(len(anchor) + 1):
        gap = vote((), {name: item[1][i] for name, item in aligned.items()})
        sentence.extend(gap)
        if i < len(anchor):
            chosen = vote(anchor[i], {name: item[0][i] for name, item in aligned.items()})
            if chosen is not None:
                sentence.append(chosen)
    return sentence


def lattice_options(anchor, options):
    """Permit each aligned alternate token, including gaps, independently."""
    aligned = [align(anchor, words) for words in options.values()]
    columns = []
    for i in range(len(anchor) + 1):
        gaps = [pair[1][i] for pair in aligned]
        for offset in range(max(map(len, gaps))):
            columns.append({gap[offset] if offset < len(gap) else None for gap in gaps})
        if i < len(anchor):
            columns.append({pair[0][i] for pair in aligned})
    return columns


def best_lattice_distance(reference, columns):
    previous = list(range(len(reference) + 1))
    impossible = len(reference) + len(columns) + 1
    for options in columns:
        has_word = any(word is not None for word in options)
        empty = None in options
        current = [min(previous[0] if empty else impossible, previous[0] + 1 if has_word else impossible)]
        for j, ref in enumerate(reference, 1):
            current.append(min(current[-1] + 1,
                               previous[j] if empty else impossible,
                               previous[j] + 1 if has_word else impossible,
                               previous[j - 1] + (ref not in options) if has_word else impossible))
        previous = current
    return previous[-1]


def fuse(rows, engines, preferred):
    combined = {}
    lattice = defaultdict(lambda: {"clips": 0, "words": 0, "edits": 0, "incomplete": 0})
    for row in rows:
        name = row["file"]
        reference = normalize(row["reference"]).split()
        options = {engine: normalize(group[name]["text"]).split() for engine, group in engines.items()
                   if name in group and not group[name].get("error") and normalize(group[name]["text"])}
        key = row["source"] + "/" + row["cohort"]
        stat = lattice[key]
        stat["clips"] += 1
        stat["words"] += len(reference)
        if preferred not in options:
            stat["incomplete"] += 1
            stat["edits"] += len(reference)
            continue
        combined[name] = {"text": " ".join(consensus(options, preferred))}
        stat["edits"] += best_lattice_distance(reference, lattice_options(options[preferred], options))
    for values in lattice.values():
        values["wer"] = values["edits"] / values["words"]
        values["meets90"] = values["edits"] * 10 <= values["words"] and values["incomplete"] == 0
    return combined, {"consensus": summarize(rows, combined), "optimisticWordOracle": lattice,
                      "engines": list(engines), "anchor": preferred}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", type=Path)
    parser.add_argument("out", type=Path)
    parser.add_argument("--anchor", default="cohere-q5")
    parser.add_argument("results", nargs="+", type=Path)
    args = parser.parse_args()
    rows = checked_inputs(args.inputs)
    digest = file_hash(args.inputs / "manifest.json")
    names = {row["file"] for row in rows}
    engines = {}
    for path in args.results:
        metadata = json.loads((path / "provenance.json").read_text(encoding="utf-8"))
        transcripts = json.loads((path / "outputs.json").read_text(encoding="utf-8"))
        if metadata["manifestSha256"] != digest or path.name in engines or set(transcripts) != names:
            raise ValueError(f"Mismatched input or incomplete output for {path}")
        engines[path.name] = transcripts
    combined, results = fuse(rows, engines, args.anchor)
    results["manifestSha256"] = digest
    args.out.mkdir(parents=True, exist_ok=True)
    for filename, value in (("outputs.json", combined), ("metrics.json", results)):
        (args.out / filename).write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(results, indent=2), flush=True)


if __name__ == "__main__":
    main()
