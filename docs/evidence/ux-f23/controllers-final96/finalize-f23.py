"""Seal bounded F23 evidence without dispatching native work."""
import ast
import copy
import datetime
import hashlib
import json
from pathlib import Path
import re
import sys
from PIL import Image

if sys.flags.optimize:
    raise SystemExit("Assertions required")
root = Path(__file__).resolve().parents[4]
assert root == Path.cwd()
base = root / "docs/evidence/ux-f23"
integration = root / "docs/evidence/ux-integration"
def read(path):
    return json.loads((root / path).read_bytes())
def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def require_requested_exits(raw):
    reasons = re.findall(r"\breason=(\d+) \(([^)]+)\)", raw)
    assert reasons and all(reason == "10" and name == "USER REQUESTED" for reason, name in reasons)
    return reasons

source = Path(__file__).with_name("reader-f23.py")
tree = ast.parse(source.read_bytes())
node = next(n for n in tree.body if isinstance(n, ast.FunctionDef) and n.name == "verify_status_update")
scope = {}
exec(compile(ast.fix_missing_locations(ast.Module(body=[node], type_ignores=[])), str(source), "exec"), scope)
verify_update = scope["verify_status_update"]
if sys.argv[1:] == ["--self-test"]:
    modes = read("docs/evidence/ux-f23/reader-final-large08/result.json")
    for mode in modes:
        assert verify_update(mode) >= 1
        bad = copy.deepcopy(mode)
        changed = 0
        for event in bad["stopEvents"]:
            if event.get("type") == 2048 and event.get("nativeLiveRegion") == 1 and event.get("content", "").strip() in ("Backup stopped.", "توقف النسخ."):
                assert event["time"] >= bad["stopRequestedAt"]
                event["time"] = bad["stopRequestedAt"] - 1
                changed += 1
        assert changed
        try:
            verify_update(bad)
        except AssertionError:
            pass
        else:
            raise AssertionError("Actual stale-event counterexample accepted")
    runtime = (integration / "postflight96/app-exit-info.txt").read_bytes().decode("utf8")
    assert require_requested_exits(runtime) == require_requested_exits(runtime.replace("\r\n", "\n").replace("\n", "\r\n"))
    bad = runtime.replace("reason=10 (USER REQUESTED)", "reason=6 (ANR)", 1)
    assert bad != runtime
    for value in (bad, "subreason=21 (FORCE STOP)"):
        try:
            require_requested_exits(value)
        except AssertionError:
            pass
        else:
            raise AssertionError("Unsafe or subreason-only runtime accepted")
    print("Actual feedback/runtime pass; stale events, ANR and subreason-only controls refuse; zero device calls")
    raise SystemExit(0)
assert len(sys.argv) == 1
target = base / "acceptance96.json"
assert not target.exists()
build = read("docs/evidence/ux-integration/native-tests96/result.json")
production = read("docs/evidence/ux-integration/candidate95/result.json")
assert build["exit"] == 0 and build["sourceStableAcrossBuild"] and build["productionApkUnchanged"]
assert production["exit"] == 0 and production["sourcesUnchanged"]
assert all(digest(root / name) == value for name, value in build["sources"].items())
assert all(digest(root / name) == value for name, value in build["apks"].items())
assert not build["lint"]["Error"] and not build["lint"]["Fatal"]
assert sum(v["tests"] for v in production["jvm"].values()) == 227
assert all(not any(v[k] for k in ("failures", "errors", "skipped")) for v in production["jvm"].values())
readers = []
for label, font in (("reader-final-large08", 2.0), ("reader-final-normal09", 1.0)):
    accepted = read(f"docs/evidence/ux-f23/{label}/acceptance.json")
    assert accepted["status"] == "verified" and accepted["modes"] == 4 and accepted["fontScale"] == font
    assert all(accepted[k] for k in ("exactKernelEventOrder", "nativeReleased", "fullWalletRestored", "fontRestored", "frozenInputsUnchanged"))
    modes = read(f"docs/evidence/ux-f23/{label}/result.json")
    assert len(modes) == 4
    assert sum(verify_update(mode) for mode in modes) == accepted["actualStoppedUpdateEventsAfterStop"]
    for mode in modes:
        visible = mode["stoppedVisibleAfterReaderFocus"]
        assert visible["layout"]["valid"] and visible["layoutAfterCapture"]["valid"]
        assert visible["layout"]["signature"] == visible["layoutAfterCapture"]["signature"]
    originals = read(f"docs/evidence/ux-f23/{label}/controller.json")["originalsSha256"]
    assert len(originals) == 12
    for name, value in originals.items():
        path = base / label / name
        assert digest(path) == value
        with Image.open(path) as image:
            image.load()
            assert image.size == (540, 1200)
    readers.append({"case": label, "acceptance": accepted})
for label in ("f23w01", "f23w02", "f23w03"):
    result = read(f"docs/evidence/ux-f23/{label}/result.json")
    assert result["status"] == "verified" and result["nativeReleased"] and result["exactWalletPreserved"]
    assert not result["error"] and not result["cleanup"]
    for name, value in result["originals"].items():
        assert digest(base / label / "originals" / name) == value
older = read("docs/evidence/ux-integration/ordinary94/result.json")
assert len(older["completed"]) == older["expected"] == 11
assert all(read(case["result"])["status"] == "verified" for case in older["completed"])
local = read("docs/evidence/ux-integration/local-matrix62/result.json")
assert local["status"] == "verified" and len(local["cases"]) == 12 and all(case["exit"] == 0 for case in local["cases"])
post = read("docs/evidence/ux-integration/postflight96/result.json")
assert post["status"] == "verified" and post["exactFullWalletPreserved"] and post["completeIdleRuntimeBeforeAndAfter"] and post["noAnrSinceBoot"]
assert post["installedApks"] == build["apks"] and not post["crashBufferMentionsTarget"]
assert not (integration / "postflight96/crash-buffer.txt").read_bytes().strip()
exit_raw = (integration / "postflight96/app-exit-info.txt").read_text(encoding="utf8")
reasons = require_requested_exits(exit_raw)
assert read("docs/evidence/ux-f23/reader-preflight91/restored.json")["nativeUnbound"]
frozen = base / "controllers-final96"
frozen.mkdir(exist_ok=False)
for name in ("finalize-f23.py", "reader-f23.py", "backup-baseline.py", "postflight.py", "reader-service.py", "build.py", "build-reader-f23.py"):
    (frozen / name).write_bytes(Path(__file__).with_name(name).read_bytes())
files = sorted(p for folder in (base, integration) for p in folder.rglob("*") if p.is_file() and "__pycache__" not in p.parts and not p.name.endswith(".pyc") and not (folder == integration and "controllers" in p.relative_to(folder).parts))
hashes = {p.relative_to(root).as_posix(): digest(p) for p in files}
decoded = 0
invalid = []
for path in files:
    if path.suffix.lower() == ".png":
        try:
            with Image.open(path) as image:
                image.load()
            decoded += 1
        except OSError as failure:
            invalid.append({"path": path.relative_to(root).as_posix(), "error": str(failure)})
result = {"ticket": "UX-F23", "status": "verified", "acceptedAt": datetime.datetime.now(datetime.timezone.utc).isoformat(), "scope": "Bounded interrupted-backup design on candidate95 production/native96, owned API36 x86 debug emulator. Pre-reader frames are observations; full caption visibility is qualified after actual reader focus. No automatic reader-mode scroll or acoustic claim.", "productionBuild": "candidate95/result.json", "testBuild": "native-tests96/result.json", "jvmTests": 227, "lint": build["lint"], "currentOrdinaryCases": ["f23w01", "f23w02", "f23w03"], "actualTalkBackModes": 8, "actualHardwareShortcuts": sum(r["acceptance"]["hardwareShortcuts"] for r in readers), "qualifiedStoppedStatusUpdatesAfterStop": sum(r["acceptance"]["actualStoppedUpdateEventsAfterStop"] for r in readers), "currentReaderPngs": 24, "acceptedRunningAndPostFocusPngs": 16, "preReaderObservationPngs": 8, "priorOrdinaryScope": "All11 ordinary85 cases and16 dialog modes retain their exact APK scope; source-scope95.json proves only status production changes.", "priorLocalScope": "Twelve local-file cases retain candidate47 scope; the native action helper is byte-identical.", "visualReview": ["visual-review01.json", "visual-review02.json", "visual-review03.json"], "criteriaDecision": "status-criteria97.json", "sourceQualification": "source-scope95.json", "finalReadback": "../ux-integration/postflight96/result.json", "runtimeReview": {"emptyCrashBuffer": True, "noAnrSinceBoot": True, "retainedExits": len(reasons), "exitReasons": "Only requested instrumentation stops"}, "review": "No remaining concrete P1/P2 in the reviewed production, native or host fence changes.", "boundaries": ["Live Google transfers/retention, complete functional backup/staging gates and independent-device recovery remain separate.", "Physical ARM, acoustic output, minified/signed runtime, UX-01 and final-release closure remain separate.", "Failed attempts, clipped pre-reader originals and the withdrawn extra viewport invariant remain retained; no failed original is promoted."], "decodedRetainedPngs": decoded, "invalidHistoricalPngs": invalid, "originalAndProducerFileCount": len(files), "evidenceSha256": hashes}
target.write_text(json.dumps(result, indent=2), encoding="utf8")
assert all(digest(root / name) == value for name, value in hashes.items())
print(f"F23 bounded acceptance sealed: {len(files)} files, {decoded} decoded PNGs, {len(invalid)} retained invalid historical PNGs")
