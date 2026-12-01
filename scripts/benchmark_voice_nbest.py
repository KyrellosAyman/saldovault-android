"""Compare wider acoustic decoding, Bayes-risk selection, and word posteriors."""
import argparse
from collections import defaultdict
import math
import os
from pathlib import Path
import wave

from benchmark_audio_rescoring import PARTS, SAWT, merge, write
from benchmark_voice_models import checked_inputs, file_hash, snapshot, speech_language
from fuse_voice_candidates import align
from score_speech_comparison import distance, normalize

REVISION = "3ad86468bf0efa9e1c910a084c47e53cab3b3cc3"
MODES = ("sawt-beam8", "sawt-mbr", "sawt-posterior")


def weigh(candidates, scores):
    weighted = defaultdict(float)
    peak = max((score for score in scores if math.isfinite(score)), default=0.0)
    for text, score in zip(candidates, scores, strict=True):
        words = tuple(normalize(text).split())
        if words and math.isfinite(score):
            weighted[words] += math.exp(8 * (score - peak))
    return weighted


def choose(weighted):
    if not weighted:
        return {mode: "" for mode in MODES}
    anchor = next(iter(weighted))
    mbr = min(weighted, key=lambda candidate: sum(
        weight * distance(reference, candidate) / len(reference) for reference, weight in weighted.items()))
    views = [(align(anchor, candidate), weight) for candidate, weight in weighted.items()]
    total = sum(weighted.values())
    advanced = []
    for position in range(len(anchor) + 1):
        gaps = defaultdict(float)
        positions = defaultdict(float)
        for (slots, insertions), weight in views:
            gaps[insertions[position]] += weight
            if position < len(anchor):
                positions[slots[position]] += weight
        gap = max(gaps, key=gaps.get)
        if gaps[gap] > total / 2:
            advanced.extend(gap)
        if position < len(anchor):
            word = max(positions, key=positions.get)
            if positions[word] <= total / 2:
                word = anchor[position]
            if word is not None:
                advanced.append(word)
    return dict(zip(MODES, (" ".join(anchor), " ".join(mbr), " ".join(advanced)), strict=True))


def decode(inputs, rows, results, digest, part):
    import numpy as np
    import torch
    from transformers import AutoProcessor, CohereAsrForConditionalGeneration

    torch.set_num_threads(min(4, os.cpu_count() or 1))
    path, provenance = snapshot(SAWT, ["*.json", "*.model", "*.safetensors", "*.txt"], REVISION)
    provenance.update(manifestSha256=digest, runtime="transformers 5.20.0 BF16, eight beams")
    processor = AutoProcessor.from_pretrained(path, local_files_only=True, trust_remote_code=False)
    model, checked = CohereAsrForConditionalGeneration.from_pretrained(
        path, local_files_only=True, trust_remote_code=False, dtype=torch.bfloat16,
        low_cpu_mem_usage=True, output_loading_info=True)
    for key in ("missing_keys", "unexpected_keys", "mismatched_keys", "error_msgs"):
        if checked.get(key):
            raise ValueError(f"Sawt checkpoint {key}: {checked[key][:4]}")
    model.eval()
    write(results / "provenance.json", provenance)
    transcripts = {mode: {} for mode in MODES}
    subset = rows[part::PARTS]
    with torch.inference_mode():
        for index, row in enumerate(subset, 1):
            name = row["file"]
            with wave.open(str(inputs / name)) as source:
                samples = np.frombuffer(source.readframes(source.getnframes()), dtype="<i2").astype(np.float32) / 32768
            features = processor(samples, sampling_rate=16000, return_tensors="pt", language=speech_language(row))
            features = features.to(model.device, dtype=model.dtype)
            result = model.generate(**features, do_sample=False, num_beams=8, num_return_sequences=8,
                                    max_new_tokens=192, output_scores=True, return_dict_in_generate=True)
            texts = processor.batch_decode(result.sequences, skip_special_tokens=True)
            final = choose(weigh(texts, result.sequences_scores.tolist()))
            final["sawt-beam8"] = texts[0].strip()
            for mode, text in final.items():
                transcripts[mode][name] = {"text": text}
            write(results / "outputs.json", transcripts)
            print(f"Decoded {index}/{len(subset)} clips in partition {part}", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", type=Path)
    parser.add_argument("results", type=Path)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--part", type=int, choices=range(PARTS))
    mode.add_argument("--merge", type=Path)
    args = parser.parse_args()
    rows = checked_inputs(args.inputs)
    digest = file_hash(args.inputs / "manifest.json")
    args.results.mkdir(parents=True, exist_ok=True)
    if args.merge:
        merge(args.merge, args.results, rows, digest, MODES, "voice-nbest")
    else:
        decode(args.inputs, rows, args.results, digest, args.part)


if __name__ == "__main__":
    main()
