"""Serialize existing native recurring regressions inside an exact restored offline scope."""
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import re
import time

if sys.flags.optimize:
    raise SystemExit("Run without -O: regression guards use assertions")

ROOT = Path(__file__).resolve().parents[3]
EVIDENCE = ROOT / "docs/evidence/f16-recurring"
ADB = ["C:/Users/User/AppData/Local/Android/Sdk/platform-tools/adb.exe", "-s", "emulator-18820"]
PACKAGE = "com.saldovault.app"


def adb(*args, timeout=60):
    return subprocess.run(ADB + list(args), check=True, capture_output=True, timeout=timeout).stdout


def settings():
    return {area + ":" + key: adb("shell", "settings", "get", area, key).decode().strip() for area, key in
            [("global", "airplane_mode_on"), ("global", "wifi_on"), ("system", "font_scale"),
             ("system", "screen_off_timeout"), ("global", "stay_on_while_plugged_in")]}


def permissions():
    return [line.strip() for line in adb("shell", "dumpsys", "package", PACKAGE).decode().splitlines() if "granted=" in line]


def wait_wifi(expected):
    deadline = time.monotonic() + 20
    while adb("shell", "settings", "get", "global", "wifi_on").decode().strip() != expected:
        assert time.monotonic() < deadline, "Wi-Fi did not settle before nested controller scope"
        time.sleep(0.1)


assert len(sys.argv) == 2 and re.fullmatch(r"[a-z0-9]{1,8}", sys.argv[1])
run_label = sys.argv[1]
assert adb("shell", "getprop", "ro.boot.qemu.avd_name").strip() == b"SaldoVault_Recurring_API36"
destination = EVIDENCE / ("rec05-regression-" + run_label + "-postflight.json")
assert not destination.exists()
prior_settings = settings()
assert prior_settings["global:wifi_on"] in ("0", "1"), "Require stable Wi-Fi before capture"
prior_permissions = permissions()
apk_paths = ["app/build/outputs/apk/debug/app-x86_64-debug.apk",
             "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"]
pins = {path: hashlib.sha256((ROOT / path).read_bytes()).hexdigest() for path in apk_paths}
selections = [("rec04_qa.py", "allocation", "rec04-rec05-alloc-" + run_label),
              ("rec04_qa.py", "regression", "rec04-rec05-reg-" + run_label),
              ("rec03_qa.py", "private", "rec05-private-" + run_label),
              ("rec03_qa.py", "funding", "rec05-worker-" + run_label),
              ("rec03_qa.py", "ui", "rec05-funding-ui-" + run_label)]
results = []
try:
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable")
    adb("shell", "svc", "wifi", "disable")
    wait_wifi("0")
    for script, mode, label in selections:
        process = subprocess.run([sys.executable, str(EVIDENCE / script), mode, label], cwd=ROOT)
        summary_path = EVIDENCE / (label + ".json")
        if process.returncode != 0 or not summary_path.exists():
            results.append({"label": label, "script": script, "mode": mode,
                            "exitCode": process.returncode, "nativeSummaryProduced": summary_path.exists()})
            raise SystemExit("Child controller failed; preserve its primary diagnostics: " + label)
        summary = json.loads(summary_path.read_bytes())
        results.append({"label": label, "script": script, "mode": mode, "exitCode": process.returncode,
                        **{field: summary[field] for field in ["runner_completed", "completed_cases", "passed", "failed", "skipped", "all_passed"]}})
        assert process.returncode == 0 and summary["all_passed"] and summary["skipped"] == 0
finally:
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable" if prior_settings["global:airplane_mode_on"] == "1" else "disable")
    adb("shell", "svc", "wifi", "enable" if prior_settings["global:wifi_on"] in ("1", "2") else "disable")
    wait_wifi(prior_settings["global:wifi_on"])
    after_settings = settings()
    after_permissions = permissions()
    installed = {}
    for package, path in [(PACKAGE, apk_paths[0]), (PACKAGE + ".test", apk_paths[1])]:
        location = adb("shell", "pm", "path", package).decode().strip().removeprefix("package:")
        digest = adb("shell", "sha256sum", location).decode().split()[0]
        assert digest == pins[path]
        installed[package] = digest
    assert all(hashlib.sha256((ROOT / path).read_bytes()).hexdigest() == digest for path, digest in pins.items())
    destination.write_text(json.dumps({"serial": "emulator-18820", "avd": "SaldoVault_Recurring_API36",
        "settingsBefore": prior_settings, "settingsAfter": after_settings,
        "permissionsBefore": prior_permissions, "permissionsAfter": after_permissions,
        "settingsRestored": prior_settings == after_settings, "permissionsRestored": prior_permissions == after_permissions,
        "installedApkHashes": installed, "apkFilesUnchanged": True, "selections": results}, indent=2) + "\n", encoding="utf8")
    assert prior_settings == after_settings and prior_permissions == after_permissions
