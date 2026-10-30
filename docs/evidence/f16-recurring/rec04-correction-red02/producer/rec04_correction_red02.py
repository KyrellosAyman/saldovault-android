"""Two additional expected REDs on candidate1; RED01 and its originals stay frozen."""
import ast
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

import rec04_correction_red as prior

journey = prior.journey
ROOT = journey.ROOT
RUN = "rec04-correction-red02"
ARTIFACT = Path("D:/_Personal_Apps/SaldoVault/artifacts/f16-recurring-correction-red02")
APP = "a6e56b3be48301c26b28de5529b71ca384dbe56b96bea225fa1149f52493e0e9"
TEST = "bd7620fb3f29eb111f842fca18f1fb46cde799c38a667ea76f0ae10327941674"
METHODS = ["correctionRejectsAnInstallmentAlreadyReversedUnderAnotherIdentity",
           "matchedCorrectionRejectsAdditionalBankReversalOwnership"]
SOURCES = {
    "app/src/main/java/com/saldovault/app/integration/Planning.kt": "9cb60306bf0e925ec61bd7016b1839b21377e054b37d43461e811dae0be1a17a",
    "app/src/androidTest/java/com/saldovault/app/RecurringAllocationTest.kt": "b4bf456bdc4d05ba54951273eec1ba5c08344a00f0746896504b0b0c3afb4c78",
    "docs/evidence/f16-recurring/rec04_qa.py": "e6ed178a97f58fb808b0554676f9f505d2aa6973272b1faf65473136870d8b9e",
    "docs/evidence/f16-recurring/recurring_journey.py": "723cf5684a24dc43eea354f6acfc40adfcf9578223673019113883cc16aa4120",
    "app/src/androidTest/java/com/saldovault/app/RecurringJourneyPhase.kt": "b6fb4eed7d4408a74054ff510be246c435398628ee32cbf8ef646a4482dd4519",
    "docs/evidence/f16-recurring/rec04_correction_red.py": "e1a03dd7dd0bfcd8a073746afea95b6bd1039342dade533b13ba5b2ac1226f62",
}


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
    assert len(terminals) == 2 and {row[1] for row in terminals} == set(METHODS), "Unexpected case identities/count"
    assert all(row[0] == prior.CLASS and row[2] in (-1, -2) and row[3] == "java.lang.AssertionError: Invalid financial request succeeded" for row in terminals), "Unexpected primary RED failure"
    return [{"test": cls + "#" + method, "status_code": code, "primary": stack} for cls, method, code, stack in terminals]


def native_red(d):
    d.cold_stop()
    log = d.folder / "two-negative-cases.log"; error = log.with_suffix(".stderr.txt")
    command = ["am", "instrument", "-w", "-r", "-e", "class", ",".join(prior.CLASS + "#" + method for method in METHODS), journey.RUNNER]
    with log.open("xb") as out, error.open("xb") as err:
        process = subprocess.Popen(journey.ADB + ["shell", shlex.join(command)], stdout=out, stderr=err)
        d.phase_pending = True
        try:
            process.wait(timeout=240)
        except subprocess.TimeoutExpired:
            d.record("native-additional-cleanup-budget", phase="two-negative-cases")
            process.wait(timeout=120)
        d.phase_pending = False
    summary = log.with_suffix(".json")
    parsed = subprocess.run([sys.executable, "-B", str(ROOT / "scripts/summarize_android.py"), str(log), "--output", str(summary)], capture_output=True)
    assert parsed.returncode == 0 and process.returncode == 0
    result = json.loads(summary.read_bytes())
    assert result["runner_completed"] and result["skipped"] == 0 and result["expected"] == result["completed_cases"] == result["failed"] == 2 and result["passed"] == 0 and not result["all_passed"]
    result["independentExpectedFailures"] = classify(log.read_text(encoding="utf8", errors="replace") + "\n" + error.read_text(encoding="utf8", errors="replace"))
    print(json.dumps({"expectedRED": 2, "passed": 0, "failed": 2, "skipped": 0}), flush=True)
    return result


def export_cleanup(d):
    receipts = {}
    for method in METHODS:
        remote = "files/qa-rec04-" + method + ".json"
        data = d.adb("exec-out", "run-as", journey.PACKAGE, "cat", remote); receipt = json.loads(data)
        (d.folder / (method + "-cleanup.json")).write_bytes(data)
        assert d.adb("exec-out", "run-as", journey.PACKAGE, "sha256sum", remote).decode().split()[0] == prior.sha(data)
        assert all(receipt[key] is True for key in ["privateDatabaseRemoved", "memoryKeyCleared", "keyNeverPersisted", "actualWalletUnchanged"])
        assert receipt["actualWalletBefore"] == receipt["actualWalletAfter"] == prior.BASELINE
        database = receipt["privateDatabase"]; assert re.fullmatch(r"rec04-[a-f0-9-]{36}\.db", database)
        for suffix in ["", "-wal", "-shm", "-journal"]:
            assert d.shell("run-as", journey.PACKAGE, "sh", "-c", "test ! -e databases/" + database + suffix + " && printf absent").strip() == b"absent"
        receipts[method] = {"sha256": prior.sha(data), **receipt}
    return receipts


def main():
    assert all(re.fullmatch(r"[a-f0-9]{64}", value) for value in [APP, TEST, *SOURCES.values()]), "Unreviewed/unbuilt candidate: no device admission"
    assert len(set(METHODS)) == 2 and all(re.fullmatch(r"[a-z][A-Za-z0-9]+", method) for method in METHODS)
    options = SimpleNamespace(run=RUN, restore_only=False, app_apk=prior.OLD / "app-x86_64-debug.apk", test_apk=prior.ARTIFACT / "test.apk")
    assert prior.sha(options.app_apk.read_bytes()) == prior.APP and prior.sha(options.test_apk.read_bytes()) == prior.TEST
    apk_sources = {"app.apk": ROOT / "app/build/outputs/apk/debug/app-x86_64-debug.apk", "test.apk": ROOT / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"}
    for name, expected in [("app.apk", APP), ("test.apk", TEST)]:
        assert prior.sha(apk_sources[name].read_bytes()) == expected
    for path, digest in SOURCES.items():
        assert prior.sha((ROOT / path).read_bytes()) == digest, path
    selector = ast.parse((ROOT / "docs/evidence/f16-recurring/rec04_qa.py").read_text())
    selected = next(ast.literal_eval(node.value) for node in selector.body if isinstance(node, ast.Assign) and any(isinstance(t, ast.Name) and t.id == "METHODS" for t in node.targets))
    assert len(selected) == 18 and selected[-2:] == METHODS
    d = journey.Device(options)
    producer = d.folder / "producer"; producer.mkdir()
    for path in SOURCES:
        shutil.copyfile(ROOT / path, producer / Path(path).name)
    shutil.copyfile(Path(__file__), producer / Path(__file__).name)
    ARTIFACT.mkdir()
    for name, source in apk_sources.items():
        shutil.copyfile(source, ARTIFACT / name)
        assert prior.sha((ARTIFACT / name).read_bytes()) == {"app.apk": APP, "test.apk": TEST}[name]
    prior.save(d.folder / "source-pins.json", {**SOURCES, "producer": prior.sha(Path(__file__).read_bytes()), "candidate1App": APP, "candidate1Test": TEST})
    d.identity(); before = prior.host(d); d.cold_stop()
    assert "instrumentation:" + journey.RUNNER in d.shell("pm", "list", "instrumentation").decode()
    prior.save(d.folder / "before.json", before)
    remote_guard = "files/qa-f16-journey/" + prior.GUARD_LABEL + "/cold-restored.json"
    old_receipt = d.adb("exec-out", "run-as", journey.PACKAGE, "cat", remote_guard)
    assert json.loads(old_receipt) == {"exactOriginalWallet": True, "fingerprint": prior.BASELINE, "rawSha256": prior.RAW}
    for method in METHODS:
        assert d.shell("run-as", journey.PACKAGE, "sh", "-c", "test ! -e files/qa-rec04-" + method + ".json && printf absent").strip() == b"absent"
    report = {"scope": "Two expected negative cases only on candidate1 Planning9cb; no corrected-product or release claim", "expectedRedQualified": False, "allPassed": False}
    primary = None; cleanup = []; installed = dict(before["installedApkSha256"])
    try:
        d.shell("cmd", "connectivity", "airplane-mode", "enable")
        d.shell("svc", "wifi", "disable"); d.wait_setting("global", "wifi_on", "0"); d.wait_setting("global", "airplane_mode_on", "1")
        prior.guard(d, "wallet-before", old_receipt)
        for package, filename, expected in [(journey.PACKAGE, "app.apk", APP), (journey.PACKAGE + ".test", "test.apk", TEST)]:
            d.cold_stop()
            output = d.adb("install", "-r", str(ARTIFACT / filename), timeout=120)
            (d.folder / (filename + "-install.log")).write_bytes(output); assert b"Success" in output
            installed[package] = expected
            if filename == "app.apk":
                options.app_apk = ARTIFACT / filename
            else:
                options.test_apk = ARTIFACT / filename
            assert d.installed_pins() == installed
        try:
            report["native"] = native_red(d)
        except BaseException:
            report["nativeFailure"] = traceback.format_exc()
            raise
        finally:
            if not d.phase_pending:
                try:
                    report["privateCleanup"] = export_cleanup(d)
                except BaseException:
                    cleanup.append(traceback.format_exc())
                try:
                    prior.guard(d, "wallet-after", old_receipt)
                except BaseException:
                    cleanup.append(traceback.format_exc())
        report["expectedRedQualified"] = not cleanup
    except BaseException:
        primary = traceback.format_exc(); report["primaryFailure"] = primary
    finally:
        try:
            d.restore_host(before["settings"], before["permissions"], installed)
            after = prior.host(d); prior.save(d.folder / "after.json", after)
            assert {key: value for key, value in after.items() if key != "installedApkSha256"} == {key: value for key, value in before.items() if key != "installedApkSha256"}
            assert not d.shell("pidof", journey.PACKAGE, check=False).strip()
            assert not journey.target_instrumentation(d.shell("dumpsys", "activity").decode().replace("\r\n", "\n"), d.uid)
            report.update(exactOriginalOSAndPermissionsRestored=True, appStoppedBeforeNetwork=True, targetInstrumentationAbsent=True, installedApkSha256=installed)
        except BaseException:
            cleanup.append(traceback.format_exc())
        for path, digest in SOURCES.items():
            if prior.sha((ROOT / path).read_bytes()) != digest:
                cleanup.append("Frozen source changed: " + path)
        report.update(cleanupErrors=cleanup, phoneReceiptsRetained=True)
        prior.save(d.folder / "result.json", report)
    assert not primary and not cleanup and report["expectedRedQualified"], "Retained RED or restoration failure; inspect result.json"
    print(json.dumps({"expectedRedQualified": True, "failedExactlyAsIntended": 2, "privateCleanupVerified": 2, "exactOSRestored": True}), flush=True)


def self_check():
    content = "\n".join("INSTRUMENTATION_STATUS: class=" + prior.CLASS + "\nINSTRUMENTATION_STATUS: test=" + method + "\nINSTRUMENTATION_STATUS: stack=java.lang.AssertionError: Invalid financial request succeeded\nINSTRUMENTATION_STATUS_CODE: -2" for method in METHODS)
    assert len(classify(content)) == 2
    for bad in [content.replace("succeeded", "other", 1), content + "\nCaused by: cleanup failed", content + "\nSuppressed: teardown error", content.replace(METHODS[-1], METHODS[0])]:
        try:
            classify(bad)
        except AssertionError:
            continue
        raise AssertionError("Invalid RED classification was accepted")
    print("Two-case RED classifier self-check passed; no device calls")


if __name__ == "__main__":
    if sys.argv[1:] == ["--self-check"]:
        self_check()
    elif not sys.argv[1:]:
        main()
    else:
        raise SystemExit("Use --self-check or no arguments")
