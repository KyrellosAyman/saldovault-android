"""One frozen, expected-RED run on the old product; never invokes the whole class."""
import ast
import hashlib
import json
from pathlib import Path
import re
import shlex
import shutil
import subprocess
import sys
import traceback
from types import SimpleNamespace

if sys.flags.optimize:
    raise SystemExit("Run without -O: RED admission guards must remain enabled")

import recurring_journey as journey

ROOT = journey.ROOT
RUN = "rec04-correction-red01"
BASELINE = "6ec307854a40d4320d594e6fb772d2dd2690054ea7f0ac548f4492400cd027d2"
RAW = "15c97c5324d2439172de792e8536de9344846c366da9f6a63d57c9b0962c6d75"
APP = "f8e2844e2e1205057f233b1c4c82920becfcc03caecf23c2127a112bee9aa801"
TEST = "5432b77f80469747ca41987901d3c861207b36dbf2b1d6dff11c714c1f5acf7d"
GUARD_LABEL = "os-565f-en-dark-200-03"
OLD = Path("D:/_Personal_Apps/SaldoVault/artifacts/f16-recurring-merged09")
ARTIFACT = Path("D:/_Personal_Apps/SaldoVault/artifacts/f16-recurring-correction-red01")
CLASS = journey.PACKAGE + ".RecurringAllocationTest"
METHODS = ["reservedReclassificationIdentityRejectsManualAndMatchedSettlement",
           "reservedCorrectionIdentityCannotSkipInstallmentReversal",
           "reservedMatchedRestorationIdentityCannotSkipBankDebit",
           "matchedCorrectionRejectsUnrelatedMissingAndSharedEvidencePointers",
           "matchedCorrectionRejectsTamperedReclassificationEconomics"]
SOURCES = {
    "app/src/main/java/com/saldovault/app/integration/Planning.kt": "a2793067e7e23fbcab99de2c39405b4a0a6a8e5950d5a5267463c9c2661af7f2",
    "app/src/androidTest/java/com/saldovault/app/RecurringAllocationTest.kt": "51d1d0f2b9d157349bec9ab0c2a224a280c982258d4266a74fe1c954f8615c0b",
    "docs/evidence/f16-recurring/rec04_qa.py": "4a76db39deab8138287b3dcfa2766596afcc7e2255a8ecec19ef79946b9ea87c",
    "docs/evidence/f16-recurring/recurring_journey.py": "723cf5684a24dc43eea354f6acfc40adfcf9578223673019113883cc16aa4120",
    "app/src/androidTest/java/com/saldovault/app/RecurringJourneyPhase.kt": "b6fb4eed7d4408a74054ff510be246c435398628ee32cbf8ef646a4482dd4519",
}


def sha(data):
    return hashlib.sha256(data).hexdigest()


def save(path, value):
    path.write_text(json.dumps(value, indent=2) + "\n", encoding="utf8")


def classify(content):
    journey.assert_native_log_clean(content)
    fields = {}; terminals = []
    for line in content.splitlines():
        if line.startswith("INSTRUMENTATION_STATUS: "):
            key, separator, value = line[24:].partition("=")
            if separator:
                fields[key] = value
        elif line.startswith("INSTRUMENTATION_STATUS_CODE: "):
            code = int(line.split(": ", 1)[1])
            if code != 1 and "class" in fields and "test" in fields:
                terminals.append((fields["class"], fields["test"], code, fields.get("stack")))
            fields = {}
    assert len(terminals) == 5 and {row[1] for row in terminals} == set(METHODS), "Unexpected case identities/count"
    assert all(row[0] == CLASS and row[2] in (-1, -2) and row[3] == "java.lang.AssertionError: Invalid financial request succeeded" for row in terminals), "Unexpected primary RED failure"
    return [{"test": cls + "#" + method, "status_code": code, "primary": stack} for cls, method, code, stack in terminals]


def invoke(d, name, command, red=False):
    d.cold_stop()
    log = d.folder / (name + ".log"); error = log.with_suffix(".stderr.txt")
    with log.open("xb") as out, error.open("xb") as err:
        process = subprocess.Popen(journey.ADB + ["shell", shlex.join(command)], stdout=out, stderr=err)
        d.phase_pending = True
        try:
            process.wait(timeout=240)
        except subprocess.TimeoutExpired:
            d.record("native-additional-cleanup-budget", phase=name)
            process.wait(timeout=120)
        d.phase_pending = False
    summary = log.with_suffix(".json")
    parsed = subprocess.run([sys.executable, "-B", str(ROOT / "scripts/summarize_android.py"), str(log), "--output", str(summary)], capture_output=True)
    assert parsed.returncode == 0 and process.returncode == 0
    result = json.loads(summary.read_bytes())
    content = log.read_text(encoding="utf8", errors="replace") + "\n" + error.read_text(encoding="utf8", errors="replace")
    journey.assert_native_log_clean(content)
    assert result["runner_completed"] and result["skipped"] == 0
    if red:
        assert result["expected"] == result["completed_cases"] == result["failed"] == 5 and result["passed"] == 0 and not result["all_passed"]
        result["independentExpectedFailures"] = classify(content)
    else:
        assert result["expected"] == result["completed_cases"] == result["passed"] == 1 and result["failed"] == 0 and result["all_passed"]
    print(json.dumps({"phase": name, "completed": result["completed_cases"], "passed": result["passed"], "failed": result["failed"]}), flush=True)
    return result


def guard(d, name, old_receipt):
    remote = "files/qa-f16-journey/" + GUARD_LABEL + "/cold-restored.json"
    invoke(d, name, ["am", "instrument", "-w", "-r", "-e", "class", journey.PACKAGE + ".RecurringJourneyPhase#verifyRestored",
        "-e", "evaluationLabel", GUARD_LABEL, "-e", "f16Journey", "true", "-e", "expectedFingerprint", BASELINE, journey.RUNNER])
    data = d.adb("exec-out", "run-as", journey.PACKAGE, "cat", remote)
    assert data == old_receipt, "Existing deterministic cold-wallet receipt changed"
    assert json.loads(data) == {"exactOriginalWallet": True, "fingerprint": BASELINE, "rawSha256": RAW}
    (d.folder / (name + "-wallet.json")).write_bytes(data)


def host(d):
    return {"settings": d.settings(), "permissions": d.permissions(), "installedApkSha256": d.installed_pins(),
        "size": d.shell("wm", "size").decode().strip(), "density": d.shell("wm", "density").decode().strip(),
        "extra": {key: d.shell("settings", "get", area, key).decode().strip() for area, key in [
            ("global", "mobile_data"), ("secure", "enabled_accessibility_services"), ("secure", "accessibility_enabled"), ("secure", "show_ime_with_hard_keyboard")]}}


def main():
    options = SimpleNamespace(run=RUN, restore_only=False, app_apk=OLD / "app-x86_64-debug.apk", test_apk=OLD / "app-debug-androidTest.apk")
    assert sha(options.app_apk.read_bytes()) == APP
    test = ROOT / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
    assert sha(test.read_bytes()) == TEST
    for path, digest in SOURCES.items():
        assert sha((ROOT / path).read_bytes()) == digest, path
    selector = ast.parse((ROOT / "docs/evidence/f16-recurring/rec04_qa.py").read_text())
    assert next(ast.literal_eval(node.value) for node in selector.body if isinstance(node, ast.Assign) and any(isinstance(t, ast.Name) and t.id == "METHODS" for t in node.targets))[-5:] == METHODS
    d = journey.Device(options)
    producer = d.folder / "producer"; producer.mkdir()
    for path in SOURCES:
        shutil.copyfile(ROOT / path, producer / Path(path).name)
    shutil.copyfile(Path(__file__), producer / Path(__file__).name)
    ARTIFACT.mkdir()
    shutil.copyfile(test, ARTIFACT / "test.apk")
    assert sha((ARTIFACT / "test.apk").read_bytes()) == TEST
    save(d.folder / "source-pins.json", {**SOURCES, "producer": sha(Path(__file__).read_bytes()), "app": APP, "newTest": TEST})
    d.identity(); before = host(d); d.cold_stop()
    assert "instrumentation:" + journey.RUNNER in d.shell("pm", "list", "instrumentation").decode()
    save(d.folder / "before.json", before)
    remote_guard = "files/qa-f16-journey/" + GUARD_LABEL + "/cold-restored.json"
    old_receipt = d.adb("exec-out", "run-as", journey.PACKAGE, "cat", remote_guard)
    assert json.loads(old_receipt) == {"exactOriginalWallet": True, "fingerprint": BASELINE, "rawSha256": RAW}
    for method in METHODS:
        assert d.shell("run-as", journey.PACKAGE, "sh", "-c", "test ! -e files/qa-rec04-" + method + ".json && printf absent").strip() == b"absent"
    report = {"scope": "Five expected negative cases only on unchanged f8 product; no corrected-product or release claim", "expectedRedQualified": False, "allPassed": False}
    primary = None; cleanup = []
    try:
        d.shell("cmd", "connectivity", "airplane-mode", "enable")
        d.shell("svc", "wifi", "disable"); d.wait_setting("global", "wifi_on", "0"); d.wait_setting("global", "airplane_mode_on", "1")
        guard(d, "wallet-before", old_receipt)
        d.cold_stop()
        install = d.adb("install", "-r", str(ARTIFACT / "test.apk"), timeout=120)
        (d.folder / "test-install.log").write_bytes(install); assert b"Success" in install
        options.test_apk = ARTIFACT / "test.apk"
        pins = d.installed_pins(); assert pins[journey.PACKAGE] == APP and pins[journey.PACKAGE + ".test"] == TEST
        report["native"] = invoke(d, "five-negative-cases", ["am", "instrument", "-w", "-r", "-e", "class", ",".join(CLASS + "#" + method for method in METHODS), journey.RUNNER], red=True)
        receipts = {}
        for method in METHODS:
            remote = "files/qa-rec04-" + method + ".json"
            data = d.adb("exec-out", "run-as", journey.PACKAGE, "cat", remote); receipt = json.loads(data)
            (d.folder / (method + "-cleanup.json")).write_bytes(data)
            assert d.adb("exec-out", "run-as", journey.PACKAGE, "sha256sum", remote).decode().split()[0] == sha(data)
            assert all(receipt[key] is True for key in ["privateDatabaseRemoved", "memoryKeyCleared", "keyNeverPersisted", "actualWalletUnchanged"])
            assert receipt["actualWalletBefore"] == receipt["actualWalletAfter"] == BASELINE
            database = receipt["privateDatabase"]; assert re.fullmatch(r"rec04-[a-f0-9-]{36}\.db", database)
            for suffix in ["", "-wal", "-shm", "-journal"]:
                assert d.shell("run-as", journey.PACKAGE, "sh", "-c", "test ! -e databases/" + database + suffix + " && printf absent").strip() == b"absent"
            receipts[method] = {"sha256": sha(data), **receipt}
        report["privateCleanup"] = receipts
        guard(d, "wallet-after", old_receipt)
        report["expectedRedQualified"] = True
    except BaseException:
        primary = traceback.format_exc(); report["primaryFailure"] = primary
    finally:
        try:
            expected_pins = {journey.PACKAGE: APP, journey.PACKAGE + ".test": TEST if options.test_apk == ARTIFACT / "test.apk" else before["installedApkSha256"][journey.PACKAGE + ".test"]}
            d.restore_host(before["settings"], before["permissions"], expected_pins)
            after = host(d); save(d.folder / "after.json", after)
            assert {key: value for key, value in after.items() if key != "installedApkSha256"} == {key: value for key, value in before.items() if key != "installedApkSha256"}
            assert not d.shell("pidof", journey.PACKAGE, check=False).strip()
            assert not journey.target_instrumentation(d.shell("dumpsys", "activity").decode().replace("\r\n", "\n"), d.uid)
            report.update(exactOriginalOSAndPermissionsRestored=True, appStoppedBeforeNetwork=True, targetInstrumentationAbsent=True, installedApkSha256=expected_pins)
        except BaseException:
            cleanup.append(traceback.format_exc())
        for path, digest in SOURCES.items():
            if sha((ROOT / path).read_bytes()) != digest:
                cleanup.append("Frozen source changed: " + path)
        report["cleanupErrors"] = cleanup
        report["phoneReceiptsRetained"] = True
        save(d.folder / "result.json", report)
    assert not primary and not cleanup and report["expectedRedQualified"], "Retained RED or restoration failure; inspect result.json"
    print(json.dumps({"expectedRedQualified": True, "failedExactlyAsIntended": 5, "privateCleanupVerified": 5, "exactOSRestored": True}), flush=True)


def self_check():
    content = "\n".join("INSTRUMENTATION_STATUS: class=" + CLASS + "\nINSTRUMENTATION_STATUS: test=" + method + "\nINSTRUMENTATION_STATUS: stack=java.lang.AssertionError: Invalid financial request succeeded\nINSTRUMENTATION_STATUS_CODE: -2" for method in METHODS)
    assert len(classify(content)) == 5
    for bad in [content.replace("succeeded", "other", 1), content + "\nCaused by: cleanup failed", content + "\nSuppressed: teardown error", content.replace(METHODS[-1], METHODS[0])]:
        try:
            classify(bad)
        except AssertionError:
            continue
        raise AssertionError("Invalid RED classification was accepted")
    print("RED classifier self-check passed; no device calls")


if __name__ == "__main__":
    if sys.argv[1:] == ["--self-check"]:
        self_check()
    elif not sys.argv[1:]:
        main()
    else:
        raise SystemExit("Use --self-check or no arguments")
