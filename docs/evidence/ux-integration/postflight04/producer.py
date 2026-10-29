"""Read-only final wallet, artifact, device and complete-runtime qualification."""
import ast
import hashlib
import json
from pathlib import Path
import re
import sys

if sys.flags.optimize:
    raise SystemExit("Assertions required")
root=Path(__file__).resolve().parents[4]
source=root/"docs/evidence/ux-f21/controllers/saved-state.py"
original=source.read_bytes()
node=next(n for n in ast.parse(original).body if isinstance(n,ast.FunctionDef) and n.name=="saved_background_state")
cut=next(i for i,n in enumerate(node.body) if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=="activities" for t in n.targets))
# Reuse only the complete/idle envelope; no saved-state predicate or process action.
node.body=node.body[:cut]+[ast.Return(value=ast.Name(id="text",ctx=ast.Load()))]
module=ast.fix_missing_locations(ast.Module(body=[node],type_ignores=[]));scope={"re":re}
exec(compile(module,str(source),"exec"),scope)
quiet=scope["saved_background_state"]
def no_anr(raw):
    text=quiet(raw)
    marker="ACTIVITY MANAGER LAST ANR (dumpsys activity lastanr)"
    start=text.index(marker)+len(marker)
    following=re.search(r"(?m)^ACTIVITY MANAGER ",text[start:]);assert following
    assert re.fullmatch(r"\s*<no ANR has occurred since boot>\s*-+\s*",text[start:start+following.start()]),"Retain and review actual LAST ANR section"
    return text
def no_target_event(raw):
    text=raw.decode("utf8")
    assert "beginning of events" in text and "am_proc_start" in text and "com.saldovault.app" in text
    assert not any(re.search(r"\bam_(?:anr|crash)\s*:",line) and "com.saldovault.app" in line for line in text.splitlines()),"New target ANR/crash event retained"
if sys.argv[1:]==["--self-test"]:
    raw=(root/"docs/evidence/ux-f21/postflight88/activity-verbose.txt").read_bytes()
    assert no_anr(raw) and no_anr(raw.replace(b"\r\n",b"\n").replace(b"\n",b"\r\n"))
    controls=[b"",raw[:-80],raw+b"\nError dumping service activity: dump timed out\n",raw.replace(b"ACTIVITY MANAGER SERVICES (",b"OMITTED SERVICES ("),raw.replace(b"<no ANR has occurred since boot>",b"ANR in com.saldovault.app"),(root/"docs/evidence/ux-f21/instrumentation-probe48/active-activity.txt").read_bytes()]
    for bad in controls:
        try:no_anr(bad)
        except (AssertionError,ValueError):pass
        else:raise AssertionError("Unsafe runtime accepted")
    assert source.read_bytes()==original
    actual=(root/"docs/evidence/ux-f25/reader-schedule03/anr-diagnostic01/events.txt").read_bytes()
    try:no_target_event(actual)
    except AssertionError:pass
    else:raise AssertionError("Actual target ANR event was accepted")
    print("Complete idle LF/CRLF, six unsafe-runtime controls and actual target-ANR refusal pass; zero device calls")
    raise SystemExit(0)
assert len(sys.argv) in (2,3) and re.fullmatch(r"postflight[0-9]{2}",sys.argv[1]) and root==Path.cwd()
if len(sys.argv)==3:assert re.fullmatch(r"(?:candidate|native-tests)[0-9]{2}",sys.argv[2])
label=sys.argv[1];folder=root/"docs/evidence/ux-integration"/label;folder.mkdir(exist_ok=False)
(folder/"producer.py").write_bytes(Path(__file__).read_bytes())
sys.path.insert(0,str(root/"docs/evidence/ux-f21/controllers"))
from f21_device import android
from native_log import require_pass
android.EVIDENCE=folder.parent
build_path=root/"docs/evidence/ux-integration"/sys.argv[2]/"result.json" if len(sys.argv)==3 else root/"app/build/ux-integration-latest-build.json"
build=json.loads(build_path.read_text(encoding="utf8"))
assert build["exit"]==0 and (build.get("sourcesUnchanged") or build.get("sourceStableAcrossBuild") and build.get("productionApkUnchanged"))
def pins_match():
    assert all(hashlib.sha256((root/name).read_bytes()).hexdigest()==digest for name,digest in build["sources"].items())
    for name,digest in build["apks"].items():
        assert hashlib.sha256((root/name).read_bytes()).hexdigest()==digest
        package="com.saldovault.app.test" if "androidTest" in name else "com.saldovault.app"
        installed=android.adb("shell","pm","path",package).decode().strip().removeprefix("package:")
        assert android.adb("shell","sha256sum",installed).decode().split()[0]==digest
def retain(name,*args):
    raw=android.adb(*args);(folder/name).write_bytes(raw);return raw
def journal_absent():
    assert not any(n.startswith("qa-backup-controls-preimage") for n in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().split())
android.guard();journal_absent();pins_match()
boot=retain("boot-id.txt","shell","cat","/proc/sys/kernel/random/boot_id").decode().strip()
recovery=json.loads((root/"docs/evidence/ux-f25/cold-restart01/acceptance.json").read_bytes())
assert boot==recovery["newBootId"] and boot!=recovery["oldBootId"]
old_anr=root/"docs/evidence/ux-f25/reader-schedule03/anr-diagnostic01"
retained_anr=["trace_00","trace_01","temp_anr_2339300932277413007.txt","anr_2026-10-29-23-02-36-080","anr_2026-10-29-23-03-56-903"]
names=retain("anr-inventory.txt","shell","ls","-1","/data/anr").decode().split()
assert set(names)==set(retained_anr),"New/changed ANR inventory; preserve and investigate"
for name in retained_anr:
    assert retain("retained-"+name,"exec-out","cat","/data/anr/"+name)==(old_anr/name).read_bytes(),"Earlier ANR file changed: "+name
no_target_event(retain("current-boot-events.txt","shell","logcat","-b","events","-d"))
no_anr(retain("before-activity-verbose.txt","shell","dumpsys","-t","60","activity","-a"))
names=android.adb("shell","run-as","com.saldovault.app","ls","-1","files").decode().splitlines()
assert all("qa-f02-uxi-"+label+"-"+when+"-wallet.json" not in names for when in ("b","a"))
wallets=[]
for when in ("b","a"):
    name="uxi-"+label+"-"+when;assert len(name)<=24
    require_pass(retain(when+"-instrumentation.txt","shell","am","instrument","-w","-r","-e","class","com.saldovault.app.LocalizationWalletPhase#captureCurrentWalletReadOnly","-e","evaluationLabel",name,"com.saldovault.app.test/com.saldovault.app.VaultTestRunner"))
    wallets.append(json.loads(retain(when+"-wallet.json","exec-out","run-as","com.saldovault.app","cat","files/qa-f02-"+name+"-wallet.json")))
assert wallets[0]==wallets[1] and wallets[0]["fingerprint"]=="7b6a1ecb0ecd956aea204c1cfd580efe848232a301e63cf13f593990c05b38cf"
no_anr(retain("after-activity-verbose.txt","shell","dumpsys","-t","60","activity","-a"))
no_target_event(retain("after-current-boot-events.txt","shell","logcat","-b","events","-d"))
crash=retain("crash-buffer.txt","shell","logcat","-b","crash","-d")
assert b"com.saldovault.app" not in crash,"Target crash-buffer entry retained; investigate before acceptance"
retain("app-exit-info.txt","shell","dumpsys","activity","exit-info","com.saldovault.app")
device={}
for key,args in {"size":("shell","wm","size"),"density":("shell","wm","density"),"font":("shell","settings","get","system","font_scale"),"rotation":("shell","settings","get","system","user_rotation"),"autoRotation":("shell","settings","get","system","accelerometer_rotation"),"services":("shell","settings","get","secure","enabled_accessibility_services"),"accessibility":("shell","settings","get","secure","accessibility_enabled"),"exploration":("shell","settings","get","secure","touch_exploration_enabled")}.items():device[key]=retain(key+".txt",*args).decode().strip()
assert device=={"size":"Physical size: 540x1200","density":"Physical density: 210","font":"1.0","rotation":"0","autoRotation":"1","services":"null","accessibility":"0","exploration":"0"}
journal_absent();pins_match();assert source.read_bytes()==original
(folder/"result.json").write_text(json.dumps({"status":"verified","build":build_path.relative_to(root).as_posix(),"productionAndJVMReference":build.get("productionAndJVMReference"),"exactFullWalletPreserved":True,"installedApks":build["apks"],"device":device,"completeIdleRuntimeBeforeAndAfter":True,"bootId":boot,"supportedDumpTimeoutSeconds":60,"activityManagerLastAnrEmpty":True,"oldBootAnrFilesRetainedUnchanged":True,"noNewAnrFilesSinceRecovery":True,"currentBootEventsHaveNoTargetAnrOrCrash":True,"crashBufferMentionsTarget":b"com.saldovault.app" in crash,"runtimeParserSourceSha256":hashlib.sha256(original).hexdigest(),"scope":"Recovered owned synthetic API36 boot only; earlier app ANR and pre-watchdog remain retained. No physical/Google/acoustic/release acceptance."},indent=2),encoding="utf8")
print("Read-only postflight verified exact wallet, installed/source bytes, device and complete idle runtime",flush=True)
