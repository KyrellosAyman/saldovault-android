"""Check the exact kill-admission function against retained native dump shapes, offline."""
import ast
import hashlib
import json
from pathlib import Path
import re
import sys

if sys.flags.optimize:raise SystemExit("Assertions required")
root=Path(__file__).resolve().parents[4]
base=root/"docs/evidence/ux-f21"
p=base/"controllers/saved-state.py";source=p.read_bytes()
node=next(n for n in ast.parse(source).body if isinstance(n,ast.FunctionDef) and n.name=="saved_background_state")
scope={"re":re}
exec(compile(ast.Module(body=[node],type_ignores=[]),str(p),"exec"),scope)
guard=scope["saved_background_state"]
stopped=(base/"instrumentation-probe45/verbose-current.txt").read_bytes()
assert guard(stopped) is True
assert guard(stopped.replace(b"state=STOPPED",b"state=RESUMED")) is False
controls={
    "actual_active":(base/"instrumentation-probe48/active-activity.txt").read_bytes(),
    "actual_completed_idle":(base/"instrumentation-probe48/idle-activity.txt").read_bytes(),
    "foreign":stopped.replace(b"com.saldovault.app/.MainActivity",b"other.app/.MainActivity"),
    "four_line_fragment":b"* Hist #0: ActivityRecord{token u0 com.saldovault.app/.MainActivity t1}\n packageName=com.saldovault.app\n mHaveState=true mIcicle=Bundle[\n state=STOPPED\n",
    "truncated_tail":stopped[:-80],
    "late_timeout":stopped+b"\nError dumping service activity: dump timed out\n",
    "missing_section":stopped.replace(b"ACTIVITY MANAGER SERVICES (",b"OMITTED SERVICES ("),
    "no_live_process":re.sub(rb"app=ProcessRecord\{[^\n]+com\.saldovault\.app/[^\n]+",b"app=null",stopped),
}
results={}
for name,raw in controls.items():
    try:
        assert guard(raw) is False,"Unsafe guard accepted "+name
        results[name]="Stopped, saved, live target requirements not met"
    except AssertionError as error:
        if str(error).startswith("Unsafe guard accepted"):raise
        results[name]=str(error)
assert results["actual_active"].startswith("Active instrumentation")
assert p.read_bytes()==source
packet={"status":"verified","producerSha256":hashlib.sha256(source).hexdigest(),"actualVerboseStoppedSavedAccepted":True,"resumedControlRejected":True,"refusals":results,"targetOperations":0}
(base/"saved-state-guard83.json").write_text(json.dumps(packet,indent=2),encoding="utf8")
print("Actual verbose stopped/saved/live target accepted; resumed and8 unsafe/unknown controls refused; zero target operations")
