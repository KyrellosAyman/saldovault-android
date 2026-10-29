"""Enable and restore the already-calibrated reader on the owned synthetic AVD."""
import json
from pathlib import Path
import re
import sys
import time
import xml.etree.ElementTree as ET

if sys.flags.optimize:raise SystemExit("Assertions required")
ROOT=Path(__file__).resolve().parents[4]
sys.path.insert(0,str(ROOT/"docs/evidence/ux-f21/controllers"))
from f21_device import android
COMPONENT="com.google.android.marvin.talkback/com.google.android.marvin.talkback.TalkBackService"
KEYS={"pref_select_keymap":"default_keymap","pref_default_keymap_trigger_modifier":"trigger_modifier_alt","default_key_combo_model|keycombo_shortcut_navigate_first":"17592186044437","default_key_combo_model|keycombo_shortcut_navigate_previous_default":"21","default_key_combo_model|keycombo_shortcut_navigate_next_default":"22","default_key_combo_model|keycombo_shortcut_perform_click":"66"}
BASE={"enabled_accessibility_services":"null","accessibility_enabled":"0","touch_exploration_enabled":"0"}
def bound(raw,enabled):
    rows=[row.strip(" \t\r") for row in re.findall(r"^\s*Bound services:(.*)$",raw,re.M)]
    assert len(rows)==1
    if enabled:
        assert "Service[label=TalkBack," in rows[0]
        assert "Enabled services:{{"+COMPONENT+"}}" in raw
    else:
        assert rows==["{}"] and "Enabled services:{}" in raw
if sys.argv[1:]==["--self-test"]:
    source=ROOT/"docs/evidence/ux-f21/reader-preflight85"
    enabled=(source/"enabled-accessibility.txt").read_text(encoding="utf8")
    disabled=(source/"restored-accessibility.txt").read_bytes().decode("utf8")
    bound(enabled,True);bound(disabled,False)
    current=ROOT/"docs/evidence/ux-f23/reader-preflight12/restored-accessibility.txt"
    if current.exists():bound(current.read_bytes().decode("utf8"),False)
    preferences={node.get("name"):node.get("value",node.text) for node in ET.fromstring((ROOT/"docs/evidence/ux-integration/reader-previous-key79/preferences.xml").read_bytes())}
    assert {key:preferences.get(key) for key in KEYS}==KEYS
    for raw,mode in [(enabled,False),(disabled,True),(enabled.replace("Bound services:","Unknown services:"),True),(enabled+"\nBound services:{}",True)]:
        try:bound(raw,mode)
        except AssertionError:pass
        else:raise AssertionError("Malformed/wrong native binding accepted")
    print("Actual prior bound/unbound shapes and four refusal controls pass; no device calls")
    raise SystemExit(0)
action,label=sys.argv[1:]
assert action in ("enable","restore") and re.fullmatch(r"reader-preflight[0-9]{2}",label)
folder=ROOT/"docs/evidence/ux-f25"/label
if action=="enable":folder.mkdir(exist_ok=False)
else:assert folder.is_dir()
def retain_failure(kind,error,traceback):
    raw=getattr(error,"output",None)
    if isinstance(raw,bytes):
        with (folder/"failure-output.bin").open("xb") as output:output.write(raw)
    with (folder/"failure.json").open("x",encoding="utf8") as output:json.dump({"action":action,"error":repr(error),"rawOutputRetained":isinstance(raw,bytes)},output,indent=2)
    sys.__excepthook__(kind,error,traceback)
sys.excepthook=retain_failure
(folder/(action+"-producer.py")).write_bytes(Path(__file__).read_bytes())
android.guard()
assert not any(n.startswith("qa-backup-controls-preimage") for n in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().split())
def secure():return {key:android.adb("shell","settings","get","secure",key).decode().strip() for key in BASE}
def await_bound(enabled,name):
    deadline=time.monotonic()+30
    while True:
        original=android.adb("shell","dumpsys","accessibility")
        (folder/name).write_bytes(original)
        raw=original.decode("utf8")
        try:bound(raw,enabled);return
        except AssertionError:
            assert time.monotonic()<deadline,"Native reader binding did not settle"
            time.sleep(.2)
if action=="enable":
    original=secure();assert original==BASE
    (folder/"secure-before.json").write_text(json.dumps(original,indent=2),encoding="utf8")
    raw=android.adb("exec-out","cat","/data/user_de/0/com.google.android.marvin.talkback/shared_prefs/com.google.android.marvin.talkback_preferences.xml")
    preferences={node.get("name"):node.get("value",node.text) for node in ET.fromstring(raw)}
    assert {key:preferences.get(key) for key in KEYS}==KEYS
    (folder/"keymap.json").write_text(json.dumps(KEYS,indent=2),encoding="utf8")
    for key,value in {"enabled_accessibility_services":COMPONENT,"accessibility_enabled":"1","touch_exploration_enabled":"1"}.items():android.adb("shell","settings","put","secure",key,value)
    await_bound(True,"enabled-accessibility.txt")
    (folder/"enabled.json").write_text(json.dumps({"component":COMPONENT,"keyMapping":KEYS,"nativeBound":True,"actualSecure":secure()},indent=2),encoding="utf8")
else:
    original=json.loads((folder/"secure-before.json").read_text(encoding="utf8"));assert original==BASE
    for key,value in original.items():
        if value=="null":android.adb("shell","settings","delete","secure",key)
        else:android.adb("shell","settings","put","secure",key,value)
    await_bound(False,"restored-accessibility.txt")
    assert secure()==original
    (folder/"restored.json").write_text(json.dumps({"nativeUnbound":True,"secure":original},indent=2),encoding="utf8")
print(action+": actual reader binding and secure settings verified",flush=True)
