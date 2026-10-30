"""Real local-file failure and replacement journeys on the disposable destination."""
import hashlib
import json
import re
import sys
import traceback
import xml.etree.ElementTree as ET

if sys.flags.optimize:raise SystemExit("Assertions required")
from destination_device import android,ROOT,tree,tap_native,scroll_app,wait_for
from native_log import require_pass

stage=sys.argv[1];assert stage in ("wrong","corrupt","restore")
folder=android.EVIDENCE/stage;folder.mkdir(exist_ok=False)
pins={name:hashlib.sha256((ROOT/name).read_bytes()).hexdigest() for name in ("docs/evidence/ux-f21/controllers/destination-journey.py","docs/evidence/ux-f21/controllers/destination_device.py","docs/evidence/ux-f21/controllers/f21_device.py","docs/evidence/ux-f21/controllers/native_log.py")}
(folder/"producer.json").write_text(json.dumps(pins,indent=2),encoding="utf8")
candidate=json.loads((ROOT/"docs/evidence/ux-f21/candidate26/result.json").read_text())
for name,digest in candidate["apks"].items():
    assert hashlib.sha256((ROOT/name).read_bytes()).hexdigest()==digest
    package="com.saldovault.app.test" if "androidTest" in name else "com.saldovault.app"
    installed=android.adb("shell","pm","path",package).decode().strip().removeprefix("package:")
    assert android.adb("shell","sha256sum",installed).decode().split()[0]==digest


def texts(t):return [n.get(a,"") for n in t.iter("node") for a in ("text","content-desc")]


def wait_text(label):return wait_for(lambda t:label in texts(t),"Native text missing: "+label)


def reach(label):
    for attempt in range(12):
        current=tree();parents={c:p for p in current.iter() for c in p}
        matches=[n for n in current.iter("node") if label in (n.get("text"),n.get("content-desc"))]
        if len(matches)==1:
            node=matches[0]
            while node.get("clickable")!="true":node=parents[node]
            x1,y1,x2,y2=map(int,re.findall(r"\d+",node.get("bounds")))
            if 0<=x1<x2<=540 and 106<=y1<y2<=1063 and y2-y1>=63:
                tap_native(owner="com.saldovault.app",text=label);return
        assert attempt<11,"Native control unreachable: "+label
        scroll_app("down")


def wallet(when):
    label="f21-dest-"+stage+"-"+when
    raw=android.adb("shell","am","instrument","-w","-r","-e","class","com.saldovault.app.LocalizationWalletPhase#captureCurrentWalletReadOnly","-e","evaluationLabel",label,"com.saldovault.app.test/com.saldovault.app.VaultTestRunner")
    (folder/(when+"-instrumentation.txt")).write_bytes(raw);require_pass(raw)
    raw=android.adb("exec-out","run-as","com.saldovault.app","cat","files/qa-f02-"+label+"-wallet.json")
    result=json.loads(raw);(folder/(when+"-wallet.json")).write_bytes(raw);return result


def settled(t):
    buttons=[n for n in t.iter("node") if n.get("text") in ("Restore local copy · replaces records","استعادة نسخة محلية · تستبدل البيانات")]
    if not buttons:return False
    parents={c:p for p in t.iter() for c in p};node=buttons[0]
    while node.get("clickable")!="true":node=parents[node]
    return node.get("enabled")=="true" and not any(n.startswith("incoming-") for n in android.adb("shell","run-as","com.saldovault.app","ls","-1","cache").decode().split())


try:
    before=wallet("before")
    tables=json.loads(before["financialRows"])
    assert not next(t["rows"] for t in tables if t["table"]=="entries"),"Destination must still be empty before replacement"
    assert next(d["payload"] for d in before["documents"] if d["id"]=="setting:privacyScreen")=="false"
    source=ROOT/"docs/evidence/ux-f21/baseline06-export/SaldoVault-2026-10-29.svbackup"
    data=source.read_bytes();assert hashlib.sha256(data).hexdigest()=="10b51eb0ec8c1a6cc6d8812950e47f7a1a8be1bd007df49ca42ecca84ecf6e5d"
    if stage=="corrupt":
        changed=bytearray(data);changed[32]^=1;data=bytes(changed)
    assert data.startswith(b"SVBK0002")
    archive=folder/("UX-F21-"+stage+".svbackup");archive.write_bytes(data)
    android.adb("push",archive,"/sdcard/Download/"+archive.name)
    (folder/"archive.json").write_text(json.dumps({"bytes":len(data),"sha256":hashlib.sha256(data).hexdigest(),"source":str(source.relative_to(ROOT)),"corruption":"First frame sequence byte changed" if stage=="corrupt" else None,"apks":candidate["apks"]},indent=2),encoding="utf8")
    android.adb("shell","am","start","-W","-n","com.saldovault.app/.MainActivity")
    wait_text("More");tap_native(owner="com.saldovault.app",text="More");wait_text("Capture");reach("Backup & restore")
    wait_text("Recovery secret · 12+ characters")
    current=tree();fields=[n for n in current.iter("node") if n.get("class")=="android.widget.EditText" and n.get("password")=="true"];assert len(fields)==1
    left,top,right,bottom=map(int,re.findall(r"\d+",fields[0].get("bounds")));assert 106<=top<bottom<=1063
    android.adb("shell","input","tap",str((left+right)//2),str(top+min(47,(bottom-top)//2)))
    wait_for(lambda t:any(n.get("class")=="android.widget.EditText" and n.get("focused")=="true" for n in t.iter("node")),"Password did not focus")
    secret="Wrong%srecovery%s9876" if stage=="wrong" else "Synthetic%srecovery%s1234"
    android.adb("shell","input","text",secret)
    wait_for(lambda t:any(n.get("password")=="true" and len(n.get("text",""))==len(secret.replace("%s"," ")) for n in t.iter("node")),"Password length mismatch")
    android.adb("shell","input","keyevent","4")
    reach("Restore local copy · replaces records");wait_text("Replace local records?");android.capture(stage+"-confirmation")
    tap_native(owner="com.saldovault.app",text="Choose backup")
    wait_for(lambda t:any(n.get("package")=="com.google.android.documentsui" for n in t.iter("node")),"Native restore provider missing")
    current=tree()
    if archive.name not in texts(current):
        tap_native(owner="com.google.android.documentsui",text="Show roots");wait_text("Downloads")
        tap_native(owner="com.google.android.documentsui",text="Downloads")
    wait_text(archive.name);android.capture(stage+"-provider")
    tap_native(owner="com.google.android.documentsui",text=archive.name)
    if stage!="restore":
        message=("The backup could not be unlocked. Check the recovery secret and file. Your current records were not replaced." if stage=="wrong" else "This backup is incomplete or damaged. Choose another backup.")
        observed=wait_text(message)
        (folder/"observed-feedback.xml").write_bytes(ET.tostring(observed,encoding="utf8",xml_declaration=True))
        (folder/"feedback.png").write_bytes(android.adb("exec-out","screencap","-p"))
        android.capture(stage+"-feedback")
        if "Dismiss" in texts(tree()):tap_native(owner="com.saldovault.app",text="Dismiss")
        wait_for(settled,"Failure did not release restore for retry")
        reach("Restore local copy · replaces records");wait_text("Replace local records?")
        tap_native(owner="com.saldovault.app",text="Cancel");wait_for(settled,"Retry cancellation did not settle")
    else:
        wait_for(lambda t:"المزيد" in texts(t) and settled(t),"Restored Arabic wallet and completed replacement did not settle")
        android.capture("successful-replacement")
    after=wallet("after")
    if stage=="restore":
        expected=json.loads((ROOT/"docs/evidence/ux-f21/baseline01/before-wallet.json").read_text())
        assert json.loads(after["financialRows"])==json.loads(expected["financialRows"])
    else:assert after["fingerprint"]==before["fingerprint"]
    assert all(hashlib.sha256((ROOT/name).read_bytes()).hexdigest()==digest for name,digest in pins.items())
    (folder/"result.json").write_text(json.dumps({"status":"verified","stage":stage,"nativeFileSelected":True,"failureRetryAndCancel":stage!="restore","exactFinancialRowsRestored":stage=="restore","before":before["fingerprint"],"after":after["fingerprint"],"scope":"Fresh independent emulator; source device and keys were not copied"},indent=2),encoding="utf8")
    print(stage+" actual native restore journey verified",flush=True)
except BaseException:
    (folder/"failure.txt").write_text(traceback.format_exc(),encoding="utf8")
    (folder/"failure.png").write_bytes(android.adb("exec-out","screencap","-p"))
    raise
