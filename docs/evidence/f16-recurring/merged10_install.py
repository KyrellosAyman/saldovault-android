"""Standalone offline merged10 installation, completed RED-receipt cleanup and cold guards."""
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
import traceback
from types import SimpleNamespace

if sys.flags.optimize:
    raise SystemExit("Run without -O: installation guards must remain enabled")

import rec04_correction_red as prior
import merged_regression_qa as regression

journey = prior.journey
ROOT = journey.ROOT
APP = "2c3048e5014ee6870d9301d8a10c33708ede69f776abf10b9ab88a8616facfaf"
TEST = "8e756f7c9f54ac539732fac441c90da431dc46f06b41f7d6b95e16418a50964b"
ARTIFACT = Path("D:/_Personal_Apps/SaldoVault/artifacts/f16-recurring-merged10")
PREVIOUS = Path("D:/_Personal_Apps/SaldoVault/artifacts/f16-recurring-correction-red02")


def inventory(d):
    return regression.Coordinator.inventory(SimpleNamespace(device=d))


def host(d):
    result = prior.host(d)
    result["additionalFlags"] = {key: d.shell("settings", "get", area, key).decode().strip() for area, key in [
        ("system", "screen_off_timeout"), ("global", "stay_on_while_plugged_in"),
        ("system", "accelerometer_rotation"), ("system", "user_rotation")]}
    return result


def completed_receipts(d):
    expected = {}
    for run in ["rec04-correction-red01", "rec04-correction-red02"]:
        folder = ROOT / "docs/evidence/f16-recurring" / run
        result = json.loads((folder / "result.json").read_bytes())
        assert result["expectedRedQualified"] and not result["cleanupErrors"]
        assert result["native"]["runner_completed"] and result["native"]["skipped"] == 0
        manifest = json.loads((folder / "evidence-sha256.json").read_bytes())
        for method, receipt in result["privateCleanup"].items():
            assert re.fullmatch(r"[a-z][A-Za-z0-9]+", method)
            name = method + "-cleanup.json"; data = (folder / name).read_bytes()
            assert prior.sha(data) == manifest[name] == receipt["sha256"]
            raw = json.loads(data)
            assert all(raw[key] is True for key in ["privateDatabaseRemoved", "memoryKeyCleared", "keyNeverPersisted", "actualWalletUnchanged"])
            assert raw["actualWalletBefore"] == raw["actualWalletAfter"] == prior.BASELINE
            remote = "files/qa-rec04-" + method + ".json"
            assert remote not in expected
            assert d.adb("exec-out", "run-as", journey.PACKAGE, "cat", remote) == data
            assert d.adb("exec-out", "run-as", journey.PACKAGE, "sha256sum", remote).decode().split()[0] == prior.sha(data)
            expected[remote] = {"hostOriginal": str(folder / name), "sha256": prior.sha(data), "privateCleanupVerified": True}
    assert len(expected) == 7 and inventory(d) == sorted(expected), "Unexpected key/DB/recovery inventory"
    return expected


def main():
    options = SimpleNamespace(run="merged10-install01", restore_only=False, app_apk=PREVIOUS / "app.apk", test_apk=PREVIOUS / "test.apk")
    d = journey.Device(options)
    assert prior.sha((ARTIFACT / "app-x86_64-debug.apk").read_bytes()) == APP
    assert prior.sha((ARTIFACT / "app-debug-androidTest.apk").read_bytes()) == TEST
    assert subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT).decode().strip() == "aa4a9c9b438b2f54da852838ee6300a166873f20"
    source_pins = {name: prior.sha((ROOT / name).read_bytes()) for name in [
        "app/src/main/java/com/saldovault/app/integration/Planning.kt",
        "app/src/androidTest/java/com/saldovault/app/RecurringAllocationTest.kt",
        "app/src/androidTest/java/com/saldovault/app/RecurringJourneyPhase.kt",
        "docs/evidence/f16-recurring/merged_regression_qa.py", "docs/evidence/f16-recurring/recurring_journey.py",
        "docs/evidence/f16-recurring/rec04_correction_red.py"]}
    assert source_pins["app/src/main/java/com/saldovault/app/integration/Planning.kt"] == "ef1ef00d150fedc3e50b9614db703ae9ba68fc058bb3f31e7a6ec0a853ef3ec5"
    assert source_pins["app/src/androidTest/java/com/saldovault/app/RecurringAllocationTest.kt"] == "b4bf456bdc4d05ba54951273eec1ba5c08344a00f0746896504b0b0c3afb4c78"
    shutil.copyfile(Path(__file__), d.folder / "producer.py")
    prior.save(d.folder / "source-pins.json", {**source_pins, "producer": prior.sha(Path(__file__).read_bytes()), "app": APP, "test": TEST})
    d.identity(); before = host(d); d.cold_stop()
    assert before["settings"] == {"global:airplane_mode_on": "0", "global:wifi_on": "1", "system:font_scale": "1.0"}
    prior.save(d.folder / "before.json", before)
    receipts = completed_receipts(d)
    prior.save(d.folder / "phone-cleanup-before.json", {"paths": receipts, "inventory": inventory(d), "allSevenImmutableHostOriginalsVerified": True})
    remote = "files/qa-f16-journey/" + prior.GUARD_LABEL + "/cold-restored.json"
    original_guard = d.adb("exec-out", "run-as", journey.PACKAGE, "cat", remote)
    assert json.loads(original_guard) == {"exactOriginalWallet": True, "fingerprint": prior.BASELINE, "rawSha256": prior.RAW}
    report = {"scope": "Standalone merged10 install and completed RED JSON cleanup only", "walletUnchanged": False, "deviceOfflineBeforeInstallAndNative": True}
    installed = dict(before["installedApkSha256"]); primary = None; cleanup = []
    try:
        d.shell("cmd", "connectivity", "airplane-mode", "enable")
        d.shell("svc", "wifi", "disable"); d.wait_setting("global", "wifi_on", "0"); d.wait_setting("global", "airplane_mode_on", "1")
        prior.guard(d, "wallet-before", original_guard)
        d.cold_stop()
        assert completed_receipts(d) == receipts
        d.cold_stop()
        for remote_path in receipts:
            d.identity()
            d.shell("run-as", journey.PACKAGE, "rm", remote_path)
        assert inventory(d) == []
        prior.save(d.folder / "phone-cleanup-after.json", {"removedExactPaths": list(receipts), "inventory": [], "allJourneyPreimagesRetained": True})
        for package, filename, expected in [(journey.PACKAGE, "app-x86_64-debug.apk", APP), (journey.PACKAGE + ".test", "app-debug-androidTest.apk", TEST)]:
            d.cold_stop()
            data = d.adb("install", "-r", str(ARTIFACT / filename), timeout=120)
            (d.folder / (filename + "-install.log")).write_bytes(data); assert b"Success" in data
            installed[package] = expected
            if package == journey.PACKAGE:
                options.app_apk = ARTIFACT / filename
            else:
                options.test_apk = ARTIFACT / filename
            assert d.installed_pins() == installed
        prior.guard(d, "wallet-after", original_guard)
        assert inventory(d) == []
        report.update(walletUnchanged=True, fingerprint=prior.BASELINE, rawSha256=prior.RAW, completedRedJsonRemoved=7)
    except BaseException:
        primary = traceback.format_exc(); report["primaryFailure"] = primary
    finally:
        try:
            d.restore_host(before["settings"], before["permissions"], installed)
            after = host(d); prior.save(d.folder / "after.json", after)
            assert {key: value for key, value in after.items() if key != "installedApkSha256"} == {key: value for key, value in before.items() if key != "installedApkSha256"}
            assert not d.shell("pidof", journey.PACKAGE, check=False).strip()
            dump = d.shell("dumpsys", "activity").decode().replace("\r\n", "\n")
            assert not journey.target_instrumentation(dump, d.uid)
            (d.folder / "postflight-full-activity.txt").write_text(dump, encoding="utf8")
            report.update(exactOriginalOSAndPermissionFlagsRestored=True, appStoppedBeforeNetwork=True, targetInstrumentationAbsent=True, installedApkSha256=installed)
        except BaseException:
            cleanup.append(traceback.format_exc())
        for name, digest in source_pins.items():
            if prior.sha((ROOT / name).read_bytes()) != digest:
                cleanup.append("Source changed: " + name)
        report["cleanupErrors"] = cleanup
        prior.save(d.folder / "result.json", report)
    assert not primary and not cleanup and report["walletUnchanged"], "Retained installation/cleanup failure; inspect result.json"
    print(json.dumps({"installedMerged10": True, "coldWalletGuards": 2, "completedRedReceiptsRemoved": 7, "exactOSRestored": True}), flush=True)


if __name__ == "__main__":
    main()
