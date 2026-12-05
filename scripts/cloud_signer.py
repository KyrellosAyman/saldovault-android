#!/usr/bin/env python3
"""Provision a fresh owner-authorized signing identity inside GitHub Codespaces."""

import argparse
import base64
import hashlib
import json
import os
import pathlib
import re
import secrets
import shutil
import subprocess
import sys
import tempfile
import zipfile

import publish_owner_release as publisher

REPOSITORY = publisher.REPOSITORY
BRANCH = "feature/sawt-in-app"
SECRET_NAME = "SALDOVAULT_RELEASE_SIGNER_V2"
RECORD_PATH = "docs/evidence/release-certificate-v2.json"
ALIAS = "saldovault-release-v2"
PASSWORD_ENV = "SALDOVAULT_KEYSTORE_PASSWORD"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def call(command, *, data=None, env=None):
    # Capture output: never print subprocess errors that might contain secret input.
    result = subprocess.run([str(arg) for arg in command], input=data, env=env,
                            stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if result.returncode:
        raise RuntimeError(f"{command[0]} operation failed; verify owner authentication and permissions.")
    return result.stdout


def gh_json(*args):
    return json.loads(call(["gh", *args]))


def verify_destination():
    require(os.getenv("CODESPACES") == "true", "Run this owner operation in GitHub Codespaces.")
    repo = gh_json("api", f"repos/{REPOSITORY}")
    require(repo.get("private") is True and repo.get("full_name", "").lower() == REPOSITORY.lower(),
            "Expected the existing private SaldoVault repository.")
    user = gh_json("api", "user")
    require(user.get("login", "").lower() == REPOSITORY.split("/")[0].lower(),
            "The repository owner must provision the signing identity.")


def secret_exists(app):
    entries = gh_json("secret", "list", "--repo", REPOSITORY, "--app", app, "--json", "name")
    return any(item["name"] == SECRET_NAME for item in entries)


def record_from_certificate(certificate):
    return {"package": "com.saldovault.app", "generation": 2, "first_version_code": 34,
            "algorithm": "RSA-4096/SHA256withRSA",
            "fingerprints": {"sha1": hashlib.sha1(certificate).hexdigest(),
                             "sha256": hashlib.sha256(certificate).hexdigest()},
            "clean_install_required": True}


def password_environment(password):
    return {**os.environ, PASSWORD_ENV: password}


def export_certificate(path, password, keytool):
    return call([keytool, "-exportcert", "-keystore", path, "-alias", ALIAS,
                 "-storepass:env", PASSWORD_ENV], env=password_environment(password))


def create_bundle(directory, keytool):
    path = directory / "SaldoVault-Release.p12"
    password = secrets.token_urlsafe(36)
    call([keytool, "-genkeypair", "-keystore", path, "-storetype", "PKCS12", "-alias", ALIAS,
          "-keyalg", "RSA", "-keysize", "4096", "-sigalg", "SHA256withRSA", "-validity", "36525",
          "-dname", "CN=SaldoVault Release V2,O=SaldoVault", "-storepass:env", PASSWORD_ENV,
          "-keypass:env", PASSWORD_ENV, "-noprompt"], env=password_environment(password))
    certificate = export_certificate(path, password, keytool)
    return {"schema": 1, "generation": 2, "alias": ALIAS, "password": password,
            "keystore_b64": base64.b64encode(path.read_bytes()).decode("ascii"),
            "certificate": record_from_certificate(certificate)}


def restore_bundle(bundle, directory, keytool):
    require(bundle.get("schema") == 1 and bundle.get("generation") == 2 and bundle.get("alias") == ALIAS,
            "Invalid cloud signer bundle.")
    password = bundle.get("password", "")
    require(isinstance(password, str) and len(password) >= 40, "Invalid signing password.")
    path = directory / "SaldoVault-Release.p12"
    path.write_bytes(base64.b64decode(bundle["keystore_b64"], validate=True))
    path.chmod(0o600)
    record = record_from_certificate(export_certificate(path, password, keytool))
    require(record == bundle.get("certificate"), "Stored signing certificate disagrees with the keystore.")
    credentials = directory / "signing-credentials.json"
    credentials.write_text(json.dumps({"alias": ALIAS, "password": password}), encoding="utf-8")
    credentials.chmod(0o600)
    return record


def store_secret(bundle, app):
    payload = json.dumps(bundle, separators=(",", ":")).encode()
    require(len(payload) <= 48 * 1024, "Signer bundle exceeds GitHub's secret limit.")
    require(not secret_exists(app), "A signer secret already exists; refusing to replace it.")
    call(["gh", "secret", "set", SECRET_NAME, "--repo", REPOSITORY, "--app", app], data=payload)
    require(secret_exists(app), "GitHub did not confirm creation of the signing secret.")


def publish_record(record):
    # Only the non-secret certificate fingerprints enter source control.
    path = f"repos/{REPOSITORY}/contents/{RECORD_PATH}"
    listing = gh_json("api", f"repos/{REPOSITORY}/contents/docs/evidence?ref={BRANCH}")
    if any(item["name"] == pathlib.Path(RECORD_PATH).name for item in listing):
        existing = gh_json("api", f"{path}?ref={BRANCH}")
        value = json.loads(base64.b64decode(existing["content"]))
        require(value == record, "The pinned public certificate differs; refusing to replace it.")
        return
    body = {"message": "[skip ci] Pin owner-authorized SaldoVault signing identity V2",
            "branch": BRANCH, "content": base64.b64encode((json.dumps(record, indent=2) + "\n").encode()).decode()}
    call(["gh", "api", "--method", "PUT", path, "--input", "-"], data=json.dumps(body).encode())
    existing = gh_json("api", f"{path}?ref={BRANCH}")
    require(json.loads(base64.b64decode(existing["content"])) == record, "Public certificate was not persisted.")


def initialize(keytool, with_actions=False):
    verify_destination()
    require(not secret_exists("codespaces"),
            "The signing identity already exists. Reopen the Codespace and run resume instead.")
    if with_actions:
        require(not secret_exists("actions"), "An Actions signer already exists. Refusing to replace it.")
    listing = gh_json("api", f"repos/{REPOSITORY}/contents/docs/evidence?ref={BRANCH}")
    require(not any(item["name"] == pathlib.Path(RECORD_PATH).name for item in listing),
            "A public signing identity already exists. Refusing to regenerate it.")
    with tempfile.TemporaryDirectory(prefix="saldovault-v2-") as tmp:
        directory = pathlib.Path(tmp)
        bundle = create_bundle(directory, keytool)
        # Persist to Codespaces first so a partial setup can resume from that same key.
        store_secret(bundle, "codespaces")
        print("New signing identity is stored in GitHub Codespaces secrets.", flush=True)
        publish_record(bundle["certificate"])
        if with_actions:
            store_secret(bundle, "actions")
            print("Encrypted Actions signing secret stored.", flush=True)
        print("Public certificate and encrypted Codespaces signing secret stored. Setup completed.", flush=True)


def resume(keytool, with_actions=False):
    verify_destination()
    raw = os.environ.get(SECRET_NAME)
    require(raw, "Reopen the Codespace to load its signing secret. Do not generate another key.")
    with tempfile.TemporaryDirectory(prefix="saldovault-v2-") as tmp:
        bundle = json.loads(raw)
        record = restore_bundle(bundle, pathlib.Path(tmp), keytool)
        publish_record(record)
        if with_actions and not secret_exists("actions"):
            store_secret(bundle, "actions")
    print("Existing cloud signing identity and public certificate verified.", flush=True)


def sign_and_publish(manifest, inputs, build_tools, output, keytool):
    verify_destination()
    raw = os.environ.get(SECRET_NAME)
    require(raw, "The cloud signing secret is unavailable. Do not generate a replacement.")
    data = publisher.load_candidate(manifest)
    require(data["version_code"] >= 34, "V2 only signs Dev.34 and later.")
    publisher.validate_inputs(data, inputs, build_tools)
    with tempfile.TemporaryDirectory(prefix="saldovault-v2-") as tmp:
        directory = pathlib.Path(tmp)
        record = restore_bundle(json.loads(raw), directory, keytool)
        pin = publisher.ROOT / RECORD_PATH
        require(pin.is_file() and json.loads(pin.read_text()) == record,
                "Pull the committed public V2 certificate before signing.")
        assets = publisher.sign_inputs(data, inputs, output, directory, build_tools, pathlib.Path(keytool))
        publisher.publish(data, assets)


def restore_staged_archive(inputs, data):
    """Reassemble transport parts; verify the original reviewed payloads before signing."""
    inventory = json.loads((inputs / "archive-parts.json").read_text())
    parts = inventory["parts"]
    require(inventory.get("schema") == 1 and 0 < len(parts) <= 128,
            "Invalid staged archive inventory.")
    require({file.name for file in inputs.iterdir()} ==
            {"owner-release-inputs.json", "archive-parts.json"} | {row["name"] for row in parts},
            "Staged archive asset list differs from its inventory.")
    archive = inputs / "reviewed-inputs.zip"
    with archive.open("wb") as target:
        for index, row in enumerate(parts, start=1):
            name = f"input-part-{index:03d}.bin"
            require(row["name"] == name and 0 < row["bytes"] <= 32 * 1024**2,
                    "Invalid staged archive part.")
            part = inputs / name
            require(part.stat().st_size == row["bytes"] and publisher.digest(part) == row["sha256"],
                    "Staged archive part verification failed.")
            with part.open("rb") as source:
                shutil.copyfileobj(source, target)
    require(archive.stat().st_size == inventory["bytes"] and publisher.digest(archive) == inventory["sha256"],
            "Reassembled staged archive differs from the inventory.")
    with zipfile.ZipFile(archive) as source:
        require(len(source.namelist()) == len(set(source.namelist())), "Duplicate archive entries.")
        require(json.loads(source.read("owner-release-inputs.json")) == data,
                "Archived manifest differs from the reviewed source manifest.")
        for row in data["artifacts"]:
            entry = source.getinfo("inputs/" + row["filename"])
            require(entry.file_size == row["bytes"], "Archived APK size differs from reviewed input.")
            apk = inputs / row["filename"]
            with source.open(entry) as src, apk.open("wb") as dst:
                shutil.copyfileobj(src, dst)
            require(publisher.digest(apk) == row["sha256"], "Archived APK digest differs from reviewed input.")


def publish_staged(manifest, build_tools, keytool):
    """Fetch the exact reviewed draft and release it from disposable cloud storage."""
    verify_destination()
    data = publisher.load_candidate(manifest)
    tag = publisher.candidate_tag(data)
    release = publisher.release_view(tag)
    require(release and release["isDraft"] and release["tagName"] == tag,
            "Reviewed staging draft is unavailable.")
    target = release["targetCommitish"]
    if target != data["source_commit"]:
        # GitHub's web release composer selects a branch rather than an arbitrary
        # historical commit. Accept only the dedicated reviewed-input branch and
        # resolve its SHA before downloading anything.
        expected_branch = f"qa/dev{data['version_code']}-reviewed-inputs"
        require(target == expected_branch, "Unexpected staging draft target.")
        ref = gh_json("api", f"repos/{REPOSITORY}/git/ref/heads/{expected_branch}")
        require(ref.get("object", {}).get("sha") == data["source_commit"],
                "The staging branch no longer points to the reviewed commit.")
    expected = {row["filename"] for row in data["artifacts"]} | {"owner-release-inputs.json"}
    names = {item["name"] for item in release["assets"]}
    archive_mode = "archive-parts.json" in names
    if archive_mode:
        remaining = names - {"owner-release-inputs.json", "archive-parts.json"}
        require("owner-release-inputs.json" in names and 0 < len(remaining) <= 128
                and all(re.fullmatch(r"input-part-[0-9]{3}\.bin", name) for name in remaining),
                "Staging draft has unexpected archive parts.")
    else:
        require(names == expected, "Staging draft has unexpected assets.")
    with tempfile.TemporaryDirectory(prefix="saldovault-review-") as tmp:
        inputs = pathlib.Path(tmp) / "inputs"
        inputs.mkdir()
        call(["gh", "release", "download", tag, "--repo", REPOSITORY, "--dir", inputs, "--pattern", "*"])
        require(json.loads((inputs / "owner-release-inputs.json").read_text()) == data,
                "Downloaded candidate manifest differs from the reviewed GitHub manifest.")
        if archive_mode:
            restore_staged_archive(inputs, data)
        sign_and_publish(manifest, inputs, build_tools, pathlib.Path(tmp) / "signed", keytool)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("initialize", "resume", "publish", "publish-staged"))
    parser.add_argument("--keytool", default="keytool")
    parser.add_argument("--manifest", type=pathlib.Path)
    parser.add_argument("--inputs", type=pathlib.Path)
    parser.add_argument("--build-tools", type=pathlib.Path)
    parser.add_argument("--output", type=pathlib.Path)
    parser.add_argument("--with-actions", action="store_true",
                        help="Additionally configure Actions secrets when the owner credential permits it.")
    args = parser.parse_args()
    try:
        if args.mode == "initialize":
            initialize(args.keytool, args.with_actions)
        elif args.mode == "resume":
            resume(args.keytool, args.with_actions)
        elif args.mode == "publish-staged":
            require(args.manifest and args.build_tools, "Supply the reviewed manifest and Android build-tools directory.")
            publish_staged(args.manifest.resolve(), args.build_tools.resolve(), args.keytool)
        else:
            require(all((args.manifest, args.inputs, args.build_tools, args.output)), "Supply the reviewed APK inputs, manifest, build tools and output directory.")
            sign_and_publish(args.manifest.resolve(), args.inputs.resolve(), args.build_tools.resolve(), args.output.resolve(), args.keytool)
    except (ValueError, RuntimeError, KeyError, TypeError, OSError, subprocess.CalledProcessError):
        # Do not expose exception data from malformed secret bundles.
        sys.exit("Cloud signing stopped safely. Check the owner setup, pinned certificate and GitHub permissions; never regenerate an existing signer.")


if __name__ == "__main__":
    main()
