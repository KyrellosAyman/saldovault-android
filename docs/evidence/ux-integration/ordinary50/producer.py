"""Run the finite F23 ordinary-input matrix through the existing guarded producer."""
from pathlib import Path
import hashlib
import json
import subprocess
import sys

if sys.flags.optimize:
    raise SystemExit("Assertions required")
root=Path(__file__).resolve().parents[4]
cases=[("f23-p50","pending","1.0"),("f23-p51","pending","2.0"),
       ("f23-p52","pending","2.0","landscape"),("f23-p53","pending","2.0","compact"),
       ("f23-s54","stopping","1.0"),("f23-s55","stopping","2.0"),
       ("f23-c56","cancel","1.0"),("f23-n57","connection","1.0"),
       ("f23-n58","connection","2.0"),("f23-v59","choices","1.0"),("f23-v60","choices","2.0")]
assert len(cases)==len({c[0] for c in cases})==11
assert all(len(c[0])+len("-before")<=24 for c in cases)
producer=Path(__file__).with_name("backup-baseline.py")
if sys.argv[1:]==["--self-test"]:
    subprocess.run([sys.executable,str(producer),"--self-test"],check=True,cwd=root)
    print("Eleven unique bounded cases; existing producer refusal controls pass; no device calls")
    raise SystemExit(0)
assert len(sys.argv)==1 and root==Path.cwd()
folder=root/"docs/evidence/ux-integration/ordinary50";folder.mkdir(exist_ok=False)
(folder/"producer.py").write_bytes(Path(__file__).read_bytes())
build=json.loads((root/"docs/evidence/ux-integration/candidate47/result.json").read_text(encoding="utf8"))
assert build["exit"]==0 and build["sourcesUnchanged"]
assert all(hashlib.sha256((root/name).read_bytes()).hexdigest()==digest for name,digest in build["sources"].items())
results=[]
for case in cases:
    subprocess.run([sys.executable,str(producer),*case],check=True,cwd=root)
    result=json.loads((root/"docs/evidence/ux-f23"/case[0]/"result.json").read_text(encoding="utf8"))
    assert result["status"]=="verified" and result["exactWalletPreserved"] and not result["cleanup"]
    results.append({"case":case,"result":"docs/evidence/ux-f23/"+case[0]+"/result.json"})
    (folder/"result.json").write_text(json.dumps({"build":"candidate47/result.json","completed":results,"expected":len(cases)},indent=2),encoding="utf8")
print("All eleven F23 ordinary-input cases verified",flush=True)
