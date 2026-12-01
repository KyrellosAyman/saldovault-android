"""Evaluate the compact Verto ONNX weights on the frozen SaldoVault fixtures."""
import argparse
import json
from pathlib import Path
import time
import wave

import numpy as np
import onnxruntime as ort
from huggingface_hub import HfApi, snapshot_download

from benchmark_voice_models import checked_inputs, file_hash, summarize

REPO = "yayaiu6/Verto-Arabic-ASR"
REVISION = "71640c9359520f39999079a92f0b97a6651f06c4"
WEIGHTS = "metro.int8.onnx"
FILES = (WEIGHTS, "mel_filters.json", "tokenizer.json", "preprocessor.json")


def features(audio, filters):
    # Verto's published frontend uses a centered Hann STFT followed by one clip-wide normalization.
    padded = np.pad(audio, (256, 256), mode="reflect")
    frames = np.lib.stride_tricks.sliding_window_view(padded, 512)[::160]
    hann = 0.5 - 0.5 * np.cos(2 * np.pi * np.arange(400) / 400)
    window = np.pad(hann.astype(np.float32), (56, 56))
    spectra = np.fft.rfft(frames * window, axis=1)
    power = np.square(np.abs(spectra)).astype(np.float32)
    logged = np.log(np.maximum(power.astype(np.float64) @ filters, 1e-10)).astype(np.float32)
    return ((logged.astype(np.float64) - logged.mean(dtype=np.float64)) /
            (logged.std(dtype=np.float64, ddof=1) + 1e-6)).astype(np.float32)


def decode(scores, steps, pieces):
    if not 0 < steps <= len(scores) or not np.isfinite(scores[:steps]).all():
        raise ValueError("Invalid Verto scores or length")
    best = scores[:steps].argmax(axis=-1)
    different = np.r_[True, best[1:] != best[:-1]]
    tokens = [pieces[index - 3] for index in best[different] if 3 <= index < len(pieces) + 3]
    return "".join(" ⁇ " if item == "<unk>" else item for item in tokens).removeprefix("▁").replace("▁", " ").strip()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", type=Path)
    parser.add_argument("reports", type=Path)
    args = parser.parse_args()
    rows = checked_inputs(args.inputs)
    info = HfApi().model_info(REPO, revision=REVISION, files_metadata=True, token=False)
    if info.sha != REVISION:
        raise ValueError("Verto revision mismatch")
    model = Path(snapshot_download(REPO, revision=REVISION, allow_patterns=FILES, token=False))
    assets = {item.rfilename: item for item in info.siblings}
    hashes = {}
    for name in FILES:
        path = model / name
        digest = file_hash(path)
        declared = assets[name].lfs
        if declared and declared.sha256 != digest:
            raise ValueError(f"Verto publisher checksum differs: {name}")
        hashes[name] = {"sha256": digest, "bytes": path.stat().st_size}
    if not assets[WEIGHTS].lfs:
        raise ValueError("Verto weights have no publisher hash")
    args.reports.mkdir(parents=True, exist_ok=True)
    provenance = {"repository": REPO, "revision": REVISION, "runtime": f"onnxruntime {ort.__version__}",
                  "manifestSha256": file_hash(args.inputs / "manifest.json"), "assets": hashes}
    (args.reports / "provenance.json").write_text(json.dumps(provenance, indent=2) + "\n", encoding="utf-8")
    filters = np.asarray(json.loads((model / "mel_filters.json").read_text(encoding="utf-8")))
    if filters.shape != (257, 80):
        raise ValueError("Unexpected Verto mel filter shape")
    pieces = json.loads((model / "tokenizer.json").read_text(encoding="utf-8"))["pieces"]
    options = ort.SessionOptions()
    options.intra_op_num_threads = 3
    engine = ort.InferenceSession(str(model / WEIGHTS), sess_options=options, providers=["CPUExecutionProvider"])
    outputs = {}
    for row in rows:
        name = row["file"]
        started = time.monotonic()
        with wave.open(str(args.inputs / name)) as file:
            audio = np.frombuffer(file.readframes(file.getnframes()), dtype="<i2").astype(np.float32) / 32768
        data = features(audio, filters)
        scores, lengths = engine.run(["log_probs", "output_lengths"],
                                     {"features": data[np.newaxis], "feature_lengths": np.asarray([len(data)], dtype=np.int64)})
        outputs[name] = {"text": decode(scores[0], int(lengths[0]), pieces), "elapsedSeconds": time.monotonic() - started}
    metrics = summarize(rows, outputs)
    for name, data in {"metrics.json": metrics, "outputs.json": outputs}.items():
        (args.reports / name).write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(metrics, indent=2), flush=True)


if __name__ == "__main__":
    main()
