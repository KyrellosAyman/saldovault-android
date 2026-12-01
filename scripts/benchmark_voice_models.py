"""Run pinned model revisions locally on public audio and score every language group."""
import argparse
from collections import defaultdict
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
import wave

from score_speech_comparison import distance, normalize

COHERE = "handy-computer/cohere-transcribe-arabic-07-2026-gguf"
COHERE_FILE = "cohere-transcribe-arabic-07-2026-Q5_K_M.gguf"
COHERE_REVISION = "11a54d6895f94cce78d0ece142b8e552e7822539"
MEDIUM = "Seif-Eldeen-Sameh/whisper-medium-arabic-codeswitched-ct2"
QWEN = "mohammedaly22/QwenCleo-ASR"
QWEN_REVISION = "50f6b901a3b882bdf28e71efd91f9f561510fc6f"
RUNTIME_REVISION = "af4ea6d44ebf23ab6b70b6d698b8bb50d2ec3982"
LIMITS = {
    ("english", "dev31"): 7, ("read-arabic", "dev31"): 3,
    ("egyptian-english", "dev31"): 6, ("read-arabic", "held-out"): 12,
    ("egyptian-english", "held-out"): 24, ("saudi-english", "held-out"): 24,
}


def file_hash(path):
    with Path(path).open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def checked_inputs(root):
    manifest = json.loads((root / "manifest.json").read_text(encoding="utf-8"))
    rows = manifest["rows"]
    seen = set()
    for row in rows:
        name = row["file"]
        if not re.fullmatch(r"[a-zA-Z0-9-]+\.wav", name) or name in seen:
            raise ValueError(f"Invalid or duplicate fixture: {name}")
        seen.add(name)
        with wave.open(str(root / name)) as audio:
            if (audio.getframerate(), audio.getnchannels(), audio.getsampwidth()) != (16000, 1, 2):
                raise ValueError(f"Unexpected fixture format: {name}")
            payload = audio.readframes(audio.getnframes())
        if hashlib.sha256(payload).hexdigest() != row["pcmSha256"]:
            raise ValueError(f"Fixture checksum differs: {name}")
    return rows


def summarize(rows, outputs, limits=LIMITS):
    files = {item["file"] for item in rows}
    if set(outputs) - files:
        raise ValueError("Unexpected transcription filename")
    groups = defaultdict(lambda: {"clips": 0, "words": 0, "edits": 0, "incomplete": 0})
    for item in rows:
        pair = (item["source"], item["cohort"])
        got = outputs.get(item["file"], {"text": "", "error": "Missing transcription"})
        reference = normalize(item["reference"]).split()
        if not reference:
            raise ValueError("An empty reference cannot be scored")
        actual = normalize(got["text"]).split()
        group = groups[pair]
        group["clips"] += 1
        group["words"] += len(reference)
        group["edits"] += distance(reference, actual)
        if got.get("error") or not actual:
            group["incomplete"] += 1
    counts = {key: result["clips"] for key, result in groups.items()}
    if counts != limits:
        raise ValueError(f"Unexpected subgroup sizes: {counts}")
    result = {}
    for (language, cohort), metrics in groups.items():
        metrics["wer"] = metrics["edits"] / metrics["words"]
        metrics["meets90"] = metrics["edits"] * 10 <= metrics["words"] and metrics["incomplete"] == 0
        result[f"{language}/{cohort}"] = metrics
    return {"qualified": all(value["meets90"] for value in result.values()), "groups": result}


def snapshot(repo, files=None, pinned_revision=None):
    from huggingface_hub import HfApi, snapshot_download
    info = HfApi().model_info(repo, revision=pinned_revision, files_metadata=True, token=False)
    revision = info.sha
    if not re.fullmatch(r"[0-9a-f]{40}", revision) or (pinned_revision and revision != pinned_revision):
        raise ValueError(f"No immutable Hugging Face revision for {repo}")
    directory = Path(snapshot_download(repo, revision=revision, token=False, max_workers=3,
                                       allow_patterns=files, ignore_patterns=["*.py", "*.pt", "*.onnx", "*.gguf"] if files is None else None))
    hashes = {}
    for item in info.siblings:
        name = item.rfilename
        path = directory / name
        if not path.is_file() or not name.endswith((".gguf", ".bin", ".safetensors")):
            continue
        digest = file_hash(path)
        if not item.lfs or item.lfs.sha256 != digest:
            raise ValueError(f"Upstream LFS checksum differs for {name}")
        hashes[name] = {"sha256": digest, "bytes": path.stat().st_size}
    if not hashes:
        raise ValueError(f"No verified model weights for {repo}")
    print(f"{repo} {revision}: {sum(x['bytes'] for x in hashes.values()):,} verified weight bytes", flush=True)
    return directory, {"repository": repo, "revision": revision, "weights": hashes,
                       "upstreamLicense": getattr(info.card_data, "license", None)}


def speech_language(row):
    return "en" if row["source"] == "english" else "ar"


def cohere_rows(report, expected):
    result = {}
    for line in report.read_text(encoding="utf-8").splitlines():
        got = json.loads(line)
        if got.get("type") == "batch_header":
            continue
        name = Path(got["file"]).name
        if name not in expected or name in result:
            raise ValueError(f"Unexpected Cohere result: {name}")
        result[name] = {"text": got["text"].strip(), "error": got.get("error")}
    return result


def run_cohere(root, rows, model, binary, reports, threads, previous_arabic):
    result = {}
    for lang in ("ar", "en"):
        files = [root / row["file"] for row in rows if speech_language(row) == lang]
        expected = {file.name for file in files}
        manifest = reports / f"cohere-{lang}-batch.txt"
        manifest.write_text("".join(f"{file}\n" for file in files), encoding="utf-8")
        report = reports / f"cohere-{lang}.jsonl"
        if lang == "ar" and previous_arabic:
            shutil.copyfile(previous_arabic / "cohere-ar.jsonl", report)
        else:
            with report.open("w", encoding="utf-8") as stream:
                status = subprocess.run([str(binary), "-m", str(model), "-l", lang, "--backend", "cpu",
                                         "--threads", str(threads), "--batch", str(manifest),
                                         "--batch-jsonl", "--batch-size", "1", "--timestamps", "none"],
                                        stdout=stream, check=False, timeout=2100)
            if status.returncode != 0:
                print(f"Cohere returned {status.returncode} for {lang}; incomplete clips remain failures", flush=True)
        language_results = cohere_rows(report, expected)
        if lang == "ar" and previous_arabic and set(language_results) != expected:
            raise ValueError("The retained Arabic batch must contain all original clips")
        result.update(language_results)
    return result


def run_medium(root, rows, model, reports, threads):
    from faster_whisper import WhisperModel
    engine = WhisperModel(str(model), device="cpu", compute_type="int8", cpu_threads=threads, num_workers=1)
    result = {}
    with (reports / "medium-progress.jsonl").open("w", encoding="utf-8") as stream:
        for row in rows:
            name = row["file"]
            started = time.monotonic()
            segments, _ = engine.transcribe(str(root / name), language=speech_language(row), task="transcribe",
                                            beam_size=5, temperature=0.0, condition_on_previous_text=False,
                                            vad_filter=False, without_timestamps=True)
            result[name] = {"text": "".join(piece.text for piece in segments).strip(),
                            "elapsedSeconds": time.monotonic() - started}
            stream.write(json.dumps({"file": name, **result[name]}, ensure_ascii=False) + "\n")
            stream.flush()
    return result


def run_qwen(root, rows, model, reports, threads):
    import numpy as np
    import torch
    # This checkpoint uses the publisher's pre-Transformers-5 thinker layout.
    from qwen_asr import Qwen3ASRModel
    from transformers import AutoModel, AutoProcessor
    torch.set_num_threads(threads)
    processor = AutoProcessor.from_pretrained(model, local_files_only=True, trust_remote_code=False,
                                              fix_mistral_regex=True)
    network, loading = AutoModel.from_pretrained(model, dtype=torch.bfloat16, local_files_only=True,
                                                 low_cpu_mem_usage=True, trust_remote_code=False,
                                                 output_loading_info=True)
    for name in ("missing_keys", "unexpected_keys", "mismatched_keys", "error_msgs"):
        if loading.get(name):
            raise ValueError(f"Incompatible Qwen checkpoint {name}: {loading[name][:5]}")
    engine = Qwen3ASRModel(backend="transformers", model=network.eval(), processor=processor,
                           max_inference_batch_size=1, max_new_tokens=256)
    result = {}
    with torch.inference_mode(), (reports / "qwen-progress.jsonl").open("w", encoding="utf-8") as stream:
        for row in rows:
            name = row["file"]
            with wave.open(str(root / name)) as file:
                audio = np.frombuffer(file.readframes(file.getnframes()), dtype="<i2").astype(np.float32) / 32768
            started = time.monotonic()
            transcription, = engine.transcribe(audio=(audio, 16000))
            raw = transcription.text
            result[name] = {"text": raw.strip(), "elapsedSeconds": time.monotonic() - started}
            stream.write(json.dumps({"file": name, **result[name]}, ensure_ascii=False) + "\n")
            stream.flush()
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("engine", choices=("cohere-q5", "medium-int8", "qwencleo"))
    parser.add_argument("inputs", type=Path)
    parser.add_argument("reports", type=Path)
    parser.add_argument("--binary", type=Path)
    parser.add_argument("--reuse-cohere-ar", type=Path)
    parser.add_argument("--require-target", action="store_true")
    args = parser.parse_args()
    if args.reuse_cohere_ar and args.engine != "cohere-q5":
        parser.error("--reuse-cohere-ar requires cohere-q5")
    root = args.inputs.resolve()
    rows = checked_inputs(root)
    reports = args.reports.resolve()
    reports.mkdir(parents=True, exist_ok=True)
    threads = min(4, os.cpu_count() or 1)
    repo = {"cohere-q5": COHERE, "medium-int8": MEDIUM, "qwencleo": QWEN}[args.engine]
    files = [COHERE_FILE] if args.engine == "cohere-q5" else None
    if args.engine == "medium-int8":
        files = ["config.json", "model.bin", "tokenizer.json", "vocabulary.*", "preprocessor_config.json"]
    pinned = {"qwencleo": QWEN_REVISION, "cohere-q5": COHERE_REVISION}.get(args.engine)
    model, info = snapshot(repo, files, pinned)
    info["runtime"] = {"cohere-q5": RUNTIME_REVISION, "qwencleo": "qwen-asr 0.0.6"}.get(args.engine, args.engine)
    info["manifestSha256"] = file_hash(root / "manifest.json")
    (reports / "provenance.json").write_text(json.dumps(info, indent=2) + "\n", encoding="utf-8")
    if args.engine == "cohere-q5":
        if args.reuse_cohere_ar:
            previous = json.loads((args.reuse_cohere_ar / "provenance.json").read_text(encoding="utf-8"))
            if previous != info:
                raise ValueError("The retained Arabic batch uses different audio, weights, or runtime")
        outputs = run_cohere(root, rows, model / COHERE_FILE, args.binary.resolve(), reports, threads, args.reuse_cohere_ar)
    elif args.engine == "medium-int8":
        outputs = run_medium(root, rows, model, reports, threads)
    else:
        outputs = run_qwen(root, rows, model, reports, threads)
    score = summarize(rows, outputs)
    (reports / "metrics.json").write_text(json.dumps(score, indent=2) + "\n", encoding="utf-8")
    (reports / "outputs.json").write_text(json.dumps(outputs, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(score, indent=2), flush=True)
    if args.require_target and not score["qualified"]:
        sys.exit(2)


if __name__ == "__main__":
    main()
