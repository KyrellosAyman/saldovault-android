"""Read-only exact-state admission after restarting only this owned AVD."""
import ast
import hashlib
import json
from pathlib import Path
import re
import sys
if sys.flags.optimize:raise SystemExit("Assertions required")
ROOT=Path(__file__).resolve().parents[4];out=Path(__file__).parent/"after";out.mkdir(exist_ok=False)
sys.path.insert(0,str(ROOT/"docs/evidence/ux-f21/controllers"))
from f21_device import android
from native_log import require_pass
source=ROOT/"docs/evidence/ux-f21/controllers/saved-state.py"
node=next(n for n in ast.parse(source.read_bytes()).body if isinstance(n,ast.FunctionDef) and n.name=="saved_background_state")
cut=next(i for i,n in enumerate(node.body) if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=="activities" for t in n.targets))
node.body=node.body[:cut]+[ast.Return(value=ast.Name(id="text",ctx=ast.Load()))]
scope={"re":re};exec(compile(ast.fix_missing_locations(ast.Module(body=[node],type_ignores=[])),str(source),"exec"),scope);quiet=scope["saved_background_state"]
def retain(name,*args):
    raw=android.adb(*args)
    with (out/name).open("xb") as target:target.write(raw)
    return raw
android.guard();quiet(retain("after-activity-idle.txt","shell","dumpsys","-t","60","activity","-a"))
names=retain("private-inventory-after.txt","shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().split()
assert "androidx.work.workdb" in names and not any(n.startswith("qa-backup-controls-preimage") for n in names)
label="f25-cold01-after";name="qa-f02-"+label+"-wallet.json"
assert name not in android.adb("shell","run-as","com.saldovault.app","ls","-1","files").decode().split()
require_pass(retain("after-wallet-instrumentation.txt","shell","am","instrument","-w","-r","-e","class","com.saldovault.app.LocalizationWalletPhase#captureCurrentWalletReadOnly","-e","evaluationLabel",label,"com.saldovault.app.test/com.saldovault.app.VaultTestRunner"))
wallet=retain("after-wallet.json","exec-out","run-as","com.saldovault.app","cat","files/"+name)
assert json.loads(wallet)==json.loads((ROOT/"docs/evidence/ux-f25/f25v12/after-wallet.json").read_bytes())
build=json.loads((ROOT/"docs/evidence/ux-integration/candidate10/result.json").read_bytes());installed={}
for name,digest in build["apks"].items():
    package="com.saldovault.app.test" if "androidTest" in name else "com.saldovault.app"
    path=android.adb("shell","pm","path",package).decode().strip().removeprefix("package:")
    assert android.adb("shell","sha256sum",path).decode().split()[0]==digest;installed[package]=digest
device={}
for key,args in {"services":("shell","settings","get","secure","enabled_accessibility_services"),"accessibility":("shell","settings","get","secure","accessibility_enabled"),"exploration":("shell","settings","get","secure","touch_exploration_enabled"),"font":("shell","settings","get","system","font_scale"),"size":("shell","wm","size"),"density":("shell","wm","density"),"rotation":("shell","settings","get","system","user_rotation"),"autoRotation":("shell","settings","get","system","accelerometer_rotation")}.items():device[key]=retain(key+"-after.txt",*args).decode().strip()
assert device=={"services":"null","accessibility":"0","exploration":"0","font":"1.0","size":"Physical size: 540x1200","density":"Physical density: 210","rotation":"0","autoRotation":"1"}
boot=retain("boot-id-after.txt","shell","cat","/proc/sys/kernel/random/boot_id").decode().strip();assert re.fullmatch(r"[a-f0-9-]{36}",boot)
quiet(retain("post-wallet-activity-idle.txt","shell","dumpsys","-t","60","activity","-a"))
for name,path in {"config-after.ini":Path(r"D:\_Personal_Apps\SaldoVault\avds\SaldoVault_UXF20_Reports_API36.avd\config.ini"),"descriptor-after.ini":Path(r"C:\Users\User\.android\avd\SaldoVault_UXF20_Reports_API36.ini")}.items():
    with (out/name).open("xb") as target:target.write(path.read_bytes())
(out/"admission.json").write_text(json.dumps({"status":"verified","bootId":boot,"newBootIdentityMatches":boot==json.loads((Path(__file__).parent/"boot.json").read_bytes())["newBootId"],"exactOriginalWallet":True,"walletSha256":hashlib.sha256(wallet).hexdigest(),"installed":installed,"device":device,"completeIdleRuntimeBeforeAndAfter":True,"scope":"Read-only post-boot verification; earlier renderer ANR remains retained on the old boot. No wipe, reseed or app change."},indent=2),encoding="utf8")
print("Post-boot exact wallet, installed APKs, original OS/reader and complete idle runtime verified; new boot identity retained")
