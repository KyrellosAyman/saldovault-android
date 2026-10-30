"""Actual saved metadata after guarded idle background process death."""
import hashlib
import json
from pathlib import Path
import re
import struct
import subprocess
import sys
import time
import traceback

if sys.flags.optimize:raise SystemExit("Assertions required")
from f21_device import android,ROOT,tree,tap_native,scroll_app,focused_window,wait_for
from native_log import require_pass

assert len(sys.argv) in (6,7)
def saved_background_state(raw):
    text=raw.decode("utf8").replace("\r\n","\n")
    assert text.startswith("ACTIVITY MANAGER SETTINGS (dumpsys activity settings)"),"Incomplete ActivityManager dump: no kill permitted"
    headings=["SERVICES (dumpsys activity services)","RECENT TASKS (dumpsys activity recents)","LAST ANR (dumpsys activity lastanr)","CONTAINERS (dumpsys activity containers)","ACTIVITIES (dumpsys activity activities)","LMK KILLS (dumpsys activity lmk)","RUNNING PROCESSES (dumpsys activity processes)","USERS (dumpsys activity users)","COMPONENT-ALIAS (dumpsys activity component-alias)"]
    positions=[]
    for heading in headings:
        marker="ACTIVITY MANAGER "+heading
        assert text.count(marker)==1,"Missing or repeated full-dump section: no kill permitted"
        positions.append(text.index(marker))
    assert positions==sorted(positions),"Unknown ActivityManager section order: no kill permitted"
    tail=re.search(r"(?m)^\s*APP BIND SERVICE EVENT TRACKER POLICY SETTINGS:",text)
    assert tail and tail.start()>positions[-1],"Missing verbose ActivityManager trailer: no kill permitted"
    assert re.fullmatch(r"\s*APP BIND SERVICE EVENT TRACKER POLICY SETTINGS:\s*bg_bind_svc_monitor_enabled=(?:true|false)\s+bg_bind_svc_window=\d+\s+bg_ex_bind_svc_threshold=\d+\s+event_time_slot_size=\d+\s*",text[tail.start():]),"Incomplete verbose ActivityManager trailer: no kill permitted"
    assert not re.search(r"dump timed out|dump timeout|error dumping|exception while dumping",text,re.I),"Failed ActivityManager dump: no kill permitted"
    assert "ActiveInstrumentation{" not in text,"Active instrumentation: no kill permitted"
    activities=text[positions[4]:positions[5]]
    blocks=re.findall(r"(?ms)^\s*(?:\*\s*)?Hist\s+#\d+: ActivityRecord\{[^\n]* com\.saldovault\.app/\.MainActivity[^\n]*\n(.*?)(?=^\s*(?:\*\s*)?(?:Hist\s+#|Task\{)|\Z)",activities)
    assert len(blocks)==1,"Missing or ambiguous target Activity: no kill permitted"
    block=blocks[0]
    return re.search(r"(?m)^\s*state=STOPPED\b",block) is not None and re.search(r"mHaveState=true mIcicle=Bundle\[[^\n]+\]",block) is not None and re.search(r"app=ProcessRecord\{[^ }]+ [0-9]+:com\.saldovault\.app/",block) is not None

label,language,theme,scale,audio=sys.argv[1:6]
profile=sys.argv[6] if len(sys.argv)==7 else "standard"
dimensions={"standard":(540,1200),"compact":(420,900),"landscape":(1200,540)}[profile]
size=android.adb("shell","wm","size").decode()
expected_size=("Physical size: " if profile=="standard" else "Override size: ")+"x".join(map(str,dimensions))
assert expected_size in size
if profile=="standard":assert "Override size:" not in size
assert re.fullmatch(r"[a-z0-9-]{1,24}",label) and language in ("en","ar") and theme in ("dark","light") and scale in ("1.0","2.0") and audio in ("true","false")
assert (language,theme,scale,audio,profile)==("en","dark","1.0","false","standard")
folder=android.EVIDENCE/label;folder.mkdir(exist_ok=False)
expected=json.loads((android.EVIDENCE/"baseline10.json").read_text())["beforeWallet"]
font_before=android.adb("shell","settings","get","system","font_scale").decode().strip();assert font_before=="1.0"
assert not any("qa-backup-controls-preimage" in n for n in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().split())
names=["app/src/main/java/com/saldovault/app/IntegrationPages.kt","app/src/androidTest/java/com/saldovault/app/BackupDesignPhase.kt","app/src/androidTest/java/com/saldovault/app/BackupFixturePreimage.kt","docs/evidence/ux-f21/controllers/saved-state.py","docs/evidence/ux-f21/controllers/f21_device.py","docs/evidence/ux-f21/controllers/native_log.py","docs/evidence/ux-f21/controllers/local-metadata-check.py","app/build/intermediates/apk/debug/app-x86_64-debug.apk","app/build/intermediates/apk/androidTest/debug/app-debug-androidTest.apk"]
pins={name:hashlib.sha256((ROOT/name).read_bytes()).hexdigest() for name in names}
for name,digest in pins.items():
    if name.endswith(".apk"):
        package="com.saldovault.app.test" if "androidTest" in name else "com.saldovault.app"
        path=android.adb("shell","pm","path",package).decode().strip().removeprefix("package:");assert android.adb("shell","sha256sum",path).decode().split()[0]==digest
(folder/"admission.json").write_text(json.dumps({"language":language,"theme":theme,"requestedFont":scale,"audio":audio,"profile":profile,"nativePixels":dimensions,"wmSize":size,"walletBefore":expected,"pins":pins},indent=2),encoding="utf-8")
prepared=False;released=True;primary=None;cleanup=[]
def tr(en,ar):return ar if language=="ar" else en
def texts(current):return [n.get(a,"") for n in current.iter("node") for a in ("text","content-desc")]
def bounds(node):return tuple(map(int,re.findall(r"\d+",node.get("bounds"))))
def visible(node,minimum=1,current=None):
    left,top,right,bottom=bounds(node)
    viewport=(0,32,dimensions[0],dimensions[1]-32)
    if current is not None:
        owners=[n for n in current.iter("node") if n.get("scrollable")=="true" and n.get("package")=="com.saldovault.app"]
        assert len(owners)==1,"Expected one actual page scroll viewport"
        viewport=bounds(owners[0])
    return viewport[0]<=left<right<=viewport[2] and viewport[1]<=top<bottom<=viewport[3] and bottom-top>=minimum
def wait_text(text):return wait_for(lambda t:text in texts(t),"Missing native text: "+text)

def wait_page():
    return wait_for(lambda t:tr("Backup & restore","النسخ والاستعادة") in texts(t) and tr("Replace local records?","استبدال البيانات المحلية؟") not in texts(t) and not any(n.get("package")=="com.google.android.documentsui" for n in t.iter("node")),"Backup page did not regain the active native surface")
def reach(text,activate=True,direction="down"):
    for attempt in range(12):
        current=tree();parents={c:p for p in current.iter() for c in p};matching=[n for n in current.iter("node") if text in (n.get("text"),n.get("content-desc"))]
        if len(matching)==1:
            node=matching[0]
            while activate and node.get("clickable")!="true":node=parents[node]
            if visible(node,63 if activate else 1,current):
                if activate:tap_native(owner="com.saldovault.app",text=text)
                return
        assert attempt<11,"Unreachable local backup control: "+text
        scroll_app(direction)
def capture(stage):
    android.capture(label+"-"+stage)
    source=android.EVIDENCE/(label+"-"+stage)
    raw=(source/"screen.png").read_bytes();assert struct.unpack(">II",raw[16:24])==dimensions
    native=(source/"native.xml").read_bytes()
    assert b'rotation="0"' in native
    return source
def instrument(method):
    global released
    released=False
    raw=android.adb("shell","am","instrument","-w","-r","-e","class","com.saldovault.app.BackupDesignPhase#"+method,"-e","evaluationLabel",label,"-e","expectedWallet",expected,"-e","language",language,"-e","theme",theme,"-e","audio",audio,"com.saldovault.app.test/com.saldovault.app.VaultTestRunner")
    (folder/(method+".txt")).write_bytes(raw);released=re.search(rb"INSTRUMENTATION_CODE: -?\d+",raw) is not None
    require_pass(raw)
def cache_archives():return {n.strip() for n in android.adb("shell","run-as","com.saldovault.app","ls","-1","cache").decode().splitlines() if re.fullmatch(r"portable-[a-zA-Z0-9-]+\.svbackup",n.strip())}
try:
    android.adb("shell","settings","put","system","font_scale",scale)
    instrument("prepareAppearanceForExternalJourney");prepared=True
    android.adb("shell","am","start","-W","-n","com.saldovault.app/.MainActivity")
    wait_text(tr("More","المزيد"));tap_native(owner="com.saldovault.app",text=tr("More","المزيد"));wait_text(tr("Capture","الإدخال"));reach(tr("Backup & restore","النسخ والاستعادة"))
    restore=tr("Restore local copy · replaces records","استعادة نسخة محلية · تستبدل البيانات")
    reach(restore)
    error=tr("Enter a recovery secret of at least 12 characters.","اكتب سر استعادة من ١٢ حرفاً على الأقل.")
    def validation_ready(current):
        fields=[n for n in current.iter("node") if n.get("class")=="android.widget.EditText" and n.get("password")=="true"]
        return any(n.get("text")==error and visible(n,current=current) for n in current.iter("node")) and len(fields)==1 and visible(fields[0],63,current)
    current=wait_for(validation_ready,"Secret input and validation are not fully visible together after the local action")
    capture("validation")
    field=[n for n in current.iter("node") if n.get("class")=="android.widget.EditText" and n.get("password")=="true"];assert len(field)==1 and visible(field[0],63,current)
    left,top,right,bottom=bounds(field[0]);focused_window(android.adb("shell","dumpsys","window").decode(),"com.saldovault.app")
    android.adb("shell","input","tap",str((left+right)//2),str(top+min(47,(bottom-top)//2)))
    wait_for(lambda t:any(n.get("class")=="android.widget.EditText" and n.get("focused")=="true" for n in t.iter("node")),"Secret input did not focus")
    android.adb("shell","input","text","Synthetic%srecovery%s1234")
    wait_for(lambda t:any(n.get("class")=="android.widget.EditText" and len(n.get("text",""))==23 for n in t.iter("node")),"Synthetic secret length did not settle")
    (folder/"secret-ime.png").write_bytes(android.adb("exec-out","screencap","-p"));android.adb("shell","input","keyevent","4")
    before=cache_archives();reach(tr("Export encrypted local backup","تصدير نسخة محلية مشفرة"))
    wait_for(lambda t:any(n.get("package")=="com.google.android.documentsui" for n in t.iter("node")),"Native archive save provider missing")
    created=cache_archives()-before;assert len(created)==1;path="cache/"+created.pop()
    raw=android.adb("exec-out","run-as","com.saldovault.app","cat",path);assert raw.startswith(b"SVBK0002")
    info={"bytes":len(raw),"sha256":hashlib.sha256(raw).hexdigest(),"scope":"Actual prepared encrypted cache archive before native save cancellation"};(folder/"archive.json").write_text(json.dumps(info,indent=2),encoding="utf-8")
    capture("save-picker");android.adb("shell","input","keyevent","4")
    wait_page();capture("returned")
    prefix=tr("Last prepared:","آخر تجهيز:")
    for attempt in range(8):
        current=tree()
        if any(prefix in n.get("text","") and visible(n,current=current) for n in current.iter("node")):break
        assert attempt<7,"Prepared metadata unreachable";scroll_app("down")
    source=capture("metadata")
    subprocess.run([sys.executable,"-X","utf8",str(ROOT/"docs/evidence/ux-f21/controllers/local-metadata-check.py"),str(source/"native.xml"),str(folder/"archive.json"),language],check=True)
    before_summary=[n.get("text") for n in current.iter("node") if prefix in n.get("text","")]
    assert len(before_summary)==1
    pid_before=android.adb("shell","pidof","com.saldovault.app").decode().strip()
    assert re.fullmatch(r"[0-9]+",pid_before)
    assert path.removeprefix("cache/") not in cache_archives(),"Save callback has not released its prepared archive"
    home=android.adb("shell","cmd","package","resolve-activity","--brief","-a","android.intent.action.MAIN","-c","android.intent.category.HOME").decode()
    components=[line.strip() for line in home.splitlines() if re.fullmatch(r"[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+",line.strip())]
    assert len(components)==1;home_owner=components[0].split("/")[0]
    android.adb("shell","input","keyevent","3")
    wait_for(lambda t:any(n.get("package")==home_owner for n in t.iter("node")),"Verified launcher did not become active")
    focused_window(android.adb("shell","dumpsys","window").decode(),home_owner)
    capture("background-home")
    deadline=time.monotonic()+30
    while True:
        activity=android.adb("shell","dumpsys","activity","-a")
        (folder/"activity-before-kill.txt").write_bytes(activity)
        if saved_background_state(activity):break
        assert time.monotonic()<deadline,"App did not save a stopped Activity state; no kill permitted"
    assert any(n=="qa-backup-controls-preimage.json" for n in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().split()),"Durable recovery checkpoint missing"
    assert android.adb("shell","pidof","com.saldovault.app").decode().strip()==pid_before,"App process changed before the authorized kill"
    android.adb("shell","am","kill","com.saldovault.app")
    deadline=time.monotonic()+30
    while android.adb("shell","pidof com.saldovault.app || true").strip():
        assert time.monotonic()<deadline,"Background app process did not exit"
        time.sleep(.1)
    (folder/"activity-after-kill.txt").write_bytes(android.adb("shell","dumpsys","activity"))
    launch=android.adb("shell","am","start","-W","--activity-single-top","-n","com.saldovault.app/.MainActivity")
    (folder/"return-launch.txt").write_bytes(launch)
    wait_page()
    for attempt in range(8):
        current=tree()
        if any(prefix in n.get("text","") and visible(n,current=current) for n in current.iter("node")):break
        assert attempt<7,"Prepared metadata unreachable after configuration change";scroll_app("down")
    assert [n.get("text") for n in current.iter("node") if prefix in n.get("text","")]==before_summary
    recreated=capture("restored")
    subprocess.run([sys.executable,"-X","utf8",str(ROOT/"docs/evidence/ux-f21/controllers/local-metadata-check.py"),str(recreated/"native.xml"),str(folder/"archive.json"),language],check=True)
    reach("Recovery secret · 12+ characters",activate=False,direction="up")
    current=tree();fields=[n for n in current.iter("node") if n.get("class")=="android.widget.EditText" and n.get("password")=="true"]
    assert len(fields)==1 and fields[0].get("text")=="" and visible(fields[0],63,current),"Ephemeral secret did not clear after the verified process death"
    capture("secret-cleared")
    pid_after=android.adb("shell","pidof","com.saldovault.app").decode().strip()
    assert re.fullmatch(r"[0-9]+",pid_after) and pid_before!=pid_after
    (folder/"activity-after-return.txt").write_bytes(android.adb("shell","dumpsys","activity"))
    (folder/"restoration.json").write_text(json.dumps({"pidBefore":pid_before,"pidAfter":pid_after,"intermediatePidAbsent":True,"exactPreparedSummaryRetained":before_summary[0],"secretCleared":True,"scope":"Actual stopped Activity saved its state, idle background app killed through am kill, existing task returned with a new process. No interrupted financial write or restore claim."},indent=2),encoding="utf8")
except BaseException as failure:
    primary=failure
    (folder/"failure.txt").write_text(traceback.format_exc(),encoding="utf-8")
    for name,args in [("failure.png",("exec-out","screencap","-p")),("failure-windows.txt",("shell","dumpsys","window"))]:
        try:(folder/name).write_bytes(android.adb(*args))
        except Exception as diagnostic:cleanup.append(repr(diagnostic))
finally:
    if released:
        pending=any("qa-backup-controls-preimage" in n for n in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().split())
        if pending:
            try:instrument("restoreAfterExternalJourney")
            except BaseException as recovery:cleanup.append(repr(recovery))
        elif prepared:cleanup.append("Owned appearance checkpoint vanished")
        if released:
            for name in ("appearance.json","wallet-guard.json"):
                try:
                    raw=android.adb("exec-out","run-as","com.saldovault.app","cat","files/qa-f21/"+label+"/"+name);json.loads(raw);(folder/name).write_bytes(raw)
                except BaseException as pull:cleanup.append(repr(pull))
            android.adb("shell","settings","put","system","font_scale",font_before)
            android.adb("shell","wm","size","reset")
    else:cleanup.append("Native invocation unresolved; checkpoint and requested font retained")
    font_after=None;size_after=None
    try:
        font_after=android.adb("shell","settings","get","system","font_scale").decode().strip()
        size_after=android.adb("shell","wm","size").decode().strip()
        assert released and font_after==font_before and size_after=="Physical size: 540x1200"
        assert json.loads((folder/"wallet-guard.json").read_text())["before"]==json.loads((folder/"wallet-guard.json").read_text())["after"]==expected
        assert all(hashlib.sha256((ROOT/name).read_bytes()).hexdigest()==digest for name,digest in pins.items())
    except BaseException as postflight:
        cleanup.append("Postflight: "+repr(postflight))
        (folder/"postflight-failure.txt").write_text(traceback.format_exc(),encoding="utf8")
    (folder/"result.json").write_text(json.dumps({"status":"failed" if primary or cleanup else "verified","nativeReleased":released,"language":language,"theme":theme,"font":scale,"audio":audio,"primaryFailure":repr(primary) if primary else None,"cleanupErrors":cleanup,"fontAfter":font_after,"sizeAfter":size_after},indent=2),encoding="utf-8")
if primary:raise primary
assert not cleanup,cleanup
print("Prepared metadata survives actual idle process death, secret clears, exact wallet/font/size restored",flush=True)
