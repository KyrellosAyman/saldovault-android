"""Install the completed baseline on the new empty debug device, with exact readback."""
import hashlib
import json

from owned import android, ROOT

result = json.loads((android.EVIDENCE / "baseline01/result.json").read_text())
assert result["exit"] == 0 and result["sourcesUnchanged"]
assert b"package:com.saldovault.app" not in android.adb("shell", "pm", "list", "packages", "com.saldovault.app")
expected = android.AVD
android.AVD = "wrong-owned-avd-negative-control"
try:
    android.guard()
except AssertionError:
    pass
else:
    raise AssertionError("Wrong AVD identity accepted")
finally:
    android.AVD = expected
for name, digest in result["apks"].items():
    path = ROOT / name
    assert hashlib.sha256(path.read_bytes()).hexdigest() == digest
    output = android.adb("install", "-r", "-t", path)
    (android.EVIDENCE / ("install-test.txt" if "androidTest" in name else "install-app.txt")).write_bytes(output)
    assert b"Success" in output
    package = "com.saldovault.app.test" if "androidTest" in name else "com.saldovault.app"
    installed = android.adb("shell", "pm", "path", package).decode().strip().removeprefix("package:")
    assert android.adb("shell", "sha256sum", installed).decode().split()[0] == digest
(android.EVIDENCE / "installed-baseline.json").write_text(json.dumps({"build": "baseline01/result.json", "avd": expected, "actualInstalledHashes": result["apks"], "wrongIdentityRefusedBeforeMutation": True, "freshPackageInitiallyAbsent": True}, indent=2) + "\n")
android.adb("shell", "am", "start", "-n", "com.saldovault.app/.MainActivity")
android.capture("baseline-first-launch")
