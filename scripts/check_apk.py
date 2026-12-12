#!/usr/bin/env python3
"""Verify APK identity, native alignment, and consumer packaging when requested."""
import argparse
import hashlib
import json
import os
import pathlib
import re
import struct
import subprocess
import zipfile

PACKAGE = "com.saldovault.app"
OWNER_CERTIFICATE = "b6af7857c15aa29a99601f219fcfeac29b91fffaddae812a4d0af35b10deb35e"
NEW_SIGNER_RECORD = pathlib.Path(__file__).resolve().parents[1] / "docs/evidence/release-certificate-v2.json"
MAX_CONSUMER_BYTES = 150_000_000
WHISPER_MODEL = "ggml-base-q5_1.bin"
WHISPER_SHA256 = "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898"


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def owner_certificate(version_code):
    """Preserve the old certificate for historical builds; Dev.34+ requires the new pin."""
    if version_code is not None and version_code < 34:
        return OWNER_CERTIFICATE
    require(NEW_SIGNER_RECORD.is_file(), "The new owner signing identity has not been provisioned.")
    record = json.loads(NEW_SIGNER_RECORD.read_text(encoding="utf-8"))
    value = record.get("fingerprints", {}).get("sha256", "").replace(":", "").lower()
    require(record.get("package") == PACKAGE and record.get("generation") == 2
            and re.fullmatch(r"[0-9a-f]{64}", value) and value != OWNER_CERTIFICATE,
            "Invalid new owner signing certificate record.")
    return value


def fingerprint(archive, name):
    with archive.open(name) as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def check_consumer(archive, abi, version_code=0):
    abis = {name.split("/")[1] for name in archive.namelist()
            if name.startswith("lib/") and name.endswith(".so")}
    require(abis == {abi}, f"Unexpected ABI set: {sorted(abis)}; expected only {abi}")
    expected_libraries = ("libvaultwhisper.so", "libmoonshine-jni.so", "libsqlcipher.so")
    for name in expected_libraries:
        require(f"lib/{abi}/{name}" in archive.namelist(), f"Missing runtime library: {name}")
    require(fingerprint(archive, f"assets/{WHISPER_MODEL}") == WHISPER_SHA256,
            "Bundled Whisper model hash differs")
    if version_code >= 45:
        require(fingerprint(archive, "assets/ggml-egyptian-q5_1.bin") ==
                "932a7076513c5eced3dcb1353d1722c2eca090d47a290abe4b7709958875ca71",
                "Bilingual Whisper model hash differs")
    root = pathlib.Path(__file__).resolve().parents[1]
    source_manifest = root / "app/src/main/assets/speech-ar/manifest.json"
    with archive.open("assets/speech-ar/manifest.json") as file:
        manifest = json.load(file)
    require(manifest == json.loads(source_manifest.read_text(encoding="utf-8")),
            "Bundled speech manifest differs from the reviewed manifest")
    for row in manifest["files"]:
        name = f"assets/speech-ar/{row['file']}"
        require(archive.getinfo(name).file_size == row["bytes"] and fingerprint(archive, name) == row["sha256"],
                f"Bundled Arabic model failed integrity check: {name}")


def native_alignment(archive):
    libraries = []
    for name in archive.namelist():
        if not (name.startswith("lib/") and name.endswith(".so")):
            continue
        data = archive.read(name)
        require(data[:4] == b"\x7fELF" and data[4:6] == b"\x02\x01", f"Expected a 64-bit little-endian ELF: {name}")
        offset = struct.unpack_from("<Q", data, 32)[0]
        size, count = struct.unpack_from("<HH", data, 54)
        alignments = [struct.unpack_from("<Q", data, offset + i * size + 48)[0]
                      for i in range(count) if struct.unpack_from("<I", data, offset + i * size)[0] == 1]
        libraries.append({"path": name, "alignments": alignments,
                          "passed": bool(alignments) and all(x >= 16384 for x in alignments)})
    require(libraries and all(x["passed"] for x in libraries), "Native ELF alignment failed")
    return libraries


def consumer_manifest(run, apk, version):
    xml = run("aapt2", "dump", "xmltree", "--file", "AndroidManifest.xml", apk)
    for attr in ("testOnly", "debuggable"):
        values = re.findall(rf"\bandroid:{attr}\([^)]*\)\s*=\s*(\S+)", xml)
        require(all(value in {"false", "0", "0x0", "0x00000000"} for value in values),
                f"Consumer APK has a non-false android:{attr} flag")
    badging = run("aapt2", "dump", "badging", apk)
    identity = re.search(r"^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'", badging, re.M)
    require(identity and identity[1] == PACKAGE and int(identity[2]) == version and identity[3],
            f"Expected {PACKAGE}, version code {version}, and a version name")
    require("minSdkVersion:'28'" in badging and "targetSdkVersion:'36'" in badging, "Unexpected Android SDK window")
    return {"package": identity[1], "version_code": int(identity[2]), "version_name": identity[3]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=pathlib.Path)
    parser.add_argument("--build-tools", type=pathlib.Path, required=True)
    parser.add_argument("--output", type=pathlib.Path)
    parser.add_argument("--consumer-abi", choices=("arm64-v8a", "x86_64"))
    parser.add_argument("--version-code", type=int)
    parser.add_argument("--allow-larger-consumer", action="store_true",
                        help="Apply the owner's larger speech APK allowance to a consumer candidate")
    parser.add_argument("--unsigned", action="store_true", help="Check a CI build without claiming signature validation")
    args = parser.parse_args()
    if (args.consumer_abi is None) != (args.version_code is None) or (args.unsigned and not args.consumer_abi):
        parser.error("Consumer checks require both --consumer-abi and --version-code")
    if args.allow_larger_consumer and not args.consumer_abi:
        parser.error("--allow-larger-consumer requires consumer checks")

    def run(tool, *arguments):
        suffix = (".bat" if tool == "apksigner" else ".exe") if os.name == "nt" else ""
        command = [str(args.build_tools / (tool + suffix)), *map(str, arguments)]
        result = subprocess.run(command, capture_output=True, text=True)
        require(result.returncode == 0, f"{tool} failed: {result.stderr.strip() or result.stdout.strip()}")
        return result.stdout

    def apk_digest():
        with args.apk.open("rb") as source:
            return hashlib.file_digest(source, "sha256").hexdigest()

    size = args.apk.stat().st_size
    result = {"apk_sha256": apk_digest(), "bytes": size, "release_authorized": False}
    if args.consumer_abi:
        if args.allow_larger_consumer:
            result["former_consumer_size_cap_waived"] = True
        else:
            require(size < MAX_CONSUMER_BYTES, f"Consumer APK is {size} bytes. Limit is under {MAX_CONSUMER_BYTES}.")
        result.update(consumer_manifest(run, args.apk, args.version_code))
        result["abi"] = args.consumer_abi
    with zipfile.ZipFile(args.apk) as archive:
        require(len(archive.namelist()) == len(set(archive.namelist())), "APK contains duplicate ZIP entries")
        result["libraries"] = native_alignment(archive)
        if args.consumer_abi:
            check_consumer(archive, args.consumer_abi, int(args.version_code))
    run("zipalign", "-c", "-P", "16", "4", args.apk)
    result["zip_alignment_16kb"] = True
    if not args.unsigned:
        signature = run("apksigner", "verify", "--verbose", "--print-certs", args.apk)
        if args.consumer_abi:
            digests = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f:]+)$", signature, re.M | re.I)
            require([digest.replace(":", "").lower() for digest in digests] == [owner_certificate(args.version_code)],
                    "Expected exactly the pinned owner signer")
            require(re.search(r"^Verified using v3 scheme .*: true$", signature, re.M), "Expected APK Signature Scheme v3")
        result["signer_report"] = signature
    result["signature_verified"] = not args.unsigned
    output = json.dumps(result, indent=2) + "\n"
    if args.output:
        args.output.write_text(output, encoding="utf-8")
    print(output, end="")


if __name__ == "__main__":
    main()
