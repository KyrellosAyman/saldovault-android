"""Compile the reader event diagnostic only; reuse unchanged candidate94 production/JVM evidence."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

if sys.flags.optimize:raise SystemExit("Assertions required")
root=Path(__file__).resolve().parents[4];assert root==Path.cwd() and os.path.samefile("S:/",root)
label=sys.argv[1];assert re.fullmatch(r"native-tests[0-9]{2}",label)
folder=root/"docs/evidence/ux-integration"/label;folder.mkdir(exist_ok=False)
baseline=json.loads((root/"docs/evidence/ux-integration/candidate94/result.json").read_text(encoding="utf-8"))
pins={name:hashlib.sha256((root/name).read_bytes()).hexdigest() for name in baseline["sources"]}
changed={name for name,digest in pins.items() if digest!=baseline["sources"][name]}
assert changed=={"app/src/androidTest/java/com/saldovault/app/BackupJobsReaderPhase.kt"},changed
app="app/build/intermediates/apk/debug/app-x86_64-debug.apk"
assert hashlib.sha256((root/app).read_bytes()).hexdigest()==baseline["apks"][app]
env=os.environ.copy();env["JAVA_HOME"]=r"D:\_Personal_Apps\SaldoVault\toolchains\jdk-17.0.20.1+1"
env["PATH"]=env["JAVA_HOME"]+r"\bin;"+env["LOCALAPPDATA"]+r"\Android\Sdk\cmake\3.22.1\bin;D:\_Personal_Apps\SaldoVault\toolchains\winlibs14\mingw64\bin;"+env["PATH"]
started=time.monotonic()
with (folder/"gradle.log").open("wb") as log:
    completed=subprocess.run(["cmd.exe","/d","/c","gradlew.bat","--offline","--no-daemon","--console=plain","-Pandroid.injected.build.abi=x86_64",":app:assembleDebugAndroidTest"],cwd="S:/",env=env,stdout=log,stderr=subprocess.STDOUT)
result={"exit":completed.returncode,"seconds":time.monotonic()-started,"sources":pins,"changedFromCandidate94":sorted(changed),"productionAndJVMReference":"candidate94/result.json","previousTestReference":"candidate94/result.json","scope":"Fresh test APK and lint; candidate94 production APK and227 JVM cases are reused only because production/config/core source bytes remain unchanged"}
result["sourceStableAcrossBuild"]=all(hashlib.sha256((root/name).read_bytes()).hexdigest()==digest for name,digest in pins.items())
result["productionApkUnchanged"]=hashlib.sha256((root/app).read_bytes()).hexdigest()==baseline["apks"][app]
if completed.returncode==0:
    test="app/build/intermediates/apk/androidTest/debug/app-debug-androidTest.apk"
    result["apks"]={app:baseline["apks"][app],test:hashlib.sha256((root/test).read_bytes()).hexdigest()}
    result["lintNotRun"]=True
    result["scope"]="Diagnostic-only fresh test compilation; no fresh lint or JVM acceptance"
(folder/"result.json").write_text(json.dumps(result,indent=2),encoding="utf-8")
assert completed.returncode==0 and result["sourceStableAcrossBuild"] and result["productionApkUnchanged"]
assert result["lintNotRun"]
print("Diagnostic test APK compiled; candidate94 production unchanged; lint/JVM not rerun",flush=True)
