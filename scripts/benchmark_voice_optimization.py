"""Measure whether encoder weight compression preserves the larger model's accuracy."""
import argparse
import json
import math
import os
from pathlib import Path
from statistics import median
import time

from benchmark_audio_rescoring import PARTS, SAWT, read, write
from benchmark_voice_models import checked_inputs, file_hash, snapshot, summarize
from benchmark_voice_nbest import REVISION

MODES = ("bf16-beam4", "encoder-int8-beam4", "encoder-int8-beam2")


def tensor_bytes(module):
    storages = {tensor.untyped_storage().data_ptr(): tensor.untyped_storage().nbytes()
                for tensor in module.state_dict().values()}
    return sum(storages.values())


def compress_encoder(encoder):
    import torch
    from torch import nn
    from torch.nn.functional import linear

    class PackedLinear(nn.Module):
        def __init__(self, source):
            super().__init__()
            weight = source.weight.detach().float()
            scale = weight.abs().amax(dim=1, keepdim=True).div(127).clamp_min(1e-12)
            packed = (weight / scale).round().clamp(-127, 127).to(torch.int8)
            self.register_buffer("packed_weight", packed)
            self.register_buffer("scale", scale)
            self.register_buffer("bias", None if source.bias is None else source.bias.detach())

        def forward(self, value):
            weight = self.packed_weight.float().mul_(self.scale).to(value.dtype)
            return linear(value, weight, self.bias)

    targets = [name for name, module in encoder.named_modules() if isinstance(module, nn.Linear)]
    if not targets:
        raise ValueError("The model exposes no encoder linear weights")
    for name in targets:
        encoder.set_submodule(name, PackedLinear(encoder.get_submodule(name)))
    return len(targets)


def summarize_speed(values):
    times = sorted(value["seconds"] for value in values.values())
    return {"medianSeconds": median(times), "p95Seconds": times[math.ceil(0.95 * len(times)) - 1]}


def partition(rows, part, slice_index):
    subset = rows[part::PARTS]
    return subset if slice_index is None else subset[slice_index::2]


def run(inference, inputs, rows, result, part, destination, slice_index):
    import torch
    from benchmark_voice_adaptation import encode_audio

    engine, processor = inference
    modes = (MODES[0],) if MODES[0] not in result else MODES[1:]
    subset = partition(rows, part, slice_index)
    result.update({mode: {} for mode in modes})
    with torch.inference_mode():
        for index, row in enumerate(subset, 1):
            name = row["file"]
            tensors = encode_audio(processor, engine, inputs, row)
            start = time.perf_counter()
            encoded = engine.model.encoder(tensors["input_features"], attention_mask=tensors.get("attention_mask"))
            encoding = time.perf_counter() - start
            for mode in modes:
                width = 2 if mode.endswith("beam2") else 4
                # Each generation can expand encoder outputs in place. Own its mapping per decode.
                output = type(encoded)(**encoded)
                start = time.perf_counter()
                tokens = engine.generate(**tensors, encoder_outputs=output, do_sample=False, num_beams=width,
                                         max_new_tokens=192)
                transcript, = processor.batch_decode(tokens, skip_special_tokens=True)
                result[mode][name] = {"text": transcript.strip(), "seconds": encoding + time.perf_counter() - start}
            write(destination / "outputs.json", result)
            print(f"Decoded {index}/{len(subset)} clips in partition {part}, {modes[0]}", flush=True)


def evaluate(inputs, rows, digest, destination, part, slice_index):
    import torch
    from transformers import AutoProcessor, CohereAsrForConditionalGeneration

    threads = min(4, os.cpu_count() or 1)
    torch.set_num_threads(threads)
    path, provenance = snapshot(SAWT, ["*.json", "*.model", "*.safetensors", "*.txt"], REVISION)
    provenance.update(manifestSha256=digest, runtime="transformers 5.20.0 CPU")
    processor = AutoProcessor.from_pretrained(path, local_files_only=True, trust_remote_code=False)
    engine, status = CohereAsrForConditionalGeneration.from_pretrained(
        path, local_files_only=True, trust_remote_code=False, dtype=torch.bfloat16,
        low_cpu_mem_usage=True, output_loading_info=True)
    for key in ("missing_keys", "unexpected_keys", "mismatched_keys", "error_msgs"):
        if status.get(key):
            raise ValueError(f"Sawt checkpoint {key}: {status[key][:4]}")
    engine.eval()
    result = {}
    size = {"baselineTensorBytes": tensor_bytes(engine)}
    run((engine, processor), inputs, rows, result, part, destination, slice_index)
    with torch.no_grad():
        size["compressedLinearLayers"] = compress_encoder(engine.model.encoder)
    size["compressedTensorBytes"] = tensor_bytes(engine)
    if size["compressedTensorBytes"] >= size["baselineTensorBytes"]:
        raise ValueError("Encoder compression did not reduce resident weight bytes")
    provenance["weightsInMemory"] = size
    write(destination / "provenance.json", provenance)
    write(destination / "cpu.json", {"threads": threads})
    run((engine, processor), inputs, rows, result, part, destination, slice_index)


def merge(rows, digest, slices, destination, split_parts):
    combined = {mode: {} for mode in MODES}
    cpus = []
    provenance = None
    positions = [(part, index) for part in range(PARTS)
                 for index in ((0, 1) if part in split_parts else (None,))]
    for part, index in positions:
        shard = f"voice-opt-{part}" if index is None else f"voice-opt-{part}-{index}"
        folder = slices / shard
        metadata = read(folder / "provenance.json")
        if metadata["manifestSha256"] != digest:
            raise ValueError(f"Incorrect frozen audio in {shard}")
        if provenance is None:
            provenance = metadata
        if metadata != provenance:
            raise ValueError(f"Inconsistent model or weight sizes in {shard}")
        cpus.append({"partition": part, "slice": index, **read(folder / "cpu.json")})
        outcome = read(folder / "outputs.json")
        expected = {row["file"] for row in partition(rows, part, index)}
        for mode in MODES:
            if set(outcome[mode]) != expected or set(combined[mode]) & expected:
                raise ValueError(f"Missing, extra or duplicate results for {shard}")
            combined[mode].update(outcome[mode])
    summary = {mode: summarize(rows, results) for mode, results in combined.items()}
    bench = {"model": provenance, "cpuShards": cpus, "methods": summary,
             "inference": {mode: summarize_speed(values) for mode, values in combined.items()}}
    write(destination / "benchmark.json", bench)
    write(destination / "outputs.json", combined)
    print(json.dumps(bench, indent=2), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", type=Path)
    parser.add_argument("destination", type=Path)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--part", type=int, choices=range(PARTS))
    mode.add_argument("--merge", type=Path)
    parser.add_argument("--slice-index", type=int, choices=(0, 1))
    parser.add_argument("--split-parts", type=int, choices=range(PARTS), nargs="*", default=())
    args = parser.parse_args()
    if args.slice_index is not None and args.part is None:
        parser.error("--slice-index requires --part")
    if args.split_parts and not args.merge:
        parser.error("--split-parts requires --merge")
    rows = checked_inputs(args.inputs)
    digest = file_hash(args.inputs / "manifest.json")
    args.destination.mkdir(parents=True, exist_ok=False)
    if args.merge:
        merge(rows, digest, args.merge, args.destination, args.split_parts)
    else:
        evaluate(args.inputs, rows, digest, args.destination, args.part, args.slice_index)


if __name__ == "__main__":
    main()
