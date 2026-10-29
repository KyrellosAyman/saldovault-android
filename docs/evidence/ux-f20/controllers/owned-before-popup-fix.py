"""Reuse the guarded OS-input recorder with this ticket's distinct AVD and evidence."""
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(ROOT / "docs/evidence/ux-f27/controllers"))
import device as android

android.AVD = "SaldoVault_UXF20_Reports_API36"
android.EVIDENCE = ROOT / "docs/evidence/ux-f20"


def tree():
    raw = android.adb("exec-out", "uiautomator", "dump", "/dev/tty")
    return ET.fromstring(raw[raw.index(b"<?xml"):raw.rindex(b"</hierarchy>") + 12])


def tap_native(*, owner, text=None, resource_id=None):
    assert owner in ["com.saldovault.app", "com.google.android.documentsui", "com.android.printspooler"]
    assert (text is None) != (resource_id is None)
    windows = android.adb("shell", "dumpsys", "window").decode()
    assert any("mCurrentFocus" in line and owner in line for line in windows.splitlines())
    current = tree()
    parents = {child: parent for parent in current.iter() for child in parent}
    matches = [node for node in current.iter("node") if (text is not None and text in [node.get("text"), node.get("content-desc")]) or (resource_id is not None and node.get("resource-id") == resource_id)]
    assert len(matches) == 1, (text, resource_id, len(matches))
    node = matches[0]
    while node.get("clickable") != "true":
        node = parents[node]
    assert node.get("enabled") == "true" and node.get("package") == owner
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    width, height = map(int, re.search(r"Physical size: (\d+)x(\d+)", android.adb("shell", "wm", "size").decode()).groups())
    if int(current.get("rotation")) % 2:
        width, height = height, width
    assert 0 <= x1 < x2 <= width and 0 <= y1 < y2 <= height
    print("Observed OS tap", owner, text or resource_id, node.get("bounds"), flush=True)
    android.adb("shell", "input", "tap", (x1 + x2) // 2, (y1 + y2) // 2)


def scroll_app(direction):
    assert direction in ["up", "down"]
    windows = android.adb("shell", "dumpsys", "window").decode()
    assert any("mCurrentFocus" in line and "com.saldovault.app" in line for line in windows.splitlines())
    nodes = [node for node in tree().iter("node") if node.get("scrollable") == "true" and node.get("package") == "com.saldovault.app"]
    assert len(nodes) == 1, "Choose the specific nested scroll surface explicitly"
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", nodes[0].get("bounds")))
    x = (x1 + x2) // 2
    start, end = y2 - (y2 - y1) // 5, y1 + (y2 - y1) // 5
    if direction == "up":
        start, end = end, start
    print("Observed OS scroll", nodes[0].get("bounds"), direction, flush=True)
    android.adb("shell", "input", "swipe", x, start, x, end, 450)
