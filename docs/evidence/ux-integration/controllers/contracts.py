"""Run existing local-result/geometry contracts inside the durable backup preimage."""
import hashlib
import json
import re
import sys
from io import BytesIO
from PIL import Image

if sys.flags.optimize:raise SystemExit("Assertions required")
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[2]/"ux-f21/controllers"))
from f21_device import android,ROOT
android.EVIDENCE=ROOT/"docs/evidence/ux-integration"
from native_log import require_pass

methods=["CompactDesignTest#emptyBackupSecretShowsInlineGuidanceBeforeFileOrGoogleUi",
    "ExternalActivityStateTest#keyboardKeepsNavigationAndRestoreActionReachableInAllFourModes",
    "ExportResultTest#ordinaryExportsAndCancelledResultsRetainExistingBehavior",
    "ExportResultTest#ordinaryImportsAndCancelledResultsRetainExistingBehavior",
    "ExportResultTest#recreatedArchiveExportShowsPersistentLocalizedInterruption",
    "ExportResultTest#recreatedArchiveImportShowsPersistentLocalizedInterruption"]
if sys.argv[1:]==["--self-test"]:
    assert len(set(methods))==6 and all(re.fullmatch(r"[A-Za-z]+#[A-Za-z]+",method) for method in methods)
    clean=b"OK (1 test)\nINSTRUMENTATION_CODE: -1\n";require_pass(clean)
    for suffix in (b"Caused by: cleanup",b"Suppressed: cleanup",b"TimeoutException"):
        try:require_pass(clean+suffix)
        except AssertionError:pass
        else:raise AssertionError("Late native failure accepted")
    print("Six literal method identities and late-failure controls passed; zero device calls")
    raise SystemExit(0)
assert len(sys.argv)==2 and re.fullmatch(r"contracts[0-9]{2}",sys.argv[1])
label=sys.argv[1];folder=android.EVIDENCE/label;folder.mkdir(exist_ok=False)
expected="7b6a1ecb0ecd956aea204c1cfd580efe848232a301e63cf13f593990c05b38cf"
names=["docs/evidence/ux-integration/controllers/contracts.py","docs/evidence/ux-f21/controllers/native_log.py",
    "app/src/main/java/com/saldovault/app/IntegrationPages.kt","app/src/main/java/com/saldovault/app/MainActivity.kt",
    "app/src/androidTest/java/com/saldovault/app/BackupFixturePreimage.kt","app/src/androidTest/java/com/saldovault/app/BackupDesignPhase.kt",
    *["app/src/androidTest/java/com/saldovault/app/"+name+".kt" for name in ("CompactDesignTest","ExternalActivityStateTest","ExportResultTest")],
    "app/build/intermediates/apk/debug/app-x86_64-debug.apk","app/build/intermediates/apk/androidTest/debug/app-debug-androidTest.apk"]
pins={name:hashlib.sha256((ROOT/name).read_bytes()).hexdigest() for name in names}
android.guard()
assert not any(n.startswith("qa-backup-controls-preimage") for n in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().split())
assert android.adb("shell","settings","get","secure","enabled_accessibility_services").decode().strip()=="null"
font=android.adb("shell","settings","get","system","font_scale").decode().strip();assert font=="1.0"
size=android.adb("shell","wm","size").decode().strip();assert size=="Physical size: 540x1200"
for name,digest in pins.items():
    if name.endswith(".apk"):
        package="com.saldovault.app.test" if "androidTest" in name else "com.saldovault.app"
        path=android.adb("shell","pm","path",package).decode().strip().removeprefix("package:")
        assert android.adb("shell","sha256sum",path).decode().split()[0]==digest
(folder/"admission.json").write_text(json.dumps({"methods":methods,"pins":pins,"font":font,"fullWallet":expected},indent=2),encoding="utf8")
def originals():
    directories=android.adb("shell","run-as","com.saldovault.app","ls","-1","files").decode().splitlines()
    return {directory+"/"+name for directory in ("qa-clean01-export","qa-clean01-import") if directory in directories for name in android.adb("shell","run-as","com.saldovault.app","ls","-1","files/"+directory).decode().splitlines() if re.fullmatch(r"[a-f0-9]{8}-archive-(en|ar)-(dark|light)\.png",name)}
originals_before=originals()
released=True;prepared=False;primary=None;cleanup=[];passed=[];exported={}
def invoke(method,name):
    global released
    released=False
    raw=android.adb("shell","am","instrument","-w","-r","-e","class","com.saldovault.app."+method,"-e","evaluationLabel",label,"-e","expectedWallet",expected,"-e","language","en","-e","theme","dark","-e","audio","false","com.saldovault.app.test/com.saldovault.app.VaultTestRunner")
    (folder/(name+".txt")).write_bytes(raw)
    released=re.search(rb"INSTRUMENTATION_CODE: -?\d+",raw) is not None
    require_pass(raw)
try:
    invoke("BackupDesignPhase#prepareAppearanceForExternalJourney","prepare");prepared=True
    for index,method in enumerate(methods):
        invoke(method,str(index+1)+"-"+method.split("#")[0]);passed.append(method)
finally:
    primary=sys.exc_info()[1]
    if released:
        pending=any(n.startswith("qa-backup-controls-preimage") for n in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().split())
        if pending:
            try:invoke("BackupDesignPhase#restoreAfterExternalJourney","recovery")
            except BaseException as error:cleanup.append(repr(error))
        elif prepared:cleanup.append("Owned durable preimage vanished")
        if released and not cleanup:
            try:
                raw=android.adb("exec-out","run-as","com.saldovault.app","cat","files/qa-f21/"+label+"/wallet-guard.json")
                (folder/"wallet-guard.json").write_bytes(raw);guard=json.loads(raw)
                assert guard["before"]==guard["after"]==expected and guard["walletUnchanged"]
                assert android.adb("shell","settings","get","system","font_scale").decode().strip()==font
                assert android.adb("shell","wm","size").decode().strip()==size
                new_originals=originals()-originals_before
                if len(passed)==len(methods):assert len(new_originals)==8
                for name in sorted(new_originals):
                    raw=android.adb("exec-out","run-as","com.saldovault.app","cat","files/"+name)
                    assert raw.startswith(b"\x89PNG\r\n\x1a\n")
                    with Image.open(BytesIO(raw)) as image:image.load();assert image.size==(540,1200)
                    target=folder/"originals"/name;target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(raw)
                    exported[name]=hashlib.sha256(raw).hexdigest()
                assert all(hashlib.sha256((ROOT/name).read_bytes()).hexdigest()==digest for name,digest in pins.items())
            except BaseException as error:cleanup.append(repr(error))
    else:cleanup.append("Native invocation unresolved; durable preimage retained privately")
    (folder/"result.json").write_text(json.dumps({"status":"verified" if not primary and not cleanup and len(passed)==len(methods) else "failed","passed":passed,"nativeReleased":released,"primary":repr(primary) if primary else None,"cleanup":cleanup,"originalsSha256":exported,"scope":"Six existing native contracts. Synthetic result-registry file URIs are distinct from the actual OS provider journeys."},indent=2),encoding="utf8")
assert not cleanup,cleanup
print("Six existing native contracts passed; exact full wallet/font restored",flush=True)
