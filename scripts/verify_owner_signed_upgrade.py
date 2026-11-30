"""Verify a first-party signed upgrade on a disposable 16 KB Android emulator."""

import re
import subprocess
import time

from seed_published_android_wallet import PACKAGE, click, label, main as seed_wallet, shell, wait_for


def package_identity(version):
    description = shell("dumpsys", "package", PACKAGE)
    if not re.search(rf"\bversionCode={version}\b", description):
        raise RuntimeError(f"Expected installed SaldoVault version code {version}")
    identity = tuple(re.findall(r"^\s*(firstInstallTime|userId|appId)=(.+)$", description, re.M))
    if not any(key == "firstInstallTime" for key, _ in identity) or not any(
        key in ("userId", "appId") for key, _ in identity
    ):
        raise RuntimeError("Could not identify the original Android installation")
    return identity


def wallet_key_digest():
    result = shell("sha256sum", f"/data/user/0/{PACKAGE}/no_backup/database-key.v1")
    digest = result.split()[0]
    if not re.fullmatch(r"[0-9a-f]{64}", digest):
        raise RuntimeError("Could not read the wrapped wallet key digest")
    return digest


def start_as_root():
    for attempt in range(3):
        subprocess.run(["adb", "root"], check=True, timeout=15)
        subprocess.run(["adb", "wait-for-device"], check=True, timeout=20)
        if shell("id", "-u") == "0":
            return
        if attempt < 2:
            time.sleep(2)
    raise RuntimeError("This test requires the isolated emulator's userdebug adb")


def recovered_account(tree):
    visible_account = label(tree, "QA") is not None
    for node in tree.iter("node"):
        if node.get("package") != PACKAGE:
            continue
        text = " ".join(filter(None, (node.get("text"), node.get("content-desc"))))
        if re.search(r"(?<!\d)1,?111\.11 EGP", text) and (visible_account or "QA" in text):
            return node
    return None


def main():
    page_size = shell("getconf", "PAGE_SIZE")
    if shell("getprop", "ro.kernel.qemu") != "1" or shell("getprop", "ro.product.cpu.abi") != "x86_64":
        raise RuntimeError("A disposable x86_64 Android emulator is required")
    if page_size != "16384":
        raise RuntimeError(f"Expected 16384-byte Android pages, got {page_size}")
    if "package:" in shell("pm", "list", "packages", PACKAGE):
        raise RuntimeError("Start with a fresh disposable installation")
    print(f"Android reports {page_size}-byte pages", flush=True)
    old = "qa/baseline/SaldoVault-0.1.0-dev.24-x86_64-EMULATOR-TEST.apk"
    new = "qa/owner/SaldoVault-0.1.0-dev.26-x86_64-OWNER-TEST.apk"
    subprocess.run(["adb", "install", "--no-incremental", old], check=True, timeout=90)
    seed_wallet()
    start_as_root()
    key = wallet_key_digest()
    identity = package_identity(24)
    shell("logcat", "-c", "-b", "crash")
    subprocess.run(["adb", "install", "--no-incremental", "-r", new], check=True, timeout=90)
    if package_identity(26) != identity or wallet_key_digest() != key:
        raise RuntimeError("The update replaced the Android installation or its encrypted wallet key")
    for launch in ("upgrade", "cold restart"):
        shell("am", "force-stop", PACKAGE)
        shell("am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity", timeout=35)
        click("Accounts")
        wait_for("synthetic account QA with EGP 1,111.11", recovered_account)
        print(f"Verified the original EGP 1,111.11 balance after {launch}", flush=True)
    if f"Process: {PACKAGE}," in shell("logcat", "-b", "crash", "-d"):
        raise RuntimeError("SaldoVault crashed during the signed upgrade test")
    print("Verified exact owner-signed v24 to v26 update and cold launch with unchanged installation and wallet key.")


if __name__ == "__main__":
    main()
