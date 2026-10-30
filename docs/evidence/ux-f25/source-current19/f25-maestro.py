"""Read-only Arabic draft journey on the owned endpoint; no launch permission defaults."""
import ast
import ctypes
import hashlib
import json
import os
from pathlib import Path
import re
import socket
import subprocess
import sys
import xml.etree.ElementTree as ET
from io import BytesIO
from PIL import Image

if sys.flags.optimize:raise SystemExit("Assertions required")
ROOT=Path(__file__).resolve().parents[4]
sys.path.insert(0,str(ROOT/"docs/evidence/ux-f21/controllers"))
from f21_device import android
from native_log import require_pass
source=ROOT/"docs/evidence/ux-f21/controllers/saved-state.py"
node=next(n for n in ast.parse(source.read_bytes()).body if isinstance(n,ast.FunctionDef) and n.name=="saved_background_state")
cut=next(i for i,n in enumerate(node.body) if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=="activities" for t in n.targets))
node.body=node.body[:cut]+[ast.Return(value=ast.Name(id="text",ctx=ast.Load()))]
scope={"re":re};exec(compile(ast.fix_missing_locations(ast.Module(body=[node],type_ignores=[])),str(source),"exec"),scope)
quiet=scope["saved_background_state"]
flow=ROOT/".maestro/ux-f25-schedule-ar.yaml"
flow_text=flow.read_text(encoding="utf8")
assert not re.search(r"launchApp|setPermissions|clearState|clearKeychain",flow_text)
assert flow_text.count('- inputText: "2"')==flow_text.count("- inputText:")==1

def ports(raw,port):
    return [line for line in raw.decode("utf8").splitlines() if len(parts:=line.split())==5 and parts[0]=="TCP" and parts[1].rsplit(":",1)[-1]==str(port) and (int(parts[-1])>0 or parts[3]=="LISTENING")]

if sys.argv[1:]==["--self-test"]:
    assert ports(b" TCP 127.0.0.1:7001 0.0.0.0:0 LISTENING 42\r\n",7001)
    assert ports(b" TCP [::]:7001 [::]:0 LISTENING 42\n",7001)
    assert ports(b" TCP 127.0.0.1:5082 0.0.0.0:0 LISTENING 0\r\n",5082)
    assert ports(b" TCP [::]:7001 [::]:0 LISTENING 0\n",7001)
    assert not ports(b" TCP 127.0.0.1:7001 127.0.0.1:3 TIME_WAIT 0\n",7001)
    assert not ports(b" TCP 127.0.0.1:7002 0.0.0.0:0 LISTENING 42\n",7001)
    quiet((ROOT/"docs/evidence/ux-integration/postflight96/before-activity-verbose.txt").read_bytes())
    print("Owned port observer controls, frozen idle parser and permission-free flow pass; no device calls")
    raise SystemExit(0)

label=sys.argv[1];assert len(sys.argv)==2 and re.fullmatch(r"maestro[0-9]{2}",label)
folder=ROOT/"docs/evidence/ux-f25"/label;folder.mkdir(exist_ok=False)
(folder/"producer.py").write_bytes(Path(__file__).read_bytes());(folder/"flow.yaml").write_bytes(flow.read_bytes())
kernel=ctypes.WinDLL("kernel32",use_last_error=True)
kernel.CreateMutexW.argtypes=[ctypes.c_void_p,ctypes.c_bool,ctypes.c_wchar_p];kernel.CreateMutexW.restype=ctypes.c_void_p
kernel.WaitForSingleObject.argtypes=[ctypes.c_void_p,ctypes.c_uint];kernel.ReleaseMutex.argtypes=[ctypes.c_void_p];kernel.CloseHandle.argtypes=[ctypes.c_void_p]
mutex=kernel.CreateMutexW(None,False,"Local\\SaldoVault_Maestro_7001");assert mutex
held=False;before=None;after=None;primary=None
def retain(name,*args):
    raw=android.adb(*args)
    with (folder/name).open("xb") as output:output.write(raw)
    return raw
def wallet(when):
    identity="f25-"+label+"-"+when
    require_pass(retain(when+"-instrumentation.txt","shell","am","instrument","-w","-r","-e","class","com.saldovault.app.LocalizationWalletPhase#captureCurrentWalletReadOnly","-e","evaluationLabel",identity,"com.saldovault.app.test/com.saldovault.app.VaultTestRunner"))
    value=json.loads(retain(when+"-wallet.json","exec-out","run-as","com.saldovault.app","cat","files/qa-f02-"+identity+"-wallet.json"))
    assert value["fingerprint"]=="7b6a1ecb0ecd956aea204c1cfd580efe848232a301e63cf13f593990c05b38cf"
    return value
def permissions(raw):
    return sorted(line.strip() for line in raw.decode("utf8").splitlines() if "android.permission." in line and "granted=" in line)
try:
    assert kernel.WaitForSingleObject(mutex,0)==0,"Shared Maestro lease busy";held=True
    raw=subprocess.check_output(["netstat","-ano","-p","tcp"]);(folder/"ports-before.txt").write_bytes(raw)
    assert not ports(raw,7001),"Foreign driver endpoint is occupied"
    with socket.socket() as probe:
        probe.setsockopt(socket.SOL_SOCKET,socket.SO_EXCLUSIVEADDRUSE,1)
        probe.bind(("127.0.0.1",0));probe.listen();port=probe.getsockname()[1]
        observed=subprocess.check_output(["netstat","-ano","-p","tcp"])
        with (folder/"ports-owned-probe.txt").open("xb") as output:output.write(observed)
        with socket.socket() as client:
            client.settimeout(2);client.connect(("127.0.0.1",port))
        refused=False
        with socket.socket() as duplicate:
            duplicate.setsockopt(socket.SOL_SOCKET,socket.SO_EXCLUSIVEADDRUSE,1)
            try:duplicate.bind(("127.0.0.1",port))
            except OSError as error:
                assert (getattr(error,"winerror",None) or error.errno) in (10048,10013,98,13),repr(error)
                refused=True
        assert refused,"Exclusive bind failed to reject the known owned listener"
        with (folder/"ports-owned-probe.json").open("x",encoding="utf8") as output:json.dump({"ownerPid":os.getpid(),"endpoint":["127.0.0.1",port],"directConnectionPassed":True,"exclusiveDuplicateRefused":True,"observerRows":ports(observed,port)},output,indent=2)
    with socket.socket() as probe:
        probe.setsockopt(socket.SOL_SOCKET,socket.SO_EXCLUSIVEADDRUSE,1);probe.bind(("127.0.0.1",7001))
    android.guard();quiet(retain("before-activity.txt","shell","dumpsys","-t","60","activity","-a"))
    assert not any(n.startswith("qa-backup-controls-preimage") for n in android.adb("shell","run-as","com.saldovault.app","ls","-1","no_backup").decode().split())
    assert android.adb("shell","settings","get","secure","enabled_accessibility_services").decode().strip()=="null"
    assert android.adb("shell","settings","get","system","font_scale").decode().strip()=="1.0"
    names=android.adb("shell","run-as","com.saldovault.app","ls","-1","files").decode().split()
    assert all("qa-f02-f25-"+label+"-"+when+"-wallet.json" not in names for when in ("b","a")),"Native evidence label already owned"
    permission_before=permissions(retain("permissions-before.txt","shell","dumpsys","package","com.saldovault.app"));assert permission_before
    installed={}
    for package in ("com.saldovault.app","com.saldovault.app.test"):
        path=android.adb("shell","pm","path",package).decode().strip().removeprefix("package:")
        installed[package]=android.adb("shell","sha256sum",path).decode().split()[0]
    pins={name:hashlib.sha256((ROOT/name).read_bytes()).hexdigest() for name in (flow.relative_to(ROOT).as_posix(),"app/src/main/java/com/saldovault/app/IntegrationPages.kt","docs/evidence/ux-integration/controllers/f25-maestro.py")}
    (folder/"admission.json").write_text(json.dumps({"avd":android.AVD,"serial":android.SERIAL,"endpoint":"127.0.0.1:19021","driverPort":7001,"supportedDumpTimeoutSeconds":60,"installed":installed,"pins":pins},indent=2),encoding="utf8")
    before=wallet("b")
    retain("activity-start.txt","shell","am","start","-W","-n","com.saldovault.app/.MainActivity")
    env=android.ENV.copy();env.update(JAVA_HOME=r"D:\_Personal_Apps\SaldoVault\toolchains\jdk-17.0.20.1+1",ANDROID_HOME=r"C:\Users\User\AppData\Local\Android\Sdk",MAESTRO_CLI_NO_ANALYTICS="true",MAESTRO_CLI_ANALYSIS_NOTIFICATION_DISABLED="true",MAESTRO_OPTS="-Djava.net.preferIPv4Stack=true")
    with (folder/"console.log").open("xb") as log:
        completed=subprocess.run(["cmd.exe","/d","/c",r"C:\Users\User\.maestro\bin\maestro.bat","--host","127.0.0.1","--port","19021","test","--format","JUNIT","--output",str(folder/"result.xml"),"--debug-output",str(folder),"-e","ARTIFACT_DIR="+str(folder),str(flow)],cwd=ROOT,env=env,stdout=log,stderr=subprocess.STDOUT)
    assert completed.returncode==0,"Maestro did not pass"
    suite=ET.parse(folder/"result.xml").getroot().find("testsuite");assert suite is not None and suite.get("tests")=="1" and suite.get("failures")=="0" and suite.find("testcase").get("status")=="SUCCESS"
    for stage in ("keyboard","custom","weekly","monthly"):
        with Image.open(BytesIO((folder/(stage+".png")).read_bytes())) as image:image.load();assert image.size==(540,1200)
except BaseException as error:
    primary=error
finally:
    try:
        if before is not None:
            quiet(retain("after-activity.txt","shell","dumpsys","-t","60","activity","-a"));after=wallet("a");assert after==before
            assert permissions(retain("permissions-after.txt","shell","dumpsys","package","com.saldovault.app"))==permission_before
            assert android.adb("shell","settings","get","system","font_scale").decode().strip()=="1.0"
            assert android.adb("shell","settings","get","secure","enabled_accessibility_services").decode().strip()=="null"
            for package,digest in installed.items():
                path=android.adb("shell","pm","path",package).decode().strip().removeprefix("package:");assert android.adb("shell","sha256sum",path).decode().split()[0]==digest
            assert all(hashlib.sha256((ROOT/name).read_bytes()).hexdigest()==digest for name,digest in pins.items())
    except BaseException as cleanup:
        if primary:primary.add_note("After-journey verification: "+repr(cleanup))
        else:primary=cleanup
    if held:kernel.ReleaseMutex(mutex)
    kernel.CloseHandle(mutex)
    (folder/"acceptance.json").write_text(json.dumps({"status":"failed" if primary else "verified","error":repr(primary) if primary else None,"exactWalletPreserved":before is not None and after==before,"scope":"Arabic/light normal-font draft controls; no launch permission defaults, persistence, Google, acoustic or release acceptance"},indent=2),encoding="utf8")
if primary:raise primary
print("Maestro schedule draft journey, exact wallet, permission flags and installed artifacts verified",flush=True)
