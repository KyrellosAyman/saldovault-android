"""Run one explicit CSV acceptance stage; refuse replay of a stage that may have posted money."""
import hashlib
import json
from pathlib import Path
import re
import sys
import time
import traceback
from owned import android, ROOT, tree, tap_native, scroll_app, NativeTreeUnavailable, focused_window

label,phase=sys.argv[1:]
assert re.fullmatch(r"f20-csv[0-9]{2}",label)
phases=["prepare","invalid","first","duplicate","blocked","separate"]
assert phase in phases
base=android.EVIDENCE/label
if phase=="prepare":base.mkdir(exist_ok=False)
else:
    previous=phases[phases.index(phase)-1]
    prior=base/previous/"result.json"
    if phase=="first" and json.loads(prior.read_text(encoding="utf-8"))["status"]=="failed":
        prior=base/previous/"qualification43.json"
    assert json.loads(prior.read_text(encoding="utf-8"))["status"]=="verified"
folder=base/phase;folder.mkdir(exist_ok=False)
assert android.adb("shell","settings","get","system","font_scale").decode().strip()=="1.0"
assert not any("qa-backup-controls-preimage" in name for name in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().splitlines())
pins={name:hashlib.sha256((ROOT/name).read_bytes()).hexdigest() for name in ["docs/evidence/ux-f20/controllers/csv-journey.py","docs/evidence/ux-f20/controllers/owned.py","app/src/androidTest/java/com/saldovault/app/CsvImportPhase.kt","app/build/intermediates/apk/debug/app-x86_64-debug.apk","app/build/intermediates/apk/androidTest/debug/app-debug-androidTest.apk"]}
for name in [name for name in pins if name.endswith(".apk")]:
    package="com.saldovault.app.test" if "androidTest" in name else "com.saldovault.app"
    installed=android.adb("shell","pm","path",package).decode().strip().removeprefix("package:")
    assert android.adb("shell","sha256sum",installed).decode().split()[0]==pins[name]
if phase!="prepare":
    prepared=json.loads((base/"prepare/admission.json").read_text(encoding="utf-8"))["pins"]
    if prepared!=pins:
        qualified=json.loads((base/"invalid/qualification43.json").read_text(encoding="utf-8"))
        assert qualified["status"]=="verified" and qualified["pins"]==pins
        assert qualified["replacedFailedReceiptSha256"]==hashlib.sha256((base/"invalid/result.json").read_bytes()).hexdigest()
        controller="docs/evidence/ux-f20/controllers/csv-journey.py"
        assert {name for name in pins if pins[name]!=prepared[name]}=={controller}
        assert hashlib.sha256((ROOT/"docs/evidence/ux-f20/controllers/csv-journey-prepared42.py").read_bytes()).hexdigest()==prepared[controller]
(folder/"admission.json").write_text(json.dumps({"avd":android.AVD,"serial":android.SERIAL,"pins":pins},indent=2),encoding="utf-8")
receipt={"label":label,"phase":phase,"status":"running","financialWriteReplayRefused":True}
def checkpoint():
    (folder/"result.json").write_text(json.dumps(receipt,indent=2),encoding="utf-8")
def instrument(method,suffix):
    raw=android.adb("shell","am","instrument","-w","-r","-e","class","com.saldovault.app.CsvImportPhase#"+method,"-e","evaluationLabel",label,"com.saldovault.app.test/com.saldovault.app.VaultTestRunner")
    with (folder/(suffix+"-"+method+".txt")).open("xb") as output:output.write(raw)
    assert b"OK (1 test)" in raw and b"INSTRUMENTATION_CODE: -1" in raw and b"FAILURES!!!" not in raw
    raw=android.adb("exec-out","run-as","com.saldovault.app","cat","files/qa06-"+label+".json")
    (folder/(suffix+"-oracle.json")).write_bytes(raw)
    return json.loads(raw)
def texts(current):return [node.get(attr,"") for node in current.iter("node") for attr in ("text","content-desc")]
def wait(predicate,message):
    deadline=time.monotonic()+60
    while True:
        try:
            current=tree()
            if predicate(current):return current
        except NativeTreeUnavailable:pass
        assert time.monotonic()<deadline,message
def reach(text):
    for attempt in range(10):
        current=tree();parents={child:parent for parent in current.iter() for child in parent}
        matches=[node for node in current.iter("node") if text in (node.get("text"),node.get("content-desc"))]
        if len(matches)==1:
            node=matches[0]
            while node.get("clickable")!="true":node=parents[node]
            _,y1,_,y2=map(int,re.findall(r"\d+",node.get("bounds")))
            if y2-y1>=63:tap_native(owner="com.saldovault.app",text=text);return
        assert attempt<9,"Unreachable app control: "+text
        scroll_app("down")
def start():
    android.adb("shell","am","start","-W","-n","com.saldovault.app/.MainActivity")
    wait(lambda current:"المزيد" in texts(current),"Arabic fixture did not settle")
    reach("المزيد");reach("النسخ والاستعادة");reach("الاستيراد والتصدير")
def preview(kind):
    info=json.loads((base/"prepare/after-oracle.json").read_text(encoding="utf-8"))["files"][kind]
    reach("استيراد CSV للمعاملات · معاينة أولاً")
    # This owned provider retains Downloads from the preceding non-posting reader journey.
    wait(lambda current:info["name"] in texts(current),"Owned CSV input not visible")
    tap_native(owner="com.google.android.documentsui",text=info["name"])
    wait(lambda current:"مراجعة استيراد CSV" in texts(current),"CSV preview missing")
def post(intent):
    current=tree();values=texts(current)
    assert "مراجعة استيراد CSV" in values and "3 صفوف صالحة · 0 أخطاء" in values
    assert "الحساب: CSV QA "+label in values,"Unexpected destination account"
    receipt["intent"]=intent;checkpoint()
    tap_native(owner="com.saldovault.app",text="استيراد الصفوف المراجعة")
    if phase!="blocked":
        frames={}
        for frame in range(8):
            raw=android.adb("exec-out","screencap","-p");assert raw.startswith(b"\x89PNG\r\n\x1a\n")
            name=f"post-tap-{frame}.png";(folder/name).write_bytes(raw);frames[name]=hashlib.sha256(raw).hexdigest()
            time.sleep(.3)
        receipt["originalFeedbackFrames"]=frames;checkpoint()
def returned(expected_count):
    current=wait(lambda current:"مراجعة استيراد CSV" not in texts(current) and any(node.get("package")=="com.saldovault.app" for node in current.iter("node")),"Import did not return to app")
    focused_window(android.adb("shell","dumpsys","window").decode(),"com.saldovault.app")
    expected=f"المعاملات المستوردة: {expected_count}. تم تخطي الصفوف المستوردة سابقاً."
    receipt["expectedSuccessCount"]=expected_count
    receipt["successTextObserved"]=expected in texts(current)
    # UIAutomator can wait past a transient snackbar; originals then require explicit visual review before this stage is verified.
    receipt["feedbackVisualReviewRequired"]=not receipt["successTextObserved"]
    android.capture(label+"-"+phase+"-returned")
try:
    if phase=="prepare":
        before_label=label+"-before"
        raw=android.adb("shell","am","instrument","-w","-r","-e","class","com.saldovault.app.LocalizationWalletPhase#captureCurrentWalletReadOnly","-e","evaluationLabel",before_label,"com.saldovault.app.test/com.saldovault.app.VaultTestRunner")
        (folder/"original-wallet-instrumentation.txt").write_bytes(raw)
        assert b"OK (1 test)" in raw and b"INSTRUMENTATION_CODE: -1" in raw and b"FAILURES!!!" not in raw
        raw=android.adb("exec-out","run-as","com.saldovault.app","cat","files/qa-f02-"+before_label+"-wallet.json")
        (folder/"original-wallet.json").write_bytes(raw)
        assert json.loads(raw)["fingerprint"]=="8b1b834c688f37d73604ecaf3af8bb1abbcd11c5ca78460bff8946959f99b3b0"
        info=instrument("prepareNativeImportFiles","after")
        (folder/"inputs").mkdir()
        existing=android.adb("shell","ls","-1","/sdcard/Download").decode().splitlines()
        for item in info["files"].values():
            assert re.fullmatch(r"qa06-f20-csv[0-9]{2}-[a-z]+\.csv",item["name"]) and item["name"] not in existing
            raw=android.adb("exec-out","run-as","com.saldovault.app","cat","files/"+item["name"])
            assert hashlib.sha256(raw).hexdigest()==item["sha256"]
            path=folder/"inputs"/item["name"];path.write_bytes(raw)
            android.adb("push",path,"/sdcard/Download/"+item["name"])
            assert android.adb("shell","sha256sum","/sdcard/Download/"+item["name"]).decode().split()[0]==item["sha256"]
        receipt["explicitNewFixtureEpoch"]=True
    elif phase=="invalid":
        instrument("rejectedPreviewNeverPostsMoney","before");start()
        for kind in ["invalid","header"]:
            preview(kind);android.capture(label+"-"+kind)
            current=tree();parents={child:parent for parent in current.iter() for child in parent}
            node=next(node for node in current.iter("node") if node.get("text")=="استيراد الصفوف المراجعة")
            while node.get("enabled")!="false" and node in parents:node=parents[node]
            assert node.get("enabled")=="false"
            tap_native(owner="com.saldovault.app",text="إلغاء")
        instrument("rejectedPreviewNeverPostsMoney","after")
    else:
        instrument("rejectedPreviewNeverPostsMoney" if phase=="first" else "blockedSimilarImportKeepsFirstBatchOnly","before")
        start();preview("valid" if phase in ["first","duplicate"] else "separate")
        android.capture(label+"-"+phase+"-preview")
        if phase=="separate":
            consent="راجعت الصفوف؛ القيود المشابهة مدفوعات مستقلة"
            tap_native(owner="com.saldovault.app",text=consent)
            current=tree();parents={child:parent for parent in current.iter() for child in parent}
            node=next(node for node in current.iter("node") if node.get("text")==consent)
            while node.get("checkable")!="true":node=parents[node]
            assert node.get("checked")=="true";receipt["separatePaymentConsentObserved"]=True
        post({"first":"first3rows","duplicate":"samefileExpected0","blocked":"similarPaymentsExpectedAtomicRefusal","separate":"explicitSeparate3rows"}[phase])
        if phase=="blocked":
            error="الصف 2 يشبه معاملة مسجلة. راجعه قبل تأكيد أنها دفعة مستقلة."
            wait(lambda current:error in texts(current),"Similar-payment refusal missing")
            android.capture(label+"-blocked-feedback")
        else:returned(0 if phase=="duplicate" else 3)
        instrument("reviewedImportsAreExactAndRequireSeparatePaymentConsent" if phase=="separate" else "blockedSimilarImportKeepsFirstBatchOnly","after")
    receipt["status"]="review" if receipt.get("feedbackVisualReviewRequired") else "verified";checkpoint()
except BaseException:
    receipt.update(status="failed",failure=traceback.format_exc());checkpoint();raise
print("CSV stage "+receipt["status"]+" without replay: "+phase,flush=True)
