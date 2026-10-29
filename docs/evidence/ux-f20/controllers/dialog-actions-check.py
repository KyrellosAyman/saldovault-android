"""Check actual CSV dialog action bounds; parser failures do not qualify as intended reds."""
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

if sys.flags.optimize:raise SystemExit("Assertions required")
def disjoint(a,b):return a[2]<=b[0] or b[2]<=a[0] or a[3]<=b[1] or b[3]<=a[1]
assert disjoint((0,0,50,50),(0,50,50,100))
assert not disjoint((0,0,50,70),(0,50,50,100))
assert not disjoint((0,0,50,70),(10,10,20,20))
raw=Path(sys.argv[1]).read_bytes()
root=ET.fromstring(raw[raw.index(b"<?xml"):raw.rindex(b"</hierarchy>")+12])
parents={child:parent for parent in root.iter() for child in parent}
def action(labels):
    matches=[node for node in root.iter("node") if node.get("text") in labels]
    assert len(matches)==1,(labels,len(matches))
    node=matches[0]
    while not any(child.get("class")=="android.widget.Button" for child in node.iter("node")):
        node=parents[node]
    bounds=tuple(map(int,re.findall(r"\d+",node.get("bounds"))))
    assert bounds[2]-bounds[0]>=63 and bounds[3]-bounds[1]>=63,"Action below the owned emulator's48dp budget"
    return bounds
confirm=action(["Import reviewed rows","استيراد الصفوف المراجعة"])
cancel=action(["Cancel","إلغاء"])
assert disjoint(confirm,cancel),f"CSV primary and Cancel actions overlap: {confirm}, {cancel}"
print("Native CSV dialog actions are distinct and at least48dp",confirm,cancel)
