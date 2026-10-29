"""Freeze the published TEST metadata and verify all authenticated asset bytes."""
import hashlib
import json
from pathlib import Path
import subprocess
import sys

if sys.flags.optimize:
    raise SystemExit("Assertions required")
root = Path(__file__).resolve().parents[4]
evidence = root / "docs/evidence/ux-f27"
downloads = root / "app/build/ux-f27-downloads"
downloads.mkdir(parents=True, exist_ok=True)
assert subprocess.check_output(["gh", "api", "user", "--jq", ".login"], text=True).strip() == "KyrellosAyman"
raw = subprocess.check_output(["gh", "api", "repos/KyrellosAyman/saldovault-android/releases/tags/v0.1.0-dev.24"])
release = json.loads(raw)
assert release["author"]["login"] == "KyrellosAyman" and release["prerelease"] and not release["draft"]
assert len(release["assets"]) == 4
snapshot = evidence / "release-before.json"
assert not snapshot.exists()
snapshot.write_bytes(raw)
subprocess.run(["gh", "release", "download", "v0.1.0-dev.24", "--repo", "KyrellosAyman/saldovault-android", "--dir", str(downloads)], check=True, timeout=240)
files = {}
for asset in release["assets"]:
    path = downloads / asset["name"]
    data = path.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    assert len(data) == asset["size"] and "sha256:" + digest == asset["digest"]
    assert asset["uploader"]["login"] == "KyrellosAyman"
    files[path.name] = {"bytes": len(data), "sha256": digest, "url": asset["browser_download_url"]}
for line in (downloads / "SHA256SUMS.txt").read_text().splitlines():
    digest, name = line.split(maxsplit=1)
    assert files[name.strip(" *")]["sha256"] == digest
for name in ["build-identity.json", "SHA256SUMS.txt"]:
    (evidence / name).write_bytes((downloads / name).read_bytes())
(evidence / "downloads.json").write_text(json.dumps({"tag": release["tag_name"], "files": files}, indent=2) + "\n", encoding="utf-8")
print(json.dumps(files, indent=2))
