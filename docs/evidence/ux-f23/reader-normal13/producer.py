"""Run the bounded F21 native reader phase using the existing guarded evdev helpers."""
import hashlib
import importlib.util
import json
from pathlib import Path
import re
import subprocess
import sys
import time
import uuid

if sys.flags.optimize:
    raise SystemExit("Assertions required")
sys.path.insert(0,str(Path(__file__).resolve().parents[2]/"ux-f21/controllers"))
from f21_device import android, ROOT
android.EVIDENCE=ROOT/"docs/evidence/ux-f23"
from native_log import require_pass

def verify_kernel_keys(events,kernel):
    actual=[tuple(line.split()[-2:]) for line in kernel.splitlines() if "EV_KEY" in line.split()]
    expected=[]
    for event in events:
        key={21:"KEY_LEFT",22:"KEY_RIGHT",66:"KEY_ENTER"}[event["key"]]
        if event.get("control",False):expected.append(("KEY_LEFTCTRL","DOWN"))
        expected.extend([("KEY_LEFTALT","DOWN"),(key,"DOWN"),(key,"UP"),("KEY_LEFTALT","UP")])
        if event.get("control",False):expected.append(("KEY_LEFTCTRL","UP"))
    assert actual==expected,"Kernel event order differs from acknowledged finite shortcuts"

if sys.argv[1:]==["--self-test"]:
    events=[{"key":21,"control":True},{"key":66}]
    rows=[("KEY_LEFTCTRL","DOWN"),("KEY_LEFTALT","DOWN"),("KEY_LEFT","DOWN"),("KEY_LEFT","UP"),("KEY_LEFTALT","UP"),("KEY_LEFTCTRL","UP"),("KEY_LEFTALT","DOWN"),("KEY_ENTER","DOWN"),("KEY_ENTER","UP"),("KEY_LEFTALT","UP")]
    def trace(rows):return "\n".join("[ 1.0] /dev/input/event13: EV_KEY "+" ".join(row) for row in rows)
    verify_kernel_keys(events,trace(rows))
    for changed in (rows[1:],[rows[1],rows[0]]+rows[2:],rows+[("KEY_ENTER","DOWN")]):
        try:verify_kernel_keys(events,trace(changed))
        except AssertionError:pass
        else:raise AssertionError("Malformed kernel trace accepted")
    print("Exact kernel order accepted; missing, reordered and extra key controls refused")
    raise SystemExit(0)

label, scale = sys.argv[1:]
assert re.fullmatch(r"reader-[a-z0-9-]{1,24}", label) and scale in ["1.0", "2.0"]
folder=android.EVIDENCE/label
folder.mkdir(exist_ok=False)
spec=importlib.util.spec_from_file_location("existing_reader",ROOT/"docs/evidence/ux-f21/controllers/hardware-keys.py")
qa=importlib.util.module_from_spec(spec);spec.loader.exec_module(qa)
qa.SERIAL=android.SERIAL;qa.AVD=android.AVD;qa.ADB_ENV=android.ENV
android.guard()
names=android.adb("shell","run-as",qa.PACKAGE,"ls","-1","no_backup").decode().splitlines()
assert not any(name.strip().startswith("qa-backup-controls-preimage.json") for name in names)
qa.verify_device(android.adb("shell","getprop","ro.hardware"),android.adb("shell","id"),android.adb("shell","cat","/sys/class/input/event13/device/name"),android.adb("shell","dumpsys","package",qa.PACKAGE))
original_font=android.adb("shell","settings","get","system","font_scale").decode().strip()
pins={name:hashlib.sha256((ROOT/name).read_bytes()).hexdigest() for name in ["docs/evidence/ux-f21/controllers/hardware-keys.py","docs/evidence/ux-integration/controllers/reader-f23.py","docs/evidence/ux-f21/controllers/f21_device.py","docs/evidence/ux-f21/controllers/native_log.py","app/src/androidTest/java/com/saldovault/app/BackupJobsReaderPhase.kt","app/src/main/java/com/saldovault/app/IntegrationPages.kt","app/src/main/java/com/saldovault/app/VaultModel.kt","app/build/intermediates/apk/debug/app-x86_64-debug.apk","app/build/intermediates/apk/androidTest/debug/app-debug-androidTest.apk"]}
for name,digest in pins.items():
    if name.endswith(".apk"):
        package=qa.PACKAGE+".test" if "androidTest" in name else qa.PACKAGE
        installed=android.adb("shell","pm","path",package).decode().strip().removeprefix("package:")
        assert android.adb("shell","sha256sum",installed).decode().split()[0]==digest
(folder/"admission.json").write_text(json.dumps({"avd":qa.AVD,"serial":qa.SERIAL,"adbServer":5082,"inputDevice":qa.DEVICE,"fontBefore":original_font,"requestedFont":scale,"pins":pins},indent=2),encoding="utf-8")
run_id=str(uuid.uuid4());previous=0;events=[];errors=[];primary=None;process=None;trace=None
try:
    android.adb("shell","settings","put","system","font_scale",scale)
    with (folder/"instrumentation.txt").open("wb") as log,(folder/"kernel-keys.log").open("wb") as kernel:
        android.guard()
        process=subprocess.Popen([str(android.ADB),"-P","5082","-s",android.SERIAL,"shell","am","instrument","-w","-r","-e","qaRunId",run_id,"-e","class",qa.PACKAGE+".BackupJobsReaderPhase#pendingRestartAndStopUseActualTalkBackKeyboardInFourModes",qa.PACKAGE+".test/"+qa.PACKAGE+".VaultTestRunner"],stdout=log,stderr=subprocess.STDOUT,env=android.ENV)
        trace=subprocess.Popen([str(android.ADB),"-P","5082","-s",android.SERIAL,"shell","getevent","-lt",qa.DEVICE],stdout=kernel,stderr=subprocess.STDOUT,env=android.ENV)
        deadline=time.monotonic()+600
        while process.poll() is None:
            assert trace.poll() is None,"Kernel trace stopped"
            assert time.monotonic()<deadline,"Reader deadline expired; retain pending checkpoint"
            raw=qa.adb("exec-out","run-as",qa.PACKAGE,"cat","files/qa03-key-request.json",missing_ok=True)
            try:request=json.loads(raw)
            except (ValueError,UnicodeDecodeError):
                time.sleep(.1);continue
            code=qa.request_key(request,run_id,previous)
            if process.poll() is not None:break
            if code is None:
                time.sleep(.1);continue
            qa.shortcut(code,request.get("control",False))
            qa.adb("shell","-T","run-as",qa.PACKAGE,"tee","files/qa03-key-ack.json",data=json.dumps(request).encode())
            previous=request["sequence"];events.append(request)
except BaseException as error:
    primary=error
finally:
    for code in (28,105,106,56,29):qa.attempt(errors,"release key "+str(code),lambda code=code:qa.key(code,0))
    if process is not None and process.poll() is None:
        # No force-stop of a mutating fixture: allow its45s acknowledgement failure and durable finally to finish.
        qa.attempt(errors,"await native restoration",lambda:process.wait(timeout=120))
    terminal=(folder/"instrumentation.txt").read_bytes() if (folder/"instrumentation.txt").exists() else b""
    released=process is None or (process.poll() is not None and re.search(rb"INSTRUMENTATION_CODE: -?\d+",terminal) is not None)
    if trace is not None:
        qa.attempt(errors,"stop owned trace",trace.terminate)
        qa.attempt(errors,"await owned trace",lambda:trace.wait(timeout=10))
    if released:
        inventory=qa.attempt(errors,"list native exports",lambda:android.adb("shell","run-as",qa.PACKAGE,"ls","-1","files"))
        exported=set((inventory or b"").decode().split())
        def export(name,target,png=False):
            raw=qa.adb("exec-out","run-as",qa.PACKAGE,"cat","files/"+name)
            if png:assert raw.startswith(b"\x89PNG\r\n\x1a\n")
            else:json.loads(raw)
            (folder/target).write_bytes(raw)
        for suffix in ("result","guard","failure"):
            name=f"qa-f23-reader-{run_id}-{suffix}.json"
            if name in exported:
                qa.attempt(errors,"read "+suffix,lambda name=name,suffix=suffix:export(name,suffix+".json"))
        if (folder/"failure.json").exists():
            name=f"qa-f23-reader-{run_id}-failure.png"
            if name in exported:
                qa.attempt(errors,"read failure original",lambda:export(name,"failure.png",True))
        if original_font=="null":qa.attempt(errors,"restore absent font",lambda:android.adb("shell","settings","delete","system","font_scale"))
        else:qa.attempt(errors,"restore font",lambda:android.adb("shell","settings","put","system","font_scale",original_font))
    else:errors.append("Native invocation remains unresolved; appearance checkpoint and requested font retained")
    (folder/"controller.json").write_text(json.dumps({"runId":run_id,"events":events,"nativeReleased":released,"primaryFailure":repr(primary) if primary else None,"cleanupErrors":errors,"fontAfter":android.adb("shell","settings","get","system","font_scale").decode().strip()},indent=2),encoding="utf-8")
if primary:raise primary
assert not errors,errors
raw=(folder/"instrumentation.txt").read_bytes()
require_pass(raw)
result=json.loads((folder/"result.json").read_text(encoding="utf-8"))
assert len(result)==4 and {(r["language"],r["theme"]) for r in result}=={(language,theme) for language in ("en","ar") for theme in ("dark","light")}
assert all(r["fontScale"]==float(scale) and r["restartCancelRestoredOpenerFocus"] and r["stoppedAcknowledgementDismissed"] and r["programmaticInputSetup"] and len(r["pendingTrace"])==6 and len(r["dialogTrace"])>=4 and r["acknowledgementFocus"]["content"].strip() in ("Backup stopped.","توقف النسخ.") for r in result)
kernel=(folder/"kernel-keys.log").read_text(encoding="utf-8")
verify_kernel_keys(events,kernel)
for name,key in [("KEY_LEFT",21),("KEY_RIGHT",22),("KEY_ENTER",66)]:
    assert sum(name in line.split() and "DOWN" in line.split() for line in kernel.splitlines())==sum(event["key"]==key for event in events),(name,"kernel/request count mismatch")
assert sum("KEY_LEFTALT" in line.split() and "DOWN" in line.split() for line in kernel.splitlines())==len(events)
assert sum("KEY_LEFTCTRL" in line.split() and "DOWN" in line.split() for line in kernel.splitlines())==sum(event.get("control",False) for event in events)
guard=json.loads((folder/"guard.json").read_text(encoding="utf-8"))
assert guard["before"]==guard["after"]=="7b6a1ecb0ecd956aea204c1cfd580efe848232a301e63cf13f593990c05b38cf" and guard["walletUnchanged"]
assert android.adb("shell","settings","get","system","font_scale").decode().strip()==original_font
assert all(hashlib.sha256((ROOT/name).read_bytes()).hexdigest()==digest for name,digest in pins.items())
(folder/"acceptance.json").write_text(json.dumps({"status":"verified","modes":4,"fontScale":float(scale),"hardwareShortcuts":len(events),"exactKernelEventOrder":True,"nativeReleased":released,"fullWalletRestored":True,"fontRestored":True,"frozenInputsUnchanged":True,"scope":"Actual installed TalkBack with hardware keyboard; acoustic output and physical devices remain separate"},indent=2),encoding="utf8")
print("Four changed-control reader modes passed; "+str(len(events))+" physical keyboard shortcuts; full wallet and font restored",flush=True)
