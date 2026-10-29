#!/usr/bin/env python3
"""Owned API36 component matrix; preserves exact display/font settings and completed runner logs."""
import hashlib
import json
import pathlib
import re
import subprocess
import sys

if sys.flags.optimize:
    raise SystemExit("Run without Python optimization")
root = pathlib.Path(__file__).resolve().parents[1]
evidence = root / "docs/evidence/f16-recurring"
adb = "C:/Users/User/AppData/Local/Android/Sdk/platform-tools/adb.exe"
serial = "emulator-18820"
label = sys.argv[1]
if not re.fullmatch(r"[a-z0-9-]{1,20}", label):
    raise SystemExit("Invalid run label")
receipt = evidence / f"ux-f16-{label}-controller.json"
if receipt.exists():
    raise SystemExit("Refuse overwriting evidence")

def command(*args):
    return subprocess.check_output([adb, "-s", serial, *args], text=True, encoding="utf-8", timeout=30).strip()

def owned_readonly_instrumentation(dump):
    header = "ACTIVITY MANAGER RUNNING PROCESSES (dumpsys activity processes)\n"
    assert dump.count(header) == 1, "Unrecognized activity dump"
    processes = dump.split(header, 1)[1]
    markers = list(re.finditer(r"^  OOM levels:\n", processes, re.M))
    assert len(markers) == 1 and re.search(r"\n  Process OOM control \(\d+ total,", processes), "Incomplete process dump"
    section = processes[:markers[0].start()]
    if not section.strip():
        return False
    assert section.startswith("  Active instrumentation:\n")
    runner = "com.saldovault.app.test/com.saldovault.app.VaultTestRunner"
    assert len(re.findall(r"^    Instrumentation #\d+: ", section, re.M)) == 1
    assert re.findall(r"^    Instrumentation #\d+: ActiveInstrumentation\{[a-f0-9]+ \{([^{}]+)\} \d+ procs\}$", section, re.M) == [runner]
    assert re.findall(r"^      mClass=ComponentInfo\{([^{}]+)\} mFinished=(true|false)$", section, re.M) == [(runner, "false")]
    assert re.findall(r"^      mTargetProcesses=\[([^\]]*)\]$", section, re.M) == ["com.saldovault.app"]
    assert re.findall(r"^      mTargetInfo=ApplicationInfo\{[a-f0-9]+ ([\w.]+)\}$", section, re.M) == ["com.saldovault.app"]
    assert re.search(r"^      mArguments=[^\n]+\n?\s*\Z", section, re.M), "Truncated instrumentation entry"
    return True

def instrument(tests, run_label, font, log, timeout):
    with log.open("xb") as stream:
        try:
            return subprocess.run([adb, "-s", serial, "shell", "am", "instrument", "-w", "-r", "-e", "class", tests, "-e", "evaluationLabel", run_label, "-e", "expectedFont", font, "com.saldovault.app.test/com.saldovault.app.VaultTestRunner"], stdout=stream, stderr=subprocess.STDOUT, timeout=timeout).returncode
        except subprocess.TimeoutExpired as error:
            # This class uses only in-memory fixtures; retain raw diagnostics before stopping its owned target.
            result["timedOut"] = {"label": run_label, "budgetSeconds": timeout, "rawLog": str(log)}
            result["primaryFailure"] = repr(error)
            receipt.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
            assert command("shell", "getprop", "ro.boot.qemu.avd_name") == "SaldoVault_Recurring_API36"
            active = command("shell", "dumpsys", "activity")
            log.with_suffix(".timeout-instrumentation.txt").write_text(active, encoding="utf-8")
            owned_active = owned_readonly_instrumentation(active)
            for suffix, args in [("screen.png", ["exec-out", "screencap", "-p"]), ("windows.txt", ["shell", "dumpsys", "window"]), ("activities.txt", ["shell", "dumpsys", "activity", "activities"])]:
                try:
                    data = subprocess.check_output([adb, "-s", serial, *args], timeout=20)
                    log.with_suffix(".timeout-" + suffix).write_bytes(data)
                except (subprocess.SubprocessError, OSError) as error:
                    log.with_suffix(".timeout-" + suffix + ".error.txt").write_text(str(error), encoding="utf-8")
            if owned_active:
                command("shell", "am", "force-stop", "com.saldovault.app")
            assert not owned_readonly_instrumentation(command("shell", "dumpsys", "activity"))
            result["timeoutTargetReleased"] = True
            raise

def snapshot():
    package = command("shell", "dumpsys", "package", "com.saldovault.app")
    permissions = re.findall(r"android\.permission\.(?:RECORD_AUDIO|READ_SMS|RECEIVE_SMS|POST_NOTIFICATIONS): granted=(?:true|false), flags=\[[^\]]*\]", package)
    assert len(permissions) == 4
    return {"avd": command("shell", "getprop", "ro.boot.qemu.avd_name"),
            "boot": command("shell", "getprop", "sys.boot_completed"),
            "size": command("shell", "wm", "size"), "density": command("shell", "wm", "density"),
            "font": command("shell", "settings", "get", "system", "font_scale"),
            "reader": command("shell", "settings", "get", "secure", "enabled_accessibility_services"),
            "readerEnabled": command("shell", "settings", "get", "secure", "accessibility_enabled"),
            "keyboard": command("shell", "settings", "get", "secure", "show_ime_with_hard_keyboard"),
            "wifi": command("shell", "settings", "get", "global", "wifi_on"),
            "mobileData": command("shell", "settings", "get", "global", "mobile_data"), "permissions": permissions}

before = snapshot()
assert before["avd"] == "SaldoVault_Recurring_API36" and before["boot"] == "1"
assert "Override" not in before["size"] and "Override" not in before["density"], "Review existing display override first"
assert before["density"] == "Physical density: 200" and before["wifi"] == before["mobileData"] == "0"
result = {"scope": "In-memory native components, semantic actions, no valid financial Save; actual OS and TalkBack qualification remain separate", "head": subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=root, text=True).strip(), "before": before, "runs": []}
result["sourceHashes"] = {name: hashlib.sha256((root / name).read_bytes()).hexdigest() for name in ["app/src/main/java/com/saldovault/app/Editors.kt", "app/src/main/java/com/saldovault/app/Ui.kt", "app/src/main/java/com/saldovault/app/DesignSystem.kt", "app/src/main/java/com/saldovault/app/GoogleAuthorizationError.kt", "app/src/main/java/com/saldovault/app/integration/Planning.kt", "app/src/main/java/com/saldovault/app/data/VaultRepository.kt", "app/src/androidTest/java/com/saldovault/app/RecurringPresentationTest.kt", "app/src/androidTest/java/com/saldovault/app/EntryEditorSurveyPhase.kt", "app/src/androidTest/java/com/saldovault/app/NativeScreenshots.kt", "app/src/test/java/com/saldovault/app/RecurringPreviewTest.kt", "app/src/test/java/com/saldovault/app/SetupAndAuthorizationTest.kt", "scripts/ux_f16_presentation_qa.py"]}
result["installedApks"] = {}
for package in ["com.saldovault.app", "com.saldovault.app.test"]:
    paths = command("shell", "pm", "path", package).splitlines()
    assert len(paths) == 1 and paths[0].startswith("package:")
    path = paths[0][len("package:"):]
    assert re.fullmatch(r"[A-Za-z0-9_./=+~-]+", path)
    digest = command("shell", "sha256sum", path).split()[0]
    assert re.fullmatch(r"[a-f0-9]{64}", digest)
    result["installedApks"][package] = {"path": path, "sha256": digest}
for package, name in [("com.saldovault.app", "app/build/outputs/apk/debug/app-x86_64-debug.apk"), ("com.saldovault.app.test", "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk")]:
    assert hashlib.sha256((root / name).read_bytes()).hexdigest() == result["installedApks"][package]["sha256"]
receipt.write_text(json.dumps(result, indent=2) + "\n")
cls = "com.saldovault.app.RecurringPresentationTest"
forms = ",".join(cls + "#" + method for method in ["captureCurrentBillsEmptyNewPaymentAndInvalidStates", "allPresetsAndAdvancedLimitsPreviewWithoutPosting", "editLoadsSavedZoneLimitsAndLegacyAutomationOff", "paymentInvalidInputsRemainInlineClearAndNeverPost", "aggregateOverflowShowsRecoverableNativeError", "oldHistoryRemainsReachableAndBlankCorrectionStaysInline"])
matrix = [("normal", "1.0", None, cls), ("large", "2.0", None, cls),
          ("medium", "1.4", None, forms), ("compact", "1.0", "400x1000", forms),
          ("compact-large", "2.0", "400x1000", forms),
          ("landscape", "1.0", "1000x480", forms), ("landscape-large", "2.0", "1000x480", forms)]
if len(sys.argv) > 2:
    selected = sys.argv[2].split(",")
    assert len(selected) == len(set(selected)) and set(selected) <= {row[0] for row in matrix}
    matrix = [row for row in matrix if row[0] in selected]
    assert matrix
result["selectedModes"] = [row[0] for row in matrix]
try:
    for mode, font, size, tests in matrix:
        assert snapshot()["avd"] == before["avd"]
        command("shell", "wm", "size", size or "reset")
        command("shell", "settings", "put", "system", "font_scale", font)
        run_label = f"{label}-{mode}"
        log = evidence / f"ux-f16-{run_label}-native.log"
        assert not log.exists()
        status = instrument(tests, run_label, font, log, 900 if tests == cls else 600)
        summary_path = log.with_suffix(".json")
        subprocess.run([sys.executable, str(root / "scripts/summarize_android.py"), str(log), "--output", str(summary_path)], check=True, timeout=30)
        summary = json.loads(summary_path.read_text(encoding="utf-8"))
        result["runs"].append({"mode": mode, "font": font, "display": size, "adbExit": status, "summary": summary})
        receipt.write_text(json.dumps(result, indent=2) + "\n")
        if not summary["all_passed"] or summary["expected"] != (13 if tests == cls else 6):
            raise RuntimeError(f"Native matrix stopped at {mode}; original log retained")
except BaseException as error:
    result.setdefault("primaryFailure", repr(error))
    if result["primaryFailure"] != repr(error):
        result["timeoutCleanupFailure"] = repr(error)
    receipt.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    raise
finally:
    command("shell", "wm", "size", "reset")
    if before["font"] == "null":
        command("shell", "settings", "delete", "system", "font_scale")
    else:
        command("shell", "settings", "put", "system", "font_scale", before["font"])
    if result.get("timeoutTargetReleased"):
        recovery_log = evidence / f"ux-f16-{label}-recovery-wallet-native.log"
        status = instrument(cls + "#commonEditorDisclosesAdvancedFieldsAndPreviewsDates", label + "-recovery", before["font"], recovery_log, 120)
        recovery_summary = recovery_log.with_suffix(".json")
        subprocess.run([sys.executable, str(root / "scripts/summarize_android.py"), str(recovery_log), "--output", str(recovery_summary)], check=True, timeout=30)
        result["timeoutWalletRecovery"] = json.loads(recovery_summary.read_text(encoding="utf-8"))
        receipt.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
        assert status == 0 and result["timeoutWalletRecovery"]["all_passed"]
    result["after"] = snapshot()
    result["installedApksUnchanged"] = all(command("shell", "sha256sum", item["path"]).split()[0] == item["sha256"] for item in result["installedApks"].values())
    result["sourceUnchanged"] = all(hashlib.sha256((root / name).read_bytes()).hexdigest() == digest for name, digest in result["sourceHashes"].items())
    result["deviceRestored"] = result["after"] == before
    result["allPassed"] = len(result["runs"]) == len(matrix) and all(r["summary"]["all_passed"] for r in result["runs"])
    receipt.write_text(json.dumps(result, indent=2) + "\n")
    assert result["deviceRestored"], "Device settings restoration mismatch"
    assert result["sourceUnchanged"], "Source changed during qualification"
    assert result["installedApksUnchanged"], "Installed APK changed during qualification"
