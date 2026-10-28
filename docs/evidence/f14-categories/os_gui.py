"""Owned synthetic GUI evidence through Android OS input, without shared GUI ports."""
import json
import os
from pathlib import Path
import re
import shlex
import sys
import time
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / "scripts"))
import run_talkback_qa as transport

os.environ["ADB_SERVER_SOCKET"] = "tcp:127.0.0.1:18728"
transport.SERIAL = "127.0.0.1:18681"
transport.AVD = "SaldoVault_Categories_API36"


def bounds(value):
    match = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", value)
    if not match:
        raise ValueError("Malformed native bounds")
    left, top, right, bottom = map(int, match.groups())
    if right <= left or bottom <= top:
        raise ValueError("Empty native bounds")
    return left, top, right, bottom


class Device:
    def __init__(self, label):
        assert re.fullmatch(r"os-[a-z0-9-]{1,32}", label)
        self.label = label
        self.folder = ROOT / "docs/evidence/f14-categories" / label
        self.folder.mkdir(exist_ok=True)
        self.step = len(list(self.folder.glob("*.xml")))
        self.actions = self.folder / "actions.jsonl"

    def shell(self, *args):
        return transport.adb("shell", shlex.join(args))

    def record(self, action, **data):
        with self.actions.open("a", encoding="utf-8") as stream:
            stream.write(json.dumps({"action": action, **data}, ensure_ascii=False) + "\n")

    def observe(self):
        self.step += 1
        remote = "/sdcard/f14-" + self.label + ".xml"
        self.shell("uiautomator", "dump", remote)
        data = transport.adb("exec-out", "cat", remote)
        tree = ET.fromstring(data)
        (self.folder / f"{self.step:03d}.xml").write_bytes(data)
        self.tree = tree
        self.parents = {child: parent for parent in tree.iter() for child in parent}
        return tree

    def capture(self, name):
        assert re.fullmatch(r"[a-z0-9-]+", name)
        data = transport.adb("exec-out", "screencap", "-p")
        assert data.startswith(b"\x89PNG\r\n\x1a\n")
        with (self.folder / (name + ".png")).open("xb") as stream:
            stream.write(data)

    def tap(self, label, *, scroll=None, description=False, prefix=False, exclude_editable=False):
        for attempt in range(8):
            tree = self.observe()
            matches = []
            for node in tree.iter("node"):
                value = node.get("content-desc" if description else "text", "")
                if (value.startswith(label) if prefix else value == label) and not (exclude_editable and node.get("class") == "android.widget.EditText"):
                    target = node
                    while target.get("clickable") != "true" and target in self.parents:
                        target = self.parents[target]
                    if target.get("clickable") == "true":
                        matches.append(target)
            matches = list(dict.fromkeys(matches))
            if len(matches) == 1:
                target = matches[0]
                assert target.get("package") in ("com.saldovault.app", "com.google.android.documentsui", "com.android.permissioncontroller")
                left, top, right, bottom = bounds(target.get("bounds", ""))
                size = self.shell("wm", "size").decode("utf-8")
                width, height = map(int, re.findall(r"(\d+)x(\d+)", size)[-1])
                assert 0 <= left < right <= width and 0 <= top < bottom <= height
                self.shell("input", "tap", str((left + right) // 2), str((top + bottom) // 2))
                self.record("tap", label=label, bounds=[left, top, right, bottom], xml=f"{self.step:03d}.xml")
                return
            if len(matches) > 1:
                raise AssertionError("Ambiguous native action: " + label)
            if scroll:
                self.swipe(scroll)
        self.capture("missing-" + str(self.step))
        raise AssertionError("Native action unavailable: " + label)

    def swipe(self, direction):
        assert direction in ("down", "up")
        targets = [n for n in self.tree.iter("node") if n.get("scrollable") == "true"]
        assert targets, "No observed native scroll viewport"
        left, top, right, bottom = bounds(targets[0].get("bounds", ""))
        assert bottom - top > 80
        x = (left + right) // 2
        high, low = top + (bottom - top) // 5, bottom - (bottom - top) // 5
        self.shell("input", "swipe", str(x), str(low if direction == "down" else high), str(x), str(high if direction == "down" else low), "300")
        self.record("swipe", direction=direction, viewport=[left, top, right, bottom])

    def type(self, value):
        assert re.fullmatch(r"[A-Za-z0-9 ,.#_-]{1,60}", value)
        self.shell("input", "text", value.replace(" ", "%s"))
        self.record("text", value=value)

    def hide_keyboard(self):
        shown = self.shell("dumpsys", "input_method").decode("utf-8")
        assert "mInputShown=true" in shown, "Refuse Back without an observed IME"
        self.shell("input", "keyevent", "4")
        deadline = time.monotonic() + 10
        while "mInputShown=true" in self.shell("dumpsys", "input_method").decode("utf-8"):
            assert time.monotonic() < deadline, "IME did not close"
        self.record("hide-keyboard")


if __name__ == "__main__":
    assert bounds("[10,20][90,80]") == (10, 20, 90, 80)
    for invalid in ("[0,0][0,1]", "[0,0][-1,2]", "10,20,30,40", "[0,2][1,1]"):
        try:
            bounds(invalid)
        except ValueError:
            continue
        raise AssertionError("Invalid geometry accepted")
    print("Native bounds refusal checks passed; no device input sent")
