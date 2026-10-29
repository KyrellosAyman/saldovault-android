"""Requalify existing local-file touch, keyboard and profile journeys after the focus fix."""
from pathlib import Path
import hashlib
import json
import subprocess
import sys
import types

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
    profile=controllers/"local-profile-f23.py";source=profile.read_text(encoding="utf8")
    assert source.count("profile,prefix=sys.argv[1:]")==1
    calls=[]
    def refuse(*args,**kwargs):calls.append(args);raise AssertionError("Device call during profile prelude")
    stub=types.ModuleType("f21_device");stub.android=types.SimpleNamespace(adb=refuse);stub.ROOT=root;stub.tree=refuse;stub.NativeTreeUnavailable=RuntimeError
    sys.modules["f21_device"]=stub
    scope={"__file__":str(profile),"__name__":"profile_import_smoke"}
    exec(compile(source.split("profile,prefix=sys.argv[1:]")[0],str(profile),"exec"),scope)
    assert scope["Path"] is Path and not calls
    print("Complete eight-mode touch, two keyboard and two profile cases; actual profile prelude resolves imports; zero device calls")
    raise SystemExit(0)
resume=sys.argv[1:]==["--resume"]
assert (len(sys.argv)==1 or resume) and root==Path.cwd()
folder=root/"docs/evidence/ux-integration"/("local-matrix62" if resume else "local-matrix61");folder.mkdir(exist_ok=False)
(folder/"producer.py").write_bytes(Path(__file__).read_bytes())
pins={name:hashlib.sha256((controllers/name).read_bytes()).hexdigest() for name in ("local-journey-f23.py","local-profile-f23.py")}
results=[]
if resume:
    prior=json.loads((folder.parent/"local-matrix61/result.json").read_text(encoding="utf8"))
    assert prior["status"]=="active" and prior["pins"]["local-journey-f23.py"]==pins["local-journey-f23.py"]
    fix=json.loads((folder.parent/"profile-import-fix.json").read_text(encoding="utf8"))
    assert fix["afterSha256"]==pins["local-profile-f23.py"] and fix["actualPreludeExecuted"] and fix["deviceCalls"]==0
    assert 0<len(prior["cases"])<8 and [row["label"] for row in prior["cases"]]==[row[0] for row in cases[:len(prior["cases"])]]
    for row in prior["cases"]:
        assert row["exit"]==0
        case=root/"docs/evidence/ux-f23"/row["label"]
        result=json.loads((case/"result.json").read_text(encoding="utf8"));admission=json.loads((case/"admission.json").read_text(encoding="utf8"));guard=json.loads((case/"wallet-guard.json").read_text(encoding="utf8"))
        assert result["status"]=="verified" and result["nativeReleased"] and not result["cleanupErrors"]
        assert guard["before"]==guard["after"]=="7b6a1ecb0ecd956aea204c1cfd580efe848232a301e63cf13f593990c05b38cf"
        assert all(hashlib.sha256((root/name).read_bytes()).hexdigest()==digest for name,digest in admission["pins"].items())
        results.append(row)
    (folder/"resume-admission.json").write_text(json.dumps({"completedUnreplayed":results,"prior":"local-matrix61/result.json","profileFix":"profile-import-fix.json","remaining":[row[0] for row in cases[len(results):]]},indent=2),encoding="utf8")
for label,producer,args in cases[len(results):]:
    assert all(hashlib.sha256((controllers/name).read_bytes()).hexdigest()==digest for name,digest in pins.items())
    with (folder/(label+".log")).open("xb") as log:
        completed=subprocess.run([sys.executable,"-X","utf8",str(controllers/producer),*args],cwd=root,stdout=log,stderr=subprocess.STDOUT)
    results.append({"label":label,"exit":completed.returncode})
    (folder/"result.json").write_text(json.dumps({"status":"verified" if len(results)==len(cases) and all(row["exit"]==0 for row in results) else "failed" if completed.returncode else "active","cases":results,"pins":pins},indent=2),encoding="utf8")
    assert completed.returncode==0,"Retain the failed case and its exact recovery: "+label
    print(label+" passed",flush=True)
