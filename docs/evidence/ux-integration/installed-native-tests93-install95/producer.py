"""Update only the owned debug emulator and verify installed bytes and the full wallet."""
import hashlib
import json
import re
import sys
sys.path.insert(0,str(__import__("pathlib").Path(__file__).resolve().parents[2]/"ux-f21/controllers"))
from f21_device import android, ROOT
android.EVIDENCE=ROOT/"docs/evidence/ux-integration"
from native_log import require_pass

if sys.flags.optimize:raise SystemExit("Assertions required")
build=sys.argv[1]
assert re.fullmatch(r"native-tests[0-9]{2}",build)
attempt=sys.argv[2]
assert len(sys.argv)==3 and re.fullmatch(r"install[0-9]{2}",attempt)
folder=android.EVIDENCE/("installed-"+build+"-"+attempt);folder.mkdir(exist_ok=False)
(folder/"producer.py").write_bytes(__import__("pathlib").Path(__file__).read_bytes())
result=json.loads((android.EVIDENCE/build/"result.json").read_text(encoding="utf-8"))
assert result["exit"]==0 and result["sourceStableAcrossBuild"] and result["productionApkUnchanged"]
assert all(hashlib.sha256((ROOT/name).read_bytes()).hexdigest()==digest for name,digest in result["sources"].items())
assert not any("qa-backup-controls-preimage" in name for name in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().splitlines())
existing=android.adb("shell","run-as","com.saldovault.app","ls","-1","files").decode().splitlines()
assert all("qa-f02-uxi-"+attempt+"-"+when+"-wallet.json" not in existing for when in ("before","after"))
def wallet(when):
    label="uxi-"+attempt+"-"+when
    raw=android.adb("shell","am","instrument","-w","-r","-e","class","com.saldovault.app.LocalizationWalletPhase#captureCurrentWalletReadOnly","-e","evaluationLabel",label,"com.saldovault.app.test/com.saldovault.app.VaultTestRunner")
    (folder/(when+"-instrumentation.txt")).write_bytes(raw)
    require_pass(raw)
    raw=android.adb("exec-out","run-as","com.saldovault.app","cat","files/qa-f02-"+label+"-wallet.json")
    (folder/(when+"-wallet.json")).write_bytes(raw)
    assert json.loads(raw)["fingerprint"]=="7b6a1ecb0ecd956aea204c1cfd580efe848232a301e63cf13f593990c05b38cf"
wallet("before")
for name,digest in result["apks"].items():
    path=ROOT/name;assert hashlib.sha256(path.read_bytes()).hexdigest()==digest
    package="com.saldovault.app.test" if "androidTest" in name else "com.saldovault.app"
    output=android.adb("install","-r","-t",path);(folder/(package+".txt")).write_bytes(output);assert b"Success" in output
    installed=android.adb("shell","pm","path",package).decode().strip().removeprefix("package:")
    assert android.adb("shell","sha256sum",installed).decode().split()[0]==digest
wallet("after")
(folder/"result.json").write_text(json.dumps({"build":build+"/result.json","actualInstalledHashes":result["apks"],"exactFullWalletPreserved":True,"avd":android.AVD},indent=2),encoding="utf-8")
print("Candidate installed; exact app/test hashes and original full wallet verified",flush=True)
