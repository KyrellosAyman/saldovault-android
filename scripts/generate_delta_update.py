#!/usr/bin/env python3
"""Create exact signed APK deltas from matching raw ZIP entry payloads.
No private key needed. All offsets refer to the signed base APK; the result must
match the signed target byte-for-byte (including APK signing blocks).
"""
import argparse
import gzip
import hashlib
import json
import pathlib
import re
import struct
import zipfile

MAX_BYTES = 2_000_000_000
MIN_COPY = 1024
MAGIC = b"SVDELTA1"

def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()

def regions(path):
    """Yield exact compressed payload ranges, not decompressed entry content."""
    with zipfile.ZipFile(path) as archive, path.open("rb") as data:
        for info in sorted(archive.infolist(), key=lambda i: i.header_offset):
            if info.compress_size < MIN_COPY:
                continue
            data.seek(info.header_offset)
            header = data.read(30)
            if len(header) != 30 or header[:4] != b"PK\x03\x04":
                raise ValueError("Invalid APK ZIP local header")
            name, extra = struct.unpack_from("<HH", header, 26)
            offset = info.header_offset + 30 + name + extra
            if offset + info.compress_size > path.stat().st_size:
                raise ValueError("Invalid compressed payload range")
            data.seek(offset)
            h = hashlib.sha256()
            remaining = info.compress_size
            while remaining:
                chunk = data.read(min(remaining, 131072))
                if not chunk:
                    raise ValueError("Truncated APK")
                h.update(chunk)
                remaining -= len(chunk)
            yield offset, info.compress_size, h.digest()

def transfer(source, target, count):
    while count:
        data = source.read(min(count, 131072))
        if not data:
            raise ValueError("Unexpected end of file")
        target.write(data)
        count -= len(data)

def generate(base, target, patch):
    if not (0 < target.stat().st_size <= MAX_BYTES and 0 < base.stat().st_size <= MAX_BYTES):
        raise ValueError("APK exceeds size limits")
    index = {(length, sha): offset for offset, length, sha in regions(base)}
    copied = 0
    end = 0
    with target.open("rb") as data, patch.open("wb") as raw, gzip.GzipFile(fileobj=raw, mode="wb", filename="", mtime=0, compresslevel=6) as out:
        out.write(MAGIC + struct.pack(">q", target.stat().st_size))
        def literal(start, stop):
            if stop > start:
                out.write(b"L" + struct.pack(">q", stop-start))
                data.seek(start)
                transfer(data, out, stop-start)
        for offset, length, sha in regions(target):
            old_offset = index.get((length, sha))
            if old_offset is None:
                continue
            if offset < end:
                raise ValueError("Overlapping APK entries")
            literal(end, offset)
            out.write(b"C" + struct.pack(">qq", old_offset, length))
            end = offset + length
            copied += length
        literal(end, target.stat().st_size)
        out.write(b"E")
    return copied

def verify(base, patch, target):
    """Independent streaming readback; do not publish a patch unless exact."""
    size = target.stat().st_size
    done = 0
    h = hashlib.sha256()
    with base.open("rb") as source, gzip.open(patch, "rb") as p:
        if p.read(8) != MAGIC or struct.unpack(">q", p.read(8))[0] != size:
            raise ValueError("Invalid patch")
        for _ in range(500001):
            op = p.read(1)
            if op == b"E":
                if done != size or p.read(1) or h.hexdigest() != digest(target):
                    raise ValueError("Delta reconstruction mismatch")
                return
            if op == b"C":
                offset, count = struct.unpack(">qq", p.read(16))
                if offset < 0 or count > base.stat().st_size - offset:
                    raise ValueError("Invalid base range")
                source.seek(offset)
                stream = source
            elif op == b"L":
                count, = struct.unpack(">q", p.read(8))
                stream = p
            else:
                raise ValueError("Invalid operation")
            if count <= 0 or count > size - done:
                raise ValueError("Invalid output range")
            done += count
            while count:
                chunk = stream.read(min(count, 131072))
                if not chunk:
                    raise ValueError("Truncated patch")
                h.update(chunk)
                count -= len(chunk)
        raise ValueError("Too many operations")

def asset(path):
    return {"name": path.name, "bytes": path.stat().st_size, "sha256": digest(path)}

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--target", required=True, type=pathlib.Path)
    parser.add_argument("--base", action="append", default=[], type=pathlib.Path,
                        help="Previously released signed APK of the same ABI (repeatable)")
    parser.add_argument("--version-code", required=True, type=int)
    parser.add_argument("--version-name", required=True)
    parser.add_argument("--abi", choices=("arm64-v8a", "x86_64"), required=True)
    parser.add_argument("--output", required=True, type=pathlib.Path)
    parser.add_argument("--manifest", type=pathlib.Path, help="Merge multiple ABI entries into one release manifest")
    args = parser.parse_args()
    if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+(?:-[A-Za-z0-9]+(?:[.-][A-Za-z0-9]+)*)?", args.version_name) or args.version_code <= 0:
        parser.error("Invalid release version")
    if not re.fullmatch(r"[A-Za-z0-9._-]+\.apk", args.target.name):
        parser.error("Invalid APK asset name")
    args.output.mkdir(parents=True, exist_ok=True)
    target = asset(args.target)
    patches = []
    for base in args.base:
        old = asset(base)
        if old["sha256"] == target["sha256"] or any(p["baseSha256"] == old["sha256"] for p in patches):
            continue
        patch = args.output / f"delta-{args.abi}-{old['sha256'][:16]}-to-{args.version_code}.svd.gz"
        copied = generate(base, args.target, patch)
        verify(base, patch, args.target)
        if patch.stat().st_size >= target["bytes"] * 0.90:
            patch.unlink()
            continue
        patches.append({**asset(patch), "baseSha256": old["sha256"], "baseBytes": old["bytes"]})
        print(f"{patch.name}: {patch.stat().st_size:,} bytes; {copied:,} reused")
    manifest = args.manifest or args.output / "saldovault-update-v1.json"
    data = {"schema": 1, "package": "com.saldovault.app", "versionCode": args.version_code,
            "versionName": args.version_name, "artifacts": {}}
    if manifest.exists():
        prev = json.loads(manifest.read_text())
        if {k: v for k,v in prev.items() if k != "artifacts"} != {k:v for k,v in data.items() if k != "artifacts"}:
            raise ValueError("Manifest version mismatch")
        data = prev
    data["artifacts"][args.abi] = {**target, "patches": patches}
    manifest.write_text(json.dumps(data, indent=2) + "\n")
    print(f"Created {manifest}")

if __name__ == "__main__":
    main()
