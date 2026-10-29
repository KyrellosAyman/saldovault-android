"""Final merged recurring regression coordinator. --self-check never accesses a device.

Execution requires the exclusive emulator-18820 baton and the already restored n08
preimage. This producer never resets a wallet, retries a command, kills a child,
restores permissions, or removes recovery artifacts.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shlex
import subprocess
import sys
import time
import traceback

if sys.flags.optimize:
    raise SystemExit("Run without -O: final regression guards must remain enabled")

import recurring_journey as journey

ROOT = journey.ROOT
EVIDENCE = ROOT / "docs/evidence/f16-recurring"
BASELINE_LABEL = "os-f16-en-dark-n08"
BASELINE = "6ec307854a40d4320d594e6fb772d2dd2690054ea7f0ac548f4492400cd027d2"
RAW = "15c97c5324d2439172de792e8536de9344846c366da9f6a63d57c9b0962c6d75"
PRODUCERS = ["rec05_qa.py", "rec05_regression.py", "rec04_qa.py", "rec03_qa.py", "fx02_qa.py", "recurring_journey.py", "merged_regression_qa.py"]
REBOOT_FILES = {"databases/qa-rec02-reboot.db", "files/qa-rec02-reboot.key", "files/qa-rec02-reboot.json"}
BOOT_ID = r"[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"
CHILDREN = [
    ("rec05_qa.py", [], "rec05-final-", 12, 1200),
    ("rec04_qa.py", ["allocation"], "rec04-final-a-", 18, 1200),
    ("rec04_qa.py", ["regression"], "rec04-final-r-", 24, 1200),
    ("rec03_qa.py", ["private"], "rec05-private-", 11, 900),
    ("rec03_qa.py", ["funding"], "rec05-worker-", 7, 1200),
    ("rec03_qa.py", ["ui"], "rec05-funding-ui-", 1, 900),
    ("fx02_qa.py", [], "fx02-final-", 2, 1200),
]


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def validate_summary(result, count):
    assert result["runner_completed"] and result["all_passed"]
    assert result["completed_cases"] == result["passed"] == count
    assert result["failed"] == result["skipped"] == 0


def validate_log(content):
    assert not re.search(r"(?im)^\s*(?:Suppressed:|Caused by:)|TimeoutException|TimeoutCancellationException|timed out|teardown timeout", content), "Unexpected late native failure"


def validate_boot(old, new):
    assert re.fullmatch(BOOT_ID, old) and re.fullmatch(BOOT_ID, new) and new != old, "Actual reboot identity did not change"


class Coordinator:
    def __init__(self, run):
        self.run = run
        options = argparse.Namespace(run="merged-regression-" + run, restore_only=False,
            app_apk=ROOT / "app/build/outputs/apk/debug/app-x86_64-debug.apk",
            test_apk=ROOT / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk")
        self.device = journey.Device(options)
        self.folder = self.device.folder
        self.pending = None
        self.sequence = 0
        self.cleanup_errors = []
        self.results = []
        self.host_restored = False
        self.before = self.permissions = self.installed = self.inventory_before = None
        self.pins = {}
        self.guard_bytes = None
        self.offline = False
        self.baseline_failed = False

    def write(self, name, value):
        (self.folder / name).write_text(json.dumps(value, indent=2) + "\n", encoding="utf8")

    def idle(self):
        self.device.identity()
        assert self.pending is None, "A timed-out child/native command remains unqualified; leave it offline"
        dump = self.device.shell("dumpsys", "activity").decode().replace("\r\n", "\n")
        self.device.record("coordinator-instrumentation-observation", dump=dump)
        assert not journey.target_instrumentation(dump, self.device.uid), "Target instrumentation remains active"

    def unchanged(self):
        assert all(sha(ROOT / path) == digest for path, digest in self.pins.items()), "Pinned source/APK changed"
        assert self.device.installed_pins() == self.installed, "Installed APK changed"

    def inventory(self):
        self.device.identity()
        names = self.device.adb("exec-out", "run-as", journey.PACKAGE, "ls", "-1", "databases").decode().splitlines()
        # Runtime Room/WorkManager sidecars have normal lifecycles; private fixture names do not.
        private = ["databases/" + name for name in names if not re.fullmatch(r"(?:saldovault\.db|androidx\.work\.workdb)(?:-wal|-shm|-journal)?", name)]
        files = self.device.adb("exec-out", "run-as", journey.PACKAGE, "find", "files", "-type", "f").decode().splitlines()
        recovery = [name for name in files if name.endswith(".key") or re.fullmatch(r"files/qa-rec0[2345]-.*", name)
                    or name == "files/qa-fx02-cleanup.json" or name == "files/qa-ux-f16-recurring-reader-preimage.json"]
        assert all(re.fullmatch(r"[A-Za-z0-9_./:-]+", name) for name in private + recovery)
        return sorted(private + recovery)

    def run_process(self, command, name, budget):
        self.idle()
        self.unchanged()
        self.sequence += 1
        stem = f"{self.sequence:02d}-{name}"
        with (self.folder / (stem + ".stdout.log")).open("wb") as output, (self.folder / (stem + ".stderr.log")).open("wb") as error:
            process = subprocess.Popen(command, cwd=ROOT, stdout=output, stderr=error)
            self.pending = {"pid": process.pid, "command": command, "budgetSeconds": budget, "stem": stem}
            self.write(stem + "-process.json", self.pending)
            try:
                code = process.wait(timeout=budget)
            except subprocess.TimeoutExpired as primary:
                try:
                    self.write(stem + "-timeout.json", {**self.pending, "childNotKilled": True,
                        "stdoutBytes": (self.folder / (stem + ".stdout.log")).stat().st_size,
                        "stderrBytes": (self.folder / (stem + ".stderr.log")).stat().st_size})
                except BaseException as diagnostic:
                    primary.add_note("Timeout diagnostic write failed: " + repr(diagnostic))
                raise
            self.pending = None
        assert code == 0, f"{name} exited {code}; retain its original diagnostics"
        self.idle()
        self.unchanged()
        return self.folder / (stem + ".stdout.log")

    def native(self, method, name, baseline=False):
        self.idle()
        self.unchanged()
        self.device.cold_stop()
        selection = journey.PACKAGE + (".RecurringJourneyPhase#verifyRestored" if baseline else ".RecurringRebootPhase#" + method)
        command = ["am", "instrument", "-w", "-r", "-e", "class", selection]
        if baseline:
            command += ["-e", "evaluationLabel", BASELINE_LABEL, "-e", "f16Journey", "true", "-e", "expectedFingerprint", BASELINE]
        command += [journey.RUNNER]
        log = self.run_process(journey.ADB + ["shell", shlex.join(command)], name, 180)
        summary = log.with_suffix(".json")
        subprocess.run([sys.executable, str(ROOT / "scripts/summarize_android.py"), str(log), "--output", str(summary)], check=True, timeout=30)
        result = json.loads(summary.read_bytes())
        validate_summary(result, 1)
        validate_log(log.read_text(encoding="utf8", errors="replace"))
        self.results.append({"name": name, "selection": selection, "summary": summary.name, "completedCases": 1})

    def baseline(self, name):
        assert not self.baseline_failed, "Never replay a failed baseline guard"
        try:
            self.native("verifyRestored", name, baseline=True)
            remote = "files/qa-f16-journey/" + BASELINE_LABEL + "/cold-restored.json"
            data = self.device.adb("exec-out", "run-as", journey.PACKAGE, "cat", remote)
            assert data == self.guard_bytes, "Existing native guard JSON changed bytes"
            receipt = json.loads(data)
            assert receipt == {"exactOriginalWallet": True, "fingerprint": BASELINE, "rawSha256": RAW}
            (self.folder / (name + "-wallet.json")).write_bytes(data)
            assert self.inventory() == self.inventory_before, "Private fixture/checkpoint inventory differs"
            assert self.device.permissions() == self.permissions, "Original permission flags differ"
            self.device.record("exact-baseline-qualified", nativeLabel=BASELINE_LABEL, fingerprint=BASELINE, rawSha256=RAW)
        except BaseException:
            self.baseline_failed = True
            raise

    def child(self, script, arguments, prefix, count, budget):
        label = prefix + self.run
        assert not any(EVIDENCE.glob(label + "*")), "Refuse overwriting child evidence"
        self.baseline("before-" + label)
        self.run_process([sys.executable, str(EVIDENCE / script), *arguments, label], label, budget)
        result = json.loads((EVIDENCE / (label + ".json")).read_bytes())
        validate_summary(result, count)
        validate_log((EVIDENCE / (label + ".log")).read_text(encoding="utf8", errors="replace"))
        self.results.append({"name": script, "label": label, "completedCases": count, "summary": label + ".json"})
        self.baseline("after-" + label)

    def await_new_boot(self, old):
        assert re.fullmatch(BOOT_ID, old), "Malformed original boot identity"
        deadline = time.monotonic() + 180
        while True:
            # Read-only boot polling is not a retry of a mutation or native phase.
            ready = self.device.shell("getprop", "sys.boot_completed", check=False).strip()
            if ready == b"1":
                self.device.identity()
                new = self.device.shell("cat", "/proc/sys/kernel/random/boot_id").decode().strip()
                assert re.fullmatch(BOOT_ID, new), "Malformed observed boot identity"
                if new != old:
                    validate_boot(old, new)
                    assert time.monotonic() < deadline, "Owned reboot did not complete before its deadline"
                    return new
            assert time.monotonic() < deadline, "Owned reboot did not complete"
            time.sleep(1)

    def reboot(self):
        self.baseline("before-reboot-pair")
        assert not REBOOT_FILES.intersection(self.inventory())
        old = self.device.shell("cat", "/proc/sys/kernel/random/boot_id").decode().strip()
        assert re.fullmatch(BOOT_ID, old)
        self.native("prepare", "reboot-prepare")
        inventory = set(self.inventory())
        assert REBOOT_FILES <= inventory and inventory - set(self.inventory_before) <= REBOOT_FILES | {
            "databases/qa-rec02-reboot.db" + suffix for suffix in ("-wal", "-shm", "-journal")}
        self.idle()
        self.device.cold_stop()
        self.device.identity()
        self.device.adb("reboot", timeout=30)
        new = self.await_new_boot(old)
        self.write("reboot-identity.json", {"beforeBootId": old, "afterBootId": new, "nativeFilesRetainedAcrossBoot": sorted(REBOOT_FILES)})
        self.native("verifyAfterReboot", "reboot-verify")
        self.baseline("after-reboot-pair")

    def preflight(self):
        d = self.device
        d.identity()
        self.permissions = d.permissions()
        self.installed = d.installed_pins()
        self.before = d.settings()
        assert self.before["global:wifi_on"] in ("0", "1")
        self.extra_settings = {key: d.shell("settings", "get", area, key).decode().strip() for area, key in
            [("system", "screen_off_timeout"), ("global", "stay_on_while_plugged_in")]}
        paths = [d.options.app_apk, d.options.test_apk, ROOT / "scripts/summarize_android.py"]
        paths += [EVIDENCE / name for name in PRODUCERS]
        paths += [ROOT / name for name in ("build.gradle.kts", "settings.gradle.kts", "app/build.gradle.kts", "core/build.gradle.kts")]
        paths += [path for root in ("app/src/main", "app/src/androidTest", "core/src") for path in (ROOT / root).rglob("*.kt")]
        self.pins = {path.relative_to(ROOT).as_posix(): sha(path) for path in sorted(set(paths))}
        commit = subprocess.run(["git", "rev-parse", "HEAD"], cwd=ROOT, check=True, capture_output=True, timeout=10).stdout.decode().strip()
        blobs = {name: subprocess.run(["git", "rev-parse", commit + ":docs/evidence/f16-recurring/" + name], cwd=ROOT,
            check=True, capture_output=True, timeout=10).stdout.decode().strip() for name in PRODUCERS if name != "merged_regression_qa.py"}
        assert all(re.fullmatch(r"[a-f0-9]{40}", blob) for blob in blobs.values())
        self.guard_bytes = d.adb("exec-out", "run-as", journey.PACKAGE, "cat", "files/qa-f16-journey/" + BASELINE_LABEL + "/cold-restored.json")
        assert json.loads(self.guard_bytes) == {"exactOriginalWallet": True, "fingerprint": BASELINE, "rawSha256": RAW}
        self.inventory_before = self.inventory()
        assert not self.inventory_before, "Recover original private fixtures/keys before final regression"
        self.write("preflight.json", {"nativeBaselineLabel": BASELINE_LABEL, "baselineFingerprint": BASELINE, "baselineRawSha256": RAW,
            "settings": self.before, "extraSettings": self.extra_settings, "permissions": self.permissions,
            "installedApkSha256": self.installed, "sourceAndApkSha256": self.pins, "producerReferenceCommit": commit, "historicalProducerGitBlobs": blobs,
            "privateInventory": self.inventory_before, "guardJsonSha256": hashlib.sha256(self.guard_bytes).hexdigest()})

    def execute(self):
        primary = None
        try:
            self.preflight()
            d = self.device
            self.idle()
            d.shell("cmd", "connectivity", "airplane-mode", "enable")
            d.shell("svc", "wifi", "disable")
            d.wait_setting("global", "airplane_mode_on", "1")
            d.wait_setting("global", "wifi_on", "0")
            self.offline = True
            for child in CHILDREN:
                self.child(*child)
            self.reboot()
        except BaseException as error:
            primary = error
            try:
                (self.folder / "primary-failure.txt").write_text(traceback.format_exc(), encoding="utf8")
            except BaseException as diagnostic:
                primary.add_note("Primary diagnostic write failed: " + repr(diagnostic))
        finally:
            # A failed/unknown child is never stopped to make its teardown look complete.
            try:
                assert self.offline and not self.baseline_failed, "Offline scope/baseline restoration was not qualified"
                assert self.before is not None and self.guard_bytes is not None and self.inventory_before is not None
                self.idle()
                self.unchanged()
                self.baseline("final-restoration-guard")
                assert {key: self.device.shell("settings", "get", area, key).decode().strip() for area, key in
                    [("system", "screen_off_timeout"), ("global", "stay_on_while_plugged_in")]} == self.extra_settings
                self.device.restore_host(self.before, self.permissions, self.installed)
                self.host_restored = True
            except BaseException as cleanup:
                self.cleanup_errors.append(repr(cleanup))
                if primary is None:
                    primary = cleanup
                else:
                    primary.add_note("Restoration withheld or failed: " + repr(cleanup))
            try:
                self.write("controller.json", {"passed": primary is None, "primaryFailure": repr(primary) if primary else None,
                    "primaryNotes": getattr(primary, "__notes__", []), "cleanupFailures": self.cleanup_errors,
                    "hostSettingsRestored": self.host_restored, "pendingProcess": self.pending,
                    "offlineScopeEntered": self.offline, "baselineGuardFailed": self.baseline_failed,
                    "results": self.results, "expectedSelectedCases": 77, "releaseAuthorized": False})
            except BaseException as diagnostic:
                if primary is None:
                    primary = diagnostic
                else:
                    primary.add_note("Controller write failed: " + repr(diagnostic))
        if primary is not None:
            raise primary


def self_check():
    from tempfile import TemporaryDirectory
    from unittest.mock import Mock, patch
    from types import SimpleNamespace
    import copy
    good = {"runner_completed": True, "all_passed": True, "completed_cases": 12, "passed": 12, "failed": 0, "skipped": 0}
    validate_summary(good, 12)
    validate_log("INSTRUMENTATION_CODE: -1\nOK (12 tests)\n")
    for late in ("Suppressed: cleanup failed", "Caused by: cleanup failed", "TimeoutException", "timed out", "teardown timeout"):
        try:
            validate_log("OK (12 tests)\n" + late)
        except AssertionError:
            pass
        else:
            raise AssertionError("Late native failure accepted")
    for field, value in (("completed_cases", 11), ("passed", 11), ("skipped", 1), ("failed", 1), ("all_passed", False)):
        bad = copy.deepcopy(good);bad[field] = value
        try:
            validate_summary(bad, 12)
        except AssertionError:
            pass
        else:
            raise AssertionError("Invalid native summary accepted")
    assert len(CHILDREN) == 7 and sum(row[3] for row in CHILDREN) == 75
    old = "12345678-1234-1234-1234-123456789abc"
    validate_boot(old, "22345678-1234-1234-1234-123456789abc")
    for new in (old, "", "unknown", "------------------------------------"):
        try:
            validate_boot(old, new)
        except AssertionError:
            pass
        else:
            raise AssertionError("Unproven reboot accepted")
    with TemporaryDirectory() as folder:
        new = "22345678-1234-1234-1234-123456789abc"
        cat = ("cat", "/proc/sys/kernel/random/boot_id")
        ready = ("getprop", "sys.boot_completed")
        cases = [
            ("transition", [(cat, old), (ready, "1"), (cat, old), (ready, "0"), (ready, "1"), (cat, new)], [0, 1, 2, 3]),
            ("deadline", [(cat, old), (ready, "1"), (cat, old), (ready, "1"), (cat, old)], [0, 1, 181]),
            ("malformed", [(cat, old), (ready, "1"), (cat, "------------------------------------")], [0]),
        ]
        for name, observations, times in cases:
            c = object.__new__(Coordinator);c.folder = Path(folder);c.inventory_before = []
            entries = iter(observations);events = []
            def shell(*args, **kwargs):
                expected, value = next(entries)
                assert args == expected
                events.append(("read", args, value))
                return value.encode()
            c.device = SimpleNamespace(shell=shell, identity=lambda: events.append("identity"), cold_stop=Mock(), adb=Mock())
            c.baseline = lambda label: events.append(label)
            c.native = lambda method, label: events.append(method)
            inventories = iter([[], sorted(REBOOT_FILES)])
            c.inventory = lambda: next(inventories)
            c.idle = lambda: events.append("idle")
            with patch.object(time, "monotonic", side_effect=times), patch.object(time, "sleep") as sleep:
                try:
                    c.reboot()
                except AssertionError:
                    assert name != "transition" and "verifyAfterReboot" not in events and "after-reboot-pair" not in events
                else:
                    assert name == "transition" and events.index("verifyAfterReboot") > events.index(("read", cat, new))
                    assert "after-reboot-pair" in events and sleep.call_count == 2
            assert next(entries, None) is None
            c.device.adb.assert_called_once_with("reboot", timeout=30)
            c.device.cold_stop.assert_called_once()
            assert events.count("prepare") == 1
    with TemporaryDirectory() as folder:
        c = object.__new__(Coordinator);c.folder = Path(folder);c.pending = None;c.sequence = 0
        c.idle = lambda: None;c.unchanged = lambda: None
        class Process:
            pid = 123
            def wait(self, timeout):
                assert timeout == 17
                raise subprocess.TimeoutExpired("owned child", timeout)
        with patch.object(subprocess, "Popen", return_value=Process()):
            try:
                c.run_process(["mock-child"], "timeout", 17)
            except subprocess.TimeoutExpired:
                assert c.pending["pid"] == 123 and (c.folder / "01-timeout-timeout.json").exists()
            else:
                raise AssertionError("Child timeout accepted")
        c.pending = None
        write = c.write
        def failed_timeout_receipt(name, value):
            if name.endswith("-timeout.json"):
                raise OSError("secondary timeout receipt failure")
            write(name, value)
        c.write = failed_timeout_receipt
        with patch.object(subprocess, "Popen", return_value=Process()):
            try:
                c.run_process(["mock-child"], "timeout-io", 17)
            except subprocess.TimeoutExpired as error:
                assert c.pending["pid"] == 123 and any("secondary timeout receipt failure" in note for note in error.__notes__)
            else:
                raise AssertionError("Timeout primary replaced by diagnostic I/O")
        c.write = write
        c.pending = None
        with patch.object(subprocess, "Popen", return_value=SimpleNamespace(pid=124, wait=lambda timeout: 1)):
            try:
                c.run_process(["mock-child"], "failed", 17)
            except AssertionError as error:
                assert "exited 1" in str(error) and c.pending is None
            else:
                raise AssertionError("Failed child accepted")

    header = "ACTIVITY MANAGER RUNNING PROCESSES (dumpsys activity processes)\n"
    tail = "  OOM levels:\n\n  Process OOM control (61 total, non-act at 4, non-svc at 4):\n"
    active = (header + "  Active instrumentation:\n"
        "    Instrumentation #0: ActiveInstrumentation{36dc29 {com.saldovault.app.test/com.saldovault.app.VaultTestRunner} 1 procs}\n"
        "      mClass=ComponentInfo{com.saldovault.app.test/com.saldovault.app.VaultTestRunner} mFinished=false\n"
        "      mRunningProcesses:\n        #0: ProcessRecord{def8b9b 5394:com.saldovault.app/u0a216}\n"
        "      mTargetProcesses=[com.saldovault.app]\n      mTargetInfo=ApplicationInfo{f266bae com.saldovault.app}\n"
        "        packageName=com.saldovault.app\n        uid=10216 flags=0x20c83e46\n      mArguments=Bundle[mParcelledData.dataSize=1292]\n\n" + tail)
    with TemporaryDirectory() as folder:
        def fixture(name):
            destination = Path(folder) / name;destination.mkdir()
            calls = []
            d = SimpleNamespace(folder=destination, uid=10216, identity=lambda: None, record=lambda *a, **k: None,
                shell=lambda *a, **k: calls.append(a) or b"1", wait_setting=lambda *a: None,
                restore_host=Mock(), cold_stop=Mock())
            with patch.object(journey, "Device", return_value=d):
                c = Coordinator("mock")
            def preflight():
                c.before = {"global:airplane_mode_on": "0", "global:wifi_on": "1", "system:font_scale": "1.0"}
                c.guard_bytes = b"original";c.inventory_before = [];c.permissions = [];c.installed = {};c.extra_settings = {"screen_off_timeout": "1", "stay_on_while_plugged_in": "1"}
            c.preflight = preflight
            return c, d, calls

        for name, dump in (("active", active), ("unknown", "Unknown command: instrumentation")):
            c, d, calls = fixture(name)
            d.shell = lambda *a, **k: dump.encode()
            try:
                c.execute()
            except AssertionError:
                assert not c.offline and not c.host_restored
                d.cold_stop.assert_not_called();d.restore_host.assert_not_called()
                assert not calls
            else:
                raise AssertionError("Active/unknown instrumentation accepted")

        c, d, calls = fixture("primary")
        primary = RuntimeError("primary child failure")
        c.idle = lambda: None;c.unchanged = lambda: None
        def failed_child(*args):
            raise primary
        def failed_baseline(*args):
            raise OSError("secondary cleanup failure")
        c.child = failed_child;c.baseline = failed_baseline
        try:
            c.execute()
        except RuntimeError as error:
            assert error is primary and any("secondary cleanup failure" in note for note in error.__notes__)
            receipt = json.loads((c.folder / "controller.json").read_bytes())
            assert receipt["primaryFailure"] == repr(primary) and receipt["cleanupFailures"] and not receipt["hostSettingsRestored"]
            d.restore_host.assert_not_called()
        else:
            raise AssertionError("Primary failure was lost")

        c, d, calls = fixture("recovery")
        c.idle = lambda: None;c.unchanged = lambda: None;c.child = failed_child
        order = []
        c.baseline = lambda name: order.append(name)
        d.restore_host = lambda *args: order.append("stop-before-network-restoration")
        try:
            c.execute()
        except RuntimeError as error:
            assert error is primary and c.host_restored and order == ["final-restoration-guard", "stop-before-network-restoration"]
        else:
            raise AssertionError("Failed child became a pass after restoration")

        c, d, calls = fixture("no-replay")
        c.native = Mock(side_effect=RuntimeError("baseline guard failure"))
        for _ in range(2):
            try:
                c.baseline("mock")
            except (RuntimeError, AssertionError):
                pass
            else:
                raise AssertionError("Failed baseline replay accepted")
        c.native.assert_called_once()

        c, d, calls = fixture("pins")
        source = Path(folder) / "source.kt";source.write_text("before", encoding="utf8")
        c.pins = {source.name: sha(source)};c.installed = {"app": "original"}
        d.installed_pins = lambda: {"app": "original"}
        with patch.object(sys.modules[__name__], "ROOT", Path(folder)):
            c.unchanged()
            source.write_text("mutated", encoding="utf8")
            try:
                c.unchanged()
            except AssertionError:
                pass
            else:
                raise AssertionError("Source mutation accepted")
            c.pins = {source.name: sha(source)};d.installed_pins = lambda: {"app": "mutated"}
            try:
                c.unchanged()
            except AssertionError:
                pass
            else:
                raise AssertionError("Installed APK mutation accepted")
    journey.self_check()
    print("Final coordinator count, reboot, timeout, primary, idle, recovery and mutation controls pass; no device access")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-check", action="store_true")
    parser.add_argument("--execute", action="store_true")
    parser.add_argument("--run")
    args = parser.parse_args()
    if args.self_check:
        self_check()
        return
    assert args.execute and re.fullmatch(r"[a-z0-9]{1,8}", args.run or ""), "Require exclusive device baton and a fresh short run label"
    Coordinator(args.run).execute()


if __name__ == "__main__":
    main()
