"""Qualify the retained pre-import header rejection without replacing failed evidence or posting rows."""
import hashlib
import json
import re
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

if sys.flags.optimize:raise SystemExit("Assertions required")
from owned import android,ROOT,tree,tap_native,scroll_app,focused_window,NativeTreeUnavailable

base=android.EVIDENCE/"f20-csv42"
folder=base/"header-recovery43";folder.mkdir(exist_ok=False)
failed=base/"invalid/result.json";failure=json.loads(failed.read_text(encoding="utf-8"))
assert failure["status"]=="failed" and "intent" not in failure
assert not any((base/phase).exists() for phase in ("first","duplicate","blocked","separate"))
assert not any("qa-backup-controls-preimage" in n for n in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().split())
assert android.adb("shell","settings","get","system","font_scale").decode().strip()=="1.0"
prepared=json.loads((base/"prepare/admission.json").read_text(encoding="utf-8"))["pins"]
pins={name:hashlib.sha256((ROOT/name).read_bytes()).hexdigest() for name in prepared}
controller="docs/evidence/ux-f20/controllers/csv-journey.py"
assert {name for name in pins if pins[name]!=prepared[name]}=={controller}
assert hashlib.sha256((ROOT/"docs/evidence/ux-f20/controllers/csv-journey-prepared42.py").read_bytes()).hexdigest()==prepared[controller]
for name,digest in pins.items():
    if name.endswith(".apk"):
        package="com.saldovault.app.test" if "androidTest" in name else "com.saldovault.app"
        path=android.adb("shell","pm","path",package).decode().strip().removeprefix("package:")
        assert android.adb("shell","sha256sum",path).decode().split()[0]==digest

def instrument(test,label,output):
    raw=android.adb("shell","am","instrument","-w","-r","-e","class","com.saldovault.app."+test,"-e","evaluationLabel",label,"com.saldovault.app.test/com.saldovault.app.VaultTestRunner")
    (folder/(output+"-instrumentation.txt")).write_bytes(raw)
    assert b"OK (1 test)" in raw and b"INSTRUMENTATION_CODE: -1" in raw and b"FAILURES!!!" not in raw

def wallet(when):
    label="f20hdr43-"+when
    instrument("LocalizationWalletPhase#captureCurrentWalletReadOnly",label,when+"-wallet")
    raw=android.adb("exec-out","run-as","com.saldovault.app","cat","files/qa-f02-"+label+"-wallet.json")
    (folder/(when+"-wallet.json")).write_bytes(raw);return json.loads(raw)["fingerprint"]

def oracle(when):
    instrument("CsvImportPhase#rejectedPreviewNeverPostsMoney","f20-csv42",when+"-zero-rows")
    raw=android.adb("exec-out","run-as","com.saldovault.app","cat","files/qa06-f20-csv42.json")
    assert json.loads(raw)["noImportPassed"];(folder/(when+"-oracle.json")).write_bytes(raw)

def texts(current):return [n.get(a,"") for n in current.iter("node") for a in ("text","content-desc")]
def wait(predicate):
    deadline=time.monotonic()+60
    while time.monotonic()<deadline:
        try:
            current=tree()
            if predicate(current):return current
        except NativeTreeUnavailable:pass
    raise RuntimeError("Header recovery native condition not observed")
def reach(label):
    for attempt in range(10):
        current=tree();parents={c:p for p in current.iter() for c in p}
        matching=[n for n in current.iter("node") if label in (n.get("text"),n.get("content-desc"))]
        if len(matching)==1:
            node=matching[0]
            while node.get("clickable")!="true":node=parents[node]
            _,top,_,bottom=map(int,re.findall(r"\d+",node.get("bounds")))
            if bottom-top>=63:tap_native(owner="com.saldovault.app",text=label);return
        assert attempt<9;scroll_app("down")

before=wallet("before");oracle("before")
native=android.EVIDENCE/"f20-csv42-invalid/native.xml";raw=native.read_bytes()
current=ET.fromstring(raw[raw.index(b"<?xml"):raw.rindex(b"</hierarchy>")+12])
assert "0 صفوف صالحة · 2 أخطاء" in texts(current)
parents={c:p for p in current.iter() for c in p}
node=next(n for n in current.iter("node") if n.get("text")=="استيراد الصفوف المراجعة")
while node.get("enabled")!="false" and node in parents:node=parents[node]
assert node.get("enabled")=="false"
android.adb("shell","am","start","-W","-n","com.saldovault.app/.MainActivity")
wait(lambda t:"المزيد" in texts(t));reach("المزيد");reach("النسخ والاستعادة");reach("الاستيراد والتصدير")
item=json.loads((base/"prepare/after-oracle.json").read_text())["files"]["header"]
assert android.adb("shell","sha256sum","/sdcard/Download/"+item["name"]).decode().split()[0]==item["sha256"]
reach("استيراد CSV للمعاملات · معاينة أولاً")
wait(lambda t:item["name"] in texts(t));tap_native(owner="com.google.android.documentsui",text=item["name"])
frames={}
for index in range(8):
    raw=android.adb("exec-out","screencap","-p");assert raw.startswith(b"\x89PNG\r\n\x1a\n")
    name=f"feedback-{index}.png";(folder/name).write_bytes(raw);frames[name]=hashlib.sha256(raw).hexdigest();time.sleep(.3)
expected="استخدم الأعمدة: date, type, amount, currency, account, category, note"
current=wait(lambda t:"مراجعة استيراد CSV" not in texts(t) and any(n.get("package")=="com.saldovault.app" for n in t.iter("node")))
focused_window(android.adb("shell","dumpsys","window").decode(),"com.saldovault.app")
(folder/"returned.xml").write_bytes(ET.tostring(current,encoding="utf-8"))
observed=expected in texts(current)
oracle("after");after=wallet("after");assert after==before
assert all(hashlib.sha256((ROOT/name).read_bytes()).hexdigest()==digest for name,digest in pins.items())
result={"status":"verified" if observed else "review","scope":"Malformed header fails before row preview; retained row-error preview remains disabled and both paths post zero rows.","pins":pins,"recoveryProducerSha256":hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),"replacedFailedReceiptSha256":hashlib.sha256(failed.read_bytes()).hexdigest(),"originalDisabledPreviewSha256":hashlib.sha256(native.read_bytes()).hexdigest(),"expectedFeedback":expected,"feedbackObservedInTree":observed,"originalFeedbackFrames":frames,"walletBefore":before,"walletAfter":after,"zeroImportedRowsBeforeAndAfter":True,"financialImportActionNeverInvoked":True}
with (base/"invalid/qualification43.json").open("x",encoding="utf-8") as output:output.write(json.dumps(result,ensure_ascii=False,indent=2))
print("Non-posting header qualification: "+result["status"],flush=True)
