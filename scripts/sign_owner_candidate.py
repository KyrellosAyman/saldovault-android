#!/usr/bin/env python3
"""Run from the owner's trusted local signing installation against a private staging draft."""
import argparse
import base64
import json
import pathlib
import re
import subprocess
import sys
import tempfile

from publish_owner_release import (REPOSITORY, candidate_tag, gh_json, load_candidate,
                                   publish, release_view, require, run, sign_inputs, validate_inputs)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--candidate-tag", required=True)
    parser.add_argument("--manifest-commit", required=True)
    parser.add_argument("--manifest-path", required=True)
    parser.add_argument("--build-tools", type=pathlib.Path, required=True)
    parser.add_argument("--signing-dir", type=pathlib.Path, required=True)
    parser.add_argument("--keytool", type=pathlib.Path, required=True)
    parser.add_argument("--output-root", type=pathlib.Path, required=True)
    args = parser.parse_args()
    require(re.fullmatch(r"qa-unsigned-[0-9a-f]{12}", args.candidate_tag), "Invalid unsigned staging tag.")
    require(re.fullmatch(r"[0-9a-f]{40}", args.manifest_commit), "Use an immutable reviewed manifest commit.")
    require(re.fullmatch(r"docs/evidence/dev[1-9][0-9]*(?:-fix[0-9]+)?-owner-release-inputs\.json",
                         args.manifest_path), "Unexpected reviewed manifest path.")
    with tempfile.TemporaryDirectory(prefix="saldovault-owner-inputs-") as temp:
        work = pathlib.Path(temp)
        file = gh_json("api", f"repos/{REPOSITORY}/contents/{args.manifest_path}?ref={args.manifest_commit}")
        require(file["encoding"] == "base64", "Unexpected manifest encoding.")
        manifest = work / "reviewed-manifest.json"
        manifest.write_bytes(base64.b64decode(file["content"]))
        data = load_candidate(manifest)
        require(candidate_tag(data) == args.candidate_tag, "Staging tag differs from reviewed source.")
        release = release_view(args.candidate_tag)
        require(release and release["isDraft"] and release["targetCommitish"] == data["source_commit"],
                "The staging draft is unavailable or points to different source.")
        expected = {row["filename"] for row in data["artifacts"]} | {"owner-release-inputs.json"}
        require({row["name"] for row in release["assets"]} == expected, "Unexpected staging assets.")
        command = ["gh", "release", "download", args.candidate_tag, "--repo", REPOSITORY, "--dir", work]
        for name in sorted(expected):
            command.extend(["--pattern", name])
        run(command)
        require(json.loads((work / "owner-release-inputs.json").read_text(encoding="utf-8")) == data,
                "Staging manifest differs from the immutable reviewed manifest.")
        validate_inputs(data, work, args.build_tools.resolve())
        assets = sign_inputs(data, work, args.output_root.resolve() / data["version_name"],
                             args.signing_dir.resolve(), args.build_tools.resolve(), args.keytool.resolve())
        publish(data, assets)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, RuntimeError, OSError, KeyError, TypeError, subprocess.CalledProcessError) as exc:
        sys.exit(f"Owner signer stopped: {exc}")
