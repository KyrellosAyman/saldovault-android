"""Pin the REC-05 private encrypted native suite and its cleanup to the owned AVD."""
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys

if sys.flags.optimize:
    raise SystemExit("Run without -O: native acceptance guards use assertions")

ROOT = Path(__file__).resolve().parents[3]
EVIDENCE = ROOT / "docs/evidence/f16-recurring"
ADB = ["C:/Users/User/AppData/Local/Android/Sdk/platform-tools/adb.exe", "-s", "emulator-18820"]
PACKAGE = "com.saldovault.app"
TEST = "app/src/androidTest/java/com/saldovault/app/RecurringPreparationTest.kt"
METHODS = re.findall(r"@Test fun (\w+)\(", (ROOT / TEST).read_text(encoding="utf8"))


def adb(*args, timeout=60):
    return subprocess.run(ADB + list(args), check=True, capture_output=True, timeout=timeout).stdout


assert len(sys.argv) == 2
label = sys.argv[1]
assert re.fullmatch(r"rec05-[a-z0-9-]{1,24}", label)
assert not (EVIDENCE / (label + ".log")).exists()
assert adb("shell", "getprop", "ro.boot.qemu.avd_name").strip() == b"SaldoVault_Recurring_API36"
runner = "com.saldovault.app.test/com.saldovault.app.VaultTestRunner"
assert ("instrumentation:" + runner) in adb("shell", "pm", "list", "instrumentation").decode()
paths = ["app/build/outputs/apk/debug/app-x86_64-debug.apk",
         "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk",
         "app/src/main/java/com/saldovault/app/integration/Planning.kt",
         "app/src/main/java/com/saldovault/app/Editors.kt",
         "app/src/main/java/com/saldovault/app/integration/CaptureService.kt",
         TEST, "docs/evidence/f16-recurring/rec05_qa.py"]
pins = {path: hashlib.sha256((ROOT / path).read_bytes()).hexdigest() for path in paths}
(EVIDENCE / (label + "-sha256.json")).write_text(json.dumps(pins, indent=2) + "\n", encoding="utf8")
settings = {key: adb("shell", "settings", "get", area, key).decode().strip() for area, key in
            [("global", "airplane_mode_on"), ("global", "wifi_on"), ("system", "font_scale") ]}
permissions = adb("shell", "dumpsys", "package", PACKAGE).decode()
permission_lines = [line.strip() for line in permissions.splitlines() if "granted=" in line]
def run():
    adb("install", "-r", str(ROOT / paths[0]), timeout=120)
    adb("install", "-r", str(ROOT / paths[1]), timeout=120)
    for method in METHODS:
        assert adb("exec-out", "run-as", PACKAGE, "sh", "-c",
                   "test ! -e files/qa-rec05-" + method + ".json && echo absent").strip() == b"absent"
    raw = adb("shell", "am", "instrument", "-w", "-r", "-e", "class",
              PACKAGE + ".RecurringPreparationTest", runner, timeout=480)
    (EVIDENCE / (label + ".log")).write_bytes(raw)
    print(raw.decode(errors="replace")[-2200:])
    cleanup = []
    for method in METHODS:
        remote = "files/qa-rec05-" + method + ".json"
        data = adb("exec-out", "run-as", PACKAGE, "cat", remote)
        receipt = json.loads(data)
        assert all(receipt[field] for field in ["privateDatabaseRemoved", "memoryKeyCleared", "keyNeverPersisted", "actualWalletUnchanged"])
        assert receipt["actualWalletBefore"] == receipt["actualWalletAfter"] == "6ec307854a40d4320d594e6fb772d2dd2690054ea7f0ac548f4492400cd027d2"
        assert re.fullmatch(r"rec05-[a-f0-9-]{36}\.db", receipt["privateDatabase"])
        for suffix in ["", "-wal", "-shm", "-journal"]:
            assert adb("exec-out", "run-as", PACKAGE, "sh", "-c",
                       "test ! -e databases/" + receipt["privateDatabase"] + suffix + " && echo absent").strip() == b"absent"
        (EVIDENCE / (label + "-" + method + "-cleanup.json")).write_bytes(data)
        adb("exec-out", "run-as", PACKAGE, "rm", remote)
        cleanup.append(receipt)
    subprocess.run([sys.executable, str(ROOT / "scripts/summarize_android.py"), str(EVIDENCE / (label + ".log")),
                    "--output", str(EVIDENCE / (label + ".json"))], check=True)
    result = json.loads((EVIDENCE / (label + ".json")).read_bytes())
    assert result["runner_completed"] and result["completed_cases"] == len(METHODS) and result["skipped"] == 0
    assert all(hashlib.sha256((ROOT / path).read_bytes()).hexdigest() == sha for path, sha in pins.items())
    installed = {}
    for package, path in [(PACKAGE, paths[0]), (PACKAGE + ".test", paths[1])]:
        location = adb("shell", "pm", "path", package).decode().strip().removeprefix("package:")
        digest = adb("shell", "sha256sum", location).decode().split()[0]
        assert digest == pins[path]
        installed[package] = digest
    return result, cleanup, installed


try:
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable")
    result, cleanup, installed = run()
finally:
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable" if settings["airplane_mode_on"] == "1" else "disable")
    adb("shell", "svc", "wifi", "enable" if settings["wifi_on"] in ("1", "2") else "disable")

after = {key: adb("shell", "settings", "get", area, key).decode().strip() for area, key in
         [("global", "airplane_mode_on"), ("global", "wifi_on"), ("system", "font_scale") ]}
assert settings == after
after_permissions = [line.strip() for line in adb("shell", "dumpsys", "package", PACKAGE).decode().splitlines() if "granted=" in line]
assert permission_lines == after_permissions
(EVIDENCE / (label + "-device.json")).write_text(json.dumps({"serial": "emulator-18820",
    "avd": "SaldoVault_Recurring_API36", "runner": runner, "privateCleanup": cleanup,
    "sourceAndApkUnchangedDuringRun": True, "installedApkHashes": installed,
    "settingsBefore": settings, "settingsAfter": after, "permissionLinesBefore": permission_lines,
    "permissionLinesAfter": after_permissions, "hostNetworkTemporarilyForcedOffline": True,
    "settingsAndPermissionsRestored": True, "permissionsMutated": False}, indent=2) + "\n", encoding="utf8")
sys.exit(0 if result["all_passed"] else 1)
