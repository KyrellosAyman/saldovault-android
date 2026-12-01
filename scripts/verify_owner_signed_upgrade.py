"""Verify first-party signed builds on disposable x86_64 Android emulators."""

import argparse
import re
import subprocess
import sys
import time

from seed_published_android_wallet import PACKAGE, bounds, click, first_run_action, label, launch_wallet, shell, tap, wait_for, window
from seed_published_android_wallet import main as seed_signed_wallet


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


def recovered_account(tree, account="QA", amount=r"1,?111\.11 EGP"):
    visible_account = label(tree, account) is not None
    for node in tree.iter("node"):
        if node.get("package") != PACKAGE:
            continue
        text = " ".join(filter(None, (node.get("text"), node.get("content-desc"))))
        normalized = text.translate(str.maketrans("٠١٢٣٤٥٦٧٨٩", "0123456789"))
        if re.search(r"(?<!\d)" + amount, normalized) and (visible_account or account in text):
            return node
    return None


def android_page_size():
    try:
        return shell("getconf", "PAGE_SIZE")
    except subprocess.CalledProcessError as failure:
        if failure.returncode != 127:
            raise
    sizes = set(re.findall(r"^KernelPageSize:\s+(\d+) kB$", shell("cat", "/proc/self/smaps"), re.M))
    if len(sizes) != 1:
        raise RuntimeError(f"No single kernel page size was reported: {sorted(sizes)}")
    return str(int(sizes.pop()) * 1024)


def encrypted_wallet():
    path = f"/data/user/0/{PACKAGE}/databases/saldovault.db"
    for _ in range(25):
        try:
            size = int(shell("stat", "-c", "%s", path))
            if size > 0:
                magic = subprocess.check_output(["adb", "exec-out", "head", "-c", "16", path], timeout=12)
                if len(magic) != 16 or magic == b"SQLite format 3\0":
                    raise RuntimeError("Expected an encrypted native wallet header")
                return shell("pidof", PACKAGE), wallet_key_digest()
        except subprocess.CalledProcessError:
            pass
        time.sleep(1)
    raise RuntimeError("The app did not initialize its encrypted database")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("page_size", choices=("4096", "16384"))
    parser.add_argument("check", choices=("startup", "native-startup", "upgrade", "recovery", "legacy-upgrade"))
    parser.add_argument("--version-code", type=int, default=26)
    args = parser.parse_args()
    if shell("getprop", "ro.kernel.qemu") != "1" or shell("getprop", "ro.product.cpu.abi") != "x86_64":
        raise RuntimeError("A disposable x86_64 Android emulator is required")
    page_size = android_page_size()
    if page_size != args.page_size:
        raise RuntimeError(f"Expected {args.page_size}-byte Android pages, got {page_size}")
    if "package:" in shell("pm", "list", "packages", PACKAGE):
        raise RuntimeError("Start with a fresh disposable installation")
    shell("settings", "put", "global", "stay_on_while_plugged_in", "7")
    print(f"Android reports {page_size}-byte pages", flush=True)
    new = f"qa/owner/SaldoVault-0.1.0-dev.{args.version_code}-x86_64-OWNER-TEST.apk"
    shell("logcat", "-c", "-b", "crash")
    if args.check == "recovery":
        subprocess.run(["adb", "install", "--no-incremental", new], check=True, timeout=90)
        package_identity(args.version_code)
        verify_local_recovery(args.version_code)
        return
    if args.check in ("startup", "native-startup"):
        subprocess.run(["adb", "install", "--no-incremental", new], check=True, timeout=90)
        start_as_root()
        launch_wallet()
        if args.check == "startup":
            wait_for("initial SaldoVault setup", first_run_action)
        identity = package_identity(args.version_code)
        pid, key = encrypted_wallet()
        shell("am", "force-stop", PACKAGE)
        launch_wallet()
        if args.check == "startup":
            wait_for("SaldoVault setup after cold restart", first_run_action)
        new_pid, restored_key = encrypted_wallet()
        if package_identity(args.version_code) != identity or restored_key != key or new_pid == pid:
            raise RuntimeError("Fresh wallet identity changed on cold restart")
        if "Wallet initialization unavailable" in shell("logcat", "-d", "-s", "SaldoVault:W"):
            raise RuntimeError("The application's wallet initialization logged a failure")
        assert_no_app_crash()
        print("Minified owner-signed native database startup passed with the same wallet key in a new process.")
        return
    previous_version = 26 if args.version_code >= 27 and args.check != "legacy-upgrade" else 24
    previous = ("qa/baseline/SaldoVault-0.1.0-dev.26-x86_64-OWNER-TEST.apk" if previous_version == 26
                else "qa/baseline/SaldoVault-0.1.0-dev.24-x86_64-EMULATOR-TEST.apk")
    subprocess.run(["adb", "install", "--no-incremental", previous], check=True, timeout=90)
    seed_signed_wallet(previous_version)
    start_as_root()
    key = wallet_key_digest()
    identity = package_identity(previous_version)
    verify_balance("baseline")
    shell("logcat", "-c", "-b", "crash")
    subprocess.run(["adb", "install", "--no-incremental", "-r", new], check=True, timeout=90)
    if package_identity(args.version_code) != identity or wallet_key_digest() != key:
        raise RuntimeError("The update replaced the Android installation or its encrypted wallet key")
    for launch in ("upgrade", "cold restart"):
        verify_balance(launch)
    assert_no_app_crash()
    print(f"Verified exact owner-signed v{previous_version} to v{args.version_code} update and cold launch with unchanged installation and wallet key.")


def verify_balance(launch):
    shell("am", "force-stop", PACKAGE)
    print(shell("am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity", timeout=35), flush=True)
    click("Accounts")
    wait_for("synthetic account QA with EGP 1,111.11", recovered_account)
    print(f"Verified the original EGP 1,111.11 balance after {launch}", flush=True)


def assert_no_app_crash():
    if f"Process: {PACKAGE}," in shell("logcat", "-b", "crash", "-d"):
        raise RuntimeError("SaldoVault crashed during the signed runtime test")


def click_scrolling(text):
    width, height = map(int, re.findall(r"(\d+)x(\d+)", shell("wm", "size"))[-1])
    for _ in range(8):
        node = label(window(), text)
        if node is not None and 0 < bounds(node)[3] - bounds(node)[1]:
            tap(node)
            return
        shell("input", "swipe", str(width // 2), str(height * 73 // 100), str(width // 2), str(height * 31 // 100), "300")
    raise RuntimeError(f"Cannot find {text} in the wallet")


def picker_click(text):
    def document_label(tree):
        return next((node for node in tree.iter("node") if "documentsui" in node.get("package", "")
                     and text in (node.get("text"), node.get("content-desc")) and len(bounds(node)) == 4), None)
    tap(wait_for(text, document_label))


def dismiss_first_run_sheet():
    def current_action(tree):
        for text in ("Not now", "Close sheet", "More"):
            item = label(tree, text)
            if item is not None:
                return item
        return None

    for _ in range(4):
        action = wait_for("first-run sheet or normal navigation", current_action)
        text = action.get("text") or action.get("content-desc")
        if text == "More":
            return
        if text == "Not now":
            click("Not now")
        else:
            shell("input", "keyevent", "KEYCODE_BACK")
        time.sleep(0.4)
    wait_for("normal navigation after first-run access setup", lambda tree: label(tree, "More"))


def verify_local_recovery(version_code):
    import hashlib
    from pathlib import Path

    fixture = Path("docs/evidence/fixtures/dev9-second-device.svbackup")
    assert hashlib.sha256(fixture.read_bytes()).hexdigest() == "6bad4d7b49bff0aa4aec68132912aef7bff6c278b573b109d66b0454f3e38933"
    shell("cmd", "connectivity", "airplane-mode", "enable")
    shell("svc", "wifi", "disable")
    shell("svc", "data", "disable")
    start_as_root()
    launch_wallet()
    dismiss_first_run_sheet()
    key = wallet_key_digest()
    fixture_name = "saldo-qa-recovery.svbackup"
    subprocess.run(["adb", "push", str(fixture), f"/sdcard/Download/{fixture_name}"], check=True, timeout=30)
    click("More")
    click_scrolling("Backup & restore")
    click_scrolling("Recovery secret · 12+ characters")
    shell("input", "text", "Synthetic%srecovery%s2026")
    if "mInputShown=true" in shell("dumpsys", "input_method"):
        shell("input", "keyevent", "KEYCODE_BACK")
    click_scrolling("Restore local copy · replaces records")
    click("Choose backup")
    try:
        picker_click("Show roots")
    except RuntimeError as failure:
        if label(window(), "Choose backup") is None:
            raise
        print(f"Reactivating the confirmation button: {failure}", flush=True)
        click("Choose backup")
        picker_click("Show roots")
    picker_click("Downloads")
    picker_click(fixture_name)
    wait_for("return to the app from the document picker", backup_page)
    show_recovered_euro_account()
    shell("am", "force-stop", PACKAGE)
    launch_wallet()
    show_recovered_euro_account()
    if wallet_key_digest() != key:
        raise RuntimeError("The recovery replaced the fresh installation's wrapped wallet key")
    original = shell("find", f"/data/user/0/{PACKAGE}/no_backup/voice", "-name", "*.pcm.aes").splitlines()
    if len(original) != 1 or shell("stat", "-c", "%s", original[0]) != "64028":
        raise RuntimeError("The restored original audio was not retained as a sealed local file")
    assert_no_app_crash()
    print(f"The exact signed v{version_code} APK restored EUR 975 through Android's document picker and kept its independent key and sealed original audio.")


def backup_page(tree):
    return next((node for text in ("Backup & restore", "النسخ والاستعادة") if (node := label(tree, text)) is not None), None)


def show_recovered_euro_account():
    tap(wait_for("Accounts tab", lambda tree: next((node for text in ("Accounts", "الحسابات") if (node := label(tree, text)) is not None), None)))
    wait_for("independently recovered account and EUR 975", lambda tree: recovered_account(tree, "Recovery Euro", r"975(?:\.0+)? EUR"))


if __name__ == "__main__":
    try:
        main()
    except Exception:
        for command in (("logcat", "-b", "crash", "-d", "-t", "100"), ("dumpsys", "activity", "activities")):
            try:
                diagnostic = shell(*command)
                print("\n".join(diagnostic.splitlines()[-100:]), flush=True)
            except (subprocess.SubprocessError, OSError):
                pass
        raise
