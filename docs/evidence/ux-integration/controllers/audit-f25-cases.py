"""Independently audit native packets; preserve their actual source and APK scopes."""
from copy import deepcopy
import hashlib
from io import BytesIO
import json
from pathlib import Path
import sys
from PIL import Image
if sys.flags.optimize:raise SystemExit("Assertions required")
ROOT=Path(__file__).resolve().parents[4]
sys.path.insert(0,str(ROOT/"docs/evidence/ux-f21/controllers"))
from native_log import require_pass
METHODS={
    "defaultScheduleShowsNextRunAndOptionalIntervalInFourModes":("design",20),
    "scheduleValidationStaysLocalInFourModes":("validation",12),
    "queuedStatusRejectsStaleAndFinishedWorkInFourModes":("generation",12),
}
FLAGS={"design":["ordinarySingleTabToInterval","defaultIntervalHidden","customOffResetsOne"],"validation":["invalidTimeStayedLocal","zeroIntervalStayedLocal","normalizedDigitsReachedConnectionGuard","noWorkCreated"],"generation":["staleEarlierWorkIgnored","unknownGenerationChecking","finishedWorkExcluded"]}
def modes(rows,kind,font):
    assert len(rows)==4 and {(r["language"],r["theme"]) for r in rows}=={(language,theme) for language in ("en","ar") for theme in ("dark","light")}
    for r in rows:
        assert r["fontScale"]==float(font) and all(r[flag] is True for flag in FLAGS[kind])
        if kind=="design":assert r["nextScheduleTimeMillis"]>0 and r["notificationsEnabled"] is False and r["nextBounds"]["valid"] is True and r["keyboardBounds"]["valid"] is True
        if kind=="design" and "inputModeSetup" in r:
            setup=r["inputModeSetup"]
            assert setup["requestFocusFromTouch"] is True and setup["touchModeAfter"] is False
            assert setup["alreadyFocused"] is True or setup["requestFocusAccepted"] is True
            assert r["ordinaryTabExitToWifi"] is True and r["exitBounds"]["valid"] is True
            assert r["exitBounds"]["imeBottom"]==0 and r["exitBounds"]["imeWindows"]==0
            assert r["keyboardBounds"]["imeBottom"]>0 and r["keyboardBounds"]["imeWindows"]==1
        if kind=="generation":assert r["currentNext"]>0
def packet(label):
    folder=ROOT/"docs/evidence/ux-f25"/label;r=json.loads((folder/"result.json").read_bytes());a=json.loads((folder/"admission.json").read_bytes())
    assert r["status"]=="verified" and r["nativeReleased"] is True and r["exactWalletPreserved"] is True and r["error"] is None and not r["cleanup"]
    require_pass((folder/"instrumentation.txt").read_bytes());require_pass((folder/"before-readback.txt").read_bytes());require_pass((folder/"after-readback.txt").read_bytes())
    before=json.loads((folder/"before-wallet.json").read_bytes());after=json.loads((folder/"after-wallet.json").read_bytes())
    assert before==after and before["fingerprint"]=="7b6a1ecb0ecd956aea204c1cfd580efe848232a301e63cf13f593990c05b38cf"
    kind,count=METHODS[r["method"]];assert a["method"]==r["method"] and a["font"]==r["requestedFont"]
    rows=[];images=0
    for name,digest in r["originals"].items():
        raw=(folder/"originals"/name).read_bytes();assert hashlib.sha256(raw).hexdigest()==digest
        if name.endswith(".png"):
            with Image.open(BytesIO(raw)) as image:image.load();assert list(image.size)==a["pixels"]
            images+=1
        elif name.endswith("-result.json"):rows.append(json.loads(raw))
        else:raise AssertionError("Unexpected accepted original: "+name)
    assert images==count and len(rows)==1;modes(rows[0],kind,a["font"])
    return {"label":label,"kind":kind,"font":a["font"],"pixels":a["pixels"],"modes":4,"pngs":images,"pins":a["pins"],"nativeLogSha256":hashlib.sha256((folder/"instrumentation.txt").read_bytes()).hexdigest()}
if sys.argv[1:]==["--self-test"]:
    for label in ("f25g05","f25g06","f25v12","f25v13","f25q09","f25q10"):packet(label)
    folder=ROOT/"docs/evidence/ux-f25/f25g05/originals/qa-f25-design";positive=json.loads(next(folder.glob("*-result.json")).read_bytes());modes(positive,"design","1.0")
    negatives=[]
    r=deepcopy(positive);r[0]["ordinarySingleTabToInterval"]=False;negatives.append(r)
    r=deepcopy(positive);r[0]["keyboardBounds"]["valid"]=False;negatives.append(r)
    r=deepcopy(positive);r[0]["nextScheduleTimeMillis"]=0;negatives.append(r)
    r=deepcopy(positive);r[0]["fontScale"]=2;negatives.append(r)
    negatives+=[positive[:3],positive[:3]+[deepcopy(positive[0])]]
    for r in negatives:
        try:modes(r,"design","1.0")
        except AssertionError:pass
        else:raise AssertionError("Invalid native mode packet accepted")
    latest=json.loads(next((ROOT/"docs/evidence/ux-f25/f25c16/originals/qa-f25-design").glob("*-result.json")).read_bytes());modes(latest,"design","1.0")
    for key,value in [("ordinaryTabExitToWifi",False),("inputModeSetup",dict(latest[0]["inputModeSetup"],touchModeAfter=True)),("exitBounds",dict(latest[0]["exitBounds"],imeWindows=1))]:
        changed=deepcopy(latest);changed[0][key]=value
        try:modes(changed,"design","1.0")
        except AssertionError:pass
        else:raise AssertionError("Invalid current keyboard acceptance admitted")
    print("Six historical packets/88 PNGs and current keyboard shape accepted; nine altered-mode refusals; no device calls")
else:
    label,*cases=sys.argv[1:];assert label.startswith("matrix-audit") and cases
    out=ROOT/"docs/evidence/ux-f25"/(label+".json")
    with out.open("x",encoding="utf8") as target:json.dump({"status":"verified","producerSha256":hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),"cases":[packet(case) for case in cases],"scope":"Exact recorded native build scopes; no current-source, Google, acoustic or release inference"},target,indent=2)
    print("Native packets independently audited:",len(cases))
