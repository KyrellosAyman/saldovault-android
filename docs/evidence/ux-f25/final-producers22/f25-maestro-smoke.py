"""Exercise the real orchestration and exclusive files with external I/O fenced."""
import ctypes
import hashlib
import json
from pathlib import Path
import runpy
import socket
import subprocess
import sys
import tempfile
import types
from unittest.mock import patch

if sys.flags.optimize:raise SystemExit("Assertions required")
ROOT=Path(__file__).resolve().parents[4]
producer=ROOT/"docs/evidence/ux-integration/controllers/f25-maestro.py"
idle=(ROOT/"docs/evidence/ux-integration/postflight96/before-activity-verbose.txt").read_bytes()
wallet=(ROOT/"docs/evidence/ux-f25/f25v12/before-wallet.json").read_bytes()
png=next((ROOT/"docs/evidence/ux-f25/f25g05/originals/qa-f25-design").glob("*.png")).read_bytes()
reports=[]
for defect in (None,"foreign-port","incomplete-idle","permission-drift","native-name-collision","free-bind-refusal","owned-listener-unreachable","owned-listener-not-exclusive"):
    with tempfile.TemporaryDirectory(prefix="f25-maestro-") as temp:
        root=Path(temp);path=root/producer.relative_to(ROOT)
        for name in (producer.relative_to(ROOT),Path(".maestro/ux-f25-schedule-ar.yaml"),Path("docs/evidence/ux-f21/controllers/saved-state.py"),Path("docs/evidence/ux-f21/controllers/native_log.py"),Path("app/src/main/java/com/saldovault/app/IntegrationPages.kt")):
            target=root/name;target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes((ROOT/name).read_bytes())
        (root/"docs/evidence/ux-f25").mkdir()
        native=root/"native";native.mkdir();calls=[];listening=set();bound=set()
        class Probe:
            def __enter__(self):return self
            def __exit__(self,*_):
                if getattr(self,"owns",False):listening.discard(self.port);bound.discard(self.port)
            def bind(self,address):
                self.port=address[1] or 43210
                if (self.port in bound and defect!="owned-listener-not-exclusive") or (self.port==7001 and defect=="free-bind-refusal"):raise OSError(10048,"Address already in use")
                self.owns=True;bound.add(self.port)
            def listen(self):listening.add(self.port)
            def getsockname(self):return ("127.0.0.1",self.port)
            def setsockopt(self,*_):pass
            def settimeout(self,*_):pass
            def connect(self,address):
                assert address[1] in listening
                if defect=="owned-listener-unreachable":raise OSError(10061,"Connection refused")
        def netstat(args,**kwargs):
            assert args==["netstat","-ano","-p","tcp"]
            ports={5082}|({7001} if defect=="foreign-port" else set())
            return "".join(f" TCP 127.0.0.1:{p} 0.0.0.0:0 LISTENING 0\r\n" for p in sorted(ports)).encode()
        def adb(*args):
            calls.append(args)
            if args==("shell","dumpsys","-t","60","activity","-a"):return idle[:-80] if defect=="incomplete-idle" else idle
            if args[:3]==("shell","dumpsys","package"):
                granted=defect=="permission-drift" and sum(c[:3]==("shell","dumpsys","package") for c in calls)>1
                return f" android.permission.POST_NOTIFICATIONS: granted={str(granted).lower()}, flags=[ USER_SENSITIVE_WHEN_DENIED ]\r\n".encode()
            if args[:3]==("shell","settings","get"):return b"null\r\n" if args[-1]=="enabled_accessibility_services" else b"1.0\r\n"
            if args[:3]==("shell","pm","path"):return ("package:/data/app/"+args[-1]+"/base.apk\r\n").encode()
            if args[:2]==("shell","sha256sum"):return ("d"*64+"  "+args[-1]+"\r\n").encode()
            if args[:3]==("shell","am","instrument"):
                label=args[args.index("evaluationLabel")+1];target=native/("qa-f02-"+label+"-wallet.json")
                with target.open("xb") as out:out.write(wallet)
                return b"OK (1 test)\nINSTRUMENTATION_CODE: -1\n"
            if args[:3]==("shell","am","start"):return b"Status: ok\n"
            if args[:3]==("shell","run-as","com.saldovault.app"):
                assert args[3:5]==("ls","-1")
                if args[-1]=="no_backup":return b"androidx.work.workdb\n"
                names=[p.name for p in native.iterdir()]
                if defect=="native-name-collision":names.append("qa-f02-f25-maestro91-b-wallet.json")
                return ("\n".join(names)+"\n").encode()
            if args[:4]==("exec-out","run-as","com.saldovault.app","cat"):return (native/Path(args[-1]).name).read_bytes()
            raise AssertionError("Unfenced external call: "+repr(args))
        def maestro(args,**kwargs):
            assert all(str(a).isascii() for a in args),"Non-ASCII Java argv"
            assert args[4:8]==["--host","127.0.0.1","--port","19021"]
            out=Path(args[args.index("--output")+1]).parent
            for name,data in [("result.xml",b'<testsuites><testsuite tests="1" failures="0"><testcase status="SUCCESS"/></testsuite></testsuites>')]+[(name+".png",png) for name in ("keyboard","custom","weekly","monthly")]:
                with (out/name).open("xb") as target:target.write(data)
            return subprocess.CompletedProcess(args,0)
        kernel=types.SimpleNamespace(CreateMutexW=lambda *_:1,WaitForSingleObject=lambda *_:0,ReleaseMutex=lambda *_:1,CloseHandle=lambda *_:1)
        device=types.SimpleNamespace(adb=adb,guard=lambda:None,ENV={},AVD="SaldoVault_UXF20_Reports_API36",SERIAL="emulator-19020")
        error=None
        with patch.dict(sys.modules,{"f21_device":types.SimpleNamespace(android=device)}),patch.object(ctypes,"WinDLL",lambda *_args,**_kwargs:kernel),patch.object(socket,"socket",lambda *_args,**_kwargs:Probe()),patch.object(subprocess,"check_output",netstat),patch.object(subprocess,"run",maestro),patch.object(sys,"argv",[str(path),"maestro91"]):
            try:runpy.run_path(str(path),run_name="__main__")
            except BaseException as caught:error=caught
        folder=root/"docs/evidence/ux-f25/maestro91";assert (folder/"acceptance.json").exists(),repr(error)
        receipt=json.loads((folder/"acceptance.json").read_bytes())
        assert (error is None)==(defect is None),(defect,repr(error),receipt)
        assert receipt["status"]==("verified" if defect is None else "failed")
        if defect is None:
            expected={"producer.py","flow.yaml","ports-before.txt","ports-owned-probe.txt","ports-owned-probe.json","before-activity.txt","permissions-before.txt","admission.json","b-instrumentation.txt","b-wallet.json","activity-start.txt","console.log","result.xml","keyboard.png","custom.png","weekly.png","monthly.png","after-activity.txt","a-instrumentation.txt","a-wallet.json","permissions-after.txt","acceptance.json"}
            assert {p.name for p in folder.iterdir()}==expected
            assert len(list(native.iterdir()))==2 and receipt["exactWalletPreserved"]
        reports.append({"case":defect or "positive","status":receipt["status"],"error":repr(error) if error else None,"actualFiles":sorted(p.name for p in folder.iterdir()),"nativeWalletWrites":len(list(native.iterdir()))})
out=ROOT/"docs/evidence/ux-f25/maestro-smoke05.json"
with out.open("x",encoding="utf8") as target:json.dump({"producerSha256":hashlib.sha256(producer.read_bytes()).hexdigest(),"externalIoMocked":True,"realExclusiveWritersAndOrchestration":True,"cases":reports},target,indent=2)
print("Full real orchestration:22 unique files,2 wallet writes; seven outer refusal cases; no device/Java calls")
