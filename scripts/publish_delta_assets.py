#!/usr/bin/env python3
"""Generate and upload exact APK update assets on a *published* GitHub release.
No signing secret or paid service. Only V2 signed, checked SaldoVault APKs
are eligible. Upload the manifest last so clients never see a partial update.
"""
import argparse
import json
import pathlib
import re
import subprocess
import sys
import tempfile
import zipfile

from generate_delta_update import digest

REPO = "KyrellosAyman/saldovault-android"
CERT = "fe4ecf09d4a96f6213dd12b5db639ce1a074d118ba4445abb6a42309baf7b9af"
VERSION = r"[0-9]+\.[0-9]+\.[0-9]+(?:-[A-Za-z0-9]+(?:[.-][A-Za-z0-9]+)*)?"
ABIS = ("arm64-v8a", "x86_64")
MANIFEST = "saldovault-update-v1.json"
ROOT = pathlib.Path(__file__).resolve().parents[1]

def run(*args):
    return subprocess.check_output([str(a) for a in args], text=True)

def api(endpoint):
    return json.loads(run("gh", "api", f"repos/{REPO}/{endpoint}"))

def verify_apk(apk, abi, tools):
    signature = run(tools / "apksigner", "verify", "--verbose", "--print-certs", apk)
    signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f:]+)$", signature, re.M | re.I)
    if [s.replace(":", "").lower() for s in signers] != [CERT]:
        raise ValueError("APK must have the existing V2 SaldoVault certificate")
    if "Verified using v2 scheme (APK Signature Scheme v2): true" not in signature and "Verified using v3 scheme (APK Signature Scheme v3): true" not in signature:
        raise ValueError("APK must use a whole-package signature")
    badging = run(tools / "aapt", "dump", "badging", apk)
    match = re.search(r"package: name='com\.saldovault\.app' versionCode='([0-9]+)' versionName='([^']+)'", badging)
    if not match:
        raise ValueError("Wrong APK identity")
    with zipfile.ZipFile(apk) as z:
        abis = {n.split("/")[1] for n in z.namelist() if n.startswith("lib/") and n.endswith(".so")}
        if abis != {abi} or f"lib/{abi}/libvaultwhisper.so" not in z.namelist():
            raise ValueError("Wrong APK architecture")
    return int(match.group(1)), match.group(2)

def select_asset(release, abi):
    tag = release["tag_name"]
    if not tag.startswith("v") or not re.fullmatch(VERSION, tag[1:]):
        return None
    names = [f"SaldoVault-{tag[1:]}-{abi}.apk", f"SaldoVault-{tag[1:]}-{abi}-OWNER-TEST.apk"]
    matches = [a for a in release["assets"] if a["name"] in names and a["state"] == "uploaded"]
    if len(matches) > 1:
        raise ValueError("Ambiguous signed APK assets")
    return matches[0] if matches else None

def download(release, row, location):
    location.mkdir(parents=True, exist_ok=True)
    subprocess.run(["gh", "release", "download", release["tag_name"], "--repo", REPO,
                    "--pattern", row["name"], "--dir", str(location)], check=True)
    apk = location / row["name"]
    if not apk.is_file() or apk.stat().st_size != row["size"] or row.get("digest") != "sha256:" + digest(apk):
        raise ValueError("GitHub asset size or SHA-256 differs")
    return apk

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--tag", required=True)
    ap.add_argument("--build-tools", required=True, type=pathlib.Path)
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()
    if not args.tag.startswith("v") or not re.fullmatch(VERSION, args.tag[1:]):
        ap.error("Expected a versioned release tag")
    current = api("releases/tags/" + args.tag)
    if current["draft"]:
        raise ValueError("Draft releases are not auto-update candidates")
    if any(a["name"] == MANIFEST for a in current["assets"]):
        print("Manifest already published; no assets overwritten.")
        return
    releases = api("releases?per_page=30")
    with tempfile.TemporaryDirectory(prefix="sv-delta-publish-") as tmp:
        root = pathlib.Path(tmp)
        out = root / "out"; out.mkdir()
        manifest = out / MANIFEST
        count = 0
        for abi in ABIS:
            row = select_asset(current, abi)
            if row is None:
                continue
            target = download(current, row, root / "target" / abi)
            code, name = verify_apk(target, abi, args.build_tools)
            if name != args.tag[1:] or code < 34:
                raise ValueError("Release tag and signed APK differ")
            bases = []
            for release in releases:
                if release["id"] == current["id"] or release["draft"]:
                    continue
                old = select_asset(release, abi)
                if old is None:
                    continue
                base = download(release, old, root / "base" / abi / str(release["id"]))
                try:
                    old_code, old_name = verify_apk(base, abi, args.build_tools)
                    if not (34 <= old_code < code) or old_name != release["tag_name"][1:]:
                        continue
                except (subprocess.CalledProcessError, ValueError):
                    continue
                bases.append(base)
                if len(bases) == 3:
                    break
            command = [sys.executable, str(ROOT / "scripts/generate_delta_update.py"), "--target", str(target),
                       "--version-code", str(code), "--version-name", name, "--abi", abi,
                       "--output", str(out), "--manifest", str(manifest)]
            for base in bases:
                command += ["--base", str(base)]
            subprocess.run(command, check=True)
            count += 1
        if not count:
            raise ValueError("No signed SaldoVault consumer APK found")
        print(manifest.read_text())
        if args.dry_run:
            return
        # A retry can reuse already-uploaded *identical* content. Never overwrite assets.
        for asset in sorted(out.glob("*.svd.gz")) + [manifest]:
            live = api("releases/tags/" + args.tag)
            existing = next((a for a in live["assets"] if a["name"] == asset.name), None)
            if existing:
                if existing.get("digest") != "sha256:" + digest(asset):
                    raise ValueError("Existing update asset differs; refusal to overwrite")
            else:
                subprocess.run(["gh", "release", "upload", args.tag, str(asset), "--repo", REPO], check=True)
        live = api("releases/tags/" + args.tag)
        remote = {a["name"]: a for a in live["assets"]}
        for path in out.iterdir():
            if remote[path.name].get("digest") != "sha256:" + digest(path):
                raise ValueError("Published update asset checksum differs")
        print("All GitHub update assets verified.")

if __name__ == "__main__":
    main()
