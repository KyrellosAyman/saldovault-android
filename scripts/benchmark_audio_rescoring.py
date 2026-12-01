"""Test audio-conditioned word selection and beam decoding without reference hints."""
import argparse
from collections import defaultdict
import json
import os
from pathlib import Path
import re
import wave

from benchmark_voice_models import checked_inputs, file_hash, snapshot, speech_language, summarize
from fuse_voice_candidates import FAMILIES, align
from score_speech_comparison import normalize

SAWT = "bnsaid/sawt-asr-ar-en-2b-v1"
PARTS = 4
MODES = ("audio-rescore", "sawt-beam")


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def write(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def word_confidences(engine, tokenizer, encoded, prompt, words):
    import torch
    sentence = " ".join(words)
    tokens = tokenizer(sentence, add_special_tokens=False, return_offsets_mapping=True)
    ids = tokens["input_ids"]
    if not ids or not prompt:
        raise ValueError("The audio scorer needs a nonempty prefix and candidate")
    inputs = torch.tensor([prompt + ids[:-1]], dtype=torch.long)
    logits = engine(encoder_outputs=encoded, decoder_input_ids=inputs, use_cache=False).logits[0]
    logits = logits[len(prompt) - 1:len(prompt) - 1 + len(ids)].float()
    scores = torch.log_softmax(logits, dim=-1).gather(1, torch.tensor(ids).unsqueeze(1)).flatten().tolist()
    results = []
    for word in re.finditer(r"\S+", sentence):
        active = [score for (begin, end), score in zip(tokens["offset_mapping"], scores, strict=True)
                  if begin < word.end() and end > word.start() and end > begin]
        if not active:
            raise ValueError("Tokenizer offsets omitted a candidate word")
        results.append(sum(active) / len(active))
    return results


def score_alignment(anchor, words, scores):
    slots, gaps = align(anchor, words)
    positions = []
    insertions = []
    cursor = 0
    for index, gap in enumerate(gaps):
        past = cursor + len(gap)
        insertions.append((gap, min(scores[cursor:past], default=-99.0)))
        cursor = past
        if index < len(slots):
            word = slots[index]
            positions.append((word, scores[cursor] if word is not None else -99.0))
            cursor += word is not None
    if cursor != len(words):
        raise ValueError("Acoustic scores did not map to the complete transcript")
    return positions, insertions


def supported(aligned, slot, index):
    choices = defaultdict(dict)
    for name, value in aligned.items():
        word, score = value[slot][index]
        family = FAMILIES.get(name, name)
        choices[word][family] = max(score, choices[word].get(family, -99.0))
    return choices


def select_words(anchor, alternatives, scores):
    aligned = {name: score_alignment(anchor, words, scores[name]) for name, words in alternatives.items()}
    result = []
    for index in range(len(anchor) + 1):
        gaps = supported(aligned, 1, index)
        eligible = {phrase: max(values.values()) for phrase, values in gaps.items()
                    if phrase and len(values) >= 2 and max(values.values()) >= -0.5}
        if eligible:
            result.extend(max(eligible, key=lambda phrase: (eligible[phrase], phrase)))
        if index < len(anchor):
            words = supported(aligned, 0, index)
            original = anchor[index]
            base = max(words[original].values())
            choices = {word: max(values.values()) for word, values in words.items() if word is not None}
            best = max(choices, key=lambda word: (choices[word], word))
            required = 0.35 if len(words[best]) >= 2 else 0.85
            result.append(best if choices[best] > base + required else original)
    return result


def decode(inputs, rows, outputs, preceding, digest, part):
    import numpy as np
    import torch
    from transformers import AutoProcessor, CohereAsrForConditionalGeneration

    torch.set_num_threads(min(4, os.cpu_count() or 1))
    model_dir, provenance = snapshot(SAWT, ["*.json", "*.model", "*.safetensors", "*.txt"])
    provenance.update(manifestSha256=digest, runtime="transformers 5.20.0 BF16")
    processor = AutoProcessor.from_pretrained(model_dir, local_files_only=True, trust_remote_code=False)
    model, loaded = CohereAsrForConditionalGeneration.from_pretrained(
        model_dir, local_files_only=True, trust_remote_code=False, dtype=torch.bfloat16,
        low_cpu_mem_usage=True, output_loading_info=True)
    for key in ("missing_keys", "unexpected_keys", "mismatched_keys", "error_msgs"):
        if loaded.get(key):
            raise ValueError(f"Sawt checkpoint {key}: {loaded[key][:4]}")
    model.eval()
    names = {row["file"] for row in rows}
    base = {}
    for directory in sorted(preceding.iterdir()):
        if read(directory / "provenance.json")["manifestSha256"] != digest:
            raise ValueError(f"Mismatched frozen audio for {directory.name}")
        values = read(directory / "outputs.json")
        if set(values) != names:
            raise ValueError(f"Missing baseline clips for {directory.name}")
        base[directory.name] = values

    write(outputs / "provenance.json", provenance)
    result = {mode: {} for mode in MODES}
    subset = rows[part::PARTS]
    with torch.inference_mode(), (outputs / "progress.jsonl").open("w", encoding="utf-8") as progress:
        for index, row in enumerate(subset, 1):
            name = row["file"]
            with wave.open(str(inputs / name)) as audio:
                samples = np.frombuffer(audio.readframes(audio.getnframes()), dtype="<i2").astype(np.float32) / 32768
            features = processor(samples, sampling_rate=16000, return_tensors="pt", language=speech_language(row))
            features = features.to(model.device, dtype=model.dtype)
            encoded = model.model.encoder(features["input_features"], attention_mask=features.get("attention_mask"))
            prompt = features["decoder_input_ids"][0].tolist()
            options = {engine: normalize(result_set[name]["text"]).split() for engine, result_set in base.items()
                       if not result_set[name].get("error") and normalize(result_set[name]["text"])}
            acoustic = {engine: word_confidences(model, processor.tokenizer, encoded, prompt, words)
                        for engine, words in options.items()}
            chosen = select_words(options["cohere-q5"], options, acoustic)
            output_ids = model.generate(**features, encoder_outputs=encoded, do_sample=False,
                                        num_beams=4, max_new_tokens=192)
            beam, = processor.batch_decode(output_ids, skip_special_tokens=True)
            result["audio-rescore"][name] = {"text": " ".join(chosen)}
            result["sawt-beam"][name] = {"text": beam.strip()}
            progress.write(json.dumps({"file": name, **{mode: result[mode][name] for mode in MODES}}, ensure_ascii=False) + "\n")
            progress.flush()
            print(f"Decoded {index}/{len(subset)} clips in partition {part}", flush=True)
    write(outputs / "outputs.json", result)


def merge(slices, output, rows, digest, modes=MODES, prefix="voice-rescore"):
    result = {mode: {} for mode in modes}
    provenance = read(slices / f"{prefix}-0" / "provenance.json")
    if provenance["manifestSha256"] != digest:
        raise ValueError("Mismatched audio manifest")
    for part in range(PARTS):
        folder = slices / f"{prefix}-{part}"
        if read(folder / "provenance.json") != provenance:
            raise ValueError(f"Model snapshot drift in partition {part}")
        values = read(folder / "outputs.json")
        expected = {row["file"] for row in rows[part::PARTS]}
        for mode in modes:
            if set(values[mode]) != expected or set(result[mode]) & expected:
                raise ValueError(f"Incomplete partition {part}")
            result[mode].update(values[mode])
    for mode, transcripts in result.items():
        folder = output / mode
        folder.mkdir()
        metrics = summarize(rows, transcripts)
        write(folder / "outputs.json", transcripts)
        write(folder / "provenance.json", provenance)
        write(folder / "metrics.json", metrics)
        print(mode, json.dumps(metrics, indent=2), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", type=Path)
    parser.add_argument("output", type=Path)
    choices = parser.add_mutually_exclusive_group(required=True)
    choices.add_argument("--part", type=int, choices=range(PARTS))
    choices.add_argument("--merge", type=Path)
    parser.add_argument("--preceding", type=Path)
    args = parser.parse_args()
    rows = checked_inputs(args.inputs)
    digest = file_hash(args.inputs / "manifest.json")
    args.output.mkdir(parents=True, exist_ok=True)
    if args.merge:
        merge(args.merge, args.output, rows, digest)
    else:
        if not args.preceding:
            parser.error("--part requires --preceding")
        decode(args.inputs, rows, args.output, args.preceding, digest, args.part)


if __name__ == "__main__":
    main()
