"""Reuse the guarded OS-input recorder with this ticket's distinct AVD and evidence."""
from pathlib import Path
import re
import sys
import uuid
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(ROOT / "docs/evidence/ux-f27/controllers"))
import device as android

android.AVD = "SaldoVault_UXF20_Reports_API36"
android.EVIDENCE = ROOT / "docs/evidence/ux-f20"


class NativeTreeUnavailable(RuntimeError):
    pass

def tree():
    raw = android.adb("exec-out", "uiautomator", "dump", "/dev/tty")
    if b"<?xml" not in raw or b"</hierarchy>" not in raw:
        path=android.EVIDENCE/("tree-unavailable-"+uuid.uuid4().hex+".txt")
        with path.open("xb") as output:output.write(raw)
        if b"null root node" in raw:
            raise NativeTreeUnavailable(str(path))
        raise RuntimeError("Unrecognized native tree output retained: "+str(path))
    return ET.fromstring(raw[raw.index(b"<?xml"):raw.rindex(b"</hierarchy>") + 12])


def focused_window(windows, owner):
    focus = re.search(r"^\s*mCurrentFocus=Window\{([0-9a-f]+)\b", windows, re.MULTILINE)
    assert focus, "No focused native window"
    headers = list(re.finditer(r"^\s*Window #\d+ Window\{([0-9a-f]+)\b", windows, re.MULTILINE))
    matches = [index for index, item in enumerate(headers) if item.group(1) == focus.group(1)]
    assert len(matches) == 1, "Focused window identity is ambiguous"
    index = matches[0]
    block = windows[headers[index].start():headers[index + 1].start() if index + 1 < len(headers) else len(windows)]
    assert re.search(r"\bpackage=" + re.escape(owner) + r"\s", block), "Focused window belongs to another package"
    return focus.group(1)


def display_size(raw, rotation):
    physical=re.search(r"Physical size: (\d+)x(\d+)",raw)
    assert physical, "Unrecognized display dimensions"
    override=re.search(r"Override size: (\d+)x(\d+)",raw)
    width,height=map(int,(override or physical).groups())
    assert width>0 and height>0 and rotation in (0,1,2,3)
    return (height,width) if rotation%2 else (width,height)


def tap_native(*, owner, text=None, resource_id=None):
    assert owner in ["com.saldovault.app", "com.google.android.documentsui", "com.android.printspooler"]
    assert (text is None) != (resource_id is None)
    windows = android.adb("shell", "dumpsys", "window").decode()
    window_id = focused_window(windows, owner)
    current = tree()
    parents = {child: parent for parent in current.iter() for child in parent}
    matches = [node for node in current.iter("node") if (text is not None and text in [node.get("text"), node.get("content-desc")]) or (resource_id is not None and node.get("resource-id") == resource_id)]
    assert len(matches) == 1, (text, resource_id, len(matches))
    node = matches[0]
    while node.get("clickable") != "true":
        parent = parents.get(node)
        assert parent is not None, "No observed clickable ancestor or supported adapter row"
        # shortcut: only the observed Save as PDF adapter row is supported; extend after another verified provider needs it.
        if owner == "com.android.printspooler" and text == "Save as PDF" and parent.get("class") == "android.widget.ListView" and parent.get("focused") == "true" and parent.get("enabled") == "true":
            break
        node = parent
    assert node.get("enabled") == "true" and node.get("package") == owner
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    width,height=display_size(android.adb("shell","wm","size").decode(),int(current.get("rotation")))
    assert 0 <= x1 < x2 <= width and 0 <= y1 < y2 <= height
    assert focused_window(android.adb("shell", "dumpsys", "window").decode(), owner) == window_id
    print("Observed OS tap", owner, text or resource_id, node.get("bounds"), flush=True)
    android.adb("shell", "input", "tap", (x1 + x2) // 2, (y1 + y2) // 2)


def scroll_app(direction):
    assert direction in ["up", "down"]
    windows = android.adb("shell", "dumpsys", "window").decode()
    window_id = focused_window(windows, "com.saldovault.app")
    nodes = [node for node in tree().iter("node") if node.get("scrollable") == "true" and node.get("package") == "com.saldovault.app"]
    assert len(nodes) == 1, "Choose the specific nested scroll surface explicitly"
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", nodes[0].get("bounds")))
    x = (x1 + x2) // 2
    start, end = y2 - (y2 - y1) // 5, y1 + (y2 - y1) // 5
    if direction == "up":
        start, end = end, start
    assert focused_window(android.adb("shell", "dumpsys", "window").decode(), "com.saldovault.app") == window_id
    print("Observed OS scroll", nodes[0].get("bounds"), direction, flush=True)
    android.adb("shell", "input", "swipe", x, start, x, end, 450)
