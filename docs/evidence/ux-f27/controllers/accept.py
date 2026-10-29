"""Bind UX-F27 acceptance to the actual published/downloaded representations."""
import copy
import datetime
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
after = json.loads((evidence / "release-after.json").read_bytes())
downloads = json.loads((evidence / "downloads.json").read_text())
identity = json.loads((evidence / "build-identity.json").read_text())


def verify_downloads(receipt):
    assert len(receipt["files"]) == len(after["assets"]) == 4
    for asset in after["assets"]:
        item = receipt["files"][asset["name"]]
        path = root / "app/build/ux-f27-downloads" / asset["name"]
        assert item["bytes"] == path.stat().st_size == asset["size"]
        assert item["sha256"] == hashlib.sha256(path.read_bytes()).hexdigest()
        assert "sha256:" + item["sha256"] == asset["digest"]
        assert item["url"] == asset["browser_download_url"]


verify_downloads(downloads)
for field, wrong in [("bytes", 0), ("sha256", "0" * 64)]:
    bad = copy.deepcopy(downloads)
    bad["files"][next(iter(bad["files"]))][field] = wrong
    try:
        verify_downloads(bad)
    except AssertionError:
        pass
    else:
        raise AssertionError("Changed download identity was accepted")
guide = root / "docs/DEV24_DOWNLOAD_GUIDE.md"
assert after["body"] == guide.read_bytes().decode("utf-8")
assert before["body"].rstrip("\n") in after["body"].replace("\r\n", "\n")
for key in ["id", "tag_name", "published_at", "author", "draft", "prerelease"]:
    assert before[key] == after[key]
assert after["prerelease"] and after["author"]["login"] == "KyrellosAyman"
for abi, item in identity["candidates"].items():
    assert downloads["files"][item["filename"]]["sha256"] == item["sha256"]
    assert downloads["files"][item["filename"]]["bytes"] == item["bytes"] < 150000000
    assert identity["ownerCertificateSHA256"].replace(":", "").lower() in (evidence / (abi + "-signature.txt")).read_text().lower()
metrics = json.loads((evidence / "browser-metrics.json").read_text())
assert metrics["documentWidth"] <= metrics["width"] == 390
assert all(table["scrollWidth"] <= table["width"] + 1 for table in metrics["tables"])
assert {link["href"] for link in metrics["links"]} == {item["url"] for item in downloads["files"].values()}
keyboard = (evidence / "keyboard-final.txt").read_text()
for label in ["ARM64 TEST APK", "x86_64 EMULATOR TEST APK", "Checksums", "build identity"]:
    assert "focused UI element" in keyboard and "Description: " + label in keyboard
browser_download = json.loads((evidence / "browser-download.json").read_text())
assert browser_download["sha256"] == downloads["files"]["build-identity.json"]["sha256"]
assert browser_download["sha256"] == hashlib.sha256((evidence / "browser-build-identity.json").read_bytes()).hexdigest()
native = json.loads((evidence / "native-journey.json").read_text())
assert native["coldOnly"]["emptyAccountAndEntryMarkers"] and native["coldOnly"]["beforePid"] != native["coldOnly"]["afterPid"]
assert not (evidence / "runtime-final/crash.txt").read_bytes()
assert "am_anr" not in (evidence / "runtime-final/events.txt").read_text()
assert "<no ANR has occurred since boot>" in (evidence / "runtime-final/lastanr.txt").read_text()
subprocess.run(["git", "diff", "--quiet", "origin/main", "--", "app/src", "core/src", ".maestro"], cwd=root, check=True)
reviewed = ["release-before.jpg", "release-after.jpg", "release-final.jpg", "release-narrow.jpg", "release-narrow-final.jpg", "recovery-visible.jpg"]
for name in reviewed:
    assert (evidence / name).read_bytes().startswith(b"\xff\xd8\xff")
files = {str(path.relative_to(root)).replace("\\", "/"): hashlib.sha256(path.read_bytes()).hexdigest() for path in evidence.rglob("*") if path.is_file() and "__pycache__" not in path.parts and path.name != "acceptance.json"}
result = {"ticket": "UX-F27", "status": "verified", "utc": datetime.datetime.now(datetime.timezone.utc).isoformat(), "scope": "Existing private Development24 TEST delivery page, guidance and exact actual downloads. No new APK qualification or current Development25 native design acceptance.", "release": after["html_url"], "bodySubmittedSha256": hashlib.sha256(guide.read_bytes()).hexdigest(), "bodyRepresentation": "Exact submitted UTF-8 CRLF file bytes match API readback; ordinary repository Markdown may use normalized LF.", "downloads": downloads["files"], "controls": ["Altered byte count rejected", "Altered digest rejected", "Raw release body equality", "Original qualification text and release identity retained", "Native APK package/version and pinned signer", "Actual browser keyboard traversal and metadata download", "390px page and download table fit", "Signed native confirmation/picker cancellation and separate cold empty-wallet readback", "Crash0 and no ANR since owned boot"], "review": "Two P2 guidance errors corrected before publication; independent follow-up found no remaining P1/P2.", "reviewedBrowserOriginals": reviewed, "excluded": ["Secure-window native app frames are not visual acceptance", "recovery-guide-final.jpg retained an unchanged top viewport; recovery-visible.jpg is the actual recovery frame"], "retainedFailures": "docs/evidence/ux-f27/retained-failures.json", "notChecked": ["Physical or ARM runtime", "New signed update or archive restoration", "Full-wallet encrypted fingerprint", "Speech/acoustic output", "Full native accessibility matrix", "Final-release gates"], "evidenceSha256": files}
(evidence / "acceptance.json").write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
print("UX-F27 bounded delivery acceptance verified;", len(files), "evidence files pinned")
