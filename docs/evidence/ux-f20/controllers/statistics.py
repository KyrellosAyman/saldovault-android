"""Run the existing four-mode empty/invalid/recreated Statistics acceptance on the current candidate."""
import hashlib
import json
from pathlib import Path, PurePosixPath
import re
import subprocess
import sys
import traceback
from owned import android, ROOT

label,scale=sys.argv[1:]
assert re.fullmatch(r"stats[0-9]{2}",label) and scale in ("1.0","2.0")
folder=android.EVIDENCE/label;folder.mkdir(exist_ok=False)
font_before=android.adb("shell","settings","get","system","font_scale").decode().strip()
assert font_before=="1.0"
assert not any("qa-backup-controls-preimage" in name for name in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().splitlines())
names=["docs/evidence/ux-f20/controllers/statistics.py","app/src/androidTest/java/com/saldovault/app/EntryEditorSurveyPhase.kt","app/src/androidTest/java/com/saldovault/app/NativeScreenshots.kt","app/src/main/java/com/saldovault/app/ReportsPage.kt","app/build/intermediates/apk/debug/app-x86_64-debug.apk","app/build/intermediates/apk/androidTest/debug/app-debug-androidTest.apk"]
pins={name:hashlib.sha256((ROOT/name).read_bytes()).hexdigest() for name in names}
for name in [name for name in pins if name.endswith(".apk")]:
    package="com.saldovault.app.test" if "androidTest" in name else "com.saldovault.app"
    installed=android.adb("shell","pm","path",package).decode().strip().removeprefix("package:")
    assert android.adb("shell","sha256sum",installed).decode().split()[0]==pins[name]
(folder/"admission.json").write_text(json.dumps({"fontBefore":font_before,"requestedFont":scale,"avd":android.AVD,"pins":pins},indent=2),encoding="utf-8")
released=True;result={"label":label,"status":"running","method":"statisticsSummaryAndFiltersPreserveMoney","requestedFont":scale}
try:
    android.adb("shell","settings","put","system","font_scale",scale)
    android.guard();released=False
    command=[str(android.ADB),"-P","5082","-s",android.SERIAL,"shell","am","instrument","-w","-r","-e","class","com.saldovault.app.EntryEditorSurveyPhase#statisticsSummaryAndFiltersPreserveMoney","-e","evaluationLabel",label,"com.saldovault.app.test/com.saldovault.app.VaultTestRunner"]
    with (folder/"instrumentation.txt").open("wb") as log:
        process=subprocess.run(command,stdout=log,stderr=subprocess.STDOUT,env=android.ENV,timeout=600)
    raw=(folder/"instrumentation.txt").read_bytes()
    released=re.search(rb"INSTRUMENTATION_CODE: -?\d+",raw) is not None
    assert released and process.returncode==0 and b"OK (1 test)" in raw and b"FAILURES!!!" not in raw
    remote="files/qa-ux01-editors/"+label+"/"+scale
    paths=android.adb("shell","run-as","com.saldovault.app","find",remote,"-type","f").decode().splitlines()
    assert paths
    pulled={}
    for path in paths:
        path=path.strip();assert path.startswith(remote+"/")
        relative=PurePosixPath(path[len(remote)+1:]);assert not relative.is_absolute() and ".." not in relative.parts
        assert relative.suffix in (".png",".json",".txt")
        target=folder/"native"/Path(*relative.parts);target.parent.mkdir(parents=True,exist_ok=True)
        raw=android.adb("exec-out","run-as","com.saldovault.app","cat",path)
        if relative.suffix==".png":assert raw.startswith(b"\x89PNG\r\n\x1a\n")
        if relative.suffix==".json":json.loads(raw)
        with target.open("xb") as output:output.write(raw)
        pulled[str(relative)]=hashlib.sha256(raw).hexdigest()
    guard=json.loads((folder/"native/wallet-guard.json").read_text(encoding="utf-8"))
    assert guard["walletUnchanged"] and guard["before"]==guard["after"]=="8b1b834c688f37d73604ecaf3af8bb1abbcd11c5ca78460bff8946959f99b3b0"
    assert all(hashlib.sha256((ROOT/name).read_bytes()).hexdigest()==digest for name,digest in pins.items())
    result.update(status="verified",fourLanguageThemeModes=True,emptyInvalidResetAndRecreation=True,exactFullWalletRestored=True,pulledSha256=pulled)
except BaseException:
    result.update(status="failed",failure=traceback.format_exc());raise
finally:
    if released:android.adb("shell","settings","put","system","font_scale",font_before)
    font_after=android.adb("shell","settings","get","system","font_scale").decode().strip()
    result.update(nativeReleased=released,fontBefore=font_before,fontAfter=font_after,fontRestored=released and font_before==font_after)
    (folder/"result.json").write_text(json.dumps(result,indent=2),encoding="utf-8")
    if released:assert font_before==font_after
print("Four current Statistics empty/invalid/recreation modes passed; full wallet/font restored",flush=True)
