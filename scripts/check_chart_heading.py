"""Check chart paint against native heading bounds, using synthetic QA captures."""
import sys
if sys.flags.optimize:
    raise RuntimeError("Assertions must remain enabled")
import argparse
import io
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path
from PIL import Image

p = argparse.ArgumentParser(description=__doc__)
p.add_argument("image", type=Path)
p.add_argument("ui", type=Path)
p.add_argument("--heading", required=True)
p.add_argument("--color", default="d9b76a")
p.add_argument("--expect-overlap", action="store_true")
p.add_argument("--output", type=Path, required=True)
a = p.parse_args()
assert not a.output.exists() and re.fullmatch(r"[0-9a-fA-F]{6}", a.color)
nodes = [n for n in ET.parse(a.ui).getroot().iter() if n.get("text") == a.heading]
assert len(nodes) == 1, "Expected exactly one native heading"
match = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", nodes[0].get("bounds", ""))
assert match, "Heading must have valid nonnegative native bounds"
b = list(map(int, match.groups()))
image = Image.open(io.BytesIO(a.image.read_bytes())).convert("RGB")
assert len(b) == 4 and 0 <= b[0] < b[2] <= image.width and 0 <= b[1] < b[3] <= image.height
color = tuple(bytes.fromhex(a.color))
count = sum(image.getpixel((x, y)) == color for y in range(b[1], b[3]) for x in range(b[0], b[2]))
passed = (count > 0) if a.expect_overlap else (count == 0)
result = {"image": str(a.image), "ui": str(a.ui), "headingBounds": b, "color": a.color,
          "chartPixelsInsideHeading": count, "expectedOverlap": a.expect_overlap, "passed": passed}
a.output.write_text(json.dumps(result, indent=2) + "\n", encoding="utf8")
print(json.dumps(result))
if not passed:
    raise SystemExit("Chart paint does not meet the expected heading boundary")
