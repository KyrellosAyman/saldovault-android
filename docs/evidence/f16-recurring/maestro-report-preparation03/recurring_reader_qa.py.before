"""Owned recurring reader outer scope. --self-check is host-only; execution is explicit.

Requires an already prepared private ADB server/transport and a durable setup
receipt containing the true original OS scope. Never installs, roots, starts or
stops servers, kills a pending child, or replays a financial fixture for recovery.
"""
import argparse
from decimal import Decimal
import hashlib
import json
import os
from pathlib import Path
import re
import shlex
import struct
import subprocess
import sys
import traceback
import zlib

if sys.flags.optimize:
    raise SystemExit("Run without -O: reader safety guards must remain enabled")

import recurring_journey as journey

ROOT = journey.ROOT
sys.path.insert(0, str(ROOT / "scripts"))
import run_talkback_qa as reader

IDENTITY = {"serial": "127.0.0.1:18821", "avd": "SaldoVault_Recurring_API36", "adbServerPort": 18828}
TALKBACK = "com.google.android.marvin.talkback"
BASELINE_LABEL = "os-f16-en-dark-n08"
BASELINE = "6ec307854a40d4320d594e6fb772d2dd2690054ea7f0ac548f4492400cd027d2"
RAW = "15c97c5324d2439172de792e8536de9344846c366da9f6a63d57c9b0962c6d75"
GUARD = "files/qa-f16-journey/" + BASELINE_LABEL + "/cold-restored.json"
CHECKPOINT = "files/qa-ux-f16-recurring-reader-preimage.json"
SECURE_KEYS = {"enabled_accessibility_services", "accessibility_enabled", "show_ime_with_hard_keyboard"}
CHECKS = ("paymentFieldsRead", "bankMatchRead", "separatePaymentToggled", "paymentCancelFocusReturned", "originalZoneRead",
    "advancedExpandedAndCollapsed", "selectedWeekdayRolesRead", "editCancelFocusReturned", "pauseResumePreservedLatestDocument",
    "emptyCorrectionErrorRead", "correctionCancelFocusReturned", "financialRowsUnchanged")


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def talkback_apk_path(location):
    assert re.fullmatch(r"package:(?:/data/app/[^\r\n]+/base\.apk|/product/app/talkback/talkback\.apk)", location), "Unexpected installed TalkBack APK location"
    return location.removeprefix("package:")


def intended_installed(value):
    expected = dict(value["original"]["installedApkSha256"])
    if "intendedTestArtifact" in value:
        artifact = value["intendedTestArtifact"]
        assert isinstance(artifact, dict) and set(artifact) == {"originalSha256", "installedSha256", "readerSourceSha256"}
        assert all(isinstance(digest, str) and re.fullmatch(r"[a-f0-9]{64}", digest) for digest in artifact.values())
        assert artifact["originalSha256"] == expected[journey.PACKAGE + ".test"]
        assert artifact["installedSha256"] != artifact["originalSha256"]
        expected[journey.PACKAGE + ".test"] = artifact["installedSha256"]
    return expected


def validate_setup(value):
    assert value["schema"] == "recurring-reader-setup-v1" and value["identity"] == IDENTITY, "Setup receipt ownership differs"
    original = value["original"]; settings = original["settings"]; secure = original["secure"]
    assert set(settings) == {"global:airplane_mode_on", "global:wifi_on", "system:font_scale"}
    assert all(settings[key] in ("0", "1") for key in ("global:airplane_mode_on", "global:wifi_on"))
    font = settings["system:font_scale"]
    assert isinstance(font, str) and re.fullmatch(r"\d+(?:\.\d+)?", font) and Decimal(font) > 0, "Original font must be present and positive"
    assert {"enabled_accessibility_services", "accessibility_enabled"} <= secure.keys() <= SECURE_KEYS
    assert all(value is None or isinstance(value, str) and value != "null" for value in secure.values())
    assert secure["accessibility_enabled"] in (None, "0", "1")
    assert "show_ime_with_hard_keyboard" not in secure or secure["show_ime_with_hard_keyboard"] in (None, "0", "1")
    assert isinstance(original["permissions"], list) and original["permissions"] and all(isinstance(line, str) and "granted=" in line for line in original["permissions"])
    assert set(original["installedApkSha256"]) == {journey.PACKAGE, journey.PACKAGE + ".test"}
    assert all(re.fullmatch(r"[a-f0-9]{64}", digest) for digest in original["installedApkSha256"].values())
    intended_installed(value)
    service = value["talkBack"]
    assert service["package"] == TALKBACK and re.fullmatch(re.escape(TALKBACK) + r"/[\w.$]+", service["service"])
    assert isinstance(service["versionName"], str) and service["versionName"] and re.fullmatch(r"\d+", service["versionCode"])
    assert re.fullmatch(r"[a-f0-9]{64}", service["sha256"]) and isinstance(service["cachedApk"], str) and service["cachedApk"].endswith(".apk")


def summarize(log):
    target = log.with_suffix(".summary.json")
    result = subprocess.run([sys.executable, str(ROOT / "scripts/summarize_android.py"), str(log), "--output", str(target)],
        capture_output=True, timeout=30)
    assert result.returncode == 0, "Native summarizer failed"
    summary = json.loads(target.read_bytes())
    assert summary["runner_completed"] and summary["all_passed"] and summary["completed_cases"] == summary["passed"] == 1
    assert summary["failed"] == summary["skipped"] == 0
    content = log.read_text(encoding="utf8", errors="replace")
    assert not re.search(r"(?im)^\s*(?:Suppressed:|Caused by:)|TimeoutException|TimeoutCancellationException|timed out|teardown timeout", content), "Unexpected late native failure"
    return summary


def validate_kernel(requests, actual):
    expected = []
    for item in requests:
        key = {21: "KEY_LEFT", 22: "KEY_RIGHT", 66: "KEY_ENTER"}[item["key"]]
        if item.get("control", False): expected.append(("KEY_LEFTCTRL", "DOWN"))
        expected += [("KEY_LEFTALT", "DOWN"), (key, "DOWN"), (key, "UP"), ("KEY_LEFTALT", "UP")]
        if item.get("control", False): expected.append(("KEY_LEFTCTRL", "UP"))
    assert requests and actual[:len(expected)] == expected, "Kernel key/modifier order differs from acknowledged requests"
    assert all(key in {"KEY_ENTER", "KEY_LEFT", "KEY_RIGHT", "KEY_LEFTALT", "KEY_LEFTCTRL"} and value == "UP"
               for key, value in actual[len(expected):]), "Unexpected trailing kernel key event"


def validate_png(raw):
    assert raw.startswith(b"\x89PNG\r\n\x1a\n"), "Original is not PNG"
    offset = 8; kinds = []; compressed = bytearray(); width = height = channels = None
    while offset + 12 <= len(raw):
        length, kind = struct.unpack(">I4s", raw[offset:offset + 8]); end = offset + length + 12
        assert end <= len(raw) and zlib.crc32(raw[offset + 4:end - 4]) == struct.unpack(">I", raw[end - 4:end])[0], "Corrupt PNG chunk"
        payload = raw[offset + 8:end - 4]; kinds.append(kind); offset = end
        if len(kinds) == 1:
            assert kind == b"IHDR" and length == 13
            width, height, depth, color, compression, filtering, interlace = struct.unpack(">IIBBBBB", payload)
            assert 0 < width <= 8192 and 0 < height <= 8192 and depth == 8 and color in (2, 6) and (compression, filtering, interlace) == (0, 0, 0), "Unsupported native PNG representation"
            channels = {2: 3, 6: 4}[color]
        elif kind == b"IDAT": compressed.extend(payload)
        elif kind == b"IEND":
            assert length == 0 and offset == len(raw) and compressed
            stride = width * channels + 1
            decoder = zlib.decompressobj(); pixels = decoder.decompress(compressed, height * stride + 1)
            assert len(pixels) == height * stride and decoder.eof and not decoder.unused_data and not decoder.unconsumed_tail
            assert all(pixels[row * stride] <= 4 for row in range(height)), "Invalid PNG scanline filter"
            return {"width": width, "height": height, "colorType": color, "crcAndInflatedScanlinesValid": True}
    raise AssertionError("PNG end missing")


class Coordinator:
    def __init__(self, options):
        assert re.fullmatch(r"[a-zA-Z0-9-]{1,50}", options.run)
        font = getattr(options, "font_scale", None)
        assert font in (None, "1.0", "2.0"), "Unsupported reader font scope"
        self.requested_fonts = [font] if font is not None else ["1.0", "2.0"]
        self.setup_path = options.setup_receipt.resolve(strict=True)
        assert self.setup_path.is_file() and self.setup_path.suffix == ".json"
        self.setup_bytes = self.setup_path.read_bytes(); self.setup = json.loads(self.setup_bytes)
        validate_setup(self.setup); self.original = self.setup["original"]
        journey.ADB = [str(reader.ADB), "-P", str(IDENTITY["adbServerPort"]), "-s", IDENTITY["serial"]]
        settings = argparse.Namespace(run="recurring-reader-" + options.run, restore_only=False,
            app_apk=ROOT / "app/build/outputs/apk/debug/app-x86_64-debug.apk",
            test_apk=ROOT / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk")
        self.device = journey.Device(settings); self.folder = self.device.folder
        self.pending = None; self.sequence = 0; self.probe_sequence = 0; self.pins = {}; self.results = []
        self.ready = False; self.baseline_failed = False; self.reader_started = False; self.last_child = None
        self.cleanup_errors = []; self.host_restored = False; self.completed_fonts = []

    def write(self, name, value):
        with (self.folder / name).open("wb") as stream:
            stream.write(json.dumps(value, indent=2, ensure_ascii=False).encode("utf8") + b"\n")
            stream.flush(); os.fsync(stream.fileno())

    def idle(self):
        self.device.identity()
        assert self.pending is None, "Child completion unqualified; retain checkpoint and offline state"
        assert not getattr(self.device, "phase_pending", False), "Native completion unqualified; leave offline"
        dump = self.device.shell("dumpsys", "activity").decode().replace("\r\n", "\n")
        self.device.record("reader-instrumentation-observation", dump=dump)
        assert not journey.target_instrumentation(dump, self.device.uid), "Target instrumentation remains registered; leave offline"

    def unchanged(self):
        assert all(sha(Path(path)) == digest for path, digest in self.pins.items()), "Pinned source/APK changed"
        assert self.device.installed_pins() == self.installed, "Installed APK changed"

    def checkpoint(self):
        self.device.identity(); self.probe_sequence += 1
        command = journey.ADB + ["shell", "-T", "run-as", journey.PACKAGE, "ls", "-ld", CHECKPOINT]
        result = subprocess.run(command, capture_output=True, timeout=40)
        self.write(f"checkpoint-probe-{self.probe_sequence:02d}.json", {"command": command, "exitCode": result.returncode,
            "stdoutHex": result.stdout.hex(), "stderrHex": result.stderr.hex()})
        if result.returncode == 1 and (result.stdout + result.stderr).rstrip(b"\r\n") == f"ls: {CHECKPOINT}: No such file or directory".encode(): return None
        result.check_returncode(); fields = result.stdout.split()
        assert not result.stderr and len(result.stdout.splitlines()) == 1 and len(fields) >= 8 and fields[-1] == CHECKPOINT.encode()
        assert re.fullmatch(br"-[rwxstST-]{9}", fields[0]), "Reader checkpoint is not an authenticated regular file"
        raw = self.device.adb("exec-out", "run-as", journey.PACKAGE, "cat", CHECKPOINT)
        assert 0 < len(raw) <= 2_000_000; json.loads(raw)
        (self.folder / f"checkpoint-{self.probe_sequence:02d}.json").write_bytes(raw)
        return raw

    def run_process(self, command, name, budget):
        self.idle(); self.unchanged(); self.sequence += 1; stem = f"{self.sequence:02d}-{name}"
        with (self.folder / (stem + ".stdout.log")).open("wb") as output, (self.folder / (stem + ".stderr.log")).open("wb") as error:
            process = subprocess.Popen(command, cwd=ROOT, stdout=output, stderr=error)
            self.pending = {"pid": process.pid, "command": command, "budgetSeconds": budget, "stem": stem}
            self.write(stem + "-process.json", self.pending)
            try: code = process.wait(timeout=budget)
            except subprocess.TimeoutExpired as primary:
                try:
                    self.write(stem + "-timeout.json", {**self.pending, "childNotKilled": True, "retainCheckpointAndOffline": True,
                        "stdoutBytes": (self.folder / (stem + ".stdout.log")).stat().st_size,
                        "stderrBytes": (self.folder / (stem + ".stderr.log")).stat().st_size})
                except BaseException as diagnostic: primary.add_note("Timeout receipt: " + repr(diagnostic))
                raise
            self.pending = None
        assert code == 0, f"{name} exited {code}; retain original logs"
        self.idle(); self.unchanged()
        return self.folder / (stem + ".stdout.log")

    def native(self, selection, name, arguments):
        self.idle(); self.unchanged(); self.device.cold_stop()
        command = ["am", "instrument", "-w", "-r", "-e", "class", journey.PACKAGE + "." + selection]
        for key, value in arguments.items(): command += ["-e", key, value]
        command += [journey.RUNNER]
        log = self.run_process(journey.ADB + ["shell", shlex.join(command)], name, 240)
        assert not log.with_name(log.name.replace(".stdout.log", ".stderr.log")).read_bytes().strip(), "Unexpected native transport stderr"
        summary = summarize(log)
        assert summary["cases"][0]["test"] == journey.PACKAGE + "." + selection
        self.results.append({"name": name, "selection": selection, "summary": log.with_suffix(".summary.json").name, "completedCases": 1})

    def baseline(self, name):
        assert not self.baseline_failed, "Never replay a failed full-wallet guard"
        try:
            self.native("RecurringJourneyPhase#verifyRestored", name,
                {"evaluationLabel": BASELINE_LABEL, "f16Journey": "true", "expectedFingerprint": BASELINE})
            raw = self.device.adb("exec-out", "run-as", journey.PACKAGE, "cat", GUARD)
            assert raw == self.guard_bytes, "Old phone guard bytes changed"
            assert json.loads(raw) == {"exactOriginalWallet": True, "fingerprint": BASELINE, "rawSha256": RAW}
            (self.folder / (name + "-wallet.json")).write_bytes(raw)
            assert self.device.permissions() == self.permissions and self.device.uid == self.uid, "Full permission flags/UID changed"
        except BaseException:
            self.baseline_failed = True
            raise

    def preflight(self):
        d = self.device; d.identity(); self.permissions = d.permissions(); self.uid = d.uid; self.installed = d.installed_pins()
        expected_installed = intended_installed(self.setup)
        artifact = self.setup.get("intendedTestArtifact")
        if artifact:
            assert sha(ROOT / "app/src/androidTest/java/com/saldovault/app/RecurringTalkBackPhase.kt") == artifact["readerSourceSha256"], "Intended native reader source differs"
        settings = d.settings()
        secure = {key: d.shell("settings", "get", "secure", key).decode().strip() for key in self.original["secure"]}
        talkback = self.setup["talkBack"]; cached = Path(talkback["cachedApk"])
        assert cached.is_absolute() and cached.is_file() and sha(cached) == talkback["sha256"]
        paths = [self.setup_path, cached, d.options.app_apk, d.options.test_apk, Path(__file__),
            ROOT / "scripts/run_talkback_qa.py", ROOT / "scripts/summarize_android.py", Path(journey.__file__),
            Path(__file__).with_name("recurring_reader_qa_selfcheck.py")]
        paths += [ROOT / path for path in ("build.gradle.kts", "settings.gradle.kts", "app/build.gradle.kts", "core/build.gradle.kts")]
        paths += [path for base in ("app/src/main", "app/src/androidTest", "core/src") for path in (ROOT / base).rglob("*") if path.is_file()]
        self.pins = {str(path.resolve()): sha(path) for path in sorted(set(paths))}
        package = d.shell("dumpsys", "package", TALKBACK).decode()
        location = d.shell("pm", "path", TALKBACK).decode().strip()
        installed_talkback = d.shell("sha256sum", talkback_apk_path(location)).decode().split()[0]
        hardware = d.shell("getprop", "ro.hardware"); root = d.shell("id"); input_name = d.shell("cat", "/sys/class/input/event13/device/name")
        app = d.shell("dumpsys", "package", journey.PACKAGE)
        reader.verify_device(hardware, root, input_name, app)
        accessibility = d.shell("dumpsys", "accessibility").decode()
        self.write("preflight.json", {"identity": IDENTITY, "targetUid": self.uid, "currentSettings": settings, "currentSecure": secure,
            "trueOriginalScope": self.original, "fullPermissionLines": self.permissions, "installedApkSha256": self.installed,
            "intendedInstalledApkSha256": expected_installed, "intendedTestArtifact": artifact, "requestedFontScales": self.requested_fonts,
            "sourceAndApkSha256": self.pins, "setupReceiptPath": str(self.setup_path), "talkBack": talkback,
            "installedTalkBackSha256": installed_talkback, "talkBackPackageDump": package, "accessibilityDump": accessibility,
            "hardware": hardware.decode().strip(), "rootIdentity": root.decode().strip(), "inputDevice": "/dev/input/event13", "inputName": input_name.decode().strip(),
            "nativeBaselineLabel": BASELINE_LABEL, "baselineFingerprint": BASELINE, "baselineRawSha256": RAW})
        assert settings["global:airplane_mode_on"] == "1" and settings["global:wifi_on"] == "0", "Qualified setup must already be offline"
        assert self.permissions == self.original["permissions"] and self.installed == expected_installed, "Original permissions or explicitly intended APKs differ"
        assert secure["accessibility_enabled"] == "1" and talkback["service"] in secure["enabled_accessibility_services"].split(":"), "TalkBack service is not enabled"
        assert re.findall(r"^\s+versionName=([^\r\n]+)", package, re.M) == [talkback["versionName"]]
        assert re.findall(r"^\s+versionCode=(\d+)\b", package, re.M) == [talkback["versionCode"]]
        assert installed_talkback == talkback["sha256"]
        self.guard_bytes = d.adb("exec-out", "run-as", journey.PACKAGE, "cat", GUARD)
        assert json.loads(self.guard_bytes) == {"exactOriginalWallet": True, "fingerprint": BASELINE, "rawSha256": RAW}
        (self.folder / "baseline-guard-original.json").write_bytes(self.guard_bytes)
        assert self.checkpoint() is None, "Recover existing reader checkpoint before a fresh fixture"
        self.idle(); self.unchanged(); self.ready = True

    def admit_reader(self, folder, font):
        summary = summarize(folder / "instrumentation.txt")
        assert summary["cases"][0]["test"] == journey.PACKAGE + ".RecurringTalkBackPhase#" + reader.METHODS["recurring"]
        control = json.loads((folder / "controller.json").read_bytes())
        assert control["nativePhasePending"] is False and control["nativePhaseStopRequested"] is False
        assert not control["primaryFailure"] and not control["cleanupFailures"]
        identity = json.loads((folder / "identity.json").read_bytes())
        assert all(identity[key] == value for key, value in {"serial": IDENTITY["serial"], "avd": IDENTITY["avd"],
            "serverSocket": "tcp:127.0.0.1:18828", "phase": "recurring", "inputDevice": "/dev/input/event13", "inputName": "qwerty2", "root": True, "debugApp": True}.items())
        modes = json.loads((folder / "result.json").read_bytes())
        assert len(modes) == 4 and {(row["language"], row["theme"]) for row in modes} == {(lang, theme) for lang in ("en", "ar") for theme in ("dark", "light")}
        images = set()
        for row in modes:
            assert Decimal(str(row["fontScale"])) == Decimal(font) and all(row.get(key) is True for key in CHECKS)
            reader.validate_recurring_observations(row); images.add(row["focusImage"])
        assert len(images) == 4
        focus = json.loads((folder / "focus.json").read_bytes())
        assert focus and all(row["movedFromPrevious"] is True for row in focus)
        for row in focus: reader.validate_focused_observation(row)
        wallet = json.loads((folder / "wallet.json").read_bytes())
        assert wallet["exactWalletRestored"] is True and wallet["before"] == wallet["after"] == BASELINE
        keyboard = json.loads((folder / "keyboard.json").read_bytes()); run_id = keyboard["runId"]
        assert re.fullmatch(r"[A-Za-z0-9-]{1,64}", run_id) and keyboard["device"] == "/dev/input/event13"
        for sequence, event in enumerate(keyboard["events"], 1):
            assert event["runId"] == run_id and event["sequence"] == sequence
            assert reader.request_key(event, run_id, sequence - 1) in reader.KEYS.values()
        kernel = []; kernel_text = (folder / "kernel-keys.log").read_text()
        assert "SYN_DROPPED" not in kernel_text, "Kernel trace lost synchronization"
        for line in kernel_text.splitlines():
            if not re.search(r"\bEV_KEY\b", line): continue
            event = re.search(r"\bEV_KEY\s+(KEY_\w+)\s+(DOWN|UP|REPEAT)\s*$", line)
            assert event, "Unrecognized kernel key event"
            kernel.append(event.groups())
        validate_kernel(keyboard["events"], kernel)
        preimage = json.loads((folder / "preimage.json").read_bytes())
        assert preimage["runId"] == run_id and preimage["fingerprint"] == BASELINE and preimage["entries"] == []
        geometry = {}
        for name in images:
            assert re.fullmatch(r"qa03-" + re.escape(run_id) + r"-focus-[A-Za-z0-9-]+\.png", name)
            geometry[name] = validate_png((folder / name).read_bytes())
        self.write(folder.name + "-admission.json", {"fontScale": font, "qaRunId": run_id, "completedNativeCases": 1,
            "modes": 4, "acknowledgedShortcuts": len(keyboard["events"]), "originalPngs": geometry,
            "allOriginalFilesSha256": {path.name: sha(path) for path in sorted(folder.iterdir()) if path.is_file()},
            "exactWalletRestored": True, "independentVisualReviewRequired": True, "speechAndPhysicalDeviceUnverified": True})

    def body(self):
        self.baseline("before-reader")
        for font, label in (("1.0", "normal"), ("2.0", "large")):
            if font not in self.requested_fonts: continue
            self.idle(); self.unchanged()
            self.device.shell("settings", "put", "system", "font_scale", font); self.device.wait_setting("system", "font_scale", font)
            self.last_child = self.folder / label; assert not self.last_child.exists()
            self.reader_started = True
            command = [sys.executable, str(ROOT / "scripts/run_talkback_qa.py"), "--phase", "recurring", "--serial", IDENTITY["serial"],
                "--avd", IDENTITY["avd"], "--adb-server-port", str(IDENTITY["adbServerPort"]), "--output-dir", str(self.last_child)]
            self.run_process(command, label + "-reader-host", 5400)
            self.admit_reader(self.last_child, font)
            assert self.checkpoint() is None, "Successful native reader left its recovery checkpoint"
            self.baseline("after-" + label); self.completed_fonts.append(font)

    def recover(self):
        assert self.ready and self.reader_started and not self.baseline_failed, "No authenticated recoverable reader scope"
        self.idle(); self.unchanged()
        controller = self.last_child / "controller.json"
        if controller.exists():
            control = json.loads(controller.read_bytes())
            assert control.get("nativePhaseStopRequested") is False, "Unexpected native stop request"
            self.device.record("failed-reader-controller-observed-after-fresh-idle", nativePhasePending=control.get("nativePhasePending"))
        raw = self.checkpoint(); assert raw is not None, "No durable reader checkpoint; leave offline for independent qualification"
        preimage = json.loads(raw); run_id = preimage["runId"]
        assert re.fullmatch(r"[A-Za-z0-9-]{1,64}", run_id) and preimage["fingerprint"] == BASELINE and preimage["entries"] == []
        assert preimage["ownedRule"] == "reader-recurring-rule" and set(preimage["ownedAccounts"]) == {"reader-recurring-bank", "reader-recurring-loan"}
        keyboard = json.loads((self.last_child / "keyboard.json").read_bytes())
        assert keyboard["runId"] == run_id, "Recovery runId differs from the failed reader"
        self.native("RecurringTalkBackPhase#restoreRecurringReaderFixture", "recover-reader", {"qaRunId": run_id})
        wallet = self.device.adb("exec-out", "run-as", journey.PACKAGE, "cat", f"files/qa03-{run_id}-wallet.json")
        (self.folder / "reader-recovery-wallet.json").write_bytes(wallet)
        assert json.loads(wallet) == {"before": BASELINE, "after": BASELINE, "exactWalletRestored": True, "recoveryOnly": True}
        assert self.checkpoint() is None
        self.baseline("after-reader-recovery")

    def restore_scope(self):
        assert self.ready and not self.baseline_failed, "Full-wallet/original scope unqualified; leave offline"
        self.idle(); self.unchanged(); self.baseline("final-restoration-guard")
        assert self.device.permissions() == self.permissions, "Permission flags changed; do not rewrite them"
        for key, value in self.original["secure"].items():
            self.idle(); self.unchanged()
            if value is None: self.device.shell("settings", "delete", "secure", key)
            else: self.device.shell("settings", "put", "secure", key, value)
            self.device.wait_setting("secure", key, "null" if value is None else value)
        self.idle(); self.unchanged(); font = self.original["settings"]["system:font_scale"]
        self.device.shell("settings", "put", "system", "font_scale", font); self.device.wait_setting("system", "font_scale", font)
        self.device.record("reader-settings-restored-before-stop", secure=self.original["secure"], font=font,
            existingHelperBehavior="Fresh supported-AM cold stop, original network, then redundant same-value font write and complete readback")
        self.idle(); self.unchanged()
        self.device.restore_host(self.original["settings"], self.permissions, self.installed)
        for key, value in self.original["secure"].items():
            assert self.device.shell("settings", "get", "secure", key).decode().strip() == ("null" if value is None else value)
        self.host_restored = True

    def execute(self):
        primary = None
        try: self.preflight(); self.body()
        except BaseException as error:
            primary = error
            try: (self.folder / "primary-failure.txt").write_text(traceback.format_exc(), encoding="utf8")
            except BaseException as diagnostic: primary.add_note("Primary diagnostic write: " + repr(diagnostic))
        try:
            if primary is not None: self.recover()
            self.restore_scope()
        except BaseException as cleanup:
            self.cleanup_errors.append(repr(cleanup))
            if primary is None: primary = cleanup
            else: primary.add_note("Restoration withheld or failed: " + repr(cleanup))
        try:
            self.write("controller.json", {"passed": primary is None, "primaryFailure": repr(primary) if primary else None,
                "primaryNotes": getattr(primary, "__notes__", []), "cleanupFailures": self.cleanup_errors, "hostSettingsRestored": self.host_restored,
                "pendingProcess": self.pending, "pendingNativeStopRequested": False, "completedFontScales": self.completed_fonts, "requestedFontScales": self.requested_fonts,
                "baselineGuardFailed": self.baseline_failed, "results": self.results, "releaseAuthorized": False})
        except BaseException as diagnostic:
            if primary is None: primary = diagnostic
            else: primary.add_note("Controller write: " + repr(diagnostic))
        if primary is not None: raise primary


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-check", action="store_true"); parser.add_argument("--execute", action="store_true")
    parser.add_argument("--run"); parser.add_argument("--setup-receipt", type=Path)
    parser.add_argument("--font-scale", choices=("1.0", "2.0"), help="Qualify only this font; omission retains both fonts")
    options = parser.parse_args()
    if options.self_check:
        import recurring_reader_qa_selfcheck
        recurring_reader_qa_selfcheck.run(); return
    if not options.execute or not options.run or not options.setup_receipt:
        parser.error("Explicit --execute --run LABEL --setup-receipt ORIGINAL_SCOPE.json is required; setup must already be qualified")
    Coordinator(options).execute()


if __name__ == "__main__": main()
