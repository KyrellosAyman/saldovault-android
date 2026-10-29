"""Verify candidate CSV scope, disclosure and action geometry in native appearance modes, without committing."""
import contextlib
import hashlib
import json
import re
import subprocess
import time
import traceback
import sys

from owned import android, ROOT, tap_native, tree, scroll_app, NativeTreeUnavailable, focused_window

prefix=sys.argv[1]
assert re.fullmatch(r"b[0-9]{2}",prefix)
selected=set(sys.argv[2:])
allowed={f"{language}-{theme}-{scale}" for language in ("en","ar") for theme in ("dark","light") for scale in (100,200)}
assert selected<=allowed
if not selected:selected=allowed
folder = android.EVIDENCE / ("matrix-"+prefix)
folder.mkdir(exist_ok=False)
runner = "com.saldovault.app.test/com.saldovault.app.VaultTestRunner"
results = []
font_before = android.adb("shell", "settings", "get", "system", "font_scale").decode().strip()
words = {
    "More": "المزيد", "Backup & restore": "النسخ والاستعادة", "Import & export": "الاستيراد والتصدير",
    "Import transaction CSV · preview first": "استيراد CSV للمعاملات · معاينة أولاً",
    "Review CSV import": "مراجعة استيراد CSV", "Import reviewed rows": "استيراد الصفوف المراجعة", "Cancel": "إلغاء",
}


def texts():
    return [node.get(attribute, "") for node in tree().iter("node") for attribute in ("text","content-desc")]


def wait_text(text):
    deadline = time.monotonic() + 60
    while True:
        try:
            if text in texts():return
        except NativeTreeUnavailable:
            pass
        assert time.monotonic() < deadline, "Native text missing: " + text


native_released=True

def journal_pending():
    names=android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().splitlines()
    return any(name.strip().startswith("qa-backup-controls-preimage.json") for name in names)

def instrument(method, label, extra=(), phase="ReportsDesignPhase"):
    global native_released
    assert native_released, "Prior native invocation has no terminal acknowledgement; recovery remains pending"
    command = ["shell", "am", "instrument", "-w", "-r", "-e", "class", "com.saldovault.app."+phase+"#" + method, "-e", "evaluationLabel", label, *extra, runner]
    native_released=False
    try:
        output = android.adb(*command)
    except subprocess.CalledProcessError as error:
        (folder / (label + "-" + method + "-failed.txt")).write_bytes(error.output)
        raise
    native_released=bool(re.search(rb"INSTRUMENTATION_CODE: -?\d+",output))
    (folder / (label + "-" + method + ".txt")).write_bytes(output)
    assert native_released and re.search(rb"OK \(1 test\)", output) and b"FAILURES!!!" not in output, output.decode()


def reach_app(text, activate=True):
    for attempt in range(7):
        current = tree()
        parents = {child: parent for parent in current.iter() for child in parent}
        matches = [node for node in current.iter("node") if text in [node.get("text"), node.get("content-desc")]]
        if len(matches) == 1:
            node = matches[0]
            while node.get("clickable") != "true":
                node = parents[node]
            _, y1, _, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
            if y2 - y1 >= 63:
                if activate:tap_native(owner="com.saldovault.app", text=text)
                return
        assert attempt < 6, "Native control remains unreachable: " + text
        scroll_app("down")


def pick_csv(filename):
    wait_text("Show roots")
    current = texts()
    if filename not in current:
        tap_native(owner="com.google.android.documentsui", text="Show roots")
        wait_text("Downloads")
        tap_native(owner="com.google.android.documentsui", text="Downloads")
    current = texts()
    if "List view" in current:
        tap_native(owner="com.google.android.documentsui", text="List view")
    wait_text(filename)
    tap_native(owner="com.google.android.documentsui", text=filename)


def preview_scope(label,language):
    expected={"الحساب: Daily bank · البنك","الفئة: الطعام والمطاعم"} if language=="ar" else {"Account: Daily bank · البنك","Category: Food & dining"}
    observed=set()
    for attempt in range(5):
        current=tree();observed.update(node.get("text","") for node in current.iter("node"))
        if expected<=observed:return
        parents={child:parent for parent in current.iter() for child in parent}
        anchor=next((node for node in current.iter("node") if "Scope lunch" in node.get("text","") or node.get("text","") in expected),None)
        assert anchor is not None,"First preview row scope is unreachable"
        while anchor.get("scrollable")!="true":anchor=parents[anchor]
        x1,y1,x2,y2=map(int,re.findall(r"\d+",anchor.get("bounds")))
        window=focused_window(android.adb("shell","dumpsys","window").decode(),"com.saldovault.app")
        assert x2>x1 and y2-y1>80
        assert focused_window(android.adb("shell","dumpsys","window").decode(),"com.saldovault.app")==window
        android.adb("shell","input","swipe",(x1+x2)//2,y2-(y2-y1)//5,(x1+x2)//2,y1+(y2-y1)//5,400)
        android.capture(label+"-scope"+str(attempt))
    raise AssertionError("Readable CSV scope missing: "+repr(expected-observed))


assert not journal_pending(), "Existing durable checkpoint requires recovery before changing font scale"
with (folder / "controller.txt").open("w", encoding="utf-8") as log:
    try:
        for scale in [1.0, 2.0]:
            android.adb("shell", "settings", "put", "system", "font_scale", scale)
            for language in ["en", "ar"]:
                for theme in ["dark", "light"]:
                    if f"{language}-{theme}-{int(scale*100)}" not in selected:continue
                    label = prefix+"-" + language + "-" + theme + "-" + str(int(scale * 100))
                    prepared = False
                    attempted = False
                    assert not journal_pending(), "Existing durable checkpoint requires separate recovery"
                    case = {"label": label, "language": language, "theme": theme, "scale": scale, "status": "running"}
                    results.append(case)
                    try:
                        with contextlib.redirect_stdout(log):
                            attempted=True
                            instrument("prepareAppearanceForExternalJourney", label, ["-e", "language", language, "-e", "theme", theme])
                            prepared = True
                            raw = android.adb("exec-out", "run-as", "com.saldovault.app", "cat", "files/qa-f20/" + label + "/appearance.json")
                            (folder / (label + "-appearance.json")).write_bytes(raw)
                            assert abs(json.loads(raw)["fontScale"] - scale) < 0.001
                            tr = lambda text: words[text] if language == "ar" else text
                            android.adb("shell", "am", "start", "-n", "com.saldovault.app/.MainActivity")
                            wait_text(tr("More"))
                            reach_app(tr("More")); reach_app(tr("Backup & restore")); reach_app(tr("Import & export"))
                            reach_app("تنسيق CSV" if language=="ar" else "CSV format",activate=False)
                            assert not any(text.startswith("UTF-8 · date, type, amount") for text in texts())
                            reach_app(tr("Import transaction CSV · preview first"))
                            pick_csv("UX-F20-valid.csv"); wait_text(tr("Review CSV import"))
                            android.capture(label + "-valid")
                            subprocess.check_call([sys.executable,"-X","utf8",str(ROOT/"docs/evidence/ux-f20/controllers/dialog-actions-check.py"),str(android.EVIDENCE/(label+"-valid")/"native.xml")])
                            preview_scope(label,language)
                            assert any(text.startswith("3 ") and ("valid rows" in text if language == "en" else "صفوف صالحة" in text) for text in texts())
                            tap_native(owner="com.saldovault.app", text=tr("Cancel"))
                            android.capture(label + "-controls")
                            reach_app(tr("Import transaction CSV · preview first"))
                            pick_csv("UX-F20-invalid.csv"); wait_text(tr("Review CSV import"))
                            android.capture(label + "-invalid")
                            subprocess.check_call([sys.executable,"-X","utf8",str(ROOT/"docs/evidence/ux-f20/controllers/dialog-actions-check.py"),str(android.EVIDENCE/(label+"-invalid")/"native.xml")])
                            assert any(text.startswith("0 ") and ("2 errors" in text if language == "en" else "2 أخطاء" in text) for text in texts())
                            current = tree(); parents = {child: parent for parent in current.iter() for child in parent}
                            node = next(node for node in current.iter("node") if node.get("text") == tr("Import reviewed rows"))
                            while node.get("enabled") != "false" and node in parents:
                                node = parents[node]
                            assert node.get("enabled") == "false" and any(child.get("class")=="android.widget.Button" for child in node.iter("node"))
                            tap_native(owner="com.saldovault.app", text=tr("Cancel"))
                            case["status"] = "observed"
                    except BaseException:
                        case["status"] = "failed"
                        (folder / (label + "-failure.txt")).write_text(traceback.format_exc(), encoding="utf-8")
                        raise
                    finally:
                        try:
                            if attempted and (prepared or journal_pending()):
                                instrument("restoreAfterExternalJourney", label)
                            assert not journal_pending(), "Durable restoration remains unresolved"
                            instrument("captureCurrentWalletReadOnly",label+"-after",phase="LocalizationWalletPhase")
                            raw=android.adb("exec-out","run-as","com.saldovault.app","cat","files/qa-f02-"+label+"-after-wallet.json")
                            (folder/(label+"-wallet.json")).write_bytes(raw)
                            assert json.loads(raw)["fingerprint"]=="8b1b834c688f37d73604ecaf3af8bb1abbcd11c5ca78460bff8946959f99b3b0"
                            case["exactFullWalletRestoredByDurableGuard"] = True
                        except BaseException:
                            case["cleanupError"]=traceback.format_exc()
                            if case["status"]!="failed":
                                raise
                        finally:
                            (folder / "results.json").write_text(json.dumps(results, indent=2) + "\n")
                            log.flush()
                    print(label, "valid/invalid native previews observed; full wallet restored", flush=True)
    finally:
        if native_released:
            if font_before == "null":
                android.adb("shell", "settings", "delete", "system", "font_scale")
            else:
                android.adb("shell", "settings", "put", "system", "font_scale", font_before)
        font_after=android.adb("shell", "settings", "get", "system", "font_scale").decode().strip()
        (folder / "font-restoration.json").write_text(json.dumps({"before": font_before, "after":font_after,"nativeReleased":native_released,"restored":native_released and font_before==font_after}, indent=2) + "\n")
        if native_released:assert font_before==font_after, "Font restoration differs"
assert len(results) == len(selected) and all(case["status"] == "observed" and case["exactFullWalletRestoredByDurableGuard"] for case in results)
print(str(len(selected))+" native candidate modes verified; no CSV commit", flush=True)
