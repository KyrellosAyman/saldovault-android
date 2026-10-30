"""Requalify existing local-file touch, keyboard and profile journeys after the focus fix."""
from pathlib import Path
import hashlib
import json
import subprocess
import sys

if sys.flags.optimize:
    raise SystemExit("Assertions required")
root=Path(__file__).resolve().parents[4];controllers=Path(__file__).parent
cases=[]
for index,(language,theme,scale) in enumerate((language,theme,scale) for scale in ("1.0","2.0") for language in ("en","ar") for theme in ("dark","light")):
    cases.append((f"f23l{61+index}","local-journey-f23.py",[f"f23l{61+index}",language,theme,scale,str(theme=="light").lower()]))
cases.extend([("f23k69","local-journey-f23.py",["f23k69","en","dark","1.0","false","standard","keyboard"]),
              ("f23k70","local-journey-f23.py",["f23k70","ar","light","2.0","true","standard","keyboard"]),
              ("profile-compact-f23c71","local-profile-f23.py",["compact","f23c71"]),
              ("profile-landscape-f23c72","local-profile-f23.py",["landscape","f23c72"])])
assert len(cases)==len({row[0] for row in cases})==12
assert {tuple(row[2][1:4]) for row in cases[:8]}=={(language,theme,scale) for scale in ("1.0","2.0") for language in ("en","ar") for theme in ("dark","light")}
if sys.argv[1:]==["--self-test"]:
    for _,name,_ in cases:compile((controllers/name).read_text(encoding="utf8"),name,"exec")
    print("Complete eight-mode touch, two keyboard and two profile cases; existing producer syntax passes; zero device calls")
    raise SystemExit(0)
assert len(sys.argv)==1 and root==Path.cwd()
folder=root/"docs/evidence/ux-integration/local-matrix61";folder.mkdir(exist_ok=False)
(folder/"producer.py").write_bytes(Path(__file__).read_bytes())
pins={name:hashlib.sha256((controllers/name).read_bytes()).hexdigest() for name in ("local-journey-f23.py","local-profile-f23.py")}
results=[]
for label,producer,args in cases:
    assert all(hashlib.sha256((controllers/name).read_bytes()).hexdigest()==digest for name,digest in pins.items())
    with (folder/(label+".log")).open("xb") as log:
        completed=subprocess.run([sys.executable,"-X","utf8",str(controllers/producer),*args],cwd=root,stdout=log,stderr=subprocess.STDOUT)
    results.append({"label":label,"exit":completed.returncode})
    (folder/"result.json").write_text(json.dumps({"status":"verified" if len(results)==len(cases) and all(row["exit"]==0 for row in results) else "failed" if completed.returncode else "active","cases":results,"pins":pins},indent=2),encoding="utf8")
    assert completed.returncode==0,"Retain the failed case and its exact recovery: "+label
    print(label+" passed",flush=True)
