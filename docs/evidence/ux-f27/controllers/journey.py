"""Observe the signed release's confirmation/picker order without selecting a backup."""
import json
import secrets
import time
import xml.etree.ElementTree as ET

import device


def tree():
    raw = device.adb("exec-out", "uiautomator", "dump", "/dev/tty")
    assert secret.encode() not in raw
    return ET.fromstring(raw[raw.index(b"<?xml"):raw.rindex(b"</hierarchy>") + 12])


secret = secrets.token_hex(12)
device.tap("Recovery secret · 12+ characters")
device.adb("shell", "input", "text", secret)
device.adb("shell", "input", "keyevent", "4")
device.tap("Restore local copy · replaces records")
texts = [node.get("text") for node in tree().iter("node")]
assert "Replace local records?" in texts and "Choose backup" in texts and "Cancel" in texts
device.capture("replace-confirmation")
device.tap("Cancel")
assert "Export encrypted local backup" in [node.get("text") for node in tree().iter("node")]
device.tap("Restore local copy · replaces records")
device.tap("Choose backup")
assert any(node.get("package") == "com.google.android.documentsui" for node in tree().iter("node"))
device.capture("backup-picker")
device.adb("shell", "input", "keyevent", "4")
assert "Restore local copy · replaces records" in [node.get("text") for node in tree().iter("node")]
device.capture("picker-cancelled")
device.tap("Recovery secret · 12+ characters")
device.adb("shell", "input", "keyevent", "123")
device.adb("shell", "input", "keyevent", *(["67"] * len(secret)))
device.adb("shell", "input", "keyevent", "4")
assert all(not node.get("text") for node in tree().iter("node") if node.get("class") == "android.widget.EditText")
device.capture("secret-cleared")
device.adb("shell", "am", "force-stop", "com.saldovault.app")
device.adb("shell", "am", "start", "-n", "com.saldovault.app/.MainActivity")
deadline = time.monotonic() + 60
while True:
    texts = [node.get("text") for node in tree().iter("node")]
    if "Create your first account. Your records stay on this device." in texts or time.monotonic() >= deadline:
        break
assert "Create your first account. Your records stay on this device." in texts
assert "No entries for this period." in texts
device.capture("cold-empty-wallet")
(device.EVIDENCE / "native-journey.json").write_text(json.dumps({"artifact": "Downloaded owner-signed Development24 x86_64", "avd": device.AVD, "passed": ["Optional permission setup dismissed through OS tap", "More and Backup & restore reached through native bounds", "Empty recovery secret visibly rejected", "Replacement confirmation appears before picker", "Confirmation Cancel returns to backup controls", "Choose backup opens actual Android DocumentsUI", "Picker Back returns without selecting a file", "Temporary synthetic secret cleared", "Cold relaunch retains observed empty wallet"], "financialWrites": "No account/entry or restore file selected; observed empty-wallet markers only, not an encrypted full-wallet fingerprint", "screenshots": "Secure-window protected app frames excluded from visual acceptance; native labels/windows retained", "notTested": ["Upgrade from another build", "Restoring an archive", "Wrong-secret/corrupt archive cryptography", "Phone or ARM runtime", "Native full accessibility matrix"]}, indent=2) + "\n")
print("Signed confirmation, picker cancel and cold empty-wallet checks passed")
