"""Explicit synthetic credit acceptance. Run from this checkout after installing its pinned APKs."""
import argparse
import datetime
import json
import pathlib
import re
import struct
import subprocess
import sys

if sys.flags.optimize:
    raise SystemExit("Assertions required; run without -O")
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("mode", choices=["normal", "large", "compact", "landscape"])
parser.add_argument("--attempt", type=int, default=21)
args = parser.parse_args()
assert args.attempt > 0
root = pathlib.Path(__file__).resolve().parents[3]
out = pathlib.Path(__file__).parent / ("native-" + args.mode + "-" + str(args.attempt))
out.mkdir(exist_ok=False)
base = ["C:/Users/User/AppData/Local/Android/Sdk/platform-tools/adb.exe", "-s", "emulator-18606"]
def adb(*argv):
    return subprocess.check_output(base + list(argv), timeout=60)
assert b"SaldoVault_Credit_API36" in adb("emu", "avd", "name").splitlines()
adb("shell", "wm", "size", "480x1000" if args.mode == "compact" else "reset")
adb("shell", "settings", "put", "system", "font_scale", {"large":"2.0", "compact":"1.4"}.get(args.mode, "1.0"))
adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
adb("shell", "settings", "put", "system", "user_rotation", "1" if args.mode == "landscape" else "0")
adb("shell", "wm", "fixed-to-user-rotation", "enabled")
adb("shell", "am", "force-stop", "com.saldovault.app")
adb("shell", "run-as", "com.saldovault.app", "rm", "-rf", "files/qa-credit", "files/qa-credit-journey")
names = ["CardStatementPresentationTest", "CreditAllocationJourneyTest"]
if args.mode == "normal":
    names += ["PersonalFinanceIntegrationTest", "PaymentEvidenceTest", "PersistenceTest"]
start = datetime.datetime.now(datetime.timezone.utc).isoformat()
run = subprocess.run(base + ["shell", "am", "instrument", "-w", "-r", "-e", "class", ",".join("com.saldovault.app." + n for n in names), "com.saldovault.app.test/com.saldovault.app.VaultTestRunner"], capture_output=True, timeout=300)
(out / "instrumentation.log").write_bytes(run.stdout + run.stderr)
for folder in ["qa-credit", "qa-credit-journey"]:
    for name in adb("shell", "run-as", "com.saldovault.app", "find", "files/" + folder, "-type", "f").decode().splitlines():
        (out / (folder + "-" + pathlib.Path(name).name)).write_bytes(adb("exec-out", "run-as", "com.saldovault.app", "cat", name))
text = run.stdout.decode(errors="replace")
match = re.search(r"OK \((\d+) tests?\)", text)
dimensions = {p.name:struct.unpack(">II",p.read_bytes()[16:24]) for p in out.glob("*.png")}
geometry = bool(dimensions) and all((w > h) == (args.mode == "landscape") for w,h in dimensions.values())
result = {"mode":args.mode, "startUtc":start, "endUtc":datetime.datetime.now(datetime.timezone.utc).isoformat(), "classes":names, "tests":int(match[1]) if match else None, "passed":run.returncode == 0 and match is not None and geometry, "seconds":re.findall(r"Time: ([\d.]+)", text), "imageDimensions":dimensions, "geometryVerified":geometry}
(out / "result.json").write_text(json.dumps(result, indent=2))
print(json.dumps({k:v for k,v in result.items() if k != "imageDimensions"}), flush=True)
assert result["passed"] and result["tests"] == (83 if args.mode == "normal" else 11), "Native acceptance failed; preserve instrumentation and originals"
