"""Collect this explicit completed native backup phase, without UI input."""
import hashlib
import io
import json
import pathlib
import re
import sys

from PIL import Image, ImageDraw

if sys.flags.optimize:
    raise SystemExit("Run without -O: evidence assertions are required")
sys.path.insert(0, "scripts")
from run_talkback_qa import adb

p = pathlib.Path("docs/evidence/clean01-cache")
accepted = json.loads((p / "normal-green-03.json").read_text(encoding="utf-8"))
assert accepted["all_passed"] and accepted["expected"] == accepted["completed_cases"] == 109
old = pathlib.Path("docs/evidence/clean01-download")
baseline = json.loads((old / "images-before-03.json").read_text(encoding="utf-8"))["directories"]
for row in json.loads((old / "images-normal-03.json").read_text(encoding="utf-8"))["images"]:
    path = pathlib.PurePosixPath(row["path"])
    baseline[path.parts[-2]].append(path.name)
for row in json.loads(pathlib.Path("docs/evidence/clean01-restore-staging/images-normal-02.json").read_text(encoding="utf-8"))["images"]:
    path = pathlib.PurePosixPath(row["path"])
    baseline[path.parts[-2]].append(path.name)
for row in json.loads(pathlib.Path("docs/evidence/clean01-create/images-normal-01.json").read_text(encoding="utf-8"))["images"]:
    path = pathlib.PurePosixPath(row["path"])
    baseline[path.parts[-2]].append(path.name)
assert sum(len(set(v)) for v in baseline.values()) == 426
pattern = re.compile(r"[a-f0-9]{8}-1\.0-(?:ar|en)-(?:dark|light)(?:-(?:off|review|confirm|running|stopping))?\.png")
assert pattern.fullmatch("1234abcd-1.0-ar-light.png")
assert pattern.fullmatch("1234abcd-1.0-en-dark-running.png")
assert not pattern.fullmatch("../1234abcd-1.0-en-dark.png")
rows, counts, copied = [], {}, {}
for directory, prior in baseline.items():
    names = adb("exec-out", "run-as", "com.saldovault.app", "ls", "-1", "files/" + directory).decode().splitlines()
    fresh = sorted(set(names) - set(prior))
    counts[directory], copied[directory] = len(fresh), []
    for name in fresh:
        assert pattern.fullmatch(name), (directory, name)
        data = adb("exec-out", "run-as", "com.saldovault.app", "cat", f"files/{directory}/{name}")
        assert data[:8] == b"\x89PNG\r\n\x1a\n"
        native = Image.open(io.BytesIO(data)); native.load()
        assert native.width >= 500 and native.height >= 1000
        target = p / "images-normal-03" / directory / name
        target.parent.mkdir(parents=True, exist_ok=True)
        assert not target.exists()
        target.write_bytes(data)
        rows.append({"path": target.as_posix(), "bytes": len(data), "sha256": hashlib.sha256(data).hexdigest()})
        copied[directory].append(target)
assert counts == {"qa09-schedule": 4, "qa09-pending": 8, "qa09-controls": 8, "qa09-connect": 4, "qa09-privacy": 4}, counts
(p / "images-normal-03.json").write_text(json.dumps({
    "baseline": "Prior A inventory plus A28/B28/C28; no other completed run added files in these named backup image directories before current109.",
    "baseline_files": sum(len(set(v)) for v in baseline.values()), "current_counts": counts,
    "images": rows, "scope": "Current109/109 normal-font native images; visual review pending."
}, indent=2) + "\n", encoding="utf-8")
out = pathlib.Path("D:/_Personal_Apps/SaldoVault/artifacts/clean01-cache-visuals")
out.mkdir(exist_ok=True)
sheets = []
for directory, paths in copied.items():
    for offset in range(0, len(paths), 4):
        group = paths[offset:offset + 4]
        sheet = Image.new("RGB", (1080, 2480), "#202020"); draw = ImageDraw.Draw(sheet)
        for i, path in enumerate(group):
            native = Image.open(path); native.thumbnail((540, 1200))
            x, y = (i % 2) * 540, (i // 2) * 1240
            draw.text((x + 8, y + 8), path.name, fill="white"); sheet.paste(native, (x, y + 40))
        destination = out / f"{directory}-{offset // 4 + 1:02}.png"
        assert not destination.exists()
        sheet.save(destination)
        sheets.append({"sheet": str(destination), "images": [v.as_posix() for v in group]})
(p / "visual-sheets-03.json").write_text(json.dumps(sheets, indent=2) + "\n", encoding="utf-8")
print(json.dumps({"images": len(rows), "counts": counts, "sheets": [v["sheet"] for v in sheets]}))
