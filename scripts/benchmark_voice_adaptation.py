"""Calibrate Sawt's decoder token priors on disjoint public speech and test paired real audio."""
import argparse
from collections import Counter
import json
import math
import os
from pathlib import Path
import wave

from benchmark_audio_rescoring import PARTS, SAWT, read, write
from benchmark_voice_models import LIMITS, checked_inputs, file_hash, snapshot, speech_language, summarize
from benchmark_voice_nbest import REVISION
from score_speech_comparison import normalize

GROUPS = ("egyptian-english", "saudi-english")
TRAIN_COUNTS = {(group, "adaptation"): 48 for group in GROUPS}
FRESH_COUNTS = {(group, "fresh"): 28 for group in GROUPS}
OUTPUTS = ("adapted", "fresh-baseline", "fresh-adapted")


def calibration_bias(observed, predicted, reserved):
    if len(observed) != len(predicted):
        raise ValueError("Token count shapes differ")
    return [0.0 if index in reserved else 0.55 * max(-1.0, min(1.0, math.log((true + 8) / (expected + 8))))
            for index, (true, expected) in enumerate(zip(observed, predicted, strict=True))]


def setup():
    import torch
    from transformers import AutoProcessor, CohereAsrForConditionalGeneration

    torch.set_num_threads(min(4, os.cpu_count() or 1))
    source, provenance = snapshot(SAWT, ["*.json", "*.model", "*.safetensors", "*.txt"], REVISION)
    processor = AutoProcessor.from_pretrained(source, local_files_only=True, trust_remote_code=False)
    engine, state = CohereAsrForConditionalGeneration.from_pretrained(
        source, local_files_only=True, trust_remote_code=False, dtype=torch.bfloat16,
        low_cpu_mem_usage=True, output_loading_info=True)
    for key in ("missing_keys", "unexpected_keys", "mismatched_keys", "error_msgs"):
        if state.get(key):
            raise ValueError(f"Sawt checkpoint {key}: {state[key][:4]}")
    return engine.eval(), processor, provenance


def encode_audio(processor, engine, root, row):
    import numpy as np

    with wave.open(str(root / row["file"])) as source:
        samples = np.frombuffer(source.readframes(source.getnframes()), dtype="<i2").astype(np.float32) / 32768
    return processor(samples, sampling_rate=16000, return_tensors="pt", language=speech_language(row)).to(
        engine.device, dtype=engine.dtype)


def fit(training, destination):
    import torch

    rows = checked_inputs(training)
    if Counter((row["source"], row["cohort"]) for row in rows) != TRAIN_COUNTS:
        raise ValueError("The public adaptation partition differs from the declared group counts")
    engine, processor, provenance = setup()
    observed = torch.zeros(engine.proj_out.out_features, dtype=torch.float64)
    predicted = observed.clone()
    with torch.inference_mode():
        for index, row in enumerate(rows, 1):
            rhs = processor.tokenizer(normalize(row["reference"]), add_special_tokens=False)["input_ids"]
            if not rhs:
                raise ValueError("Missing calibration reference")
            features = encode_audio(processor, engine, training, row)
            prompt = features["decoder_input_ids"][0].tolist()
            sequence = torch.tensor([prompt + rhs[:-1]], dtype=torch.long)
            logits = engine(input_features=features["input_features"], attention_mask=features.get("attention_mask"),
                            decoder_input_ids=sequence, use_cache=False).logits[0]
            selected = logits[len(prompt) - 1:len(prompt) - 1 + len(rhs)].float()
            predicted += torch.softmax(selected, dim=-1).sum(dim=0, dtype=torch.float64)
            observed += torch.bincount(torch.tensor(rhs), minlength=len(observed))
            if index % 8 == 0 or index == len(rows):
                print(f"Calibrated {index}/{len(rows)} public recordings", flush=True)
    bias = calibration_bias(observed.tolist(), predicted.tolist(), set(processor.tokenizer.all_special_ids))
    if not any(abs(value) > 0.05 for value in bias):
        raise ValueError("Calibration produced no substantive token adjustment")
    write(destination / "calibration.json", {"trainingManifestSha256": file_hash(training / "manifest.json"),
          "excludedManifestSha256": read(training / "manifest.json")["excludedManifestSha256"],
          "model": provenance, "bias": bias})


def beam(engine, processor, inputs):
    tokens = engine.generate(**inputs, do_sample=False, num_beams=4, max_new_tokens=192)
    transcript, = processor.batch_decode(tokens, skip_special_tokens=True)
    return {"text": transcript.strip()}


def decode(previous, fresh, original, fitted, destination, part):
    import torch

    old, unseen = checked_inputs(previous), checked_inputs(fresh)
    original_digest = file_hash(previous / "manifest.json")
    fresh_digest = file_hash(fresh / "manifest.json")
    stored = read(fitted / "calibration.json")
    if stored["excludedManifestSha256"] != original_digest or read(fresh / "manifest.json")["excludedManifestSha256"] != original_digest:
        raise ValueError("Evaluation and adaptation disagree about the excluded diagnostic set")
    if stored["trainingManifestSha256"] in {original_digest, fresh_digest}:
        raise ValueError("Overlapping training and evaluation manifests")
    prior = read(original / "outputs.json")
    original_provenance = read(original / "provenance.json")
    if original_provenance["manifestSha256"] != original_digest or set(prior) != {row["file"] for row in old}:
        raise ValueError("Mismatched retained Sawt control")
    engine, processor, provenance = setup()
    if stored["model"] != provenance:
        raise ValueError("Calibration does not match the inference weights")
    if any(original_provenance[key] != provenance[key] for key in ("repository", "revision", "weights")):
        raise ValueError("The original diagnostic hypotheses used different model weights")
    bias = torch.tensor(stored["bias"], dtype=torch.float32)
    base = engine.proj_out.bias.detach().clone()
    adapted = (base.float() + bias).to(base.dtype)
    results = {mode: {} for mode in OUTPUTS}
    with torch.inference_mode():
        for index, row in enumerate(old[part::PARTS], 1):
            name = row["file"]
            if speech_language(row) == "en":
                results["adapted"][name] = prior[name]
            else:
                features = encode_audio(processor, engine, previous, row)
                engine.proj_out.bias.copy_(adapted)
                results["adapted"][name] = beam(engine, processor, features)
            print(f"Adapted diagnostic clip {index}/{len(old[part::PARTS])}", flush=True)
        for index, row in enumerate(unseen[part::PARTS], 1):
            name = row["file"]
            features = encode_audio(processor, engine, fresh, row)
            engine.proj_out.bias.copy_(base)
            results["fresh-baseline"][name] = beam(engine, processor, features)
            engine.proj_out.bias.copy_(adapted)
            results["fresh-adapted"][name] = beam(engine, processor, features)
            print(f"Paired fresh clip {index}/{len(unseen[part::PARTS])}", flush=True)
    write(destination / "outputs.json", results)
    write(destination / "provenance.json", {"model": provenance, "manifestSha256": original_digest,
          "freshManifestSha256": fresh_digest, "calibrationSha256": file_hash(fitted / "calibration.json")})


def merge(previous, fresh, shards, destination):
    older = checked_inputs(previous)
    newer = checked_inputs(fresh)
    results = {mode: {} for mode in OUTPUTS}
    provenance = read(shards / "voice-adapt-0" / "provenance.json")
    if (provenance["manifestSha256"], provenance["freshManifestSha256"]) != (file_hash(previous / "manifest.json"), file_hash(fresh / "manifest.json")):
        raise ValueError("Evaluation provenance refers to different audio")
    for part in range(PARTS):
        folder = shards / f"voice-adapt-{part}"
        if read(folder / "provenance.json") != provenance:
            raise ValueError(f"Mismatched adaptation provenance in partition {part}")
        decoded = read(folder / "outputs.json")
        for mode in OUTPUTS:
            rows = older if mode == "adapted" else newer
            if set(decoded[mode]) != {row["file"] for row in rows[part::PARTS]}:
                raise ValueError(f"Incorrect output identities in partition {part}")
            results[mode].update(decoded[mode])
    for mode, decoded in results.items():
        folder = destination / mode
        folder.mkdir()
        metrics = summarize(older, decoded, LIMITS) if mode == "adapted" else summarize(newer, decoded, FRESH_COUNTS)
        write(folder / "outputs.json", decoded)
        write(folder / "metrics.json", metrics)
        write(folder / "provenance.json", provenance)
        print(mode, json.dumps(metrics, indent=2), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="mode", required=True)
    train = sub.add_parser("fit")
    train.add_argument("training", type=Path)
    train.add_argument("output", type=Path)
    evaluate = sub.add_parser("decode")
    evaluate.add_argument("previous", type=Path)
    evaluate.add_argument("fresh", type=Path)
    evaluate.add_argument("original", type=Path)
    evaluate.add_argument("fitted", type=Path)
    evaluate.add_argument("output", type=Path)
    evaluate.add_argument("part", type=int, choices=range(PARTS))
    aggregate = sub.add_parser("merge")
    aggregate.add_argument("previous", type=Path)
    aggregate.add_argument("fresh", type=Path)
    aggregate.add_argument("shards", type=Path)
    aggregate.add_argument("output", type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=False)
    if args.mode == "fit":
        fit(args.training, args.output)
    elif args.mode == "decode":
        decode(args.previous, args.fresh, args.original, args.fitted, args.output, args.part)
    else:
        merge(args.previous, args.fresh, args.shards, args.output)


if __name__ == "__main__":
    main()
