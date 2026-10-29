"""Host-only controls. Every transport/process launch is replaced; no emulator required."""
import copy
import json
from pathlib import Path
import subprocess
import struct
from tempfile import TemporaryDirectory
from types import SimpleNamespace
import unittest
from unittest.mock import Mock, patch
import zlib

import recurring_reader_qa as qa


def receipt():
    return {"schema": "recurring-reader-setup-v1", "identity": qa.IDENTITY,
        "original": {"settings": {"global:airplane_mode_on": "0", "global:wifi_on": "1", "system:font_scale": "1.0"},
            "secure": {"enabled_accessibility_services": None, "accessibility_enabled": "0", "show_ime_with_hard_keyboard": None},
            "permissions": ["android.permission.READ_SMS: granted=false, flags=[ USER_SET ]"],
            "installedApkSha256": {qa.journey.PACKAGE: "a" * 64, qa.journey.PACKAGE + ".test": "b" * 64}},
        "talkBack": {"package": qa.TALKBACK, "service": qa.TALKBACK + "/.TalkBackService", "versionName": "test-version",
            "versionCode": "123", "cachedApk": "C:/qualified/talkback.apk", "sha256": "c" * 64}}


def coordinator(folder):
    c = object.__new__(qa.Coordinator)
    c.folder = Path(folder); c.pending = None; c.sequence = 0; c.pins = {}; c.results = []
    c.ready = True; c.baseline_failed = False; c.reader_started = True; c.last_child = c.folder / "normal"
    c.last_child.mkdir(); c.original = receipt()["original"]; c.installed = c.original["installedApkSha256"]
    c.permissions = c.original["permissions"]; c.cleanup_errors = []; c.host_restored = False; c.completed_fonts = []; c.requested_fonts = ["1.0", "2.0"]
    c.device = SimpleNamespace(uid=12345, identity=Mock(), shell=Mock(), record=Mock(), cold_stop=Mock(),
        wait_setting=Mock(), permissions=Mock(return_value=c.permissions), installed_pins=Mock(return_value=c.installed),
        restore_host=Mock())
    return c


class ReaderSafety(unittest.TestCase):
    def test_requested_font_default_and_selected_execute_only_actual_body_scope(self):
        self.assertEqual(Path(qa.__file__).resolve(), Path(__file__).with_name("recurring_reader_qa.py").resolve())
        for choice, expected in ((None, ["1.0", "2.0"]), ("1.0", ["1.0"]), ("2.0", ["2.0"])):
            with self.subTest(choice=choice), TemporaryDirectory() as folder:
                original = receipt(); source = Path(folder) / "setup.json"; source.write_text(json.dumps(original), encoding="utf8")
                device = Mock(); device.folder = Path(folder) / "owned-output"
                with patch.object(qa.journey, "Device", return_value=device):
                    c = qa.Coordinator(SimpleNamespace(run="font-scope", setup_receipt=source, font_scale=choice))
                self.assertEqual(c.requested_fonts, expected); self.assertEqual(c.original, original["original"])
                c.baseline = Mock(); c.idle = Mock(); c.unchanged = Mock(); c.run_process = Mock(); c.admit_reader = Mock(); c.checkpoint = Mock(return_value=None)
                c.body()
                self.assertEqual(c.completed_fonts, expected); self.assertEqual(c.requested_fonts, expected)
                self.assertEqual([call.args[-1] for call in device.shell.call_args_list], expected)
                self.assertEqual([call.args[1] for call in c.admit_reader.call_args_list], expected)
                self.assertEqual(c.run_process.call_count, len(expected))
                self.assertEqual([call.args[1] for call in c.run_process.call_args_list], [("normal" if font == "1.0" else "large") + "-reader-host" for font in expected])
                self.assertEqual([call.args[0] for call in c.baseline.call_args_list], ["before-reader", *["after-" + ("normal" if font == "1.0" else "large") for font in expected]])

    def test_unsupported_requested_font_refuses_before_device_or_setup_read(self):
        with patch.object(qa.journey, "Device") as device:
            with self.assertRaisesRegex(AssertionError, "Unsupported reader font scope"):
                qa.Coordinator(SimpleNamespace(run="font-scope", setup_receipt=Path("must-not-be-read.json"), font_scale="3.0"))
            device.assert_not_called()
        with patch.object(qa.sys, "argv", ["reader", "--execute", "--run", "guard", "--setup-receipt", "unused", "--font-scale", "3.0"]), patch.object(qa, "Coordinator") as start:
            with self.assertRaises(SystemExit) as error: qa.main()
            self.assertEqual(error.exception.code, 2); start.assert_not_called()

    def test_selected_scope_is_recorded_separately_from_completed_scope(self):
        with TemporaryDirectory() as folder:
            c = coordinator(folder); c.requested_fonts = ["2.0"]
            c.preflight = Mock(); c.body = Mock(); c.restore_scope = Mock(); c.execute()
            recorded = json.loads((Path(folder) / "controller.json").read_bytes())
            self.assertEqual(recorded["requestedFontScales"], ["2.0"])
            self.assertEqual(recorded["completedFontScales"], [])

    def test_explicit_test_artifact_transition_preserves_true_original_and_legacy(self):
        legacy = receipt(); original = copy.deepcopy(legacy)
        self.assertEqual(qa.intended_installed(legacy), legacy["original"]["installedApkSha256"])
        valid = copy.deepcopy(legacy)
        valid["intendedTestArtifact"] = {"originalSha256": "b" * 64, "installedSha256": "d" * 64, "readerSourceSha256": "e" * 64}
        qa.validate_setup(valid); expected = qa.intended_installed(valid)
        self.assertEqual(expected, {qa.journey.PACKAGE: "a" * 64, qa.journey.PACKAGE + ".test": "d" * 64})
        self.assertEqual(valid["original"], original["original"]); self.assertEqual(legacy, original)
        for field, value in (("originalSha256", "c" * 64), ("installedSha256", "b" * 64),
                             ("installedSha256", "invalid"), ("readerSourceSha256", None), ("extra", "f" * 64)):
            bad = copy.deepcopy(valid); bad["intendedTestArtifact"][field] = value
            with self.assertRaises(AssertionError): qa.validate_setup(bad)
        for value in (None, [], "d" * 64, {}):
            bad = copy.deepcopy(valid); bad["intendedTestArtifact"] = value
            with self.assertRaises(AssertionError): qa.validate_setup(bad)

    def test_intended_native_source_binding_refuses_before_reader_preflight_actions(self):
        with TemporaryDirectory() as folder:
            c = coordinator(folder); c.setup = receipt()
            c.setup["intendedTestArtifact"] = {"originalSha256": "b" * 64, "installedSha256": "d" * 64, "readerSourceSha256": "e" * 64}
            c.device.installed_pins.return_value = qa.intended_installed(c.setup)
            with patch.object(qa, "sha", return_value="f" * 64):
                with self.assertRaisesRegex(AssertionError, "Intended native reader source differs"): c.preflight()
            c.device.shell.assert_not_called(); c.device.cold_stop.assert_not_called()
            c.device.settings = Mock(side_effect=RuntimeError("source binding passed"))
            with patch.object(qa, "sha", return_value="e" * 64):
                with self.assertRaisesRegex(RuntimeError, "source binding passed"): c.preflight()

    def test_intended_test_is_retained_while_original_os_scope_is_restored(self):
        with TemporaryDirectory() as folder:
            c = coordinator(folder); original = copy.deepcopy(c.original)
            c.installed = dict(c.original["installedApkSha256"]); c.installed[qa.journey.PACKAGE + ".test"] = "d" * 64
            c.idle = Mock(); c.unchanged = Mock(); c.baseline = Mock()
            def shell(*args):
                if args[:2] == ("settings", "get"):
                    value = c.original["secure"][args[3]]
                    return ("null" if value is None else value).encode()
                return b""
            c.device.shell.side_effect = shell; c.restore_scope()
            c.device.restore_host.assert_called_once_with(original["settings"], original["permissions"], c.installed)
            self.assertEqual(c.original, original); self.assertTrue(c.host_restored)

    def test_known_vendor_and_updated_talkback_paths(self):
        for path in ("/product/app/talkback/talkback.apk", "/data/app/~~qualified/vendor/base.apk"):
            self.assertEqual(qa.talkback_apk_path("package:" + path), path)
        for path in ("/product/app/other/base.apk", "/system/app/talkback.apk", "/product/app/talkback/talkback.apk.extra",
                     "/product/app/talkback/talkback.apk\npackage:/data/app/other/base.apk", ""):
            with self.assertRaisesRegex(AssertionError, "TalkBack APK location"):
                qa.talkback_apk_path("package:" + path)

    def test_setup_originals_and_exact_transport(self):
        qa.validate_setup(receipt())
        for key, value in (("font", None), ("font", "NaN"), ("font", "0"), ("port", 5037), ("serial", "emulator-18820")):
            bad = copy.deepcopy(receipt())
            if key == "font": bad["original"]["settings"]["system:font_scale"] = value
            elif key == "port": bad["identity"]["adbServerPort"] = value
            else: bad["identity"]["serial"] = value
            with self.assertRaises((AssertionError, ValueError)):
                qa.validate_setup(bad)

    def test_pending_unknown_and_active_never_stop_or_restore_network(self):
        idle = "ACTIVITY MANAGER RUNNING PROCESSES (dumpsys activity processes)\n  OOM levels:\n\n  Process OOM control (0 total, x)\n"
        for mode in ("pending", "unknown", "active", "idle"):
            with self.subTest(mode=mode), TemporaryDirectory() as folder:
                c = coordinator(folder); c.unchanged = Mock(); c.baseline = Mock()
                def shell(*args):
                    if args[:2] == ("settings", "get"):
                        value = c.original["secure"][args[3]]
                        return ("null" if value is None else value).encode()
                    return b"unsupported" if mode == "unknown" else idle.encode()
                c.device.shell.side_effect = shell
                if mode == "pending": c.pending = {"pid": 8}
                with patch.object(qa.journey, "target_instrumentation", wraps=qa.journey.target_instrumentation) as parser:
                    if mode == "active": parser.side_effect = lambda *args: True
                    if mode == "idle":
                        c.restore_scope()
                        c.device.restore_host.assert_called_once()
                    else:
                        with self.assertRaises(AssertionError): c.restore_scope()
                        c.device.cold_stop.assert_not_called(); c.device.restore_host.assert_not_called()
                        self.assertFalse(any(call.args[:2] in [("settings", "put"), ("settings", "delete"), ("svc", "wifi"), ("cmd", "connectivity")]
                                             for call in c.device.shell.call_args_list))

    def test_real_strict_parser_target_foreign_and_truncated(self):
        header = "ACTIVITY MANAGER RUNNING PROCESSES (dumpsys activity processes)\n"
        tail = "  OOM levels:\n\n  Process OOM control (1 total, x)\n"
        def active(package, uid):
            component = package + ".test/runner"
            return header + "  Active instrumentation:\n" + f"    Instrumentation #0: ActiveInstrumentation{{abc {{{component}}} 1 procs}}\n" + \
                f"      mClass=ComponentInfo{{{component}}} mFinished=false\n      mTargetInfo=ApplicationInfo{{abc {package}}}\n" + \
                f"        packageName={package}\n        uid={uid} flags=DEBUGGABLE\n      mTargetProcesses=[{package}]\n" + \
                "      mRunningProcesses:\n        #0: ProcessRecord{abc target}\n      mArguments=Bundle[{}]\n" + tail
        owned = active(qa.journey.PACKAGE, 12345); foreign = active("com.foreign.app", 56789)
        self.assertTrue(qa.journey.target_instrumentation(owned, 12345))
        self.assertFalse(qa.journey.target_instrumentation(foreign, 12345))
        for unknown in (owned.removesuffix(tail), "unsupported\n", owned.replace("mArguments=Bundle[{}]", "")):
            with self.assertRaises(AssertionError): qa.journey.target_instrumentation(unknown, 12345)

    def test_nullable_secure_deletion_and_font_precede_existing_stop_network_helper(self):
        with TemporaryDirectory() as folder:
            c = coordinator(folder); events = []; values = {}
            c.idle = lambda: events.append("idle"); c.unchanged = lambda: events.append("pins"); c.baseline = lambda name: events.append("baseline")
            def shell(*args):
                events.append(args)
                if args[:2] == ("settings", "delete"): values[args[2:4]] = "null"
                if args[:2] == ("settings", "put"): values[args[2:4]] = args[4]
                if args[:2] == ("settings", "get"): return values[args[2:4]].encode()
                return b""
            c.device.shell.side_effect = shell
            c.device.cold_stop.side_effect = lambda: events.append("cold-stop")
            c.device.settings = Mock(return_value=c.original["settings"])
            c.device.restore_host.side_effect = lambda *args: qa.journey.Device.restore_host(c.device, *args)
            c.restore_scope()
            self.assertLess(events.index(("settings", "delete", "secure", "enabled_accessibility_services")), events.index("cold-stop"))
            self.assertLess(events.index(("settings", "delete", "secure", "show_ime_with_hard_keyboard")), events.index("cold-stop"))
            self.assertLess(events.index(("settings", "put", "system", "font_scale", "1.0")), events.index("cold-stop"))
            network = ("cmd", "connectivity", "airplane-mode", "disable")
            self.assertLess(events.index("cold-stop"), events.index(network))
            font = ("settings", "put", "system", "font_scale", "1.0")
            self.assertEqual(events.count(font), 2)
            self.assertLess(events.index(network), len(events) - 1 - events[::-1].index(font))
            self.assertTrue(c.host_restored)

    def test_original_primary_and_controller_survive_unknown_recovery(self):
        with TemporaryDirectory() as folder:
            c = coordinator(folder); primary = RuntimeError("PRIMARY reader failure")
            c.preflight = Mock(); c.body = Mock(side_effect=primary)
            c.recover = Mock(side_effect=AssertionError("unknown AM; leave offline")); c.restore_scope = Mock()
            with self.assertRaises(RuntimeError) as caught: c.execute()
            self.assertIs(caught.exception, primary); self.assertIn("unknown AM", str(primary.__notes__))
            report = json.loads((c.folder / "controller.json").read_bytes())
            self.assertFalse(report["hostSettingsRestored"]); self.assertTrue(report["cleanupFailures"])
            c.restore_scope.assert_not_called()

    def test_pending_primary_and_receipt_survive_without_any_stop_or_network(self):
        with TemporaryDirectory() as folder:
            c = coordinator(folder); primary = subprocess.TimeoutExpired("reader", 5400)
            c.pending = {"pid": 42}; c.preflight = Mock(); c.body = Mock(side_effect=primary)
            c.unchanged = Mock()
            with self.assertRaises(subprocess.TimeoutExpired) as caught: c.execute()
            self.assertIs(caught.exception, primary)
            report = json.loads((c.folder / "controller.json").read_bytes())
            self.assertEqual(report["pendingProcess"], {"pid": 42}); self.assertFalse(report["hostSettingsRestored"])
            self.assertIn("completion unqualified", str(primary.__notes__))
            c.device.cold_stop.assert_not_called(); c.device.restore_host.assert_not_called()
            c.device.shell.assert_not_called()

    def test_timeout_retains_child_partial_logs_and_does_not_kill(self):
        with TemporaryDirectory() as folder:
            c = coordinator(folder); c.idle = Mock(); c.unchanged = Mock()
            timeout = subprocess.TimeoutExpired("reader", 4800); child = Mock(pid=321)
            child.wait.side_effect = timeout
            def launch(*args, **kwargs):
                kwargs["stdout"].write(b"partial native stdout"); kwargs["stdout"].flush()
                kwargs["stderr"].write(b"partial stderr"); kwargs["stderr"].flush()
                return child
            with patch.object(qa.subprocess, "Popen", side_effect=launch):
                with self.assertRaises(subprocess.TimeoutExpired) as caught: c.run_process(["mock"], "reader", 4800)
            self.assertIs(caught.exception, timeout); self.assertEqual(c.pending["pid"], 321)
            child.terminate.assert_not_called(); child.kill.assert_not_called()
            self.assertEqual((c.folder / "01-reader.stdout.log").read_bytes(), b"partial native stdout")
            self.assertEqual((c.folder / "01-reader.stderr.log").read_bytes(), b"partial stderr")

    def test_source_or_installed_mutation_refuses(self):
        with TemporaryDirectory() as folder:
            c = coordinator(folder); source = c.folder / "producer.py"; source.write_bytes(b"original")
            c.pins = {str(source): qa.sha(source)}; c.unchanged()
            source.write_bytes(b"mutated")
            with self.assertRaisesRegex(AssertionError, "source/APK"): c.unchanged()
            source.write_bytes(b"original"); c.device.installed_pins.return_value = {"wrong": "apk"}
            with self.assertRaisesRegex(AssertionError, "Installed"): c.unchanged()

    def test_no_checkpoint_or_wrong_run_never_starts_recovery(self):
        for kind in ("missing", "wrong-run", "pending", "unknown"):
            with self.subTest(kind=kind), TemporaryDirectory() as folder:
                c = coordinator(folder); c.unchanged = Mock(); c.native = Mock(); c.checkpoint = Mock()
                c.idle = Mock(side_effect=AssertionError("unknown AM") if kind == "unknown" else None)
                preimage = {"runId": "owned", "fingerprint": qa.BASELINE, "entries": [], "ownedRule": "reader-recurring-rule",
                    "ownedAccounts": ["reader-recurring-bank", "reader-recurring-loan"]}
                c.checkpoint.return_value = None if kind == "missing" else json.dumps(preimage).encode()
                (c.last_child / "keyboard.json").write_text(json.dumps({"runId": "wrong"}))
                if kind == "pending":
                    c.pending = {"pid": 7}; c.idle = qa.Coordinator.idle.__get__(c)
                with self.assertRaises(AssertionError): c.recover()
                c.native.assert_not_called(); c.device.cold_stop.assert_not_called(); c.device.restore_host.assert_not_called()

    def test_same_run_recovery_uses_restore_only_after_fresh_idle(self):
        with TemporaryDirectory() as folder:
            c = coordinator(folder); actions = []; c.idle = lambda: actions.append("fresh-idle"); c.unchanged = Mock()
            preimage = {"runId": "owned", "fingerprint": qa.BASELINE, "entries": [], "ownedRule": "reader-recurring-rule",
                "ownedAccounts": ["reader-recurring-bank", "reader-recurring-loan"]}
            c.checkpoint = Mock(side_effect=[json.dumps(preimage).encode(), None])
            (c.last_child / "keyboard.json").write_text(json.dumps({"runId": "owned"}))
            (c.last_child / "controller.json").write_text(json.dumps({"nativePhasePending": True, "nativePhaseStopRequested": False}))
            c.native = lambda selection, name, arguments: actions.append((selection, arguments))
            c.device.adb = Mock(return_value=json.dumps({"before": qa.BASELINE, "after": qa.BASELINE,
                "exactWalletRestored": True, "recoveryOnly": True}).encode()); c.baseline = lambda label: actions.append(label)
            c.recover()
            self.assertEqual(actions, ["fresh-idle", ("RecurringTalkBackPhase#restoreRecurringReaderFixture", {"qaRunId": "owned"}), "after-reader-recovery"])

    def test_checkpoint_absence_requires_exact_failed_shell_status(self):
        missing = f"ls: {qa.CHECKPOINT}: No such file or directory".encode()
        for status, stdout, stderr, absent in ((1, b"", missing + b"\n", True), (0, missing, b"", False),
            (0, b"", b"", False), (1, b"", b"Permission denied", False), (2, b"", missing, False)):
            with self.subTest(status=status, stdout=stdout, stderr=stderr), TemporaryDirectory() as folder:
                c = coordinator(folder); c.probe_sequence = 0; c.device.adb = Mock()
                result = subprocess.CompletedProcess(["mock"], status, stdout, stderr)
                with patch.object(qa.subprocess, "run", return_value=result):
                    if absent: self.assertIsNone(c.checkpoint())
                    else:
                        with self.assertRaises((AssertionError, subprocess.CalledProcessError)): c.checkpoint()
                c.device.adb.assert_not_called(); self.assertTrue((c.folder / "checkpoint-probe-01.json").exists())

    def test_png_structure_inflation_and_original_corruption_refusal(self):
        def chunk(kind, data):
            return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
        def png(pixels):
            return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 1, 1, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(pixels)) + chunk(b"IEND", b"")
        good = png(b"\0\xff\x00\x00\xff")
        self.assertEqual(qa.validate_png(good)["width"], 1)
        for bad in (good[:-1], good + b"extra", png(b"\0"), png(b"\x05\xff\x00\x00\xff"), b"cat: missing"):
            with self.assertRaises((AssertionError, zlib.error)): qa.validate_png(bad)

    def test_exact_keyboard_order_and_extra_down_refusal(self):
        requests = [{"runId": "probe", "sequence": 1, "key": 21, "control": True}]
        events = [("KEY_LEFTCTRL", "DOWN"), ("KEY_LEFTALT", "DOWN"), ("KEY_LEFT", "DOWN"),
                  ("KEY_LEFT", "UP"), ("KEY_LEFTALT", "UP"), ("KEY_LEFTCTRL", "UP")]
        qa.validate_kernel(requests, events + [("KEY_ENTER", "UP")])
        for bad in (events[1:], events + [("KEY_RIGHT", "DOWN")], events[:2] + list(reversed(events[2:]))):
            with self.assertRaises(AssertionError): qa.validate_kernel(requests, bad)

    def test_late_native_failure_is_not_green_summary(self):
        clean = "INSTRUMENTATION_STATUS: numtests=1\nINSTRUMENTATION_STATUS: class=C\nINSTRUMENTATION_STATUS: test=T\nINSTRUMENTATION_STATUS_CODE: 1\nINSTRUMENTATION_STATUS: numtests=1\nINSTRUMENTATION_STATUS: class=C\nINSTRUMENTATION_STATUS: test=T\nINSTRUMENTATION_STATUS_CODE: 0\nOK (1 test)\n"
        with TemporaryDirectory() as folder:
            path = Path(folder) / "native.log"
            for extra in ("", "\nSuppressed: java.lang.IllegalStateException: cleanup\n", "\nCaused by: TimeoutException: teardown\n"):
                path.write_text(clean + extra)
                if extra:
                    with self.assertRaisesRegex(AssertionError, "late native"): qa.summarize(path)
                else: self.assertEqual(qa.summarize(path)["completed_cases"], 1)


def run():
    suite = unittest.defaultTestLoader.loadTestsFromTestCase(ReaderSafety)
    real_popen = subprocess.Popen; host_commands = []
    def host_only(command, *args, **kwargs):
        assert command[:2] == [qa.sys.executable, str(qa.ROOT / "scripts/summarize_android.py")], "Self-check refused a non-summarizer process"
        host_commands.append(command)
        return real_popen(command, *args, **kwargs)
    with patch.object(qa.journey.Device, "adb", side_effect=AssertionError("Self-check refused live Device.adb")), \
            patch.object(subprocess, "Popen", side_effect=host_only):
        result = unittest.TextTestRunner(verbosity=2).run(suite)
    assert result.wasSuccessful(), "Reader host-only controls failed"
    print(json.dumps({"hostOnly": True, "tests": result.testsRun, "realSubprocesses": host_commands, "deviceCommandsExecuted": False}))


if __name__ == "__main__":
    run()
