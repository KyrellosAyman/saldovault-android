"""Benchmark larger open-weight offline recognizers on the frozen SaldoVault audio."""
import argparse
import json
import os
from pathlib import Path
import subprocess

from benchmark_voice_models import (
    COHERE, COHERE_REVISION, RUNTIME_REVISION, checked_inputs, file_hash,
    run_cohere, run_medium, snapshot, summarize,
)

SAWT = "bnsaid/sawt-asr-ar-en-2b-v1"
TURBO = "mohammedaly22/whisper-large-v3-turbo-egyptian-code-switching"
COHERE_Q8 = "cohere-transcribe-arabic-07-2026-Q8_0.gguf"


def run_cli(root, rows, runtime, model, output, threads):
    return run_cohere(root, rows, model, runtime / "build/bin/transcribe-cli", output, threads, None)


def prepare_sawt(runtime, output):
    names = ["model.safetensors", "config.json", "generation_config.json", "tokenizer.model"]
    model, provenance = snapshot(SAWT, names)
    source = output / "sawt-bf16.gguf"
    quantized = output / "sawt-q8.gguf"
    subprocess.run(["python", str(runtime / "scripts/convert-cohere.py"), str(model), str(source),
                    "--repo-id", SAWT], check=True)
    subprocess.run([str(runtime / "build/bin/transcribe-quantize"), str(source), str(quantized), "Q8_0"], check=True)
    source.unlink()
    return quantized, provenance


def prepare_turbo(output):
    names = ["model.safetensors", "config.json", "generation_config.json", "processor_config.json", "tokenizer*.json",
             "vocab.json", "merges.txt", "normalizer.json", "special_tokens_map.json", "added_tokens.json"]
    model, provenance = snapshot(TURBO, names)
    compatible = output / "converter-input"
    compatible.mkdir()
    for path in model.iterdir():
        if path.name != "tokenizer_config.json":
            (compatible / path.name).symlink_to(path)
    config = json.loads((model / "tokenizer_config.json").read_text(encoding="utf-8"))
    tokens = config.get("extra_special_tokens")
    if isinstance(tokens, list):
        from tokenizers import Tokenizer
        tokenizer = Tokenizer.from_file(str(model / "tokenizer.json"))
        if any(not isinstance(token, str) or tokenizer.token_to_id(token) is None for token in tokens):
            raise ValueError("A special token is missing from the pinned tokenizer vocabulary")
        old = config.get("additional_special_tokens", [])
        config["additional_special_tokens"] = old + [token for token in tokens if token not in old]
        del config["extra_special_tokens"]
    (compatible / "tokenizer_config.json").write_text(json.dumps(config), encoding="utf-8")
    quantized = output / "turbo-ct2"
    subprocess.run(["ct2-transformers-converter", "--model", str(compatible), "--output_dir", str(quantized),
                    "--quantization", "int8", "--copy_files", "tokenizer.json"], check=True)
    config = json.loads((model / "processor_config.json").read_text(encoding="utf-8"))["feature_extractor"]
    if config["feature_size"] != 128 or config["sampling_rate"] != 16000:
        raise ValueError("Unexpected Whisper Turbo audio frontend")
    (quantized / "preprocessor_config.json").write_text(json.dumps(config), encoding="utf-8")
    return quantized, provenance


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("engine", choices=("cohere-q8", "sawt-q8", "turbo-eg-int8"))
    parser.add_argument("inputs", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--runtime", type=Path, default=Path("transcribe-runtime"))
    args = parser.parse_args()
    roots = args.inputs.resolve()
    output = args.output.resolve()
    runtime = args.runtime.resolve()
    output.mkdir(parents=True, exist_ok=True)
    rows = checked_inputs(roots)
    threads = min(4, os.cpu_count() or 1)
    work = output.parent / (output.name + "-weights")
    work.mkdir(parents=True, exist_ok=True)

    if args.engine == "turbo-eg-int8":
        model, provenance = prepare_turbo(work)
        deployed = model / "model.bin"
        provenance["runtime"] = "faster-whisper 1.2.1 and CTranslate2 4.6.2 INT8"
    elif args.engine == "sawt-q8":
        model, provenance = prepare_sawt(runtime, work)
        deployed = model
        provenance["runtime"] = RUNTIME_REVISION
    else:
        folder, provenance = snapshot(COHERE, [COHERE_Q8], COHERE_REVISION)
        deployed = model = folder / COHERE_Q8
        provenance["runtime"] = RUNTIME_REVISION

    provenance["manifestSha256"] = file_hash(roots / "manifest.json")
    provenance["inferenceWeights"] = {"bytes": deployed.stat().st_size, "sha256": file_hash(deployed)}
    (output / "provenance.json").write_text(json.dumps(provenance, indent=2) + "\n", encoding="utf-8")
    print(f"{args.engine}: {deployed.stat().st_size:,} inference weight bytes", flush=True)
    if args.engine == "turbo-eg-int8":
        transcripts = run_medium(roots, rows, model, output, threads)
    else:
        transcripts = run_cli(roots, rows, runtime, model, output, threads)
    results = summarize(rows, transcripts)
    for name, value in (("outputs", transcripts), ("metrics", results)):
        (output / (name + ".json")).write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(results, indent=2), flush=True)


if __name__ == "__main__":
    main()
