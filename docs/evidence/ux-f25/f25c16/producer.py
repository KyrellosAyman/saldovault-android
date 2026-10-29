"""Run the existing synthetic backup UI contracts with exact wallet and APK guards."""
import hashlib
from io import BytesIO
import json
from pathlib import Path
import re
import sys
from PIL import Image

if sys.flags.optimize:
    raise SystemExit("Assertions required")
ROOT=Path(__file__).resolve().parents[4]
sys.path.insert(0,str(ROOT/"docs/evidence/ux-f21/controllers"))
from f21_device import android
from native_log import require_pass

METHODS={
    "design":"defaultScheduleShowsNextRunAndOptionalIntervalInFourModes",
    "validation":"scheduleValidationStaysLocalInFourModes",
    "generation":"queuedStatusRejectsStaleAndFinishedWorkInFourModes",
}
EXPECTED="7b6a1ecb0ecd956aea204c1cfd580efe848232a301e63cf13f593990c05b38cf"
if sys.argv[1:]==["--self-test"]:
    assert len(set(METHODS.values()))==3
    require_pass(b"OK (1 test)\nINSTRUMENTATION_CODE: -1\n")
    for bad in (b"FAILURES!!!",b"Caused by: cleanup",b"Suppressed: cleanup",b"TimeoutException"):
        try:require_pass(b"OK (1 test)\nINSTRUMENTATION_CODE: -1\n"+bad)
        except AssertionError:pass
        else:raise AssertionError("Late failure accepted")
    print("Three schedule design contracts and late-failure refusal controls pass; no device calls")
    raise SystemExit(0)

label,method,scale,*profile=sys.argv[1:]
assert re.fullmatch(r"[a-z][a-z0-9-]{1,20}",label) and method in METHODS and scale in ("1.0","2.0")
assert profile in ([],["landscape"],["compact"])
pixels=(1200,540) if profile==["landscape"] else (420,900) if profile else (540,1200)
android.EVIDENCE=ROOT/"docs/evidence/ux-f25"
folder=android.EVIDENCE/label;folder.mkdir(parents=True,exist_ok=False)
(folder/"producer.py").write_bytes(Path(__file__).read_bytes())
android.guard()
def journal_absent():
    assert not any(n.startswith("qa-backup-controls-preimage") for n in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().split())
def invoke(identity,label):
    raw=android.adb("shell","am","instrument","-w","-r","-e","class","com.saldovault.app."+identity,"-e","evaluationLabel",label,"com.saldovault.app.test/com.saldovault.app.VaultTestRunner")
    return raw
def wallet(when):
    name=label+"-"+when;assert len(name)<=24
    raw=invoke("LocalizationWalletPhase#captureCurrentWalletReadOnly",name)
    (folder/(when+"-readback.txt")).write_bytes(raw);require_pass(raw)
    raw=android.adb("exec-out","run-as","com.saldovault.app","cat","files/qa-f02-"+name+"-wallet.json")
    (folder/(when+"-wallet.json")).write_bytes(raw)
    value=json.loads(raw);assert value["fingerprint"]==EXPECTED
    return value
def inventory():
    names=android.adb("shell","run-as","com.saldovault.app","ls","-1","files").decode().splitlines()
    return {d+"/"+n for d in ("qa-f25-design",) if d in names for n in android.adb("shell","run-as","com.saldovault.app","ls","-1","files/"+d).decode().splitlines() if n.endswith((".png","-layout.json","-keyboard-focus.json","-keyboard-native.txt","-stopped-observation.json","-result.json","-failure.json"))}

journal_absent()
assert android.adb("shell","settings","get","secure","enabled_accessibility_services").decode().strip()=="null"
assert android.adb("shell","wm","size").decode().strip()=="Physical size: 540x1200"
assert android.adb("shell","wm","density").decode().strip()=="Physical density: 210"
font=android.adb("shell","settings","get","system","font_scale").decode().strip();assert font=="1.0"
pins={name:hashlib.sha256((ROOT/name).read_bytes()).hexdigest() for name in ["docs/evidence/ux-integration/controllers/f25-cases.py","app/src/main/java/com/saldovault/app/IntegrationPages.kt","app/src/main/java/com/saldovault/app/VaultModel.kt","app/src/androidTest/java/com/saldovault/app/BackupScheduleDesignTest.kt","app/src/androidTest/java/com/saldovault/app/BackupFixturePreimage.kt","app/build/intermediates/apk/debug/app-x86_64-debug.apk","app/build/intermediates/apk/androidTest/debug/app-debug-androidTest.apk"]}
for name,digest in pins.items():
    if name.endswith(".apk"):
        package="com.saldovault.app.test" if "androidTest" in name else "com.saldovault.app"
        installed=android.adb("shell","pm","path",package).decode().strip().removeprefix("package:")
        assert android.adb("shell","sha256sum",installed).decode().split()[0]==digest
before=wallet("before");originals=inventory()
(folder/"admission.json").write_text(json.dumps({"method":METHODS[method],"font":scale,"pixels":pixels,"pins":pins},indent=2),encoding="utf8")
released=True;error=None;cleanup=[];exported={};after=None
try:
    android.adb("shell","settings","put","system","font_scale",scale)
    if profile:
        target="x".join(map(str,pixels))
        android.adb("shell","wm","size",target)
        assert "Override size: "+target in android.adb("shell","wm","size").decode()
    released=False
    raw=invoke("BackupScheduleDesignTest#"+METHODS[method],label)
    (folder/"instrumentation.txt").write_bytes(raw)
    released=re.search(rb"INSTRUMENTATION_CODE: -?\d+",raw) is not None
    require_pass(raw)
except BaseException as failure:
    error=repr(failure)
finally:
    if released:
        try:
            android.adb("shell","settings","put","system","font_scale",font)
            assert android.adb("shell","settings","get","system","font_scale").decode().strip()==font
        except BaseException as failure:cleanup.append(repr(failure))
        if profile:
            try:
                android.adb("shell","wm","size","reset")
                assert android.adb("shell","wm","size").decode().strip()=="Physical size: 540x1200"
            except BaseException as failure:cleanup.append(repr(failure))
        try:
            journal_absent()
            after=wallet("after");assert after==before
            new_originals=inventory()-originals
            assert all("-"+scale+"-" in name for name in new_originals),"Native producer font scale differs from the request"
            for name in sorted(new_originals):
                raw=android.adb("exec-out","run-as","com.saldovault.app","cat","files/"+name)
                if name.endswith(".png"):
                    with Image.open(BytesIO(raw)) as image:image.load();assert image.size==pixels
                elif name.endswith(".json"):json.loads(raw)
                else:assert name.endswith("-keyboard-native.txt") and "com.saldovault.app.MainActivity" in raw.decode("utf8")
                target=folder/"originals"/name;target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(raw)
                exported[name]=hashlib.sha256(raw).hexdigest()
            assert all(hashlib.sha256((ROOT/name).read_bytes()).hexdigest()==digest for name,digest in pins.items())
            assert android.adb("shell","settings","get","system","font_scale").decode().strip()==font
            if not error:
                expected={"design":20,"validation":12,"generation":12}[method]
                if method=="stopping":
                    observed=[json.loads((folder/"originals"/n).read_bytes()) for n in exported if n.endswith("-stopped-observation.json","-result.json","-failure.json")]
                    assert len(observed)==4 and all(r["modelStopped"] and r["fullyVisible"] and r["fontScale"]==float(scale) and r["testScrollOrFocusActions"]==0 for r in observed)
                if method=="pending":
                    layouts=[json.loads((folder/"originals"/n).read_bytes()) for n in exported if n.endswith("-layout.json")]
                    assert len(layouts)==4 and all(not r["overflow"] and r["lastLineReachable"] and r["actionsFullyVisibleAndDisjoint"] and r["ordinaryKeyboardCancelVerified"] and r["ordinaryKeyboardOpenerRestored"] and r["ordinaryKeyboardNextBackupActionVerified"] for r in layouts)
                    expected+=sum(r["scrolled"] for r in layouts)
                assert sum(n.endswith(".png") for n in exported)==expected
        except BaseException as failure:cleanup.append(repr(failure))
    else:cleanup.append("Native terminal unresolved; private durable recovery retained")
    (folder/"result.json").write_text(json.dumps({"status":"verified" if not error and not cleanup else "failed","method":METHODS[method],"requestedFont":scale,"nativeReleased":released,"error":error,"cleanup":cleanup,"exactWalletPreserved":after==before,"originals":exported,"scope":"Backup schedule design with delayed owned WorkManager jobs; no live Google, recurrence, acoustic or final release acceptance"},indent=2),encoding="utf8")
assert not error and not cleanup,(error,cleanup)
print(label+": native contract passes; exact wallet/font restored; "+str(sum(n.endswith(".png") for n in exported))+" decoded PNG originals",flush=True)
