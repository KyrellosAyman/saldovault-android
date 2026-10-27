"""Explicit evidence TalkBack phase, reusing the existing tested evdev protocol."""
import importlib.util
import json
import pathlib
import subprocess
import sys
import time
import uuid

if sys.flags.optimize:
    raise SystemExit("Run without -O: QA assertions are required")

ROOT = pathlib.Path(__file__).resolve().parents[3]
spec = importlib.util.spec_from_file_location("talkback", ROOT / "scripts/run_talkback_qa.py")
shared = importlib.util.module_from_spec(spec)
sys.modules[spec.name] = shared
spec.loader.exec_module(shared)
SERIAL = "emulator-18608"
AVD = b"SaldoVault_Evidence_API36"
ADB = str(shared.ADB)
PACKAGE = shared.PACKAGE


def verify_identity(identity):
    if AVD not in identity.splitlines():
        raise RuntimeError("Refuse a different AVD")


def adb(*args, data=None, missing_ok=False):
    identity = subprocess.run([ADB, "-s", SERIAL, "emu", "avd", "name"], capture_output=True,
                              check=True, timeout=15).stdout
    verify_identity(identity)
    result = subprocess.run([ADB, "-s", SERIAL, *args], input=data, capture_output=True, timeout=30)
    if missing_ok and result.returncode and b"No such file" in result.stdout + result.stderr:
        return b""
    result.check_returncode()
    return result.stdout


shared.adb = adb
if "--self-test" in sys.argv:
    verify_identity(AVD + b"\r\nOK\r\n")
    try:
        verify_identity(b"Other_AVD\nOK\n")
    except RuntimeError:
        pass
    else:
        raise AssertionError("Wrong AVD accepted")
    assert shared.request_key({"runId": "r", "sequence": 1, "key": 21}, "r", 0) == 105
    shared.main()
    raise SystemExit(0)

label = sys.argv[1]
assert label.replace("-", "").isalnum() and len(label) <= 24
out = pathlib.Path(__file__).parent / label
out.mkdir(exist_ok=False)
assert b"uid=0(root)" in adb("shell", "id")
assert adb("shell", "cat", "/sys/class/input/event13/device/name").strip() == b"qwerty2"
run_id = str(uuid.uuid4())
errors, events, primary = [], [], None
with (out / "instrumentation.log").open("wb") as log, (out / "kernel-keys.log").open("wb") as kernel:
    trace = subprocess.Popen([ADB, "-s", SERIAL, "shell", "getevent", "-lt", shared.DEVICE], stdout=kernel, stderr=subprocess.STDOUT)
    process = subprocess.Popen([ADB, "-s", SERIAL, "shell", "am", "instrument", "-w", "-r",
                                "-e", "qaRunId", run_id, "-e", "class", PACKAGE + ".EvidenceAccessibilityPhase",
                                PACKAGE + ".test/" + PACKAGE + ".VaultTestRunner"], stdout=log, stderr=subprocess.STDOUT)
    try:
        deadline = time.monotonic() + 900
        previous = 0
        while process.poll() is None:
            if time.monotonic() > deadline:
                raise TimeoutError("Evidence accessibility phase exceeded 900 seconds")
            raw = adb("exec-out", "run-as", PACKAGE, "cat", "files/qa03-key-request.json", missing_ok=True)
            try:
                request = json.loads(raw)
            except (ValueError, UnicodeDecodeError):
                time.sleep(.1)
                continue
            code = shared.request_key(request, run_id, previous)
            if code is None:
                time.sleep(.1)
                continue
            shared.shortcut(code, control=code == 105)
            adb("shell", "-T", "run-as", PACKAGE, "tee", "files/qa03-key-ack.json", data=json.dumps(request).encode())
            previous = request["sequence"]
            events.append(request)
    except BaseException as failure:
        primary = failure
    finally:
        for code in (28, 105, 106, 29, 56):
            shared.attempt(errors, f"release {code}", lambda: shared.key(code, 0))
        if process.poll() is None:
            shared.attempt(errors, "stop owned test app", lambda: adb("shell", "am", "force-stop", PACKAGE))
            shared.attempt(errors, "stop owned adb", process.terminate)
        shared.attempt(errors, "wait owned adb", lambda: process.wait(timeout=10))
        shared.attempt(errors, "stop owned key trace", trace.terminate)
        shared.attempt(errors, "wait owned key trace", lambda: trace.wait(timeout=10))
        (out / "controller.json").write_text(json.dumps({"runId": run_id, "events": events,
            "failure": str(primary) if primary else None, "cleanupErrors": errors}, indent=2), encoding="utf-8")
        remote = "files/qa-evidence-a11y/" + run_id
        listing = adb("shell", "run-as", PACKAGE, "ls", "-1", remote, missing_ok=True)
        for name in listing.decode().splitlines():
            assert name.replace("-", "").replace(".", "").isalnum()
            (out / name).write_bytes(adb("exec-out", "run-as", PACKAGE, "cat", remote + "/" + name))
if primary:
    raise primary
assert not errors, errors
assert "OK (1 test)" in (out / "instrumentation.log").read_text(encoding="utf-8")
assert "KEY_LEFTALT" in (out / "kernel-keys.log").read_text(encoding="utf-8")
for language in ("en", "ar"):
    for theme in ("dark", "light"):
        result = json.loads((out / f"{language}-{theme}.json").read_bytes())
        assert result["unchangedWallet"] and result["focusReturned"]
print("Evidence TalkBack keyboard phase passed in four modes")
