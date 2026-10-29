"""Update only the owned debug emulator and verify installed bytes and the full wallet."""
import hashlib
import json
import re
import sys
from owned import android, ROOT

build=sys.argv[1]
assert re.fullmatch(r"candidate[0-9]{2}",build)
folder=android.EVIDENCE/("installed-"+build);folder.mkdir(exist_ok=False)
result=json.loads((android.EVIDENCE/build/"result.json").read_text(encoding="utf-8"))
assert result["exit"]==0 and result["sourcesUnchanged"]
assert all(hashlib.sha256((ROOT/name).read_bytes()).hexdigest()==digest for name,digest in result["sources"].items())
assert not any("qa-backup-controls-preimage" in name for name in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().splitlines())
def wallet(when):
    label=build+"-"+when
    raw=android.adb("shell","am","instrument","-w","-r","-e","class","com.saldovault.app.LocalizationWalletPhase#captureCurrentWalletReadOnly","-e","evaluationLabel",label,"com.saldovault.app.test/com.saldovault.app.VaultTestRunner")
    (folder/(when+"-instrumentation.txt")).write_bytes(raw)
    assert b"OK (1 test)" in raw and b"INSTRUMENTATION_CODE: -1" in raw and b"FAILURES!!!" not in raw
    raw=android.adb("exec-out","run-as","com.saldovault.app","cat","files/qa-f02-"+label+"-wallet.json")
    (folder/(when+"-wallet.json")).write_bytes(raw)
    assert json.loads(raw)["fingerprint"]=="8b1b834c688f37d73604ecaf3af8bb1abbcd11c5ca78460bff8946959f99b3b0"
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
