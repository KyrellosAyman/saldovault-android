"""Require readable destination scope in the actual native CSV preview."""
import re
import sys
import xml.etree.ElementTree as ET

from owned import android

label = sys.argv[1]
assert re.fullmatch(r"[a-z0-9-]{1,32}", label)
android.capture(label)
raw = (android.EVIDENCE / label / "native.xml").read_bytes()
tree = ET.fromstring(raw[raw.index(b"<?xml"):raw.rindex(b"</hierarchy>") + 12])
texts = [node.get("text", "") for node in tree.iter("node")]
assert "Review CSV import" in texts
assert any("Account: Daily bank · البنك" in text for text in texts), "CSV preview omits the destination account"
assert any("Category: Food & dining" in text for text in texts), "CSV preview omits the destination category"
print("Native CSV preview exposes account and category scope")
