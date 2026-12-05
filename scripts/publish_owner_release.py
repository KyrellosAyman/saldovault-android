#!/usr/bin/env python3
"""Verify reviewed APKs and archive owner-signed packages in private GitHub Releases."""
import argparse
import hashlib
import json
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
REPOSITORY = "KyrellosAyman/saldovault-android"
ABIS = ("arm64-v8a", "x86_64")
SIGNATURE_ENTRY = re.compile(r"^META-INF/(?:MANIFEST\.MF|[^/]+\.(?:SF|RSA|DSA|EC))$", re.I)


def require(condition, message):
    if not condition:
        raise ValueError(message)


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def load_candidate(path):
    data = json.loads(path.read_text(encoding="utf-8"))
    require(data.get("schema") == 1 and data.get("repository") == REPOSITORY,
            "Expected the SaldoVault private-repository manifest.")
    version = data.get("version_name", "")
    require(isinstance(version, str) and re.fullmatch(r"0\.1\.0-dev\.[1-9][0-9]*(?:-fix[0-9]+)?", version),
            "Expected a development owner-test version.")
    require(type(data.get("version_code")) is int and data["version_code"] > 0,
            "Invalid version code.")
    require(data.get("tag") == f"v{version}", "Release tag must match the version.")
    require(re.fullmatch(r"[0-9a-f]{40}", data.get("source_commit", "")),
            "Expected an exact reviewed source commit.")
    rows = data["artifacts"]
    require(isinstance(rows, list) and len(rows) == 2 and {r["abi"] for r in rows} == set(ABIS),
            "Both release ABIs are required.")
    for row in rows:
        require(row["filename"] == f"app-{row['abi']}-release-unsigned.apk",
                "Unexpected APK filename.")
        require(type(row["bytes"]) is int and 0 < row["bytes"] < 2 * 1024**3
                and re.fullmatch(r"[0-9a-f]{64}", row["sha256"]),
                "Invalid APK identity.")
    return data


def run(command, **kwargs):
    return subprocess.run([str(item) for item in command], check=True, **kwargs)


def apk_check(apk, row, data, build_tools, unsigned, report=None):
    command = [sys.executable, ROOT / "scripts/check_apk.py", apk,
               "--build-tools", build_tools, "--consumer-abi", row["abi"],
               "--version-code", str(data["version_code"]), "--allow-larger-consumer"]
    if unsigned:
        command.append("--unsigned")
    if report:
        command.extend(["--output", report])
    result = json.loads(run(command, capture_output=True, text=True).stdout)
    require(result["version_name"] == data["version_name"],
            f"Unexpected APK version name: {apk.name}")
    require(result["signature_verified"] == (not unsigned), "APK signature status differs.")
    return result


def payload_identity(apk):
    """Ignore only JAR signing entries added by apksigner; check all payload bytes."""
    with zipfile.ZipFile(apk) as archive:
        require(len(archive.namelist()) == len(set(archive.namelist())),
                f"APK contains duplicate entries: {apk.name}")
        hashes = {}
        for item in archive.infolist():
            if item.is_dir() or SIGNATURE_ENTRY.fullmatch(item.filename):
                continue
            with archive.open(item) as stream:
                hashes[item.filename] = (item.file_size, hashlib.file_digest(stream, "sha256").hexdigest())
        return hashes


def validate_inputs(data, inputs, build_tools):
    for row in data["artifacts"]:
        apk = inputs / row["filename"]
        require(apk.is_file() and apk.stat().st_size == row["bytes"] and digest(apk) == row["sha256"],
                f"APK size or SHA-256 differs from the reviewed candidate: {apk.name}")
        apk_check(apk, row, data, build_tools, unsigned=True)
        print(f"Verified unsigned {row['abi']}: {row['sha256']}", flush=True)


def sign_inputs(data, inputs, output, signing_dir, build_tools, keytool):
    require(signing_dir.is_dir() and not signing_dir.is_relative_to(ROOT)
            and not output.is_relative_to(signing_dir),
            "Keep signing material outside the repository and release output.")
    output.mkdir(parents=True, exist_ok=True)
    for row in data["artifacts"]:
        abi = row["abi"]
        apk = inputs / row["filename"]
        signed = output / f"SaldoVault-{data['version_name']}-{abi}-OWNER-TEST.apk"
        if not signed.exists():
            run([sys.executable, ROOT / "scripts/sign_release.py",
                 "--signing-dir", signing_dir, "--build-tools", build_tools,
                 "--keytool", keytool, "--apk", apk, "--out", signed])
    return signed_release_assets(data, inputs, output, build_tools)


def signed_release_assets(data, inputs, output, build_tools):
    """Validate owner-provided signatures and payloads without any signing credentials."""
    assets = []
    for row in data["artifacts"]:
        abi = row["abi"]
        apk = inputs / row["filename"]
        signed = output / f"SaldoVault-{data['version_name']}-{abi}-OWNER-TEST.apk"
        require(signed.is_file(), f"Missing owner-signed APK: {signed.name}")
        report = output / f"{abi}-signed-verification.json"
        apk_check(signed, row, data, build_tools, unsigned=False, report=report)
        require(payload_identity(apk) == payload_identity(signed),
                f"Signed APK payload differs from the reviewed input: {abi}")
        assets.extend([signed, report])
    manifest = output / "owner-release-inputs.json"
    manifest.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")
    assets.append(manifest)
    sums = output / "SHA256SUMS.txt"
    sums.write_text("".join(f"{digest(path)}  {path.name}\n" for path in assets), encoding="utf-8")
    assets.append(sums)
    return assets


def gh_json(*args):
    return json.loads(run(["gh", *args], capture_output=True, text=True).stdout)


def release_view(tag):
    result = subprocess.run(["gh", "release", "view", tag, "--repo", REPOSITORY,
                             "--json", "tagName,targetCommitish,isDraft,isPrerelease,assets,url"],
                            capture_output=True, text=True)
    if result.returncode == 0:
        return json.loads(result.stdout)
    if "release not found" in result.stderr.lower() or "http 404" in result.stderr.lower():
        return None
    raise RuntimeError("Cannot inspect GitHub release; verify GitHub CLI authentication and access.")


def check_tag(tag, source_commit, allow_missing=False):
    result = subprocess.run(["gh", "api", f"repos/{REPOSITORY}/git/ref/tags/{tag}"],
                            capture_output=True, text=True)
    if result.returncode and allow_missing and "http 404" in result.stderr.lower():
        return
    require(result.returncode == 0, "Cannot resolve the release tag.")
    obj = json.loads(result.stdout)["object"]
    for _ in range(5):
        if obj["type"] == "commit":
            require(obj["sha"] == source_commit, "Release tag points to a different source commit.")
            return
        require(obj["type"] == "tag", "Unexpected Git tag target.")
        obj = gh_json("api", f"repos/{REPOSITORY}/git/tags/{obj['sha']}")["object"]
    raise ValueError("Cannot resolve nested Git tag.")


def verify_remote_assets(tag, release, assets, allow_missing=False):
    expected = {path.name: path for path in assets}
    remote = {row["name"]: row for row in release["assets"]}
    require(len(remote) == len(release["assets"]) and set(remote) <= set(expected),
            "Release contains unexpected or duplicate assets; refusing to alter it.")
    require(allow_missing or set(remote) == set(expected), "Release assets are incomplete.")
    with tempfile.TemporaryDirectory(prefix="saldovault-release-readback-") as tmp:
        for name, row in remote.items():
            path = expected[name]
            require(row["size"] == path.stat().st_size, f"Remote asset size differs: {name}")
            checksum = row.get("digest")
            if checksum:
                require(checksum.lower() == f"sha256:{digest(path)}", f"Remote checksum differs: {name}")
            else:
                run(["gh", "release", "download", tag, "--repo", REPOSITORY,
                     "--pattern", name, "--dir", tmp])
                require(digest(pathlib.Path(tmp) / name) == digest(path), f"Remote bytes differ: {name}")
    return [path for name, path in expected.items() if name not in remote]


def archive_release(data, tag, assets, title, notes, publish_now):
    repo = gh_json("api", f"repos/{REPOSITORY}")
    require(repo.get("private") is True and repo.get("full_name", "").lower() == REPOSITORY.lower(),
            "Release destination must be the existing private SaldoVault repository.")
    commit = gh_json("api", f"repos/{REPOSITORY}/commits/{data['source_commit']}")
    require(commit["sha"] == data["source_commit"], "Reviewed source commit could not be verified.")
    check_tag(tag, data["source_commit"], allow_missing=True)
    release = release_view(tag)
    if release is None:
        run(["gh", "release", "create", tag, "--repo", REPOSITORY, "--target",
             data["source_commit"], "--draft", "--prerelease", "--title", title, "--notes", notes])
        release = release_view(tag)
    require(release and release["tagName"] == tag and release["isPrerelease"]
            and release["targetCommitish"] == data["source_commit"],
            "Unexpected release identity; refusing to modify it.")
    require(publish_now or release["isDraft"], "Unsigned staging must remain a private draft.")
    missing = verify_remote_assets(tag, release, assets, allow_missing=release["isDraft"])
    for path in missing:
        run(["gh", "release", "upload", tag, path, "--repo", REPOSITORY])
    release = release_view(tag)
    verify_remote_assets(tag, release, assets)
    if publish_now:
        if release["isDraft"]:
            run(["gh", "release", "edit", tag, "--repo", REPOSITORY, "--draft=false", "--prerelease"])
        release = release_view(tag)
        require(release and not release["isDraft"] and release["isPrerelease"], "Release was not published.")
        check_tag(tag, data["source_commit"])
    else:
        require(release["isDraft"], "Unsigned staging must remain a private draft.")
    verify_remote_assets(tag, release, assets)
    print(f"Verified private {'owner-test release' if publish_now else 'unsigned staging draft'}: "
          f"{release['url']}", flush=True)


def publish(data, assets):
    notes = ("Owner-signed development test candidate. Physical acceptance and other release "
             "gates remain in the repository verification record. Includes ARM64 and x86_64 "
             "APKs, signed-package verification, reviewed input identity and SHA-256 checksums. "
             f"Source commit: {data['source_commit']}.")
    archive_release(data, data["tag"], assets, f"SaldoVault {data['version_name']} — owner test",
                    notes, publish_now=True)


def candidate_tag(data):
    return "qa-unsigned-" + data["source_commit"][:12]


def stage(data, inputs):
    with tempfile.TemporaryDirectory(prefix="saldovault-candidate-manifest-") as tmp:
        manifest = pathlib.Path(tmp) / "owner-release-inputs.json"
        manifest.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")
        assets = [inputs / row["filename"] for row in data["artifacts"]] + [manifest]
        notes = ("Internal unsigned build inputs for the owner signing process. "
                 f"Source commit: {data['source_commit']}. Use the signed owner-test release for installation.")
        archive_release(data, candidate_tag(data), assets,
                        f"Unsigned signing inputs — {data['version_name']}", notes, publish_now=False)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", type=pathlib.Path, required=True)
    parser.add_argument("--inputs", type=pathlib.Path, required=True)
    parser.add_argument("--build-tools", type=pathlib.Path, required=True)
    parser.add_argument("--signing-dir", type=pathlib.Path)
    parser.add_argument("--keytool", type=pathlib.Path)
    parser.add_argument("--output", type=pathlib.Path)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--verify-only", action="store_true")
    mode.add_argument("--sign-only", action="store_true")
    mode.add_argument("--stage", action="store_true", help="Archive reviewed inputs as a private draft for the signer.")
    mode.add_argument("--publish", action="store_true")
    mode.add_argument("--publish-signed", action="store_true",
                      help="Verify and publish APKs already signed by the owner; no signing key needed.")
    args = parser.parse_args()
    if (args.sign_only or args.publish) and not all((args.signing_dir, args.keytool, args.output)):
        parser.error("Signing requires --signing-dir, --keytool and --output.")
    if args.publish_signed and (not args.output or args.signing_dir or args.keytool):
        parser.error("Publishing existing signed APKs requires --output and does not accept signing credentials.")
    try:
        data = load_candidate(args.manifest)
        validate_inputs(data, args.inputs.resolve(), args.build_tools.resolve())
        if args.stage:
            stage(data, args.inputs.resolve())
        elif args.publish_signed:
            publish(data, signed_release_assets(data, args.inputs.resolve(),
                                               args.output.resolve(), args.build_tools.resolve()))
        elif not args.verify_only:
            assets = sign_inputs(data, args.inputs.resolve(), args.output.resolve(), args.signing_dir.resolve(),
                                 args.build_tools.resolve(), args.keytool.resolve())
            if args.publish:
                publish(data, assets)
            else:
                print(f"Verified owner-signed release files: {args.output.resolve()}")
    except (ValueError, RuntimeError, OSError, KeyError, TypeError, subprocess.CalledProcessError) as exc:
        sys.exit(f"Owner release stopped: {exc}")


if __name__ == "__main__":
    main()
