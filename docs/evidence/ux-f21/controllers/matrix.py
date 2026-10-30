"""Sequential current-build ordinary input and measured viewport qualification."""
import hashlib
import json
from pathlib import Path
import subprocess
import sys

if sys.flags.optimize:raise SystemExit("Assertions required")
root=Path(__file__).resolve().parents[4]
cases=[("c70-en-dark-kbd","journey.py",["c70-en-dark-kbd","en","dark","1.0","false","standard","keyboard"]),
    ("c71-ar-light-kbd","journey.py",["c71-ar-light-kbd","ar","light","2.0","true","standard","keyboard"])]
index=72
for scale in ("1.0","2.0"):
    for language in ("en","ar"):
        for theme in ("dark","light"):
            label=f"c{index}-{language}-{theme}{100 if scale=='1.0' else 200}"
            cases.append((label,"journey.py",[label,language,theme,scale,str(theme=="light").lower()]))
            index+=1
cases += [("profile-compact-c80","profile.py",["compact","c80"]),("profile-landscape-c81","profile.py",["landscape","c81"])]
assert len(cases)==12 and len({row[0] for row in cases})==12 and index==80
if sys.argv[1:]==["--self-test"]:
    assert len([row for row in cases if row[1]=="journey.py" and row[2][-1]!="keyboard"])==8
    assert {tuple(row[2][1:4]) for row in cases[2:10]}=={(language,theme,scale) for language in ("en","ar") for theme in ("dark","light") for scale in ("1.0","2.0")}
    print("Twelve disjoint cases and complete eight-mode touch matrix verified; zero device calls")
    raise SystemExit(0)
assert not sys.argv[1:] and root==Path.cwd()
folder=root/"docs/evidence/ux-f21/matrix70";folder.mkdir(exist_ok=False)
sources=["docs/evidence/ux-f21/controllers/"+name for name in ("matrix.py","journey.py","profile.py")]
pins={name:hashlib.sha256((root/name).read_bytes()).hexdigest() for name in sources}
results=[]
(folder/"admission.json").write_text(json.dumps({"cases":cases,"pins":pins,"scope":"Current ordinary input matrix, separate from actual TalkBack62/63"},indent=2),encoding="utf8")
for label,producer,args in cases:
    assert all(hashlib.sha256((root/name).read_bytes()).hexdigest()==digest for name,digest in pins.items())
    with (folder/(label+".log")).open("xb") as log:
        completed=subprocess.run([sys.executable,"-X","utf8",str(root/"docs/evidence/ux-f21/controllers"/producer),*args],cwd=root,stdout=log,stderr=subprocess.STDOUT)
    results.append({"label":label,"exit":completed.returncode})
    (folder/"result.json").write_text(json.dumps({"status":"verified" if len(results)==len(cases) and all(row["exit"]==0 for row in results) else "failed" if completed.returncode else "active","cases":results},indent=2),encoding="utf8")
    assert completed.returncode==0,"Case failed; retain its durable recovery evidence: "+label
    print(label+" passed",flush=True)
assert all(hashlib.sha256((root/name).read_bytes()).hexdigest()==digest for name,digest in pins.items())
