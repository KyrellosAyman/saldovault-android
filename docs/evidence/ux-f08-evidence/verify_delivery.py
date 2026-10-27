"""Recheck the bounded F08 delivery against retained original receipts."""
import hashlib
import json
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

if sys.flags.optimize:
    raise SystemExit("Assertions require normal Python")
OUT = Path(__file__).resolve().parent
ROOT = OUT.parents[2]


def read(name):
    return json.loads((OUT / name).read_text(encoding="utf-8"))


def verify():
    counts = {"native-normal21": 89, "native-large20": 7, "native-compact20": 2,
              "native-landscape20": 2, "integrated-journey22": 1,
              "integrated-large22": 1, "integrated-land22": 1, "firstlaunch22": 2}
    for label, count in counts.items():
        result = read(label + ".json")
        assert result["runner_completed"] and result["all_passed"]
        assert result["expected"] == result["completed_cases"] == result["passed"] == count
        assert result["failed"] == result["skipped"] == 0
        assert len({case["test"] for case in result["cases"]}) == count
    for scale, requests in [("normal", 326), ("large", 286)]:
        prefix = "talkback-" + scale + "20/"
        controller = read(prefix + "controller.json")
        assert not controller["failure"] and not controller["cleanupErrors"]
        assert len(controller["events"]) == requests
        assert "OK (1 test)" in (OUT / prefix / "instrumentation.log").read_text(encoding="utf-8")
        for mode in ["en-dark", "en-light", "ar-dark", "ar-light"]:
            result = read(prefix + mode + ".json")
            assert result["unchangedWallet"] and result["focusReturned"]
            assert result["fontScale"] == (1 if scale == "normal" else 2)
    for scale in ["normal", "large"]:
        suite = ET.parse(OUT / ("maestro-" + scale + "22/result.xml")).getroot().find("testsuite")
        assert suite.get("device") == "SaldoVault_Evidence_API36"
        assert suite.get("tests") == "1" and suite.get("failures") == "0"
        assert suite.find("testcase").get("status") == "SUCCESS"
    for label in ["a11y20", "gui-normal20", "gui-large20", "gui-normal22", "gui-large22", "cold22"]:
        before = read("readback-" + label + ".json")
        after = read("readback-" + label + "-verified.json")
        assert after["fullWalletUnchanged"] and before["fingerprint"] == after["fingerprint"]
    for label in ["protected22", "protected-cold22"]:
        result = read("readback-" + label + ".json")
        assert all(result[key] for key in ["secure", "entriesUnchanged", "originalsUnchanged"])
    pins = read("source-pins-integrated22.json")
    for name, pin in pins["files"].items():
        path = ROOT / name
        if "/build/" not in name:
            assert hashlib.sha256(path.read_bytes()).hexdigest() == pin["sha256"], name
    assert pins["jvm"]["app"]["tests"] == 51 and pins["jvm"]["core"]["tests"] == 155
    for result in pins["jvm"].values():
        assert result["failures"] == result["errors"] == result["skipped"] == 0
    assert not any(issue.get("severity") == "Error" for issue in ET.parse(OUT / "lint-integrated22.xml").getroot())
    assert read("geometry-final20.json")["minimumObservedPixels"] >= 63
    for result in read("runtime-closed22.json")["checks"].values():
        assert not result["appCrashOrAnrLines"]
    assert "LaunchState: COLD" in (OUT / "cold22-start.txt").read_text(encoding="utf-8")
    for label in ["integrated-journey22"]:
        frames = list((OUT / label).rglob("readback-*.json"))
        assert len(frames) == 4
        for frame in frames:
            result = json.loads(frame.read_text(encoding="utf-8"))
            assert result["entriesUnchanged"]
    for name in read("visual-review.json")["qualifiedOriginals"]:
        assert (OUT / name).is_file(), name
    assert not read("visual-review.json")["pending"]
    return {"nativeCases": counts, "realReaderRequests": 612,
            "maestro22": {"normalSeconds": 135, "largeSeconds": 156},
            "integratedSource": pins["integratedHead"], "allBoundedChecksPassed": True,
            "scoping": "Production20 full matrix retains its APK identity; integrated22 adds first-launch, real journey, enlarged/landscape, GUI, cold and privacy checks. Five F08 files are identical.",
            "retainedFailures": "See UX_F08_EVIDENCE.md; credit timeout cause remains unproved despite isolated/full replays passing.",
            "releaseAuthorized": False,
            "openGates": ["physical/ARM runtime", "acoustic speech/live SMS", "owner-signed/minified update/recovery", "whole-app release"]}


if __name__ == "__main__":
    result = verify()
    target = OUT / "acceptance.json"
    if "--write" in sys.argv:
        target.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    else:
        assert read("acceptance.json") == result
    print("F08 bounded delivery receipts verified")
