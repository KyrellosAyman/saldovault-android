"""Guard the exact synthetic AVD before every QA operation; retain raw observations."""
from pathlib import Path
import hashlib
import json
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

if sys.flags.optimize:
    raise SystemExit("Assertions required")
ROOT = Path(__file__).resolve().parents[4]
EVIDENCE = ROOT / "docs/evidence/ux-f27"
SDK = Path(os.environ["LOCALAPPDATA"]) / "Android/Sdk"
ADB = SDK / "platform-tools/adb.exe"
SERIAL = "emulator-19020"
AVD = "SaldoVault_UXF27_Delivery_API36"
ENV = os.environ.copy()
ENV["ADB_SERVER_SOCKET"] = "tcp:127.0.0.1:5082"
ENV["JAVA_HOME"] = r"D:\_Personal_Apps\SaldoVault\toolchains\jdk-17.0.20.1+1"
ENV["PATH"] = ENV["JAVA_HOME"] + r"\bin;" + ENV["PATH"]


def raw(*args, serial=SERIAL):
    return subprocess.check_output([str(ADB), "-P", "5082", "-s", serial, *map(str, args)], env=ENV, timeout=180, stderr=subprocess.STDOUT)


def guard():
    assert raw("shell", "getprop", "ro.boot.qemu.avd_name").decode().strip() == AVD
    assert raw("shell", "getprop", "sys.boot_completed").decode().strip() == "1"


def adb(*args):
    guard()
    return raw(*args)


def capture(label):
    assert label.replace("-", "").isalnum()
    folder = EVIDENCE / label
    folder.mkdir(exist_ok=False)
    xml = adb("exec-out", "uiautomator", "dump", "/dev/tty")
    (folder / "native.xml").write_bytes(xml)
    png = adb("exec-out", "screencap", "-p")
    assert png.startswith(b"\x89PNG\r\n\x1a\n")
    (folder / "screen.png").write_bytes(png)
    (folder / "windows.txt").write_bytes(adb("shell", "dumpsys", "window"))
    tree = ET.fromstring(xml[xml.index(b"<?xml"):xml.rindex(b"</hierarchy>") + 12])
    for node in tree.iter("node"):
        text = node.get("text") or node.get("content-desc")
        if text:
            print(text, node.get("bounds"), "clickable=" + str(node.get("clickable")))


def tap(text):
    windows = adb("shell", "dumpsys", "window").decode()
    assert any("mCurrentFocus" in line and "com.saldovault.app" in line for line in windows.splitlines())
    xml = adb("exec-out", "uiautomator", "dump", "/dev/tty")
    tree = ET.fromstring(xml[xml.index(b"<?xml"):xml.rindex(b"</hierarchy>") + 12])
    parents = {child: parent for parent in tree.iter() for child in parent}
    matches = [node for node in tree.iter("node") if text in [node.get("text"), node.get("content-desc")]]
    assert len(matches) == 1, (text, len(matches))
    node = matches[0]
    while node.get("clickable") != "true":
        node = parents[node]
    assert node.get("enabled") == "true" and node.get("package") == "com.saldovault.app"
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    assert 0 <= x1 < x2 <= 540 and 0 <= y1 < y2 <= 1200
    print("OS tap", text, node.get("bounds"))
    adb("shell", "input", "tap", (x1 + x2) // 2, (y1 + y2) // 2)


if __name__ == "__main__":
    if sys.argv[1] == "install":
        assert raw("shell", "getprop", "ro.boot.qemu.avd_name", serial="127.0.0.1:19021").decode().strip() == AVD
        guard()
        subprocess.run([str(ADB), "-P", "5082", "disconnect", "127.0.0.1:19021"], env=ENV, check=True, timeout=30)
        identity = json.loads((EVIDENCE / "build-identity.json").read_text())
        findings = {}
        for abi, item in identity["candidates"].items():
            apk = ROOT / "app/build/ux-f27-downloads" / item["filename"]
            assert apk.stat().st_size == item["bytes"] < 150000000
            assert hashlib.sha256(apk.read_bytes()).hexdigest() == item["sha256"]
            badging = subprocess.check_output([str(SDK / "build-tools/36.0.0/aapt.exe"), "dump", "badging", str(apk)], env=ENV)
            (EVIDENCE / (abi + "-badging.txt")).write_bytes(badging)
            assert b"name='com.saldovault.app' versionCode='24' versionName='0.1.0-dev.24'" in badging
            signer = subprocess.check_output(["cmd.exe", "/d", "/c", str(SDK / "build-tools/36.0.0/apksigner.bat"), "verify", "--verbose", "--print-certs", str(apk)], env=ENV, timeout=90)
            (EVIDENCE / (abi + "-signature.txt")).write_bytes(signer)
            pin = identity["ownerCertificateSHA256"].replace(":", "").lower().encode()
            assert pin in signer.lower()
            findings[abi] = {"bytes": apk.stat().st_size, "sha256": item["sha256"], "packageVersionAndPinnedSigner": True}
            if abi == "x86_64":
                (EVIDENCE / "install.txt").write_bytes(adb("install", "-r", str(apk)))
        installed = adb("shell", "pm", "path", "com.saldovault.app").decode().strip().removeprefix("package:")
        installed_hash = adb("shell", "sha256sum", installed).decode().split()[0]
        assert installed_hash == identity["candidates"]["x86_64"]["sha256"]
        (EVIDENCE / "artifact-inspection.json").write_text(json.dumps({"findings": findings, "installedSha256": installed_hash, "avd": AVD, "serial": SERIAL}, indent=2))
        (EVIDENCE / "launch.txt").write_bytes(adb("shell", "am", "start", "-n", "com.saldovault.app/.MainActivity"))
        print("Both downloaded APK identities and signatures verified; signed x86 installed and launched")
    elif sys.argv[1] == "capture":
        capture(sys.argv[2])
    elif sys.argv[1] == "tap":
        tap(sys.argv[2])
    else:
        raise SystemExit("Unknown operation")
