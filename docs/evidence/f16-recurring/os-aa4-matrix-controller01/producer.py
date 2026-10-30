"""Run one fresh final matrix cell; the frozen journey owns all physical UI and rollback."""
import argparse
import json
from pathlib import Path
import subprocess
import sys
import traceback
from types import SimpleNamespace

if sys.flags.optimize:
    raise SystemExit("Run without -O: final cell guards must remain enabled")

import recurring_journey as journey
import merged10_install as install
import verify_recurring_os_receipts as verifier

ROOT = journey.ROOT
EVIDENCE = ROOT / "docs/evidence/f16-recurring"
QUEUE = EVIDENCE / "os-aa4-matrix-queue01.json"


def save(path, value):
    path.write_text(json.dumps(value, indent=2) + "\n", encoding="utf8")


def admission(queue, run):
    cells = [cell for cell in queue["cells"] if cell["run"] == run]
    assert len(cells) == 1 and cells[0]["status"] == "pending", "Run must be a single fresh pending cell"
    assert queue["controllerSha256"] == "723cf5684a24dc43eea354f6acfc40adfcf9578223673019113883cc16aa4120"
    assert queue["nativeSha256"] == "b6fb4eed7d4408a74054ff510be246c435398628ee32cbf8ef646a4482dd4519"
    return cells[0]


def execute(run):
    queue = json.loads(QUEUE.read_bytes()); cell = admission(queue, run)
    assert not (EVIDENCE / run).exists(), "Retain any previous attempt without replay"
    assert verifier.sha_bytes((EVIDENCE / "recurring_journey.py").read_bytes()) == queue["controllerSha256"]
    assert verifier.sha_bytes((ROOT / "app/src/androidTest/java/com/saldovault/app/RecurringJourneyPhase.kt").read_bytes()) == queue["nativeSha256"]
    options = SimpleNamespace(run="os-aa4-matrix-controller01", restore_only=True,
        app_apk=install.ARTIFACT / "app-x86_64-debug.apk", test_apk=install.ARTIFACT / "app-debug-androidTest.apk")
    d = journey.Device(options); d.identity()
    before = install.host(d); d.cold_stop()
    expected = json.loads((EVIDENCE / "merged-regression-m10a01/postflight.json").read_bytes())["host"]
    assert before == expected and install.inventory(d) == [], "Full original OS/APKs/permissions or private inventory differs"
    save(d.folder / (run + "-before.json"), before)
    producer = d.folder / "producer.py"
    if producer.exists():
        assert producer.read_bytes() == Path(__file__).read_bytes(), "Outer producer changed between cells"
    else:
        producer.write_bytes(Path(__file__).read_bytes())
    command = [sys.executable, "-B", str(EVIDENCE / "recurring_journey.py"), "--execute", "--run", run,
        "--language", cell["language"], "--theme", cell["theme"], "--font-scale", cell["fontScale"],
        "--expected-fingerprint", verifier.BASELINE, "--app-apk", str(options.app_apk), "--test-apk", str(options.test_apk)]
    cell["status"] = "running"; save(QUEUE, queue)
    try:
        with (d.folder / (run + ".stdout.log")).open("xb") as output, (d.folder / (run + ".stderr.log")).open("xb") as error:
            process = subprocess.Popen(command, cwd=ROOT, stdout=output, stderr=error)
            save(d.folder / (run + "-process.json"), {"pid": process.pid, "command": command, "budgetSeconds": 1800, "childNeverKilled": True})
            process.wait(timeout=1800)
        assert process.returncode == 0, "Frozen child failed; its originals and rollback must be inspected"
        d.cold_stop()
        after = install.host(d); save(d.folder / (run + "-after.json"), after)
        assert after == before and install.inventory(d) == [], "Full OS/APK/private recovery state differs after the cell"
        assert not d.shell("pidof", journey.PACKAGE, check=False).strip()
        scope = {"installedApkSha256": before["installedApkSha256"], "nativeProducerSha256": queue["nativeSha256"],
            "hostProducerSha256": [queue["controllerSha256"]]}
        result = verifier.verify_cell({"run": run, "language": cell["language"], "theme": cell["theme"],
            "fontScale": cell["fontScale"], "scope": "merged10-aa4"}, scope)
        result.update(fullOriginalOSFlagsVerified=True, appStopped=True, privateKeyDatabaseRecoveryInventory=[],
            outerProducerSha256=verifier.sha_bytes(Path(__file__).read_bytes()))
        save(d.folder / (run + "-acceptance.json"), result)
        cell.update(status="passed", nativeCompleted=9, nativePassed=9, nativeSkipped=0, nativeOriginalJSON=11,
            acceptance=str((d.folder / (run + "-acceptance.json")).relative_to(EVIDENCE)).replace("\\", "/"))
        save(QUEUE, queue)
        print(json.dumps({"acceptedCell": run, "nativePassed": 9, "skipped": 0, "nativeOriginalJSON": 11,
            "exactWalletRawAndOS": True, "financialRowsAndCorrectionVerified": True}), flush=True)
    except BaseException:
        cell.update(status="failed", failure=traceback.format_exc())
        save(QUEUE, queue)
        raise


def self_check():
    queue = {"controllerSha256": "723cf5684a24dc43eea354f6acfc40adfcf9578223673019113883cc16aa4120",
        "nativeSha256": "b6fb4eed7d4408a74054ff510be246c435398628ee32cbf8ef646a4482dd4519",
        "cells": [{"run": "fresh", "status": "pending"}]}
    assert admission(queue, "fresh")["status"] == "pending"
    for status in ["running", "passed", "failed"]:
        queue["cells"][0]["status"] = status
        try:
            admission(queue, "fresh")
        except AssertionError:
            continue
        raise AssertionError("Existing attempt admitted for replay")
    print("Fresh-cell/replay admission controls pass; no device access")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-check", action="store_true")
    parser.add_argument("--run")
    args = parser.parse_args()
    if args.self_check:
        self_check()
    else:
        assert args.run
        execute(args.run)
