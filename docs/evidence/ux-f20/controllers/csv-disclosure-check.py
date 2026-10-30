"""Native acceptance for concise CSV guidance; run on the visible expanded import section."""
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
assert any(text in ["CSV format", "تنسيق CSV"] for text in texts), "CSV format disclosure missing; raw specification is shown by default"
assert not any(text.startswith("UTF-8 · date, type, amount") for text in texts), "Technical CSV format must be optional"
print("Concise native CSV guidance passes")
