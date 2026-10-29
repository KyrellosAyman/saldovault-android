"""Qualify one bounded compact/landscape backup profile and restore its exact device geometry."""
from pathlib import Path
import hashlib
import json
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from PIL import Image
sys.path.insert(0,str(Path(__file__).resolve().parents[2]/"ux-f21/controllers"))
from f21_device import android, ROOT, tree, NativeTreeUnavailable
android.EVIDENCE=ROOT/"docs/evidence/ux-f23"

if sys.flags.optimize:raise SystemExit("Assertions required")
profile,prefix=sys.argv[1:]
assert profile in ("compact","landscape") and re.fullmatch(r"f23c[0-9]{2}",prefix)
folder=android.EVIDENCE/("profile-"+profile+"-"+prefix);folder.mkdir(exist_ok=False)
(folder/"producer.py").write_bytes(Path(__file__).read_bytes())
before={key:android.adb("shell","settings","get","system",key).decode().strip() for key in ("accelerometer_rotation","user_rotation","font_scale")}
before["size"]=android.adb("shell","wm","size").decode().strip()
before["density"]=android.adb("shell","wm","density").decode().strip()
assert before["size"]=="Physical size: 540x1200" and before["density"]=="Physical density: 210" and before["font_scale"]=="1.0"
assert not any("qa-backup-controls-preimage" in name for name in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().splitlines())
pins={name:hashlib.sha256((ROOT/name).read_bytes()).hexdigest() for name in ["docs/evidence/ux-integration/controllers/local-profile-f23.py","docs/evidence/ux-integration/controllers/local-journey-f23.py","docs/evidence/ux-f21/controllers/f21_device.py","app/build/intermediates/apk/debug/app-x86_64-debug.apk","app/build/intermediates/apk/androidTest/debug/app-debug-androidTest.apk"]}
(folder/"admission.json").write_text(json.dumps({"profile":profile,"before":before,"pins":pins},indent=2),encoding="utf-8")
started=False;completed=None;released=True;observed=None
try:
    android.adb("shell","settings","put","system","accelerometer_rotation","0")
    android.adb("shell","settings","put","system","user_rotation","0")
    target="420x900" if profile=="compact" else "1200x540"
    android.adb("shell","wm","size",target)
    assert "Override size: "+target in android.adb("shell","wm","size").decode()
    deadline=time.monotonic()+30
    while True:
        try:
            if tree().get("rotation")=="0":break
        except NativeTreeUnavailable:pass
        assert time.monotonic()<deadline,"Requested native viewport did not settle"
    language,theme=("ar","light") if profile=="compact" else ("en","dark")
    label=prefix+"-"+profile
    started=True
    with (folder/"native-controller.txt").open("wb") as log:
        completed=subprocess.run([sys.executable,"-X","utf8",str(ROOT/"docs/evidence/ux-integration/controllers/local-journey-f23.py"),label,language,theme,"2.0","false",profile],cwd=ROOT,stdout=log,stderr=subprocess.STDOUT)
    if completed.returncode==0:
        capture=android.EVIDENCE/(label+"-confirmation")
        raw=(capture/"native.xml").read_bytes();hierarchy=ET.fromstring(raw[raw.index(b"<?xml"):raw.rindex(b"</hierarchy>")+12])
        with Image.open(capture/"screen.png") as original: pixels=original.size
        size=android.adb("shell","wm","size").decode().strip()
        assert hierarchy.get("rotation")=="0" and "Override size: "+target in size
        assert pixels==((420,900) if profile=="compact" else (1200,540))
        observed={"nativeRotation":hierarchy.get("rotation"),"wmSize":size,"originalPixels":pixels}
finally:
    if started:
        restoration=android.EVIDENCE/label/"result.json"
        released=restoration.exists() and json.loads(restoration.read_text(encoding="utf-8"))["nativeReleased"]
    if released:
        android.adb("shell","wm","size","reset")
        for key in ("accelerometer_rotation","user_rotation"):
            if before[key]=="null":android.adb("shell","settings","delete","system",key)
            else:android.adb("shell","settings","put","system",key,before[key])
    after={key:android.adb("shell","settings","get","system",key).decode().strip() for key in ("accelerometer_rotation","user_rotation","font_scale")}
    after["size"]=android.adb("shell","wm","size").decode().strip();after["density"]=android.adb("shell","wm","density").decode().strip()
    (folder/"result.json").write_text(json.dumps({"profile":profile,"exit":completed.returncode if completed else None,"nativeReleased":released,"observed":observed,"before":before,"after":after,"deviceGeometryRestored":released and before==after},indent=2),encoding="utf-8")
assert completed is not None and completed.returncode==0 and released and before==after and observed is not None
assert all(hashlib.sha256((ROOT/name).read_bytes()).hexdigest()==digest for name,digest in pins.items())
print(profile+" native backup profile passed; exact geometry/font/wallet restored",flush=True)
