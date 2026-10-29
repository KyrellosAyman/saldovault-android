"""Update only the existing release's guidance, refusing concurrent changes."""
import hashlib
import json
from pathlib import Path
import subprocess
import sys

if sys.flags.optimize:
    raise SystemExit("Assertions required")
root = Path(__file__).resolve().parents[4]
evidence = root / "docs/evidence/ux-f27"
before = json.loads((evidence / "release-before.json").read_bytes())
endpoint = "repos/KyrellosAyman/saldovault-android/releases/tags/v0.1.0-dev.24"


def assets(release):
    return [{k: asset[k] for k in ["id", "name", "label", "content_type", "state", "size", "digest", "created_at", "updated_at", "uploader", "browser_download_url"]} for asset in release["assets"]]


assert subprocess.check_output(["gh", "api", "user", "--jq", ".login"], text=True).strip() == "KyrellosAyman"
current = json.loads(subprocess.check_output(["gh", "api", endpoint]))
assert current["id"] == before["id"] and assets(current) == assets(before), "Release changed since inspection"
guide = root / "docs/DEV24_DOWNLOAD_GUIDE.md"
body = guide.read_bytes().decode("utf-8")
assert before["body"].rstrip("\n") in body.replace("\r\n", "\n")
assert "not a final release" in body and "BUILD-ONLY" in body
assert "Do not uninstall or clear app storage" in body and "newer build" in body
if sys.argv[1:] == ["verify"]:
    assert current["body"] == body, "Published body differs from actual submitted file bytes"
else:
    if sys.argv[1:] == ["refine"]:
        previous = json.loads((evidence / "release-after.json").read_bytes())
        assert current["body"] == previous["body"] and current["updated_at"] == previous["updated_at"]
        assert not (evidence / "release-after-first.json").exists()
        (evidence / "release-after-first.json").write_bytes((evidence / "release-after.json").read_bytes())
        (evidence / "publication-first.json").write_bytes((evidence / "publication.json").read_bytes())
    else:
        assert not sys.argv[1:]
        assert current["body"] == before["body"] and current["updated_at"] == before["updated_at"]
    subprocess.run(["gh", "release", "edit", "v0.1.0-dev.24", "--repo", "KyrellosAyman/saldovault-android", "--notes-file", str(guide)], check=True, timeout=60)
raw = subprocess.check_output(["gh", "api", endpoint])
after = json.loads(raw)
(evidence / "release-after.json").write_bytes(raw)
assert after["body"] == body
for key in ["id", "name", "tag_name", "target_commitish", "draft", "prerelease", "published_at", "author"]:
    assert after[key] == before[key], key
assert assets(after) == assets(before)
(evidence / "publication.json").write_text(json.dumps({"url": after["html_url"], "actor": "KyrellosAyman", "bodySha256": hashlib.sha256(guide.read_bytes()).hexdigest(), "onlyGuidanceChanged": True, "originalQualificationRetained": True, "immutableAssetsUnchanged": True, "publishedAtUnchanged": after["published_at"], "updatedAt": after["updated_at"]}, indent=2) + "\n")
print("Existing TEST guidance updated; APKs, tag, release identity and qualification retained")
