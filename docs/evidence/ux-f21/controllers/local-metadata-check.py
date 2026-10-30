"""Check native local-archive metadata against the actually produced encrypted file."""
import json
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

if sys.flags.optimize:raise SystemExit("Assertions required")
xml,archive,language=sys.argv[1:];assert language in ("en","ar")
raw=Path(xml).read_bytes();tree=ET.fromstring(raw[raw.index(b"<?xml"):raw.rindex(b"</hierarchy>")+12])
texts=[n.get("text","") for n in tree.iter("node")]
label="آخر تجهيز:" if language=="ar" else "Last prepared:"
matching=[text for text in texts if label in text]
assert len(matching)==1,"Expected one truthful last-prepared archive summary; observed "+str(len(matching))
value=matching[0].translate(str.maketrans("٠١٢٣٤٥٦٧٨٩","0123456789"))
value=re.sub("[,٬\u2066-\u2069]","",value)
info=json.loads(Path(archive).read_text(encoding="utf-8"))
assert re.search(r"(?<!\d)"+str(info["bytes"])+r"(?!\d)",value),"Actual encrypted archive byte size missing"
assert ("بايت" if language=="ar" else "bytes") in value
assert re.search(r"(?<!\d)2026(?!\d)",value),"Prepared date missing"
print("Native prepared date and exact encrypted archive size are visible")
