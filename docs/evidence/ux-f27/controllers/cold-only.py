"""Finish only cold readback; do not replay the completed confirmation/picker journey."""
import json
import time
import xml.etree.ElementTree as ET

import device

before_pid = device.adb("shell", "pidof", "com.saldovault.app").decode().strip()
device.adb("shell", "am", "force-stop", "com.saldovault.app")
device.adb("shell", "am", "start", "-n", "com.saldovault.app/.MainActivity")
deadline = time.monotonic() + 60
attempts = 0
while True:
    raw = device.adb("exec-out", "uiautomator", "dump", "/dev/tty")
    tree = ET.fromstring(raw[raw.index(b"<?xml"):raw.rindex(b"</hierarchy>") + 12])
    texts = [node.get("text") for node in tree.iter("node")]
    attempts += 1
    if "Create your first account. Your records stay on this device." in texts or time.monotonic() >= deadline:
        break
assert "Create your first account. Your records stay on this device." in texts
assert "No entries for this period." in texts
after_pid = device.adb("shell", "pidof", "com.saldovault.app").decode().strip()
assert before_pid and after_pid and before_pid != after_pid
device.capture("cold-empty-wallet")
for name, expected in [("restore-empty-secret", "Enter a recovery secret of at least 12 characters."), ("replace-confirmation", "Replace local records?"), ("picker-cancelled", "Restore local copy · replaces records")]:
    raw = (device.EVIDENCE / name / "native.xml").read_bytes()
    tree = ET.fromstring(raw[raw.index(b"<?xml"):raw.rindex(b"</hierarchy>") + 12])
    assert expected in [node.get("text") for node in tree.iter("node")]
picker = (device.EVIDENCE / "backup-picker/native.xml").read_bytes()
assert b"com.google.android.documentsui" in picker
raw = (device.EVIDENCE / "secret-cleared/native.xml").read_bytes()
tree = ET.fromstring(raw[raw.index(b"<?xml"):raw.rindex(b"</hierarchy>") + 12])
assert all(not node.get("text") for node in tree.iter("node") if node.get("class") == "android.widget.EditText")
(device.EVIDENCE / "native-journey.json").write_text(json.dumps({"artifact": "Downloaded owner-signed Development24 x86_64", "avd": device.AVD, "confirmationAndPicker": "Original OS journey completed empty-secret rejection, replacement confirmation Cancel, Choose backup to actual DocumentsUI, picker cancellation and secret clearance; original images/XML retained", "originalAttempt": "journey-before-cold-fix.py failed only at immediate post-start home assertion; not promoted to a passing full invocation", "coldOnly": {"beforePid": before_pid, "afterPid": after_pid, "polls": attempts, "emptyAccountAndEntryMarkers": True}, "financialScope": "No account, entry or restore file selected; observed empty-wallet markers, not full encrypted-wallet fingerprint", "visualScope": "Signed app secure-window frames are protected and excluded; native labels/windows and actual release browser are separate evidence", "notTested": ["Upgrade from another build", "Restoring an archive", "Wrong-secret/corrupt archive cryptography", "Phone or ARM runtime", "Native full accessibility matrix"]}, indent=2) + "\n")
print("Original completed picker/cancel cases independently checked; separate cold readback passes", before_pid, after_pid)
