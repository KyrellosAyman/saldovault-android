"""Publish a verified SaldoVault owner-test build, using only reviewed signing code."""
import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

# Run alongside the fixed toolchain from the trusted workflow, never a candidate checkout.
ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))
import cloud_signer as signer
import generate_delta_update as delta
import publish_owner_release as pub
import publish_delta_assets as updates

REPO = pub.REPOSITORY
ABI = "arm64-v8a"
WORKFLOW = ".github/workflows/android-release-checks.yml"
REQUIRED = {
    "Test Kotlin code and lint", "Build debug, instrumentation and minified release",
    "Check both unsigned consumer APKs", "Run synthetic feature checks and the in-place v24 upgrade",
    "Require packaging and emulator checks to pass",
    "Retain verified unsigned ARM64 candidate for the isolated signer",
}
APK = "app-arm64-v8a-release-unsigned.apk"
TAG = re.compile(r"v0\.1\.0-dev\.([1-9]\d*)")


def check(ok, reason):
    if not ok:
        raise ValueError(reason)


def gh(*args):
    return subprocess.check_output(["gh", *map(str, args)], text=True).strip()


def api(path, *args):
    return json.loads(gh("api", f"repos/{REPO}/{path}", *args))


def eligible(run, jobs):
    branch = run["head_branch"]
    match = re.fullmatch(r"release/dev([1-9]\d*)-[a-z0-9-]+", branch)
    check(match and int(match[1]) >= 46, "Not an owner-test release branch")
    check(run["event"] == "push" and run["path"] == WORKFLOW and
          run["name"] == "Android release checks" and run["workflow_id"] == 435754662 and
          run["status"] == "completed" and run["conclusion"] == "success" and
          run["head_repository"]["full_name"] == run["repository"]["full_name"] == REPO and
          run["actor"]["login"] == run["triggering_actor"]["login"] == REPO.split("/")[0],
          "Only successful owner pushes in the original repository may publish")
    sha = run["head_sha"]
    check(re.fullmatch("[a-f0-9]{40}", sha), "Invalid SHA")
    check(len(jobs) == 1 and jobs[0]["name"] == "verify" and jobs[0]["head_sha"] == sha
          and jobs[0]["conclusion"] == "success", "Expected one successful verification job")
    steps = jobs[0]["steps"]
    check(REQUIRED <= {s["name"] for s in steps} and
          all(s["conclusion"] == "success" for s in steps), "Incomplete verification")
    return int(match[1]), sha, branch


def gate(run_id):
    path = f"actions/runs/{run_id}"
    run = api(path)
    jobs = api(path + "/jobs?filter=latest&per_page=100")
    check(jobs["total_count"] == len(jobs["jobs"]), "Truncated check list")
    code, sha, branch = eligible(run, jobs["jobs"])
    check(api("commits/" + branch)["sha"] == sha, "Newer source exists")
    versions = {}
    for release in api("releases?per_page=100"):
        tag = TAG.fullmatch(release["tag_name"])
        if tag:
            number = int(tag[1])
            check(number not in versions, "Duplicate release version")
            versions[number] = release
    published = sorted((n for n, r in versions.items() if not r["draft"]), reverse=True)
    check(len(published) >= 3 and published[0] < code, "Stale or previously published version")
    return code, sha, [versions[n] for n in published[:3]], versions.get(code)


def candidate(run_id, sha, code, work):
    name = "unsigned-arm64-" + sha
    response = api(f"actions/runs/{run_id}/artifacts?name={name}")
    rows = [row for row in response["artifacts"] if row["name"] == name]
    check(len(rows) == 1 and not rows[0]["expired"], "Missing or ambiguous artifact")
    row = rows[0]
    archive = work / "verified.zip"
    with archive.open("wb") as out:
        subprocess.run(["gh", "api", f"repos/{REPO}/actions/artifacts/{int(row['id'])}/zip"],
                       stdout=out, check=True)
    check(row["digest"] == "sha256:" + delta.digest(archive), "CI archive digest mismatch")
    apk = work / APK
    with zipfile.ZipFile(archive) as z:
        source = "app/build/outputs/apk/release/" + APK
        report = "apk-checks/arm64-v8a.json"
        check(sorted(z.namelist()) == sorted([source, report]) and
              z.getinfo(report).file_size < 200_000 and z.getinfo(source).file_size < delta.MAX_BYTES,
              "Unexpected artifact contents")
        info = json.loads(z.read(report))
        check(info["version_code"] == code and info["abi"] == ABI and
              info["package"] == "com.saldovault.app" and info["zip_alignment_16kb"] is True and
              info["signature_verified"] is False, "Unexpected package report")
        with z.open(source) as src, apk.open("xb") as dest:
            shutil.copyfileobj(src, dest)
    return {"version_code": code, "version_name": f"0.1.0-dev.{code}",
            "artifacts": [{"filename": APK, "abi": ABI, "sha256": info["apk_sha256"],
                           "bytes": info["bytes"]}]}


def prepare(run_id, sha, code, bases, work, tools, secret):
    metadata = candidate(run_id, sha, code, work)
    version = metadata["version_name"]
    pub.validate_inputs(metadata, work, tools)
    keytool = Path(shutil.which("keytool"))
    out = work / "release"
    with tempfile.TemporaryDirectory() as folder:
        pin = signer.restore_bundle(json.loads(secret), Path(folder), keytool)
        check(pin == json.loads((ROOT / signer.RECORD_PATH).read_text()), "V2 identity mismatch")
        target, report, *_ = pub.sign_inputs(metadata, work, out, Path(folder), tools, keytool)
    check(updates.verify_apk(target, ABI, tools) == (code, version), "Invalid signed target")
    args = [sys.executable, ROOT / "scripts/generate_delta_update.py", "--target", target,
            "--version-code", str(code), "--version-name", version, "--abi", ABI, "--output", out]
    for release in bases:
        asset = updates.select_asset(release, ABI)
        check(asset, "Missing signed base")
        base = updates.download(release, asset, work / release["tag_name"])
        old_code, old_version = updates.verify_apk(base, ABI, tools)
        check(old_code < code and f"v{old_version}" == release["tag_name"] == f"v0.1.0-dev.{old_code}",
              "Base version mismatch")
        args.extend(["--base", base])
    subprocess.run(args, check=True)
    manifest = out / updates.MANIFEST
    entry = json.loads(manifest.read_text())["artifacts"][ABI]
    check(len(entry["patches"]) == len(bases), "Missing verified delta")
    return verified_assets(out, manifest, report, entry)


def verified_assets(out, manifest, report, entry):
    files = [manifest, report]
    for item in [entry, *entry["patches"]]:
        path = out / item["name"]
        expected = {key: item[key] for key in ("name", "bytes", "sha256")}
        check(path.parent == out and delta.asset(path) == expected, "Manifest digest mismatch")
        files.append(path)
    return files


def compare_assets(release, expected, partial=False):
    rows = release["assets"]
    actual = {row["name"]: (row["size"], row["digest"]) for row in rows if row["state"] == "uploaded"}
    check(len(actual) == len(rows) and actual.items() <= expected.items() and
          (partial or actual == expected), "Unexpected, incomplete or changed GitHub assets")
    return actual


def publish(run_id, sha, code, files):
    tag = f"v0.1.0-dev.{code}"
    title = f"SaldoVault Dev.{code} · ARM64 owner test"
    notes = ("Native interface refinements for English and Arabic, faster transaction entry, "
             "grouped gold holdings, and clearer reports.\n\n" if code == 46 else "")
    notes += ("Signed ARM64 owner-test prerelease. Back up your wallet and install in place. "
              "Includes verified updates from the three previous builds. Device-specific microphone "
              "and Google sign-in behavior require phone testing.\n\n"
              f"[Android checks](https://github.com/{REPO}/actions/runs/{run_id})")
    expected = {p.name: (p.stat().st_size, "sha256:" + delta.digest(p)) for p in files}
    check(len(expected) == len(files), "Duplicate release filename")
    latest, head, _, draft = gate(run_id)
    check((latest, head) == (code, sha), "Source changed")
    pub.check_tag(tag, sha, allow_missing=True)
    if not draft:
        draft = api("releases", "-X", "POST", "-f", "tag_name=" + tag, "-f", "target_commitish=" + sha,
                    "-f", "name=" + title, "-f", "body=" + notes, "-F", "draft=true", "-F", "prerelease=true")
    check(draft["draft"] and draft["prerelease"] and draft["target_commitish"] == sha and
          draft["tag_name"] == tag and draft["body"].replace("\r\n", "\n") == notes and
          draft["name"] == title, "Conflicting draft, refusing to replace it")
    current = compare_assets(draft, expected, partial=True)
    missing = [path for path in files if path.name not in current]
    if missing:
        gh("release", "upload", tag, "--repo", REPO, *missing)
    latest, head, _, ready = gate(run_id)
    check((latest, head) == (code, sha) and ready and ready["id"] == draft["id"] and
          ready["draft"] and ready["prerelease"] and ready["target_commitish"] == sha and
          ready["body"] == draft["body"] and ready["name"] == title, "Draft or head changed during upload")
    compare_assets(ready, expected)
    pub.check_tag(tag, sha, allow_missing=True)
    live = api(f"releases/{int(ready['id'])}", "-X", "PATCH", "-F", "draft=false",
               "-F", "prerelease=true", "-f", "make_latest=false")
    check(not live["draft"] and live["prerelease"] and live["tag_name"] == tag, "Publication failed")
    pub.check_tag(tag, sha)
    compare_assets(api("releases/tags/" + tag), expected)
    print("Verified published owner-test prerelease", live["html_url"], flush=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("run_id", type=int)
    parser.add_argument("--build-tools", type=Path, required=True)
    args = parser.parse_args()
    secret = os.environ.pop(signer.SECRET_NAME, "")
    check(secret, "V2 signer unavailable. Publication withheld.")
    os.umask(0o077)
    code, sha, bases, _ = gate(args.run_id)
    with tempfile.TemporaryDirectory() as tmp:
        files = prepare(args.run_id, sha, code, bases, Path(tmp), args.build_tools, secret)
        publish(args.run_id, sha, code, files)


if __name__ == "__main__":
    main()
