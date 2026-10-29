"""Qualify only FX-02 native integration on the dedicated recurring AVD."""
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
import time

if sys.flags.optimize:
    raise SystemExit("Run without -O: native acceptance guards use assertions")

ROOT = Path(__file__).resolve().parents[3]
EVIDENCE = ROOT / "docs/evidence/f16-recurring"
ADB = ["C:/Users/User/AppData/Local/Android/Sdk/platform-tools/adb.exe", "-s", "emulator-18820"]
PACKAGE = "com.saldovault.app"
RUNNER = PACKAGE + ".test/com.saldovault.app.VaultTestRunner"
WALLET = "6ec307854a40d4320d594e6fb772d2dd2690054ea7f0ac548f4492400cd027d2"
TEST = "app/src/androidTest/java/com/saldovault/app/RecurringFxPrerequisiteTest.kt"
EXPECTED = {PACKAGE + ".RecurringFxPrerequisiteTest#actualFxFundingMortgageCorrectionAndImmutableQuoteSurviveEncryptedReopen",
            PACKAGE + ".PersistenceTest#transfersRepaymentsAndFeesStayBalancedWithoutDuplicateCashflow"}


def adb(*args, timeout=60):
    return subprocess.run(ADB + list(args), check=True, capture_output=True, timeout=timeout).stdout


def settings():
    return {area + ":" + key: adb("shell", "settings", "get", area, key).decode().strip()
            for area, key in [("global", "airplane_mode_on"), ("global", "wifi_on"),
                              ("system", "font_scale"), ("system", "screen_off_timeout"),
                              ("global", "stay_on_while_plugged_in")]}


def permissions():
    return [line.strip() for line in adb("shell", "dumpsys", "package", PACKAGE).decode().splitlines() if "granted=" in line]


def wait_wifi(expected):
    deadline = time.monotonic() + 20
    while adb("shell", "settings", "get", "global", "wifi_on").decode().strip() != expected:
        assert time.monotonic() < deadline, "Wi-Fi did not settle"
        time.sleep(0.1)


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def fixture_files():
    names = adb("exec-out", "run-as", PACKAGE, "ls", "databases").decode().split()
    return sorted(name for name in names if name.startswith(("fx02-", "test-vault-")))


assert len(sys.argv) == 2 and re.fullmatch(r"fx02-[a-z0-9-]{1,24}", sys.argv[1])
label = sys.argv[1]
assert not any(EVIDENCE.glob(label + "*")), "Refuse overwriting prior evidence"
assert adb("shell", "getprop", "sys.boot_completed").strip() == b"1"
assert adb("shell", "getprop", "ro.boot.qemu.avd_name").strip() == b"SaldoVault_Recurring_API36"
assert adb("emu", "avd", "name").decode().splitlines()[0].strip() == "SaldoVault_Recurring_API36"
assert "instrumentation:" + RUNNER in adb("shell", "pm", "list", "instrumentation").decode()
assert "Active instrumentation" not in adb("shell", "dumpsys", "activity").decode()
assert fixture_files() == [], "Recover a preceding owned fixture before retry"
assert adb("exec-out", "run-as", PACKAGE, "sh", "-c", "test ! -e files/qa-fx02-cleanup.json && echo absent").strip() == b"absent"
apks = ["app/build/outputs/apk/debug/app-x86_64-debug.apk",
        "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"]
paths = apks + [TEST, "app/src/androidTest/java/com/saldovault/app/PersistenceTest.kt",
                "docs/evidence/f16-recurring/fx02_qa.py", "scripts/summarize_android.py",
                "build.gradle.kts", "settings.gradle.kts", "app/build.gradle.kts", "core/build.gradle.kts"]
paths += sorted(str(path.relative_to(ROOT)).replace("\\", "/") for folder in ["app/src/main", "core/src"]
                for path in (ROOT / folder).rglob("*.kt"))
pins = {path: digest(ROOT / path) for path in sorted(set(paths))}
(EVIDENCE / (label + "-sha256.json")).write_text(json.dumps(pins, indent=2) + "\n", encoding="utf8")
before = settings()
assert before["global:wifi_on"] in ("0", "1"), "Require stable preimage"
permission_before = permissions()
cleanup = []
installed = {}
result = None
try:
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable")
    adb("shell", "svc", "wifi", "disable")
    wait_wifi("0")
    for path in apks:
        assert b"Success" in adb("install", "-r", str(ROOT / path), timeout=120)
    selection = ",".join(sorted(EXPECTED))
    log = EVIDENCE / (label + ".log")
    with log.open("wb") as stream:
        process = subprocess.run(ADB + ["shell", "am", "instrument", "-w", "-r", "-e", "class", selection, RUNNER],
                                 stdout=stream, stderr=subprocess.STDOUT, timeout=480)
    subprocess.run([sys.executable, str(ROOT / "scripts/summarize_android.py"), str(log),
                    "--output", str(EVIDENCE / (label + ".json"))], check=True)
    result = json.loads((EVIDENCE / (label + ".json")).read_bytes())
    assert process.returncode == 0
    data = adb("exec-out", "run-as", PACKAGE, "cat", "files/qa-fx02-cleanup.json")
    receipt = json.loads(data)
    cleanup.append(receipt)
    (EVIDENCE / (label + "-cleanup.json")).write_bytes(data)
    assert all(receipt[field] for field in ["privateDatabaseRemoved", "memoryKeyCleared", "keyNeverPersisted", "actualWalletUnchanged"])
    assert receipt["actualWalletBefore"] == receipt["actualWalletAfter"] == WALLET
    assert re.fullmatch(r"fx02-[a-f0-9-]{36}\.db", receipt["privateDatabase"])
    for suffix in ["", "-wal", "-shm", "-journal"]:
        assert adb("exec-out", "run-as", PACKAGE, "sh", "-c",
                   "test ! -e databases/" + receipt["privateDatabase"] + suffix + " && echo absent").strip() == b"absent"
    adb("exec-out", "run-as", PACKAGE, "rm", "files/qa-fx02-cleanup.json")
    assert adb("exec-out", "run-as", PACKAGE, "sh", "-c", "test ! -e files/qa-fx02-cleanup.json && echo absent").strip() == b"absent"
    assert result["runner_completed"] and result["all_passed"] and result["skipped"] == 0
    assert result["completed_cases"] == 2 and {case["test"] for case in result["cases"]} == EXPECTED
finally:
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable" if before["global:airplane_mode_on"] == "1" else "disable")
    adb("shell", "svc", "wifi", "enable" if before["global:wifi_on"] == "1" else "disable")
    wait_wifi(before["global:wifi_on"])
    after = settings()
    permission_after = permissions()
    for package, path in zip([PACKAGE, PACKAGE + ".test"], apks):
        locations = adb("shell", "pm", "path", package).decode().splitlines()
        assert len(locations) == 1 and locations[0].startswith("package:")
        installed[package] = adb("shell", "sha256sum", locations[0].removeprefix("package:")).decode().split()[0]
        assert installed[package] == pins[path]
    unchanged = all(digest(ROOT / path) == sha for path, sha in pins.items())
    inactive = "Active instrumentation" not in adb("shell", "dumpsys", "activity").decode()
    remaining_fixtures = fixture_files()
    (EVIDENCE / (label + "-device.json")).write_text(json.dumps({"serial": "emulator-18820",
        "avd": "SaldoVault_Recurring_API36", "runner": RUNNER, "settingsBefore": before, "settingsAfter": after,
        "permissionsBefore": permission_before, "permissionsAfter": permission_after,
        "settingsRestored": before == after, "permissionsRestored": permission_before == permission_after,
        "hostNetworkTemporarilyForcedOffline": True, "permissionsMutated": False,
        "sourceAndApkUnchangedDuringRun": unchanged, "installedApkHashes": installed,
        "privateCleanup": cleanup, "noRunningOwnedInstrumentation": inactive,
        "privateFixtureFilesAfter": remaining_fixtures,
        "nativeSummaryProduced": result is not None}, indent=2) + "\n", encoding="utf8")
    assert before == after and permission_before == permission_after and unchanged and inactive and remaining_fixtures == []
