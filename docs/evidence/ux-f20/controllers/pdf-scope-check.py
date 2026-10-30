"""Read the actual native PDF and require the selected scope in its header."""
from pathlib import Path
import sys

import fitz
from owned import android

path = Path(sys.argv[1]).resolve()
assert path.is_relative_to(android.EVIDENCE.resolve()) and path.suffix == ".pdf"
with fitz.open(path) as pdf:
    text = "\n".join(page.get_text() for page in pdf)
header = text.split("Income:", 1)[0]
assert "Account: Daily bank" in header, "PDF header omits the selected account scope"
assert "Category: Food & dining" in header, "PDF header omits the selected category scope"
assert "Records: 1" in header, "PDF header omits the selected record count"
print("Actual native PDF header retains selected account, category and count")
