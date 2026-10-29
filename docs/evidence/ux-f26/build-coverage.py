"""Build/check the static visual evidence index, without device calls or image copies."""
import copy
import datetime
import hashlib
import json
from pathlib import Path, PurePosixPath
import re
import subprocess
import sys
from PIL import Image

if sys.flags.optimize:raise SystemExit("Assertions required")
ROOT=Path(__file__).resolve().parents[3]
assert ROOT==Path.cwd()
BASE=ROOT/"docs/evidence/ux-f26"
HTML=ROOT/"docs/visual_coverage.html"
MARKER=r'(<script type="application/json" id="coverage-data">)(.*?)(</script>)'
def read(path):return json.loads((ROOT/path).read_bytes())
def sha(path):return hashlib.sha256(path.read_bytes()).hexdigest()
def local(name):
    assert isinstance(name,str) and name.startswith("docs/evidence/") and "\\" not in name and ":" not in name
    assert ".." not in PurePosixPath(name).parts and not PurePosixPath(name).is_absolute()
    path=ROOT/name
    assert path.resolve().is_relative_to(ROOT) and path.is_file()
    return path
def apk_pins(value):
    if "binaryScope" in value:
        return {"app":value["binaryScope"]["app"],"test":value["binaryScope"]["test"]}
    found={"app":set(),"test":set()}
    def visit(item):
        if isinstance(item,dict):
            for key,v in item.items():
                if key.endswith(".apk") and isinstance(v,str) and re.fullmatch(r"[a-f0-9]{64}",v):found["test" if "androidTest" in key else "app"].add(v)
                else:visit(v)
        elif isinstance(item,list):
            for v in item:visit(v)
    visit(value)
    assert all(len(v)==1 for v in found.values()),"Ambiguous/missing actual app/test APK pins"
    return {key:next(iter(v)) for key,v in found.items()}
def audit(data):
    assert len(data["features"])==27 and len({f["id"] for f in data["features"]})==27
    originals=set();primary=set()
    for feature in data["features"]:
        assert feature["remaining"] and feature["statesToReview"] and feature["owner"]
        for card in feature["screens"]:
            path=local(card["path"]);proof=local(card["proof"])
            assert sha(path)==card["sha256"] and sha(proof)==card["proofSha256"]
            with Image.open(path) as image:image.load();assert list(image.size)==card["pixels"]
            if card["kind"]=="native":assert apk_pins(read(card["proof"]))==card["apks"]
            else:assert card["kind"]=="browser" and card["apks"] is None
            assert card["language"] in ("en","ar") and card["theme"] in ("light","dark") and card["fontScale"] in (1.0,2.0)
            originals.add(card["path"])
            if card["classification"]=="Historical primary route":primary.add(card["path"])
    assert len(primary)==60 and len(data["primaryRoutes"])==15
    return {"features":27,"indexedCards":sum(len(f["screens"]) for f in data["features"]),"uniqueOriginals":len(originals),"historicalPrimaryOriginals":len(primary),"primaryRoutes":15}

if sys.argv[1:]:
    assert sys.argv[1:] in (["--check"],["--self-test"])
    data=read("docs/evidence/ux-f26/coverage.json");stats=audit(data)
    assert json.loads(re.search(MARKER,HTML.read_text(encoding="utf8"),re.S)[2])==data
    if sys.argv[1:]==["--self-test"]:
        for bad in ("../private.png","/absolute.png","docs/evidence/../private.png","https://example.org/a.png"):
            try:local(bad)
            except AssertionError:pass
            else:raise AssertionError("Unsafe image reference accepted")
        for key,value in (("sha256","0"*64),("proofSha256","0"*64),("apks",{"app":"0"*64,"test":"0"*64})):
            bad=copy.deepcopy(data);bad["features"][0]["screens"][0][key]=value
            try:audit(bad)
            except AssertionError:pass
            else:raise AssertionError("Altered original/proof/APK binding accepted")
        bad=copy.deepcopy(data);bad["features"].pop()
        try:audit(bad)
        except AssertionError:pass
        else:raise AssertionError("Incomplete feature inventory accepted")
        print("Actual index passes; four unsafe references and four altered-evidence/inventory controls refuse; zero device calls")
    print(json.dumps(stats));raise SystemExit(0)
assert len(sys.argv)==1
registerPath=ROOT/"features_progress.html"
register=json.loads(re.search(r'<script\b[^>]*id="feature-data"[^>]*>(.*?)</script>',registerPath.read_text(encoding="utf8"),re.S)[1])
inventory=read("docs/evidence/ux01-audit/inventory54.json")
matrix=read("docs/evidence/accessibility/pages-lazy243/result.json")
assert matrix["nativePassed"] and matrix["adbExit"]==0 and matrix["walletGuard"]["walletUnchanged"] and matrix["measuredViews"]==60 and not matrix["restorationErrors"]
subprocess.run(["git","diff","--quiet","HEAD","--","docs/evidence/accessibility/pages-lazy243"],check=True)
routes={"home":"home","stats":"stats","accounts":"accounts","more":"more","rates":"currencies-rates","settings":"settings","categories":"categories-icons","audit":"corrections-history","review":"review-inbox","bills":"recurring-expenses","budgets":"budgets","goals":"savings-goals","rules":"read-only-bank-messages","backup":"backup-restore","voice":"voice-diary"}
features=[]
for f in register["features"]:
    state=next(x for x in inventory["featureStates"] if x["feature"]==f["id"])
    owner=next(t for t in f["tickets"] if t["id"]==f["designTicket"])
    owned=[r["route"] for r in inventory["routes"] if f["id"] in r["features"]]
    row={"id":f["id"],"name":f["name"],"owner":f["designTicket"],"ownerStatusAtInventory":owner["status"],"routes":owned,"statesToReview":state["statesToReview"],"references":list(dict.fromkeys(owner.get("evidence",[])+state["evidence"]))[:12],"remaining":"Partial index. Unindexed empty, error, editor, dialog and current combined-build states remain explicit review work. Unindexed does not mean untested; each owner acceptance keeps its own scope.","screens":[]}
    if f["id"]=="F19":row["remaining"]="Accounts/goals primary frames do not verify wealth or reusable-plan editors. UX-F19/WEALTH-01 is underway in the other worktree; those new states remain unindexed."
    if f["id"] in ("F10","F11","F12"):row["remaining"]="Voice/settings primary frames do not verify recording/recovery states, acoustic accuracy, latency or physical microphones. Shared voice design work remains with its owner."
    if f["id"]=="F22":row["remaining"]="Disconnected backup primary frames only. Native Google registration, signed-in account, live copies/transfers and recovery remain deferred/blocked; a connected browser account is not native acceptance."
    if f["id"]=="F24":row["remaining"]="Settings primary frames only. Lock, encrypted recovery, masking and protected task snapshots require their owning evidence. Black protected frames are not readable-layout acceptance."
    if f["id"]=="F26":row["remaining"]="This external QA artifact has no new in-app route. All feature surfaces are inventoried, but the complete current-build state matrix, ARM/physical, pressure, minified runtime and release gates remain open."
    if f["id"]=="F27":row["remaining"]="Historical native Settings and actual published Development24 browser delivery evidence stay separate. They do not qualify a signed Development25 release or native update/recovery."
    features.append(row)
def add(feature,path,state,language,theme,font,proof,build,classification="Accepted journey sample",expected=None,kind="native"):
    p=local(path);q=local(proof)
    if expected is not None:assert sha(p)==expected,path
    with Image.open(p) as image:image.load();pixels=list(image.size)
    card={"path":path,"sha256":sha(p),"pixels":pixels,"state":state,"language":language,"theme":theme,"fontScale":font,"kind":kind,"classification":classification,"build":build,"proof":proof,"proofSha256":sha(q),"apks":apk_pins(read(proof)) if kind=="native" else None}
    next(f for f in features if f["id"]==feature)["screens"].append(card)
for filename,pixels in matrix["imageDimensions"].items():
    m=re.fullmatch(r"layout-(false|true)-(dark|light)-(.+)-2\.0\.png",filename);assert m
    route=next(key for key,value in routes.items() if value==m[3]);path="docs/evidence/accessibility/pages-lazy243/"+filename
    for feature in features:
        if route in feature["routes"]:add(feature["id"],path,route+" · primary route viewport", "ar" if m[1]=="true" else "en",m[2],2.0,"docs/evidence/accessibility/pages-lazy243/result.json","lazy-survey242 / pages-lazy243 · 420×960", "Historical primary route")
f16=read("docs/evidence/f16-recurring/os-aa4-root-visual-review01.json")
for language,theme,font in (("en","dark",1.0),("ar","light",2.0)):
    cell=next(c for c in f16["cells"] if c["language"]==language and c["theme"]==theme and float(c["fontScale"])==font)
    hashes=cell["originalPngsSha256"] if "originalPngsSha256" in cell else cell["reviewedOriginalPngsSha256"]
    for name,state in {"01-full-main-empty.png":"Recurring bills · empty list","02-create-ime-actions.png":"Create bill · keyboard and actions","05-partial-payment-saved.png":"Installment after partial payment","06-correction-saved.png":"Installment after correction"}.items():
        add("F16","docs/evidence/f16-recurring/"+cell["run"]+"/"+name,state,language,theme,font,"docs/evidence/f16-recurring/os-aa4-root-visual-review01.json","F16 os-aa4 · exact app/test pair in proof",expected=hashes[name])
for label,language,font in (("c70-en-dark-kbd","en",1.0),("c71-ar-light-kbd","ar",2.0)):
    path="docs/evidence/ux-f21/"+label+"-keyboard-next/screen.png";accepted=read("docs/evidence/ux-f21/acceptance89.json")
    add("F21",path,"Local recovery input · actual OS keyboard",language,"dark" if language=="en" else "light",font,"docs/evidence/ux-f21/"+label+"/admission.json","candidate68 production · exact runtime test in proof",expected=accepted["evidenceSha256"][path])
for language,theme in (("en","light"),("ar","dark")):
    path=f"docs/evidence/ux-f23/reader-final-normal09/{language}-{theme}-stopped.png"
    add("F23",path,"Stopped status after actual reader focus",language,theme,1.0,"docs/evidence/ux-f23/reader-final-normal09/admission.json","candidate95 / native96",expected=read("docs/evidence/ux-f23/acceptance96.json")["evidenceSha256"][path])
accepted=read("docs/evidence/ux-f25/acceptance22.json")
for run,language,theme,font,state in (("reader-schedule04","en","light",1.0,"popup"),("reader-schedule05","en","dark",2.0,"interval"),("reader-schedule05","ar","light",2.0,"validation"),("reader-schedule05","ar","dark",2.0,"enable")):
    path=f"docs/evidence/ux-f25/{run}/{language}-{theme}-{state}.png"
    add("F25",path,state+" · actual TalkBack",language,theme,font,f"docs/evidence/ux-f25/{run}/admission.json","candidate13 test / production06 bytes",expected=accepted["evidenceSha256"][path])
before=next(p for p in (ROOT/"docs/evidence/ux-f25/f25r11").rglob("*-failure.png"))
after=next(p for p in (ROOT/"docs/evidence/ux-f25/f25v12").rglob("*ar-dark-invalid-time.png"))
for p,packet,state,classification in ((before,"f25r11","Before · Enable clipped:39 of58px visible","Failed before control"),(after,"f25v12","After · complete error and Enable above navigation","Accepted after control")):
    path=p.relative_to(ROOT).as_posix();add("F25",path,state,"ar","dark",1.0,f"docs/evidence/ux-f25/{packet}/admission.json","Exact separate before/after app/test pairs in proof",classification,accepted["evidenceSha256"][path])
delivery=read("docs/evidence/ux-f27/acceptance.json");path="docs/evidence/ux-f27/release-final.jpg"
add("F27",path,"Published Development24 delivery page","en","light",1.0,"docs/evidence/ux-f27/acceptance.json","Published Development24 · browser only","Browser delivery sample",delivery["evidenceSha256"][path],"browser")
data={"schema":1,"builtAt":datetime.datetime.now().astimezone().isoformat(timespec="seconds"),"inventoryCommit":subprocess.check_output(["git","rev-parse","HEAD"],text=True).strip(),"registerSnapshotSha256":sha(registerPath),"staticOwnershipInventory":"docs/evidence/ux01-audit/inventory54.json","scope":"Historical native primary-route matrix plus explicitly scoped actual journey samples. This index does not requalify historical APKs as current or close the whole-screen/release matrix.","primaryRoutes":list(routes),"features":features}
stats=audit(data)
wire=json.dumps(data,ensure_ascii=False,indent=2).replace("<","\\u003c")
html=HTML.read_text(encoding="utf8");assert len(re.findall(MARKER,html,re.S))==1
HTML.write_text(re.sub(MARKER,lambda m:m[1]+"\n"+wire+"\n"+m[3],html,flags=re.S),encoding="utf8")
(BASE/"coverage.json").write_text(wire+"\n",encoding="utf8")
print(json.dumps(stats))
