"""Run the explicit TalkBack test on the synthetic debug AVD with real evdev keys."""
import argparse
import json
import pathlib
import subprocess
import sys
import time
import uuid

if sys.flags.optimize:
    raise SystemExit("Run without -O: QA assertions are required")

ADB = pathlib.Path.home() / "AppData/Local/Android/Sdk/platform-tools/adb.exe"
SERIAL = "emulator-18556"
AVD = "SaldoVault_QA_API36"
PACKAGE = "com.saldovault.app"
DEVICE = "/dev/input/event13"
KEYS = {22: 106, 66: 28}


def adb(*args, data=None, missing_ok=False):
    identity = subprocess.run([str(ADB), "-s", SERIAL, "emu", "avd", "name"],
                              capture_output=True, check=True, timeout=15).stdout
    if AVD.encode() not in identity.splitlines():
        raise RuntimeError("Refusing an unverified debug QA emulator")
    result = subprocess.run([str(ADB), "-s", SERIAL, *args], input=data,
                            capture_output=True, timeout=30)
    if missing_ok and result.returncode and b"No such file" in result.stderr + result.stdout:
        return b""
    result.check_returncode()
    return result.stdout


def request_key(request, run_id, previous):
    if request.get("runId") != run_id:
        return None
    sequence = request["sequence"]
    if sequence == previous:
        return None
    if type(sequence) is not int or sequence != previous + 1 or request["key"] not in KEYS:
        raise ValueError("Invalid keyboard request")
    return KEYS[request["key"]]


def key(code, value):
    adb("shell", "sendevent", DEVICE, "1", str(code), str(value))
    adb("shell", "sendevent", DEVICE, "0", "0", "0")


def attempt(errors, label, operation):
    try:
        return operation()
    except Exception as error:
        errors.append(f"{label}: {type(error).__name__}: {error}")


def shortcut(code):
    primary, errors = None, []
    try:
        key(56, 1)
        key(code, 1)
    except BaseException as error:
        primary = error
    finally:
        attempt(errors, "release shortcut", lambda: key(code, 0))
        attempt(errors, "release Alt", lambda: key(56, 0))
    if primary is not None:
        if errors:
            primary.add_note("; ".join(errors))
        raise primary
    if errors:
        raise RuntimeError("; ".join(errors))


def main():
    global SERIAL, AVD
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output-dir", type=pathlib.Path)
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--phase", choices=("settings", "accounts"), default="settings")
    args = parser.parse_args()
    if args.phase == "accounts":
        SERIAL, AVD = "emulator-18586", "SaldoVault_Accounts_API36"
    if args.self_test:
        assert request_key({"runId": "r", "sequence": 1, "key": 22}, "r", 0) == 106
        assert request_key({"runId": "r", "sequence": 2, "key": 66}, "r", 1) == 28
        assert request_key({"runId": "old"}, "r", 0) is None
        assert request_key({"runId": "r", "sequence": 1}, "r", 1) is None
        for seq, code in [(3, 22), (1, 3), (True, 22)]:
            try:
                request_key({"runId": "r", "sequence": seq, "key": code}, "r", 0)
            except ValueError:
                pass
            else:
                raise AssertionError("Invalid request accepted")
        errors, visited = [], []
        attempt(errors, "first", lambda: (_ for _ in ()).throw(ValueError("probe")))
        attempt(errors, "next", lambda: visited.append("next"))
        assert len(errors) == 1 and visited == ["next"]
        from unittest.mock import patch
        calls = []
        def failing_key(code, value):
            calls.append((code, value))
            if value:
                raise ValueError("primary down failure")
            if code != 56:
                raise OSError("secondary release failure")
        with patch(__name__ + ".key", failing_key):
            try:
                shortcut(106)
            except ValueError as error:
                assert str(error) == "primary down failure"
                assert "secondary release failure" in error.__notes__[0]
            else:
                raise AssertionError("Primary failure lost")
        assert calls == [(56, 1), (106, 0), (56, 0)]
        print("Keyboard request checks passed")
        return
    if args.output_dir is None:
        parser.error("--output-dir is required")
    assert b"uid=0(root)" in adb("shell", "id"), "Root only the dedicated debug AVD first"
    assert adb("shell", "cat", "/sys/class/input/event13/device/name").strip() == b"qwerty2"
    assert b"DEBUGGABLE" in adb("shell", "dumpsys", "package", PACKAGE)
    args.output_dir.mkdir(parents=True, exist_ok=False)
    run_id = str(uuid.uuid4())
    events = []
    previous = 0
    primary = None
    cleanup_errors = []
    adb("shell", "am", "force-stop", PACKAGE)
    with (args.output_dir / "instrumentation.txt").open("wb") as log:
        process = subprocess.Popen([str(ADB), "-s", SERIAL, "shell", "am", "instrument", "-w", "-r",
                                    "-e", "qaRunId", run_id, "-e", "class",
                                    PACKAGE + ".TalkBackKeyboardPhase#" + ("talkBackKeyboardOpensAccountRenameAndCancelsInFourModes" if args.phase == "accounts" else "talkBackKeyboardFindsAndActivatesNamedSwitchInFourModes"), PACKAGE + ".test/" + PACKAGE + ".VaultTestRunner"],
                                   stdout=log, stderr=subprocess.STDOUT)
        deadline = time.monotonic() + 300
        try:
            while process.poll() is None:
                if time.monotonic() > deadline:
                    raise TimeoutError("TalkBack phase exceeded300 seconds")
                raw = adb("exec-out", "run-as", PACKAGE, "cat", "files/qa03-key-request.json", missing_ok=True)
                try:
                    request = json.loads(raw)
                except (ValueError, UnicodeDecodeError):
                    time.sleep(.1)
                    continue
                code = request_key(request, run_id, previous)
                if code is None:
                    time.sleep(.1)
                    continue
                shortcut(code)
                adb("shell", "-T", "run-as", PACKAGE, "tee", "files/qa03-key-ack.json",
                    data=json.dumps(request).encode())
                previous = request["sequence"]
                events.append(request)
        except BaseException as error:
            primary = error
        finally:
            for code in (28, 106, 56):
                attempt(cleanup_errors, f"release {code}", lambda: key(code, 0))
            if process.poll() is None:
                attempt(cleanup_errors, "stop QA app", lambda: adb("shell", "am", "force-stop", PACKAGE))
                attempt(cleanup_errors, "terminate owned adb", process.terminate)
            attempt(cleanup_errors, "wait owned adb", lambda: process.wait(timeout=10))
            attempt(cleanup_errors, "write keyboard", lambda:
                (args.output_dir / "keyboard.json").write_text(json.dumps({"runId": run_id,
                    "device": DEVICE, "events": events}, indent=2) + "\n", encoding="utf-8"))
            for suffix in ("result", "focus", "failure", "focus-timeout"):
                raw = attempt(cleanup_errors, f"read {suffix}", lambda: adb("exec-out", "run-as", PACKAGE,
                    "cat", f"files/qa03-{run_id}-{suffix}.json", missing_ok=True))
                if not raw:
                    continue
                try:
                    result = json.loads(raw)
                except (ValueError, UnicodeDecodeError):
                    continue
                attempt(cleanup_errors, f"write {suffix}", lambda:
                    (args.output_dir / (suffix + ".json")).write_text(json.dumps(result, indent=2,
                        ensure_ascii=False) + "\n", encoding="utf-8"))
            attempt(cleanup_errors, "write controller", lambda:
                (args.output_dir / "controller.json").write_text(json.dumps({
                    "primaryFailure": str(primary) if primary else None,
                    "primaryNotes": getattr(primary, "__notes__", []), "cleanupFailures": cleanup_errors
                }, indent=2) + "\n", encoding="utf-8"))
    if primary is not None:
        raise primary
    if cleanup_errors:
        raise RuntimeError("Cleanup failed: " + "; ".join(cleanup_errors))
    content = (args.output_dir / "instrumentation.txt").read_text(encoding="utf-8")
    assert "OK (1 test)" in content, "TalkBack runner did not complete successfully"
    result = json.loads((args.output_dir / "result.json").read_text(encoding="utf-8"))
    assert {(r["language"], r["theme"]) for r in result} == {
        (language, theme) for language in ("en", "ar") for theme in ("dark", "light")}
    if args.phase == "accounts":
        assert len(result) == 4 and all(r["keyboardOpenedRenameAndCancelled"] and r["focusMoves"] > 0
                                      and all(n["movedFromPrevious"] for n in r["focusTrace"]) for r in result)
        print("TalkBack account rename keyboard phase passed in all four modes")
        return
    assert len(result) == 4 and all(r["keyboardEnabledThenDisabled"] and r["focusMoves"] > 0
                                  and all(n["movedFromPrevious"] for n in r["focusTrace"])
                                  and any(n["namedSwitch"] for n in r["focusTrace"]) for r in result)
    print("TalkBack named-switch keyboard phase passed in all four modes")


if __name__ == "__main__":
    main()
