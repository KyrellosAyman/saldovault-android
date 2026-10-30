"""Pure host checks for the current REC-03 controller; never invokes a device."""
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile
from unittest.mock import patch

if sys.flags.optimize:
    raise SystemExit("Run without -O: controller self-check assertions are required")

import rec03_qa as qa


def self_check():
    frozen = subprocess.check_output(["git", "cat-file", "blob", qa.FROZEN_PRODUCER["blob"]], cwd=qa.ROOT)
    assert hashlib.sha256(frozen).hexdigest() == qa.FROZEN_PRODUCER["sha256"]
    assert subprocess.check_output(["git", "rev-parse", qa.FROZEN_PRODUCER["commit"] + ":" + qa.FROZEN_PRODUCER["path"]], cwd=qa.ROOT).decode().strip() == qa.FROZEN_PRODUCER["blob"]
    header = "ACTIVITY MANAGER RUNNING PROCESSES (dumpsys activity processes)\n"
    tail = "\n  OOM levels:\n    -900: SYSTEM_ADJ (   73,728K)\n\n  Process OOM control (61 total, non-act at 4, non-svc at 4):\n"
    active = (header + "  Active instrumentation:\n"
              "    Instrumentation #0: ActiveInstrumentation{36dc29 {com.saldovault.app.test/com.saldovault.app.VaultTestRunner} 1 procs}\n"
              "      mClass=ComponentInfo{com.saldovault.app.test/com.saldovault.app.VaultTestRunner} mFinished=false\n"
              "      mRunningProcesses:\n        #0: ProcessRecord{def8b9b 5394:com.saldovault.app/u0a216}\n"
              "      mTargetProcesses=[com.saldovault.app]\n      mTargetInfo=ApplicationInfo{f266bae com.saldovault.app}\n"
              "        packageName=com.saldovault.app\n        uid=10216 flags=0x20c83e46\n      mArguments=Bundle[mParcelledData.dataSize=1292]\n" + tail)
    idle = header + tail.lstrip("\n")
    foreign = active.replace(qa.PACKAGE, "dev.mobile.maestro").replace("10216", "10217")
    runner_alias = foreign.replace("dev.mobile.maestro.test/dev.mobile.maestro.VaultTestRunner", qa.RUNNER)
    assert qa.target_instrumentation(active, 10216) and qa.target_instrumentation(runner_alias, 10216)
    assert not qa.target_instrumentation(idle, 10216) and not qa.target_instrumentation(foreign, 10216)
    valid_package = "DEBUGGABLE\n  appId=10216\n  userId=10216\n android.permission.POST_NOTIFICATIONS: granted=false\n"
    assert qa.package_uid(valid_package) == 10216
    for invalid in ("DEBUGGABLE", valid_package.replace("userId=10216", "userId=10217"), valid_package.replace("DEBUGGABLE", "release")):
        try:
            qa.package_uid(invalid)
        except AssertionError:
            pass
        else:
            raise AssertionError("Unknown package UID/debug identity accepted")
    cases = [("active", active, True), ("idle", idle, False), ("foreign", foreign, False),
             ("truncated", header, True), ("uid-alias", foreign.replace("uid=10217", "uid=10216"), True),
             ("runner-alias", runner_alias, True), ("uid-changed", idle, True),
             ("package-ambiguous", idle, True), ("read-failed", idle, True), ("restore-failed", idle, False)]
    results = []
    for name, dump, blocked in cases:
        with tempfile.TemporaryDirectory() as folder:
            destination = Path(folder)
            label = "self-" + name
            state = {"airplane_mode_on": "0", "wifi_on": "1", "screen_off_timeout": "300000", "stay_on_while_plugged_in": "0"}
            native_started = False
            native_error = subprocess.TimeoutExpired(["mock-native-instrumentation"], 300, output=b"PARTIAL NATIVE STDOUT\n", stderr=b"PARTIAL NATIVE STDERR\n")
            mutations = []
            calls = []
            def transport(*args, **options):
                nonlocal native_started
                calls.append(args)
                if args == ("shell", "getprop", "ro.boot.qemu.avd_name"):
                    return b"SaldoVault_Recurring_API36\n"
                if args == ("shell", "dumpsys", "package", qa.PACKAGE):
                    if native_started and name == "uid-changed":
                        return valid_package.replace("10216", "10217").encode()
                    if native_started and name == "package-ambiguous":
                        return valid_package.replace("userId=10216", "userId=10217").encode()
                    return valid_package.encode()
                if args == ("shell", "dumpsys", "activity"):
                    if name == "read-failed":
                        raise OSError("SECONDARY Activity Manager read failed")
                    return dump.encode()
                if args[:3] == ("shell", "settings", "get"):
                    return state[args[4]].encode()
                if args[:3] == ("shell", "am", "instrument"):
                    assert options["timeout"] == 300 and args[-1] == qa.RUNNER
                    native_started = True
                    raise native_error
                permission = args[:2] == ("shell", "pm")
                airplane = args[:4] == ("shell", "cmd", "connectivity", "airplane-mode")
                wifi = args[:3] == ("shell", "svc", "wifi")
                if permission or airplane or wifi:
                    if native_started:
                        mutations.append(args)
                        if name == "restore-failed" and permission:
                            raise OSError("SECONDARY permission restore failed")
                    if airplane:
                        state["airplane_mode_on"] = "1" if args[-1] == "enable" else "0"
                    if wifi:
                        state["wifi_on"] = "1" if args[-1] == "enable" else "0"
                    return b""
                if args[:1] == ("install",):
                    return b"Success\n"
                if args[:4] == ("exec-out", "run-as", qa.PACKAGE, "sh"):
                    assert not native_started
                    return b"absent\n"
                if args[:4] == ("exec-out", "run-as", qa.PACKAGE, "rm"):
                    assert not native_started
                    return b""
                raise AssertionError("Unexpected mocked command: " + repr(args))
            with patch.object(qa, "EVIDENCE", destination), patch.object(qa, "adb", side_effect=transport), \
                    patch.object(sys, "argv", ["rec03_qa.py", "funding", label]), patch.object(Path, "read_bytes", return_value=b"mock pinned source"):
                try:
                    qa.main()
                except BaseException as error:
                    assert error is native_error, "Timeout primary identity was replaced"
                else:
                    raise AssertionError("Native timeout disappeared")
            receipt = json.loads((destination / (label + "-device.json")).read_bytes())
            assert (destination / (label + ".log")).read_bytes() == native_error.stdout
            assert (destination / (label + "-stderr.log")).read_bytes() == native_error.stderr
            assert receipt["primaryFailure"]["type"] == "TimeoutExpired" and receipt["frozenProducer"] == qa.FROZEN_PRODUCER
            assert bool(receipt.get("cleanupDeferred")) == blocked
            assert not blocked or not mutations
            assert not blocked or state["airplane_mode_on"] == "1"
            assert not any("force-stop" in command or "kill" in command for command in calls)
            if blocked or name == "restore-failed":
                assert receipt["cleanupFailures"] and not receipt["cleanupComplete"] and native_error.__notes__
            else:
                assert len(mutations) == 3 and receipt["cleanupComplete"] and not receipt["cleanupFailures"]
                assert len(receipt["cleanupInstrumentation"]) == 3
            results.append({"case": name, "cleanupBlocked": blocked, "cleanupMutationAttempts": len(mutations), "primaryIdentityRetained": True,
                            "partialOutputRetained": True, "deviceReceiptRetained": True})
    print(json.dumps({"sourceOnly": True, "liveDeviceCalls": 0, "frozenProducer": qa.FROZEN_PRODUCER,
        "controllerSha256": hashlib.sha256(Path(qa.__file__).read_bytes()).hexdigest(),
        "parserSha256": hashlib.sha256(Path(qa.__file__).with_name("recurring_journey.py").read_bytes()).hexdigest(), "cases": results}))


if __name__ == "__main__":
    self_check()
