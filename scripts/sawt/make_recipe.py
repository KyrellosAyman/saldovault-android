"""Build a compact device conversion recipe from the already verified GGUF."""
import argparse
import base64
import gzip
import hashlib
import importlib.util
import json
import math
from pathlib import Path
import struct

from gguf import GGUFReader


CHECKPOINT_BYTES = 4_131_863_008
PACK_BYTES = 2_552_059_904
PACK_DIGEST = "2cbe8b4431e5c70640c14b97894a577c3cdb94a051f3ce97763143e2bd84aa67"
TYPES = {"BF16": 0, "F32": 1, "F16": 2, "Q8_0": 3}


def mapping(converter):
    source = {}
    for name in ("PRE_ENCODE_TABLE", "ENC_DEC_PROJ_TABLE", "DEC_EMBED_TABLE", "DEC_FINAL_NORM_TABLE", "HEAD_TABLE"):
        source.update({target: original for original, target, _ in getattr(converter, name)})
    for count, table, left, right in (
        (48, converter.ENCODER_BLOCK_TABLE, "encoder.layers", "enc.blocks"),
        (8, converter.DECODER_BLOCK_TABLE, "transf_decoder._decoder.layers", "dec.blocks"),
    ):
        for index in range(count):
            source.update({f"{right}.{index}.{target}": f"{left}.{index}.{original}"
                           for original, target, _ in table})
    source["frontend.mel_filterbank"] = "preprocessor.featurizer.fb"
    return source


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("checkpoint", type=Path)
    parser.add_argument("pack", type=Path)
    parser.add_argument("converter", type=Path)
    parser.add_argument("destination", type=Path)
    arg = parser.parse_args()
    with arg.pack.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != PACK_DIGEST:
            raise ValueError("Invalid reference GGUF")
    spec = importlib.util.spec_from_file_location("reference_exporter", arg.converter)
    converter = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(converter)
    names = mapping(converter)
    with arg.checkpoint.open("rb") as file:
        header_bytes, = struct.unpack("<Q", file.read(8))
        header = json.loads(file.read(header_bytes))
    header.pop("__metadata__", None)
    offset = 8 + header_bytes
    if offset + max(value["data_offsets"][1] for value in header.values()) != CHECKPOINT_BYTES:
        raise ValueError("Invalid checkpoint file layout")
    pack = GGUFReader(arg.pack)
    with arg.pack.open("rb") as file:
        prefix = file.read(pack.data_offset)
    records = []
    for tensor in pack.tensors:
        if tensor.name == "frontend.window":
            literal = tensor.data.tobytes()
            records.append(struct.pack(">qqiBi", -1, tensor.data_offset, len(literal), 4, 0) + literal)
            continue
        model_tensor = header[names.pop(tensor.name)]
        start, end = model_tensor["data_offsets"]
        shape = model_tensor["shape"]
        count = math.prod(shape)
        if count != tensor.n_elements or model_tensor["dtype"] != "BF16" or end - start != 2 * count:
            raise ValueError(f"Unexpected input tensor {tensor.name}")
        kind = TYPES[tensor.tensor_type.name]
        width = shape[-1] if kind == 3 else 0
        if width and (width % 32 or len(shape) != 2):
            raise ValueError(f"Unexpected quantization shape {tensor.name}")
        records.append(struct.pack(">qqiBi", offset + start, tensor.data_offset, count, kind, width))
    if names:
        raise ValueError(f"Unmapped tensors: {names}")
    recipe = struct.pack(">Iqqii", 0x53415731, CHECKPOINT_BYTES, PACK_BYTES, len(prefix), len(records))
    recipe += prefix + b"".join(records)
    arg.destination.write_bytes(base64.encodebytes(gzip.compress(recipe, compresslevel=9, mtime=0)))
    print(f"{len(records)} tensors, {arg.destination.stat().st_size:,} encoded recipe bytes")


if __name__ == "__main__":
    main()
