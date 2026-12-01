"""Exercise the minified v24 UI from outside its process on a disposable emulator."""

import re
import subprocess
import time
import xml.etree.ElementTree as ET


PACKAGE = "com.saldovault.app"
DUMP = "/data/local/tmp/saldo-upgrade-window.xml"


def shell(*args, timeout=12):
    return subprocess.run(["adb", "shell", *args], text=True, capture_output=True,
                          check=True, timeout=timeout).stdout.strip()


def window():
    shell("uiautomator", "dump", DUMP)
    return ET.fromstring(shell("cat", DUMP))


def bounds(node):
    return tuple(map(int, re.findall(r"\d+", node.get("bounds", ""))))


def wait_for(description, selector):
    deadline = time.monotonic() + 45
    visible = []
    while time.monotonic() < deadline:
        try:
            tree = window()
            item = selector(tree)
            if item is not None:
                return item
            visible = [node.get("text") or node.get("content-desc") for node in tree.iter("node")
                       if node.get("package") == PACKAGE]
        except (subprocess.SubprocessError, ET.ParseError):
            pass
        time.sleep(0.25)
    raise RuntimeError(f"Published v24 fixture could not find {description}. Visible labels: "
                       + ", ".join(text for text in visible if text))


def label(tree, text):
    return next((node for node in tree.iter("node") if node.get("package") == PACKAGE
                 and node.get("enabled") == "true" and len(bounds(node)) == 4
                 and text in (node.get("text"), node.get("content-desc"))), None)


def tap(node):
    left, top, right, bottom = bounds(node)
    shell("input", "tap", str((left + right) // 2), str((top + bottom) // 2))


def click(text):
    def action(tree):
        node = label(tree, text)
        if node is None:
            return None
        parents = {child: parent for parent in tree.iter() for child in parent}
        target = node
        while target is not None and target.get("package") == PACKAGE:
            if target.get("clickable") == "true" and len(bounds(target)) == 4:
                return target
            target = parents.get(target)
        return node
    tap(wait_for(text, action))


def first_run_action(tree):
    for text in ("Not now", "Make entry effortless", "Create account"):
        node = label(tree, text)
        if node is not None:
            return node
    return None


def defer_setup(choice):
    for value in (choice.get("text"), choice.get("content-desc")):
        if value in ("Not now", "Make entry effortless"):
            # The sheet's accessibility dismiss action covers the window. Back dismisses the sheet itself.
            shell("input", "keyevent", "KEYCODE_BACK")
            return


def recorded_expense(tree):
    note = label(tree, "X")
    amount = label(tree, "\u2066-123.45 EGP\u2069")
    if note is not None and amount is not None and note.get("class") != "android.widget.EditText":
        return note
    return None


def edit(index, value):
    def field(tree):
        fields = sorted((node for node in tree.iter("node") if node.get("package") == PACKAGE
                         and node.get("class") == "android.widget.EditText"
                         and len(bounds(node)) == 4 and bounds(node)[3] - bounds(node)[1] >= 32),
                        key=lambda node: (bounds(node)[1], bounds(node)[0]))
        return fields[index] if len(fields) > index else None

    def focused(tree):
        node = field(tree)
        if node is not None and node.get("focused") == "true":
            return node
        return label(tree, "Cash") if label(tree, "Bank / debit") is not None else None

    for _ in range(3):
        prior_bounds = None

        def settled(tree):
            nonlocal prior_bounds
            node = field(tree)
            position = bounds(node) if node is not None else None
            unchanged = position == prior_bounds
            prior_bounds = position
            return node if unchanged else None

        tap(wait_for(f"settled editable field {index}", settled))
        node = wait_for(f"focused editable field {index}", focused)
        if node.get("class") == "android.widget.EditText":
            break
        # When the older dialog moves, a tap can open the adjacent account-type selector.
        shell("input", "keyevent", "KEYCODE_BACK")
    else:
        raise RuntimeError(f"Could not focus published v24 editable field {index}")

    existing = node.get("text", "")
    if existing and existing.isnumeric():
        shell("input", "keyevent", "KEYCODE_MOVE_END")
        shell("input", "keyevent", *(["KEYCODE_DEL"] * len(existing)))
    shell("input", "text", value.replace(" ", "%s"))

    entered = wait_for(f"typed fixture value in field {index}", lambda tree: typed(field(tree), value))
    if entered.get("text") == value + value:
        # A replayed input must be corrected before Save.
        shell("input", "keyevent", "KEYCODE_MOVE_END")
        shell("input", "keyevent", *(["KEYCODE_DEL"] * len(value)))
        wait_for(f"exact fixture value in field {index}", lambda tree: typed(field(tree), value, allow_repeat=False))
    if "mInputShown=true" in shell("dumpsys", "input_method"):
        shell("input", "keyevent", "KEYCODE_BACK")
        wait_for(f"form after closing the keyboard for field {index}", lambda tree: typed(field(tree), value, allow_repeat=False))


def typed(node, value, allow_repeat=True):
    if node is not None and (node.get("text") == value or allow_repeat and node.get("text") == value + value):
        return node
    return None


def launch_wallet():
    shell("input", "keyevent", "KEYCODE_WAKEUP")
    shell("input", "keyevent", "KEYCODE_MENU")
    print(shell("am", "start", "-W", "-n", PACKAGE + "/.MainActivity", timeout=30), flush=True)


def main(version=24):
    if shell("getprop", "ro.kernel.qemu") != "1" or shell("getprop", "ro.product.cpu.abi") != "x86_64":
        raise RuntimeError("A disposable x86_64 Android emulator is required")
    package = shell("dumpsys", "package", PACKAGE)
    if not re.search(rf"\bversionCode={version}\b", package):
        raise RuntimeError(f"Install the pinned version-code {version} APK on this emulator first")
    launch_wallet()
    try:
        choice = wait_for("first-run choice", first_run_action)
    except RuntimeError as failure:
        print(f"Retrying the first-run window: {failure}", flush=True)
        launcher = "com.google.android.apps.nexuslauncher"
        if f"Application Not Responding: {launcher}" in shell("dumpsys", "window", "windows"):
            print("Closing the disposable emulator's unresponsive Pixel Launcher.", flush=True)
            shell("am", "force-stop", launcher)
        launch_wallet()
        choice = wait_for("first-run choice after reactivation", first_run_action)
    defer_setup(choice)
    click("Create account")
    edit(0, "QA")
    edit(1, "1234.56")
    click("Save")
    wait_for("created account", lambda tree: label(tree, "QA"))
    click("Add entry")
    edit(0, "123.45")
    if version == 24:
        edit(1, "X")
    click("Save")
    if version == 24:
        wait_for("recorded expense", recorded_expense)
    else:
        wait_for("transaction editor dismissal", lambda tree: label(tree, "Accounts") if label(tree,"Add transaction") is None else None)
    print(f"Created the account and expense through the version-code {version} app.")


if __name__ == "__main__":
    main()
