"""Save one filtered production report through actual OS input and native providers."""
import hashlib
import json
import re
import sys
import time
import traceback
from owned import android, ROOT, tap_native, tree, scroll_app, focused_window, NativeTreeUnavailable

label,language,theme=sys.argv[1:]
assert re.fullmatch(r"pdf-[a-z0-9-]{1,20}",label) and language in ("en","ar") and theme in ("dark","light")
folder=android.EVIDENCE/label;folder.mkdir(exist_ok=False)
filename="UX-F20-"+label+".pdf"
assert filename not in android.adb("shell","ls","-1","/sdcard/Download").decode().splitlines()
names=android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().splitlines()
assert not any(name.strip().startswith("qa-backup-controls-preimage.json") for name in names)
pins={name:hashlib.sha256((ROOT/name).read_bytes()).hexdigest() for name in ["docs/evidence/ux-f20/controllers/pdf.py","docs/evidence/ux-f20/controllers/owned.py","app/src/androidTest/java/com/saldovault/app/ReportsDesignPhase.kt","app/src/main/java/com/saldovault/app/ReportsPage.kt","app/src/main/java/com/saldovault/app/ReportPrinter.kt","app/build/intermediates/apk/debug/app-x86_64-debug.apk","app/build/intermediates/apk/androidTest/debug/app-debug-androidTest.apk"]}
for name in [name for name in pins if name.endswith(".apk")]:
    package="com.saldovault.app.test" if "androidTest" in name else "com.saldovault.app"
    installed=android.adb("shell","pm","path",package).decode().strip().removeprefix("package:")
    assert android.adb("shell","sha256sum",installed).decode().split()[0]==pins[name]
(folder/"admission.json").write_text(json.dumps({"pins":pins,"avd":android.AVD,"serial":android.SERIAL},indent=2),encoding="utf-8")
released=True;attempted=False;prepared=False;receipt={"label":label,"language":language,"theme":theme,"filename":filename}
def instrument(method,extra=()):
    global released
    assert released,"Prior instrumentation unresolved"
    released=False
    raw=android.adb("shell","am","instrument","-w","-r","-e","class","com.saldovault.app.ReportsDesignPhase#"+method,"-e","evaluationLabel",label,*extra,"com.saldovault.app.test/com.saldovault.app.VaultTestRunner")
    (folder/(method+".txt")).write_bytes(raw)
    released=bool(re.search(rb"INSTRUMENTATION_CODE: -?\d+",raw))
    assert released and b"OK (1 test)" in raw and b"FAILURES!!!" not in raw
def wait(condition,message):
    deadline=time.monotonic()+60
    while True:
        try:
            current=tree()
            if condition(current):return current
        except NativeTreeUnavailable:pass
        assert time.monotonic()<deadline,message
def texts(current):return [node.get(attr,"") for node in current.iter("node") for attr in ("text","content-desc")]
def wait_text(label):return wait(lambda current:label in texts(current),"Missing native text: "+label)
def reach(label,direction="down",activate=True):
    for attempt in range(14):
        current=tree();parents={child:parent for parent in current.iter() for child in parent}
        matches=[node for node in current.iter("node") if label in (node.get("text"),node.get("content-desc"))]
        if len(matches)==1:
            node=matches[0]
            while activate and node.get("clickable")!="true" and node in parents:node=parents[node]
            if not activate or node.get("clickable")=="true":
                _,y1,_,y2=map(int,re.findall(r"\d+",node.get("bounds")))
                if y2-y1>=(63 if activate else 1):
                    if activate:tap_native(owner="com.saldovault.app",text=label)
                    return
        assert attempt<13,"Unreachable app action: "+label
        scroll_app(direction)
def tr(en,ar):return ar if language=="ar" else en
try:
    attempted=True
    instrument("prepareAppearanceForExternalJourney",["-e","language",language,"-e","theme",theme]);prepared=True
    android.adb("shell","am","start","-W","-n","com.saldovault.app/.MainActivity")
    wait_text(tr("Statistics","الإحصائيات"));reach(tr("Statistics","الإحصائيات"));reach(tr("Filters","الفلاتر"))
    reach(tr("Account","الحساب"));wait_text("Daily bank · البنك · EGP");reach("Daily bank · البنك · EGP")
    reach(tr("Category","الفئة"));wait_text(tr("Food & dining","الطعام والمطاعم"));reach(tr("Food & dining","الطعام والمطاعم"))
    reach(tr("Hide filters","إخفاء الفلاتر"),"up")
    native_scope=[tr("Account: Daily bank · البنك","الحساب: Daily bank · البنك"),tr("Category: Food & dining","الفئة: الطعام والمطاعم"),tr("Tag: All tags","الوسم: كل الوسوم"),tr("Records: 1","السجلات: 1")]
    for scope_label in native_scope:reach(scope_label,activate=False)
    receipt["nativeScopeLabelsObserved"]=native_scope
    android.capture(label+"-native-scope")
    reach(tr("Print / save report as PDF","طباعة / حفظ التقرير PDF"))
    wait(lambda current:any(node.get("resource-id")=="com.android.printspooler:id/destination_spinner" for node in current.iter("node")),"Native print did not open")
    current=tree()
    if not any("Save as PDF" in text for text in texts(current)):
        tap_native(owner="com.android.printspooler",resource_id="com.android.printspooler:id/destination_spinner")
        wait_text("Save as PDF");tap_native(owner="com.android.printspooler",text="Save as PDF")
    wait(lambda current:any(node.get("resource-id")=="com.android.printspooler:id/print_button" and node.get("enabled")=="true" for node in current.iter("node")),"PDF action unavailable")
    android.capture(label+"-native-print")
    tap_native(owner="com.android.printspooler",resource_id="com.android.printspooler:id/print_button")
    current=wait(lambda current:any(node.get("class")=="android.widget.EditText" and node.get("package")=="com.google.android.documentsui" for node in current.iter("node")),"Save filename field missing")
    edit=next(node for node in current.iter("node") if node.get("class")=="android.widget.EditText")
    old=edit.get("text");assert old=="SaldoVault-report.pdf",old
    # shortcut: this QA image already uses Downloads; extend only when qualifying another provider/root.
    wait(lambda current:any(node.get("resource-id")=="com.google.android.documentsui:id/breadcrumb_text" and node.get("text")=="Downloads" for node in current.iter("node")),"Expected Downloads destination missing")
    current=wait_text(old)
    edit=next(node for node in current.iter("node") if node.get("class")=="android.widget.EditText")
    tap_native(owner="com.google.android.documentsui",text=old)
    focused_window(android.adb("shell","dumpsys","window").decode(),"com.google.android.documentsui")
    android.adb("shell","input","keyevent","123")
    android.adb("shell","input","keyevent",*["67"]*len(old))
    android.adb("shell","input","text",filename)
    current=wait_text(filename)
    assert any(node.get("class")=="android.widget.EditText" and node.get("text")==filename for node in current.iter("node"))
    android.capture(label+"-native-save")
    tap_native(owner="com.google.android.documentsui",text="SAVE")
    wait(lambda current:any(node.get("package")=="com.saldovault.app" for node in current.iter("node")),"Provider did not return to app")
    raw=android.adb("exec-out","cat","/sdcard/Download/"+filename)
    assert raw.startswith(b"%PDF-") and len(raw)>1000
    (folder/filename).write_bytes(raw)
    receipt.update(actualNativePrintAndSave=True,pdfContentInspectionPending=True,bytes=len(raw),sha256=hashlib.sha256(raw).hexdigest())
except BaseException:
    receipt["failure"]=traceback.format_exc()
    try:
        raw=android.adb("exec-out","screencap","-p");assert raw.startswith(b"\x89PNG\r\n\x1a\n")
        (folder/"failure-native.png").write_bytes(raw)
        (folder/"failure-windows.txt").write_bytes(android.adb("shell","dumpsys","window"))
    except BaseException:receipt["diagnosticError"]=traceback.format_exc()
    raise
finally:
    try:
        pending=any(name.strip().startswith("qa-backup-controls-preimage.json") for name in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().splitlines())
        if attempted and (prepared or pending):instrument("restoreAfterExternalJourney")
        receipt["durableFullWalletRestored"]=True
    except BaseException:
        receipt["cleanupError"]=traceback.format_exc()
        if "failure" not in receipt:raise
    finally:(folder/"result.json").write_text(json.dumps(receipt,indent=2),encoding="utf-8")
print("Saved real native report and restored original wallet: "+filename)
assert all(hashlib.sha256((ROOT/name).read_bytes()).hexdigest()==digest for name,digest in pins.items())
