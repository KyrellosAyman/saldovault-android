"""Reuse the existing pinned offline build inputs in this isolated worktree."""
from pathlib import Path
import hashlib
import json
import subprocess
import sys

if sys.flags.optimize:
    raise SystemExit("Assertions required")
root = Path(__file__).resolve().parents[4]
assert root == Path.cwd()
pins = json.loads((root / "docs/evidence/ux01-audit/pinned-cache04.json").read_text())
source = Path(pins["readOnlySource"])
target = root / "app/build/generated/speechAssets"
for item in pins["files"]:
    path = source / item["file"]
    assert path.stat().st_size == item["bytes"]
    data = path.read_bytes()
    assert hashlib.sha256(data).hexdigest() == item["sha256"]
    output = target / item["file"]
    assert not output.exists()
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_bytes(data)
    assert hashlib.sha256(output.read_bytes()).hexdigest() == item["sha256"]
(root / "local.properties").write_text("sdk.dir=C:/Users/User/AppData/Local/Android/Sdk\n")
assert not any(line.startswith("S:") for line in subprocess.check_output(["subst"], text=True).splitlines())
subprocess.run(["subst", "S:", str(root)], check=True)
(root / "docs/evidence/ux-f20/pinned-inputs.json").write_text(json.dumps({"sourceReadOnly": str(source), "files": pins["files"], "allCopiedHashesVerified": True, "worktree": str(root), "shortDrive": "S:"}, indent=2) + "\n")
print("Nine already-pinned inputs copied and verified; S: owns this worktree")
