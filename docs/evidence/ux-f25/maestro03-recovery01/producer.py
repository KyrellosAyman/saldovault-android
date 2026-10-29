"""Qualify the completed Maestro03 journey without replaying any UI action."""
import ast
import hashlib
import json
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET
if sys.flags.optimize:raise SystemExit("Assertions required")
ROOT=Path(__file__).resolve().parents[4]
sys.path.insert(0,str(ROOT/"docs/evidence/ux-f21/controllers"))
from f21_device import android
from native_log import require_pass
original=ROOT/"docs/evidence/ux-f25/maestro03"
out=ROOT/"docs/evidence/ux-f25/maestro03-recovery01";out.mkdir(exist_ok=False)
(out/"producer.py").write_bytes(Path(__file__).read_bytes())
source=ROOT/"docs/evidence/ux-f21/controllers/saved-state.py"
node=next(n for n in ast.parse(source.read_bytes()).body if isinstance(n,ast.FunctionDef) and n.name=="saved_background_state")
cut=next(i for i,n in enumerate(node.body) if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=="activities" for t in n.targets))
node.body=node.body[:cut]+[ast.Return(value=ast.Name(id="text",ctx=ast.Load()))]
scope={"re":re};exec(compile(ast.fix_missing_locations(ast.Module(body=[node],type_ignores=[])),str(source),"exec"),scope);quiet=scope["saved_background_state"]
def retain(name,*args):
    raw=android.adb(*args)
    with (out/name).open("xb") as target:target.write(raw)
    return raw
def permissions(raw):return sorted(line.strip() for line in raw.decode("utf8").splitlines() if "android.permission." in line and "granted=" in line)
admission=json.loads((original/"admission.json").read_bytes())
assert all(hashlib.sha256((ROOT/name).read_bytes()).hexdigest()==digest for name,digest in admission["pins"].items())
suite=ET.parse(original/"result.xml").getroot().find("testsuite");assert suite.get("tests")=="1" and suite.get("failures")=="0" and suite.find("testcase").get("status")=="SUCCESS"
assert json.loads((original/"acceptance.json").read_bytes())["status"]=="failed"
try:quiet((original/"after-activity.txt").read_bytes())
except AssertionError:pass
else:raise AssertionError("Expected retained incomplete dump was accepted")
android.guard()
assert b"-t TIMEOUT_SEC" in retain("dumpsys-help.txt","shell","dumpsys","--help")
quiet(retain("before-activity-complete.txt","shell","dumpsys","-t","30","activity","-a"))
assert not any(n.startswith("qa-backup-controls-preimage") for n in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().split())
label="f25-m03-recovery01";name="qa-f02-"+label+"-wallet.json"
assert name not in android.adb("shell","run-as","com.saldovault.app","ls","-1","files").decode().split()
require_pass(retain("wallet-instrumentation.txt","shell","am","instrument","-w","-r","-e","class","com.saldovault.app.LocalizationWalletPhase#captureCurrentWalletReadOnly","-e","evaluationLabel",label,"com.saldovault.app.test/com.saldovault.app.VaultTestRunner"))
wallet=retain("wallet.json","exec-out","run-as","com.saldovault.app","cat","files/"+name)
assert json.loads(wallet)==json.loads((original/"b-wallet.json").read_bytes())
assert json.loads(wallet)["fingerprint"]=="7b6a1ecb0ecd956aea204c1cfd580efe848232a301e63cf13f593990c05b38cf"
assert permissions(retain("permissions-after.txt","shell","dumpsys","package","com.saldovault.app"))==permissions((original/"permissions-before.txt").read_bytes())
for package,digest in admission["installed"].items():
    path=android.adb("shell","pm","path",package).decode().strip().removeprefix("package:");assert android.adb("shell","sha256sum",path).decode().split()[0]==digest
for key,namespace,value in [("font_scale","system","1.0"),("enabled_accessibility_services","secure","null"),("accessibility_enabled","secure","0"),("touch_exploration_enabled","secure","0")]:assert retain(key+".txt","shell","settings","get",namespace,key).decode().strip()==value
complete=retain("after-activity-complete.txt","shell","dumpsys","-t","30","activity","-a");quiet(complete);quiet(complete.replace(b"\r\n",b"\n").replace(b"\n",b"\r\n"))
(out/"acceptance.json").write_text(json.dumps({"status":"verified","originalJourney":"docs/evidence/ux-f25/maestro03/result.xml","seconds":float(suite.get("time")),"originalFailedReceiptPreserved":True,"uiActionsReplayed":0,"exactWalletPreserved":True,"permissionFlagsUnchanged":True,"installedApksUnchanged":True,"completeIdleRuntimeBeforeAndAfter":True,"supportedDumpTimeoutSeconds":30,"scope":"Original Arabic/light normal-font schedule draft flow plus fresh read-only recovery; no Google, acoustic or release acceptance"},indent=2),encoding="utf8")
print("Original35s Maestro journey qualified by fresh exact wallet/permissions/artifacts and complete idle runtime; no UI replay")
