"""Run the bounded REC-03 synthetic native selections and retain their exact inputs."""
import hashlib
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import sys
from recurring_journey import target_instrumentation

if sys.flags.optimize:
    raise SystemExit("Run without -O: native QA guards use assertions")

ROOT = Path(__file__).resolve().parents[3]
EVIDENCE = ROOT / "docs/evidence/f16-recurring"
PACKAGE = "com.saldovault.app"
RUNNER = PACKAGE + ".test/" + PACKAGE + ".VaultTestRunner"
FROZEN_PRODUCER = {"commit": "5e39ba749203881fe1deadc38bd0e7e16feee754", "path": "docs/evidence/f16-recurring/rec03_qa.py",
                   "blob": "c2217faff1087fe616eb706d89cb5ec9c045ea0d", "sha256": "8145e472a8318b890247de6f3b79e1ce7a1768cff6b97fb1f7237ffad205df89"}
ADB = ["C:/Users/User/AppData/Local/Android/Sdk/platform-tools/adb.exe", "-s", "emulator-18820"]
METHODS = ["aSameInstantObligationsDeductByIdentityAndDoNotBorrowOtherBalances",
           "bWarningRefreshesAfterBalancePartialPaymentAndReconciliation",
           "cPermissionGrantDeliversOnceAndResolvedWarningsDoNotRepeat",
           "dCaptureAndReconciliationAutomaticallyRefreshWarningsAfterCommit",
           "eNotifiedFutureSlotRemovedByEditIsCancelledWithResolvedAudit",
           "fHashCollidingOccurrenceKeysKeepIndependentWarnings",
           "gLegacyHashCollisionMigratesBothWarningsSilentlyWithoutRepeatingDelivery"]
SELECTION = {
    "funding": PACKAGE + ".RecurringFundingTest",
    "private": PACKAGE + ".RecurringFundingCalculationTest," + PACKAGE + ".RecurringPlanningTest",
    "ui": PACKAGE + ".RecurringFundingPresentationTest",
    "localization": PACKAGE + ".LocalizationFeedbackTest#reminderChannelAndNotificationFollowCurrentAppLanguage",
}


def adb(*args, timeout=45):
    return subprocess.run(ADB + list(args), check=True, capture_output=True, timeout=timeout).stdout


def native_file(path):
    return adb("exec-out", "run-as", PACKAGE, "cat", path)


def absent(path):
    assert adb("exec-out", "run-as", PACKAGE, "sh", "-c", "test ! -e " + path + " && echo absent").strip() == b"absent"


def export_folder(remote, destination):
    destination.mkdir(exist_ok=False)
    names = adb("exec-out", "run-as", PACKAGE, "ls", "-1", remote).decode().splitlines()
    assert names and all(re.fullmatch(r"[a-zA-Z0-9_-]+\.(png|json)", name) for name in names)
    for name in names:
        data = native_file(remote + "/" + name)
        if name.endswith(".png"):
            assert data.startswith(bytes.fromhex("89504e470d0a1a0a")) and min(struct.unpack(">II", data[16:24])) > 0
        else:
            json.loads(data)
        (destination / name).write_bytes(data)
    for name in names:
        adb("exec-out", "run-as", PACKAGE, "rm", remote + "/" + name)
    adb("exec-out", "run-as", PACKAGE, "rmdir", remote)
    return {name: hashlib.sha256((destination / name).read_bytes()).hexdigest() for name in names}


def package_uid(state):
    assert "DEBUGGABLE" in state
    identities = set(re.findall(r"^\s+(?:appId|userId)=(\d+)\s*$", state, re.M))
    assert len(identities) == 1, "Missing/ambiguous application UID"
    return int(identities.pop())


def cleanup_idle(label, uid, device):
    observation = {"uid": uid, "runner": RUNNER, "state": "unknown"}
    records = device.setdefault("cleanupInstrumentation", [])
    records.append(observation)
    try:
        assert adb("shell", "getprop", "ro.boot.qemu.avd_name").strip() == b"SaldoVault_Recurring_API36"
        assert package_uid(adb("shell", "dumpsys", "package", PACKAGE).decode()) == uid, "Application UID changed"
        raw = adb("shell", "dumpsys", "activity")
        path = EVIDENCE / f"{label}-cleanup-am-{len(records):02d}.txt"
        path.write_bytes(raw)
        observation["dump"] = path.name
        active = target_instrumentation(raw.decode().replace("\r\n", "\n"), uid)
        observation["state"] = "active" if active else "idle"
        if active:
            raise RuntimeError("Native target instrumentation remains registered; retain native preimage and offline state")
    except BaseException:
        device["cleanupDeferred"] = True
        raise


def restore_device(label, uid, device):
    errors = []
    commands = [("shell", "pm", "grant" if device["notificationGrantedBefore"] else "revoke", PACKAGE, "android.permission.POST_NOTIFICATIONS"),
                ("shell", "cmd", "connectivity", "airplane-mode", "enable" if device["airplaneBefore"] == "1" else "disable"),
                ("shell", "svc", "wifi", "enable" if device["wifiBefore"] in ("1", "2") else "disable")]
    for command in commands:
        if device.get("cleanupDeferred"):
            errors.append("Cleanup deferred; retain native preimage and offline state")
            break
        try:
            cleanup_idle(label, uid, device)
        except BaseException as error:
            errors.append(f"Idle guard: {type(error).__name__}: {error}")
            break
        try:
            adb(*command)
            device.setdefault("cleanupMutations", []).append(list(command))
        except BaseException as error:
            errors.append(f"Device restore: {type(error).__name__}: {error}")
    if not device.get("cleanupDeferred"):
        try:
            after_package = adb("shell", "dumpsys", "package", PACKAGE).decode()
            device["notificationGrantedAfter"] = re.search(r"android.permission.POST_NOTIFICATIONS:\s+granted=(true|false)", after_package)[1] == "true"
            device["airplaneAfter"] = adb("shell", "settings", "get", "global", "airplane_mode_on").decode().strip()
            device["wifiAfter"] = adb("shell", "settings", "get", "global", "wifi_on").decode().strip()
            device["settingsAfter"] = {key: adb("shell", "settings", "get", area, key).decode().strip() for area, key in
                                       [("system", "screen_off_timeout"), ("global", "stay_on_while_plugged_in")]}
            assert device["notificationGrantedAfter"] == device["notificationGrantedBefore"] and device["airplaneAfter"] == device["airplaneBefore"] and device["wifiAfter"] == device["wifiBefore"] and device["settingsAfter"] == device["settingsBefore"]
        except BaseException as error:
            errors.append(f"Device readback: {type(error).__name__}: {error}")
    device["cleanupFailures"] = errors
    device["cleanupComplete"] = not errors
    return errors



def main():
    if sys.argv[1:] == ["--self-check"]:
        from rec03_qa_selfcheck import self_check
        self_check()
        return
    os.chdir(ROOT)
    assert len(sys.argv) == 3 and sys.argv[1] in SELECTION
    mode, label = sys.argv[1:]
    assert re.fullmatch(r"[a-z0-9-]{1,24}", label)
    assert not (EVIDENCE / (label + ".log")).exists()
    assert adb("shell", "getprop", "ro.boot.qemu.avd_name").strip() == b"SaldoVault_Recurring_API36"
    package_state = adb("shell", "dumpsys", "package", PACKAGE).decode(errors="replace")
    uid = package_uid(package_state)
    granted = re.search(r"android.permission.POST_NOTIFICATIONS:\s+granted=(true|false)", package_state)[1] == "true"
    airplane = adb("shell", "settings", "get", "global", "airplane_mode_on").decode().strip()
    wifi = adb("shell", "settings", "get", "global", "wifi_on").decode().strip()
    assert airplane in ("0", "1") and wifi in ("0", "1", "2", "3")
    settings = {key: adb("shell", "settings", "get", area, key).decode().strip() for area, key in
                [("system", "screen_off_timeout"), ("global", "stay_on_while_plugged_in")]}
    paths = ["app/build/outputs/apk/debug/app-x86_64-debug.apk", "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk",
             "app/src/main/java/com/saldovault/app/Editors.kt", "app/src/main/java/com/saldovault/app/integration/Planning.kt",
             "app/src/main/java/com/saldovault/app/integration/VaultJobs.kt", "app/src/main/java/com/saldovault/app/data/VaultRepository.kt",
             "app/src/main/java/com/saldovault/app/VaultApp.kt", "app/src/androidTest/java/com/saldovault/app/RecurringFundingTest.kt",
             "app/src/androidTest/java/com/saldovault/app/LocalizationFeedbackTest.kt", "docs/evidence/f16-recurring/rec03_qa.py",
             "docs/evidence/f16-recurring/recurring_journey.py"]
    pins = {path: hashlib.sha256(Path(path).read_bytes()).hexdigest() for path in paths}
    (EVIDENCE / (label + "-sha256.json")).write_text(json.dumps(pins, indent=2) + "\n", encoding="utf8")
    device = {"serial": "emulator-18820", "avd": "SaldoVault_Recurring_API36", "notificationGrantedBefore": granted,
              "airplaneBefore": airplane, "wifiBefore": wifi, "settingsBefore": settings, "uid": uid, "runner": RUNNER, "frozenProducer": FROZEN_PRODUCER}
    primary = None
    host_errors = []
    try:
        adb("shell", "cmd", "connectivity", "airplane-mode", "enable")
        adb("install", "-r", paths[0], timeout=60)
        adb("install", "-r", paths[1], timeout=60)
        if mode == "funding":
            absent("files/qa-rec03-preimage.json")
            for name in METHODS:
                adb("exec-out", "run-as", PACKAGE, "rm", "-f", "files/qa-rec03-" + name + "-wallet.json")
            adb("shell", "pm", "revoke", PACKAGE, "android.permission.POST_NOTIFICATIONS")
        elif mode == "localization":
            adb("shell", "pm", "grant", PACKAGE, "android.permission.POST_NOTIFICATIONS")
        raw = adb("shell", "am", "instrument", "-w", "-r", "-e", "evaluationLabel", label,
                  "-e", "class", SELECTION[mode], RUNNER, timeout=300)
        (EVIDENCE / (label + ".log")).write_bytes(raw)
        print(raw.decode(errors="replace")[-1800:])
        cleanup_idle(label, uid, device)
        if mode == "funding":
            for name in METHODS:
                path = "files/qa-rec03-" + name + "-wallet.json"
                data = native_file(path)
                wallet = json.loads(data)
                assert wallet["exactWalletRestored"] and wallet["before"] == wallet["after"]
                (EVIDENCE / (label + "-" + name + "-wallet.json")).write_bytes(data)
                adb("exec-out", "run-as", PACKAGE, "rm", path)
                absent(path)
            absent("files/qa-rec03-preimage.json")
        elif mode == "ui":
            device["exported"] = export_folder("files/qa-rec03-ui/" + label, EVIDENCE / label)
            wallet = json.loads((EVIDENCE / label / "wallet.json").read_text(encoding="utf8"))
            assert wallet["exactWalletUnchanged"] and wallet["before"] == wallet["after"]
        elif mode == "localization":
            device["exported"] = export_folder("files/qa-f02/" + label + "/feedback/reminderChannelAndNotificationFollowCurrentAppLanguage", EVIDENCE / label)
            wallet = json.loads((EVIDENCE / label / "preservation.json").read_text(encoding="utf8"))
            assert wallet["fingerprintBefore"] == wallet["fingerprintAfter"]
        device["temporaryNativeArtifactsRemoved"] = True
    except BaseException as error:
        primary = error
        if isinstance(error, subprocess.TimeoutExpired):
            for suffix, partial in ((".log", error.stdout), ("-stderr.log", error.stderr)):
                try:
                    (EVIDENCE / (label + suffix)).write_bytes(partial or b"")
                except BaseException as secondary:
                    host_errors.append(f"Timeout evidence: {type(secondary).__name__}: {secondary}")
    finally:
        try:
            cleanup_errors = restore_device(label, uid, device)
        except BaseException as secondary:
            cleanup_errors = [f"Cleanup: {type(secondary).__name__}: {secondary}"]
            device["cleanupComplete"] = False
        cleanup_errors.extend(host_errors)
        device["primaryFailure"] = {"type": type(primary).__name__, "message": str(primary)} if primary else None
        device["primaryNotes"] = getattr(primary, "__notes__", [])
        device["cleanupFailures"] = cleanup_errors
        try:
            (EVIDENCE / (label + "-device.json")).write_text(json.dumps(device, indent=2) + "\n", encoding="utf8")
        except BaseException as secondary:
            cleanup_errors.append(f"Device receipt: {type(secondary).__name__}: {secondary}")
    if primary is not None:
        if cleanup_errors:
            primary.add_note("Secondary cleanup failures: " + "; ".join(cleanup_errors))
        raise primary
    if cleanup_errors:
        raise RuntimeError("Device cleanup failed: " + "; ".join(cleanup_errors))

    subprocess.run([sys.executable, "scripts/summarize_android.py", str(EVIDENCE / (label + ".log")), "--output", str(EVIDENCE / (label + ".json"))], check=True)
    assert json.loads((EVIDENCE / (label + ".json")).read_text(encoding="utf8"))["all_passed"]
    assert all(hashlib.sha256(Path(path).read_bytes()).hexdigest() == sha for path, sha in pins.items())


if __name__ == "__main__":
    main()
