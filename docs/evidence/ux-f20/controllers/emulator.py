"""Provision only the isolated release-guidance QA device."""
from pathlib import Path
import json
import os
import socket
import subprocess
import sys

if sys.flags.optimize:
    raise SystemExit("Assertions required")
root = Path(__file__).resolve().parents[4]
evidence = root / "docs/evidence/ux-f20"
sdk = Path(os.environ["LOCALAPPDATA"]) / "Android/Sdk"
name = "SaldoVault_UXF20_Reports_API36"
folder = Path(r"D:/_Personal_Apps/SaldoVault/avds") / (name + ".avd")
descriptor = Path.home() / ".android/avd" / (name + ".ini")
assert not folder.exists() and not descriptor.exists()
for port in [5082, 19020, 19021]:
    with socket.socket() as probe:
        probe.bind(("127.0.0.1", port))
env = os.environ.copy()
env["JAVA_HOME"] = r"D:\_Personal_Apps\SaldoVault\toolchains\jdk-17.0.20.1+1"
env["PATH"] = env["JAVA_HOME"] + r"\bin;" + env["PATH"]
env["ADB_SERVER_SOCKET"] = "tcp:127.0.0.1:5082"
env["ANDROID_ADB_SERVER_PORT"] = "5082"
env["ANDROID_SERIAL"] = "emulator-19020"
with (evidence / "emulator-create.log").open("wb") as log:
    subprocess.run(["cmd.exe", "/d", "/c", str(sdk / "cmdline-tools/latest/bin/avdmanager.bat"), "create", "avd", "-n", name, "-k", "system-images;android-36;google_apis;x86_64", "-p", str(folder)], input=b"no\n", env=env, stdout=log, stderr=subprocess.STDOUT, timeout=120, check=True)
config = folder / "config.ini"
changes = {"hw.lcd.width": "540", "hw.lcd.height": "1200", "hw.lcd.density": "210", "hw.ramSize": "2048", "hw.cpu.ncore": "2", "hw.keyboard": "yes", "disk.dataPartition.size": "6G", "showDeviceFrame": "no", "fastboot.forceColdBoot": "yes"}
lines = [line for line in config.read_text().splitlines() if line.split("=", 1)[0] not in changes]
config.write_text("\n".join(lines + [k + "=" + v for k, v in changes.items()]) + "\n")
subprocess.run([str(sdk / "platform-tools/adb.exe"), "-P", "5082", "start-server"], check=True, env=env, timeout=30)
devices = subprocess.check_output([str(sdk / "platform-tools/adb.exe"), "-P", "5082", "devices"], env=env)
assert not any(b"\tdevice" in line or b"\toffline" in line for line in devices.splitlines())
command = [str(sdk / "emulator/emulator.exe"), "-avd", name, "-port", "19020", "-no-window", "-no-audio", "-no-snapshot", "-no-boot-anim", "-gpu", "software", "-no-metrics", "-memory", "2048", "-cores", "2"]
with (evidence / "emulator-start.log").open("wb") as log:
    process = subprocess.Popen(command, env=env, stdout=log, stderr=subprocess.STDOUT, creationflags=subprocess.CREATE_NO_WINDOW)
(evidence / "emulator.json").write_text(json.dumps({"avd": name, "root": str(folder), "descriptor": str(descriptor), "pid": process.pid, "command": command, "serial": "emulator-19020", "adbServerPort": 5082, "fixture": "Fresh synthetic device; no existing wallet or AVD modified."}, indent=2) + "\n")
print("Owned emulator launched", process.pid)
