"""Sample the same three native cold launches; refuse unverified targets and incomplete runs."""
import argparse
import hashlib
import json
import pathlib
import statistics
import sys
import time
import xml.etree.ElementTree as ET

if sys.flags.optimize:
    raise SystemExit("Run without -O: performance assertions are required")
sys.path.insert(0, "scripts")
from run_talkback_qa import adb


def compare(baseline, candidate):
    before = baseline["runs"]; after = candidate["runs"]
    if len(before) != 3 or len(after) != 3 or not all(r["ready"] for r in before + after):
        raise ValueError("Three completed Home observations are required per build")
    old = [r["elapsed_seconds"] for r in before]; new = [r["elapsed_seconds"] for r in after]
    assert all(isinstance(v, (float, int)) and v > 0 for v in old + new)
    return {"baseline_median_seconds": statistics.median(old), "candidate_median_seconds": statistics.median(new),
            "median_improvement_percent": (1 - statistics.median(new) / statistics.median(old)) * 100,
            "accepted": statistics.median(new) <= statistics.median(old) * .8 and max(new) <= max(old)}


def self_test():
    def report(times):
        return {"runs": [{"ready": True, "elapsed_seconds": v} for v in times]}
    baseline = report([14, 15, 18])
    assert not compare(baseline, baseline)["accepted"]
    assert compare(baseline, report([10, 11, 12]))["accepted"]
    assert not compare(baseline, report([10, 11, 20]))["accepted"]
    try:
        compare(baseline, {"runs": []})
    except ValueError:
        pass
    else:
        raise AssertionError("Incomplete capture must not pass")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("output", type=pathlib.Path, nargs="?")
    parser.add_argument("--baseline", type=pathlib.Path)
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args(); self_test()
    if args.self_test:
        print("Comparator controls passed; no device action")
        return
    assert args.output and not args.output.exists(), "Use a fresh result path"
    assert adb("shell", "settings", "get", "system", "font_scale").decode().strip() == "1.0"
    assert adb("shell", "settings", "get", "secure", "enabled_accessibility_services").decode().strip() in ("", "null")
    apk = adb("shell", "pm", "path", "com.saldovault.app").decode().strip()
    assert apk.startswith("package:") and "\n" not in apk
    installed = adb("shell", "sha256sum", apk[len("package:"):]).decode().split()[0]
    report = {"protocol_sha256": hashlib.sha256(pathlib.Path(__file__).read_bytes()).hexdigest(),
              "installed_debug_apk_sha256": installed, "scope": "Three synthetic API36 emulator cold launches. Native tree sampling includes query overhead; not precise TTFD, p95, ARM or production benchmarking.", "runs": []}
    for index in range(3):
        assert adb("shell", "sha256sum", apk[len("package:"):]).decode().split()[0] == installed
        adb("shell", "am", "force-stop", "com.saldovault.app")
        started = time.monotonic()
        launch = adb("shell", "am", "start", "-W", "-n", "com.saldovault.app/.MainActivity").decode()
        observations = []; ready = False
        while time.monotonic() - started < 60:
            raw = adb("exec-out", "uiautomator", "dump", "/dev/tty").decode(errors="replace")
            first, last = raw.find("<?xml"), raw.find("</hierarchy>"); labels = []
            if first >= 0 and last >= 0:
                tree = ET.fromstring(raw[first:last + len("</hierarchy>")])
                labels = [n.get("text", "") for n in tree.iter("node")]
            ready = "Records" in labels and "SaldoVault" in labels
            observations.append({"elapsed_seconds": round(time.monotonic() - started, 3), "tree_available": bool(labels),
                                 "ledger_loading": any("Opening your ledger" in s for s in labels), "home_navigation_ready": ready})
            if ready:
                break
            time.sleep(1)
        row = {"run": index + 1, "ready": ready, "elapsed_seconds": round(time.monotonic() - started, 3), "am_start": launch, "observations": observations}
        report["runs"].append(row)
        args.output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
        print(json.dumps({k: row[k] for k in ("run", "ready", "elapsed_seconds")}), flush=True)
        if not ready:
            raise SystemExit("Home did not become ready; incomplete run retained")
    if args.baseline:
        baseline = json.loads(args.baseline.read_text(encoding="utf-8"))
        assert baseline["protocol_sha256"] == report["protocol_sha256"], "Protocol changed during comparison"
        report["comparison"] = compare(baseline, report)
        args.output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
        print(json.dumps(report["comparison"]), flush=True)
        if not report["comparison"]["accepted"]:
            raise SystemExit("Candidate did not meet the preregistered improvement gate")


if __name__ == "__main__":
    main()
