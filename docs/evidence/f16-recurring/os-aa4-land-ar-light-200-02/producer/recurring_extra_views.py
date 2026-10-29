"""Separate, scoped landscape IME and same-fixture before/current full-root proofs."""
import argparse
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
import traceback

if sys.flags.optimize:
    raise SystemExit("Run without -O: extra-view guards must remain enabled")

import recurring_journey as journey
import merged10_install as install
import verify_recurring_os_receipts as verifier

ROOT = journey.ROOT
EVIDENCE = ROOT / "docs/evidence/f16-recurring"
OLD = Path("D:/_Personal_Apps/SaldoVault/artifacts/f16-recurring-before/app.apk")
OLD_SHA = "116548cddced308569b55c52a479cb83a0317183e7e0ad1368ed655251bd71e0"


def save(path, value):
    path.write_text(json.dumps(value, indent=2) + "\n", encoding="utf8")


def field_identity(d):
    return (d.uid, d.live_pid, d.focused_token, d.scope, d.title)


def focused_value(d, label, identity):
    d.observe()
    assert field_identity(d) == identity, "Focused field owner changed"
    found=d.matches(label, editable=True)
    focused=[node for node in d.tree.iter("node") if node.get("class")=="android.widget.EditText" and node.get("focused")=="true"]
    assert len(found)==len(focused)==1 and found[0] is focused[0], "Focused field is ambiguous or lost"
    node=found[0]
    assert node.get("package")==journey.PACKAGE and node.get("enabled")=="true" and node.get("password")=="false"
    rectangle,viewport=d.node_viewport(node)
    # Native outlined fields expose their input content as one inset leaf View.
    slots=[]
    for child in node:
        if child.get("class")!="android.view.View" or child.get("text") or child.get("content-desc") or len(child):continue
        area=journey.bounds(child.get("bounds",""))
        if rectangle[0]<area[0]<area[2]<rectangle[2] and rectangle[1]<area[1]<area[3]<rectangle[3]:slots.append((child,area))
    assert len(slots)==1, "Missing or ambiguous native input content slot"
    child,slot=slots[0];ime=d.ime()
    assert child.get("package")==journey.PACKAGE and child.get("enabled")=="true" and child.get("clickable")=="false"
    assert ime and 0<=slot[0]<slot[2]<=d.size[0] and 0<=slot[1]<slot[3]<=d.size[1]
    assert viewport[0]<=slot[0]<slot[2]<=viewport[2] and viewport[1]<=slot[1]<slot[3]<=viewport[3] and slot[3]<=ime[1], "Native input content is clipped or overlaps IME"
    value=node.get("text", "");assert len(value)<=80 and value!=label
    d.record("extra-focused-value-observation",label=label,value=value,identity=identity,fieldBounds=rectangle,contentBounds=slot,viewport=viewport,ime=ime,readOnlyNoPointer=True,xml=f"{d.sequence:03d}.xml")
    return value


def landscape_replace(d, label, value, *, direction="down", keep_ime=False):
    assert re.fullmatch(r"[A-Za-z0-9 .:_-]{1,80}",value)
    d.hide_ime()
    d.touch(d.target(label,direction=direction,editable=True),label)
    identity=field_identity(d);d.wait_ime_arrival()
    previous=focused_value(d,label,identity)
    d.shell("input","keyevent","123")
    d.shell("input","keyevent",*(["67"]*(len(previous)+1)))
    assert focused_value(d,label,identity)=="", "OS value clearing failed"
    d.shell("input","text",value.replace(" ","%s"))
    assert focused_value(d,label,identity)==value, "OS replacement was not read back"
    d.record("os-replace",label=label,before=previous,after=value,freshNativeReadback=True,extraOnlyFocusedObserver=True)
    if not keep_ime:d.hide_ime()


def clearance(d, name):
    assert d.ime(), "An actual keyboard is required"
    proofs = []
    for label in [d.tr("Save", "حفظ"), d.tr("Cancel", "إلغاء")]:
        node = d.target(label); rectangle = journey.bounds(node.get("bounds", "")); ime = d.ime()
        assert ime and min(rectangle[2]-rectangle[0], rectangle[3]-rectangle[1])+1 >= 48*d.density and rectangle[3] <= ime[1]
        proofs.append({"label": label, "bounds": rectangle, "ime": ime, "full48dpAboveIme": True})
    d.capture(name)
    d.record("extra-ime-actions", screenshot=name + ".png", proofs=proofs)
    return proofs


def installed(d, apk, expected, name):
    assert verifier.sha_bytes(apk.read_bytes()) == expected
    d.cold_stop(); d.identity()
    output = d.adb("install", "-r", str(apk), timeout=120)
    (d.folder / (name + "-install.log")).write_bytes(output); assert b"Success" in output
    d.options.app_apk = apk
    assert d.installed_pins() == {journey.PACKAGE: expected, journey.PACKAGE + ".test": install.TEST}
    d.record("extra-apk-qualified", name=name, sha256=expected)


def actual_app_hash(d):
    d.identity()
    location=d.shell("pm","path",journey.PACKAGE).decode().strip().removeprefix("package:")
    assert location.startswith("/data/app/") and location.endswith("/base.apk")
    digest=d.shell("sha256sum",location).decode().split()[0]
    assert digest in [install.APP,OLD_SHA],"Unexpected installed APK: retain state"
    return digest


def regular_checkpoint(result, path):
    if result.returncode == 1 and (result.stdout+result.stderr).rstrip(b"\r\n") == f"ls: {path}: No such file or directory".encode():
        return False
    result.check_returncode(); fields=result.stdout.split()
    assert not result.stderr and len(result.stdout.splitlines()) == 1 and len(fields) >= 8 and fields[-1] == path.encode()
    assert re.fullmatch(br"-[rwxstST-]{9}",fields[0]),"Checkpoint is not an authenticated regular file"
    return True


def checkpoint(d):
    d.identity();path=d.remote+"/preimage.json"
    command=journey.ADB+["shell","-T","run-as",journey.PACKAGE,"ls","-ld",path]
    result=subprocess.run(command,capture_output=True,timeout=40)
    number=len(list(d.folder.glob("checkpoint-probe-*.json")))
    save(d.folder/f"checkpoint-probe-{number:02d}.json",{"command":command,"exitCode":result.returncode,"stdoutHex":result.stdout.hex(),"stderrHex":result.stderr.hex()})
    if not regular_checkpoint(result,path):return None
    raw=d.adb("exec-out","run-as",journey.PACKAGE,"cat",path);assert 0 < len(raw) <= 2_000_000
    value=verifier.load(raw)
    assert value["label"] == d.options.run and value["fingerprint"] == verifier.BASELINE and value["rawSha256"] == verifier.RAW
    assert verifier.sha_bytes(verifier.field_bytes(raw,"raw")) == verifier.RAW
    assert value["raw"]["entries"] == value["raw"]["postings"] == []
    (d.folder/f"authenticated-checkpoint-{number:02d}.json").write_bytes(raw)
    return raw


def execute(options):
    assert re.fullmatch(r"os-[a-z0-9-]{1,45}", options.run)
    assert (options.language, options.theme, options.font_scale) in [("en", "dark", "1.0"), ("ar", "light", "2.0")]
    assert verifier.sha_bytes((EVIDENCE / "recurring_journey.py").read_bytes()) == "2beac921d8d9b3e0940a60c2c381e6c12589243bc71a2b6a5a200469005a7c3c"
    assert verifier.sha_bytes((ROOT / "app/src/androidTest/java/com/saldovault/app/RecurringJourneyPhase.kt").read_bytes()) == "b6fb4eed7d4408a74054ff510be246c435398628ee32cbf8ef646a4482dd4519"
    options.restore_only=False; options.capture_only=True; options.expected_fingerprint=verifier.BASELINE
    options.app_apk=install.ARTIFACT / "app-x86_64-debug.apk"; options.test_apk=install.ARTIFACT / "app-debug-androidTest.apk"
    d=journey.Device(options); d.identity(); before=install.host(d); d.cold_stop()
    assert before == json.loads((EVIDENCE / "merged-regression-m10a01/postflight.json").read_bytes())["host"]
    assert install.inventory(d) == [] and before["size"] == "Physical size: 480x1000" and before["density"] == "Physical density: 200"
    save(d.folder / "before-full-host.json", before)
    producer=d.folder / "producer"; producer.mkdir()
    hashes={}
    for source in [Path(__file__), EVIDENCE / "recurring_journey.py", ROOT / "app/src/androidTest/java/com/saldovault/app/RecurringJourneyPhase.kt"]:
        shutil.copyfile(source,producer/source.name); hashes[source.name]=verifier.sha_bytes(source.read_bytes())
    save(d.folder / "preflight.json", {"settings":before["settings"],"permissions":before["permissions"],"installedApkSha256":before["installedApkSha256"],
        "producerSha256":hashes,"run":options.run,"fontScale":options.font_scale,"mode":options.mode,"financialUiSavePlanned":False})
    prepared=False; failure=None; cleanup=[]; proofs={}; old_used=False; wallet_restored=False
    try:
        d.shell("cmd","connectivity","airplane-mode","enable");d.shell("svc","wifi","disable")
        d.wait_setting("global","airplane_mode_on","1");d.wait_setting("global","wifi_on","0")
        d.shell("settings","put","system","font_scale",options.font_scale);d.wait_setting("system","font_scale",options.font_scale)
        if options.mode == "landscape":
            d.shell("wm","size","1000x480")
            assert d.shell("wm","size").decode().splitlines() == ["Physical size: 480x1000","Override size: 1000x480"]
        d.size=tuple(map(int,re.findall(r"(\d+)x(\d+)",d.shell("wm","size").decode())[-1]))
        d.density=int(re.findall(r"(?:Physical|Override) density: (\d+)",d.shell("wm","density").decode())[-1])/160
        d.phase("prepare");prepared=True
        d.open_bills();d.capture("01-current-full-main")
        if options.mode == "landscape":
            state=d.native_state()
            d.tap(d.tr("New recurring expense","مصروف متكرر جديد"));d.wait_owner("dialog",d.tr("Recurring expense","مصروف متكرر"))
            landscape_replace(d,d.tr("Name","الاسم"),"F16 landscape draft")
            d.choice(d.tr("Source account","حساب الخصم"),state["bankName"]+" · EGP")
            landscape_replace(d,d.tr("Amount · ","المبلغ · ")+"EGP","100.00",keep_ime=True)
            proofs["numeric"]=clearance(d,"02-numeric-ime")
            landscape_replace(d,d.tr("Name","الاسم"),"F16 landscape alpha",direction="up",keep_ime=True)
            proofs["alphabetic"]=clearance(d,"03-alphabetic-ime")
            d.tap(d.tr("Cancel","إلغاء"));d.wait_owner("activity")
            deadline=time.monotonic()+10
            while d.ime():
                assert time.monotonic()<deadline,"Cancelled editor did not release the real IME"
            d.capture("04-cancelled-full-main")
        else:
            d.phase("readOnlyReadback")
            installed(d,OLD,OLD_SHA,"before")
            old_used=True
            d.open_bills();d.capture("02-before-full-main")
            installed(d,install.ARTIFACT / "app-x86_64-debug.apk",install.APP,"current-restored")
        d.phase("readOnlyReadback")
    except BaseException:
        failure=traceback.format_exc();(d.folder / "primary-failure.txt").write_text(failure,encoding="utf8")
        if not d.phase_pending:
            try:
                d.identity();(d.folder/"failure-screen.png").write_bytes(d.adb("exec-out","screencap","-p"))
            except BaseException:
                cleanup.append(traceback.format_exc())
    finally:
        if not d.phase_pending:
            try:
                d.cold_stop()
                if actual_app_hash(d) != install.APP:
                    installed(d,install.ARTIFACT / "app-x86_64-debug.apk",install.APP,"cleanup-current-restored")
                d.options.app_apk=install.ARTIFACT / "app-x86_64-debug.apk"
                prepared=checkpoint(d) is not None
                if prepared:
                    d.phase("restore");d.phase("verifyRestored");wallet_restored=True;d.export_native()
                else:
                    remote="files/qa-f16-journey/"+install.prior.GUARD_LABEL+"/cold-restored.json"
                    original=d.adb("exec-out","run-as",journey.PACKAGE,"cat",remote)
                    install.prior.guard(d,"no-checkpoint-cold-baseline",original)
                    wallet_restored=True
            except BaseException:
                cleanup.append(traceback.format_exc())
        try:
            assert wallet_restored and not d.phase_pending,"Native rollback is unqualified; retain offline viewport and preimage"
            d.cold_stop()
            if options.mode == "landscape":d.shell("wm","size","reset")
            d.restore_host(before["settings"],before["permissions"],before["installedApkSha256"])
            after=install.host(d);save(d.folder/"after-full-host.json",after);assert after==before and install.inventory(d)==[]
        except BaseException:
            cleanup.append(traceback.format_exc())
        result={"scope":"Separate actual landscape IME/cancel or same-fixture APK comparison; no financial UI Save or full-journey claim",
            "passed":failure is None and not cleanup,"primaryFailure":failure,"cleanupFailures":cleanup,"mode":options.mode,"proofs":proofs,
            "oldApkUsed":old_used,"oldApkSha256":OLD_SHA if old_used else None,"currentApkSha256":install.APP,"testApkSha256":install.TEST,
            "exactOriginalWalletAndFullOSRestored":prepared and wallet_restored and not cleanup,"phaseStillRunning":d.phase_pending,"financialUiSaveExecuted":False,"releaseAuthorized":False}
        save(d.folder/"result.json",result)
    assert result["passed"],"Retain extra-view failure and recovery preimage"
    print(json.dumps({"extraViewPassed":options.run,"mode":options.mode,"exactWalletAndFullOS":True,"financialUiSaveExecuted":False}),flush=True)


def self_check():
    from unittest.mock import Mock
    import xml.etree.ElementTree as ET
    def field():
        d=Mock();d.uid=10216;d.live_pid="23457";d.focused_token="owned";d.scope="dialog";d.title="Recurring expense";d.sequence=1;d.size=(1000,480)
        d.tree=ET.fromstring('<hierarchy><node class="android.widget.EditText" package="com.saldovault.app" enabled="true" focused="true" password="false" bounds="[259,57][965,199]" text=""><node class="android.view.View" package="com.saldovault.app" enabled="true" clickable="false" bounds="[279,110][945,179]" /></node></hierarchy>')
        n=next(d.tree.iter("node"));d.matches.return_value=[n];d.ime.return_value=(0,204,1000,480)
        d.node_viewport.side_effect=lambda node:(journey.bounds(node.get("bounds")),(259,70,965,199))
        return d,n
    d,n=field();assert focused_value(d,"Name",field_identity(d))=="";d.touch.assert_not_called();d.target.assert_not_called()
    d.node_viewport.side_effect=lambda node:((259,70,965,199),(259,70,965,199))
    assert focused_value(d,"Name",field_identity(d))==""
    for mutate in [lambda d,n:setattr(d,"uid",9),lambda d,n:setattr(d,"live_pid","9"),lambda d,n:setattr(d,"focused_token","foreign"),lambda d,n:setattr(d,"scope","activity"),lambda d,n:setattr(d,"title","Other"),
        lambda d,n:d.matches.configure_mock(return_value=[n,n]),lambda d,n:n.set("focused","false"),lambda d,n:n.set("class","android.view.View"),lambda d,n:n.set("package","foreign"),lambda d,n:n.set("enabled","false"),lambda d,n:n.set("password","true"),
        lambda d,n:n[0].set("bounds","[279,65][945,179]"),lambda d,n:n[0].set("bounds","[279,110][945,205]"),lambda d,n:d.ime.configure_mock(return_value=None),lambda d,n:n.append(ET.fromstring(ET.tostring(n[0]))),lambda d,n:n.set("text","x"*81)]:
        d,n=field();identity=field_identity(d);d.observe.side_effect=lambda:mutate(d,n)
        try:focused_value(d,"Name",identity)
        except AssertionError:pass
        else:raise AssertionError("Invalid focused observer accepted")
        d.touch.assert_not_called();d.target.assert_not_called()
    sample=ET.parse(EVIDENCE/"os-aa4-land-ar-light-200-01/015.xml").getroot()
    d,n=field();d.tree=sample;actual=[x for x in sample.iter("node") if x.get("class")=="android.widget.EditText"];assert len(actual)==1;d.matches.return_value=actual
    assert focused_value(d,"الاسم",field_identity(d))==""
    def actual(relative, ime):
        d=object.__new__(journey.Device);d.uid=10216;d.live_pid="23457";d.focused_token="owned";d.scope="dialog";d.title="Recurring expense";d.sequence=1;d.size=(1000,480)
        d.tree=ET.parse(EVIDENCE/relative).getroot();d.parents={c:n for n in d.tree.iter() for c in n}
        d.observe=Mock();d.ime=lambda:ime;d.record=Mock()
        return d
    for relative,ime,label,value in [("os-aa4-land-ar-light-200-01/015.xml",(0,204,1000,480),"الاسم",""),
        ("os-aa4-land-en-dark-100-01/025.xml",(0,247,1000,480),"Amount · EGP","100.00"),
        ("os-aa4-land-en-dark-100-01/036.xml",(0,199,1000,480),"Name","F16 landscape alpha")]:
        d=actual(relative,ime);assert focused_value(d,label,field_identity(d))==value
    for invalid in ["wrong-label","no-intersection","duplicate-focused"]:
        d=actual("os-aa4-land-ar-light-200-01/015.xml",(0,204,1000,480));label="الاسم"
        if invalid=="wrong-label":label="Not the Name label"
        elif invalid=="no-intersection":
            for node in d.tree.iter("node"):
                if node.get("scrollable")=="true":node.set("bounds","[0,0][10,10]")
        else:d.tree.append(ET.fromstring('<node class="android.widget.EditText" focused="true" />'))
        try:focused_value(d,label,field_identity(d))
        except AssertionError:pass
        else:raise AssertionError("Real label/viewport/focus refusal failed")
    for wrong in [None,"clear","final"]:
        d,n=field();d.target.return_value=n;n.set("text","old")
        def shell(*args):
            if args[:2]==("input","keyevent") and args[2]=="67" and wrong!="clear":n.set("text","")
            if args[:2]==("input","text"):n.set("text","wrong" if wrong=="final" else args[2].replace("%s"," "))
        d.shell.side_effect=shell
        try:landscape_replace(d,"Name","new value",keep_ime=True)
        except AssertionError:assert wrong
        else:assert wrong is None
        assert d.touch.call_count==d.target.call_count==1;d.swipe.assert_not_called()
    print("Focused observer: full/partial and retained actual slot pass; identity/ambiguity/focus/type/owner/password/content/IME/value controls refuse; one strict pointer target only")
    d=Mock();d.density=1.25;d.tr=lambda en,ar:en;d.ime.return_value=(0,300,1000,480)
    d.target.side_effect=lambda label:{"bounds":"[100,200][200,260]"}
    assert len(clearance(d,"clean"))==2
    d.ime.return_value=(0,250,1000,480)
    try:clearance(d,"clipped")
    except AssertionError:pass
    else:raise AssertionError("IME-overlapped action accepted")
    d.ime.return_value=(0,300,1000,480);d.target.side_effect=lambda label:{"bounds":"[100,200][200,240]"}
    try:clearance(d,"small")
    except AssertionError:pass
    else:raise AssertionError("Sub48dp action accepted")
    path="files/qa-f16-journey/owned/preimage.json"
    result=lambda code,out=b"",err=b"":subprocess.CompletedProcess([],code,out,err)
    present=f"-rw------- 1 u0_a216 u0_a216 123 2026-10-30 10:10 {path}\n".encode()
    assert regular_checkpoint(result(0,present),path)
    assert not regular_checkpoint(result(1,err=f"ls: {path}: No such file or directory\n".encode()),path)
    for bad in [result(1,err=b"Permission denied\n"),result(0),result(0,present.replace(b"-rw-------",b"drwx------")),result(0,present.replace(b"-rw-------",b"lrwx------"))]:
        try:regular_checkpoint(bad,path)
        except (AssertionError,subprocess.CalledProcessError):continue
        raise AssertionError("Denied/empty/wrong-type checkpoint accepted")
    print("Extra-view clearance and strict regular-file/absence/denied/empty/wrong-type controls pass; no device access")


if __name__ == "__main__":
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument("--self-check",action="store_true")
    parser.add_argument("--mode",choices=["landscape","compare"]);parser.add_argument("--run")
    parser.add_argument("--language",choices=["en","ar"]);parser.add_argument("--theme",choices=["dark","light"]);parser.add_argument("--font-scale",choices=["1.0","2.0"])
    args=parser.parse_args()
    if args.self_check:self_check()
    else:
        assert args.mode and args.run
        execute(args)
