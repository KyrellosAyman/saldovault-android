"""Qualify the native create opt-in control without saving or changing application data."""
import hashlib
import json
from pathlib import Path
import re
import struct
import subprocess
import sys
import time

if sys.flags.optimize:
    raise SystemExit("Run without -O: native UI guards use assertions")

ROOT = Path(__file__).resolve().parents[3]
EVIDENCE = ROOT / "docs/evidence/f16-recurring"
ADB = ["C:/Users/User/AppData/Local/Android/Sdk/platform-tools/adb.exe", "-s", "emulator-18820"]
PACKAGE = "com.saldovault.app"


def adb(*args, timeout=60):
    return subprocess.run(ADB + list(args), check=True, capture_output=True, timeout=timeout).stdout


def settings():
    return {key: adb("shell", "settings", "get", area, key).decode().strip() for area, key in
            [("global", "airplane_mode_on"), ("global", "wifi_on"), ("system", "font_scale")]}


def permission_lines():
    return [line.strip() for line in adb("shell", "dumpsys", "package", PACKAGE).decode().splitlines() if "granted=" in line]


def wait_wifi(expected):
    deadline = time.monotonic() + 20
    while adb("shell", "settings", "get", "global", "wifi_on").decode().strip() != expected:
        assert time.monotonic() < deadline
        time.sleep(0.1)


assert len(sys.argv) == 2 and re.fullmatch(r"rec05-[a-z0-9-]{1,24}", sys.argv[1])
label = sys.argv[1]
assert adb("shell", "getprop", "ro.boot.qemu.avd_name").strip() == b"SaldoVault_Recurring_API36"
assert not (EVIDENCE / (label + ".log")).exists()
runner = PACKAGE + ".test/" + PACKAGE + ".VaultTestRunner"
assert "instrumentation:" + runner in adb("shell", "pm", "list", "instrumentation").decode()
paths = ["app/build/outputs/apk/debug/app-x86_64-debug.apk",
         "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk",
         "app/src/main/java/com/saldovault/app/Editors.kt",
         "app/src/androidTest/java/com/saldovault/app/RecurringOptInPresentationTest.kt",
         "docs/evidence/f16-recurring/rec05_ui.py"]
pins = {path: hashlib.sha256((ROOT / path).read_bytes()).hexdigest() for path in paths}
(EVIDENCE / (label + "-sha256.json")).write_text(json.dumps(pins, indent=2) + "\n", encoding="utf8")
before = settings()
assert before["wifi_on"] in ("0", "1")
permissions_before = permission_lines()
try:
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable")
    adb("shell", "svc", "wifi", "disable");wait_wifi("0")
    adb("install", "-r", str(ROOT / paths[0]), timeout=120)
    adb("install", "-r", str(ROOT / paths[1]), timeout=120)
    remote = "files/qa-rec05-ui/" + label
    assert adb("exec-out", "run-as", PACKAGE, "sh", "-c", "test ! -e " + remote + " && echo absent").strip() == b"absent"
    raw = adb("shell", "am", "instrument", "-w", "-r", "-e", "evaluationLabel", label,
              "-e", "class", PACKAGE + ".RecurringOptInPresentationTest", runner, timeout=240)
    (EVIDENCE / (label + ".log")).write_bytes(raw)
    subprocess.run([sys.executable, str(ROOT / "scripts/summarize_android.py"), str(EVIDENCE / (label + ".log")),
                    "--output", str(EVIDENCE / (label + ".json"))], check=True)
    destination = EVIDENCE / label;destination.mkdir(exist_ok=False)
    names = adb("exec-out", "run-as", PACKAGE, "ls", "-1", remote).decode().splitlines()
    assert names and all(re.fullmatch(r"[a-z-]+\.(png|json)", name) for name in names)
    exported = {}
    for name in names:
        data = adb("exec-out", "run-as", PACKAGE, "cat", remote + "/" + name)
        if name.endswith(".png"):
            assert data.startswith(bytes.fromhex("89504e470d0a1a0a")) and min(struct.unpack(">II", data[16:24])) > 0
        else:
            json.loads(data)
        (destination / name).write_bytes(data);exported[name] = hashlib.sha256(data).hexdigest()
    wallet = json.loads((destination / "wallet.json").read_bytes())
    assert wallet["exactWalletUnchanged"] and wallet["before"] == wallet["after"] == "6ec307854a40d4320d594e6fb772d2dd2690054ea7f0ac548f4492400cd027d2"
    for name in names:
        adb("exec-out", "run-as", PACKAGE, "rm", remote + "/" + name)
    adb("exec-out", "run-as", PACKAGE, "rmdir", remote)
finally:
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable" if before["airplane_mode_on"] == "1" else "disable")
    adb("shell", "svc", "wifi", "enable" if before["wifi_on"] == "1" else "disable");wait_wifi(before["wifi_on"])
    after = settings();permissions_after = permission_lines()
    (EVIDENCE / (label + "-device.json")).write_text(json.dumps({"serial": "emulator-18820", "avd": "SaldoVault_Recurring_API36",
        "settingsBefore": before, "settingsAfter": after, "permissionLinesBefore": permissions_before,
        "permissionLinesAfter": permissions_after, "settingsRestored": before == after,
        "permissionsRestored": permissions_before == permissions_after}, indent=2) + "\n", encoding="utf8")
    assert before == after and permissions_before == permissions_after
summary = json.loads((EVIDENCE / (label + ".json")).read_bytes())
assert summary["all_passed"] and summary["completed_cases"] == 1 and summary["skipped"] == 0
assert all(hashlib.sha256((ROOT / path).read_bytes()).hexdigest() == digest for path, digest in pins.items())
(EVIDENCE / (label + "-exported.json")).write_text(json.dumps(exported, indent=2) + "\n", encoding="utf8")
