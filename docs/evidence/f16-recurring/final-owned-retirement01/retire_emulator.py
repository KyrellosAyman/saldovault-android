import sys,json,hashlib,subprocess,socket,time,copy,os
from pathlib import Path
from types import SimpleNamespace
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
import recurring_journey as j,merged10_install as i,recurring_reader_qa as q
P=Path(__file__).resolve().parent;SDK=j.ADB[0];PRIVATE=[SDK,"-P","18828","-s","127.0.0.1:18821"];j.ADB=PRIVATE;records=[]
def raw(name,cmd,check=True,timeout=40):
 r=subprocess.run(cmd,capture_output=True,timeout=timeout);(P/(name+".stdout.raw")).write_bytes(r.stdout);(P/(name+".stderr.raw")).write_bytes(r.stderr)
 records.append({"name":name,"command":cmd,"exitCode":r.returncode});(P/"emulator-phase-commands.json").write_text(json.dumps(records,indent=2),encoding="utf8")
 if check:r.check_returncode()
 return r
initial=json.loads((P/"initial-owner-path-inventory.json").read_text(encoding="utf-8-sig"));procs={r["pid"]:r for r in initial["processes"]}
assert procs[40460]["name"]=="emulator.exe" and " -avd SaldoVault_Recurring_API36 -port 18820 " in procs[40460]["command"] and procs[40460]["path"].lower()==r"C:\Users\User\AppData\Local\Android\Sdk\emulator\emulator.exe".lower()
assert procs[56348]["name"]=="qemu-system-x86_64-headless.exe" and procs[56348]["parent"]==40460
assert any(e["port"]==18820 and e["pid"]==56348 and e["remotePort"]==0 for e in initial["endpoints"])
setup=json.loads((P.parent/"reader-test-install02/setup-intended-test02.json").read_bytes());expected=copy.deepcopy(setup["originalFullHost"]);expected["installedApkSha256"]=q.intended_installed(setup)
d=j.Device(SimpleNamespace(run=P.name,restore_only=True,app_apk=i.ARTIFACT/"app-x86_64-debug.apk",test_apk=Path("D:/_Personal_Apps/SaldoVault/artifacts/f16-recurring-reader-navigation02/test.apk")))
d.identity();before=i.host(d);assert before==expected;d.cold_stop();assert i.inventory(d)==[]
(P/"final-device-full-host.json").write_text(json.dumps(before,indent=2),encoding="utf8")
assert raw("final-uid",PRIVATE+["shell","id","-u"]).stdout.strip()==b"2000"
secure=raw("final-secure-list",PRIVATE+["shell","settings","list","secure"]).stdout
parse=lambda b:dict(row.split("=",1) for row in b.decode("utf8").replace("\r\n","\n").splitlines())
assert parse(secure)==parse((P.parent/"reader-setup-active03/before-nonroot-secure-list.raw").read_bytes())
assert not raw("final-app-pid",PRIVATE+["shell","pidof",j.PACKAGE],False).stdout.strip()
assert raw("final-avd",PRIVATE+["shell","getprop","ro.boot.qemu.avd_name"]).stdout.strip()==b"SaldoVault_Recurring_API36"
activity=raw("final-full-activity",PRIVATE+["shell","dumpsys","activity"]).stdout.decode().replace("\r\n","\n");assert not j.target_instrumentation(activity,d.uid)
assert raw("console-avd-name",[SDK,"-P","5037","-s","emulator-18820","emu","avd","name"]).stdout.replace(b"\r",b"").splitlines()==[b"SaldoVault_Recurring_API36",b"OK"]
raw("global-devices-before",[SDK,"-P","5037","devices","-l"])
# Fresh exact owner-generation validation before the supported console shutdown.
pids=[40460,56348,50840,52024,66524,48240,64364,30332,1324,os.getpid()]
filter=" OR ".join("ProcessId = "+str(x) for x in pids)
ps="$ErrorActionPreference='Stop';[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false);ConvertTo-Json -Depth 4 -Compress -InputObject @(Get-CimInstance Win32_Process -Filter '"+filter+"'|ForEach-Object{@{pid=[int]$_.ProcessId;parent=[int]$_.ParentProcessId;path=$_.ExecutablePath;command=$_.CommandLine;createdUtc=$_.CreationDate.ToUniversalTime().ToString('o')}})"
fresh=json.loads(raw("fresh-owned-processes-before-shutdown",["powershell.exe","-NoProfile","-NonInteractive","-Command",ps]).stdout.decode("utf-8-sig"));by={r["pid"]:r for r in fresh};assert os.getpid() in by
for pid in [40460,56348,50840,52024,66524,48240,64364,30332,1324]:
 assert by[pid]["path"]==procs[pid]["path"] and by[pid]["command"]==procs[pid]["command"] and by[pid]["createdUtc"]==procs[pid]["createdUtc"]
raw("owned-emulator-emu-kill",[SDK,"-P","5037","-s","emulator-18820","emu","kill"])
owned={40460,56348,50840,52024};deadline=time.monotonic()+60
for attempt in range(20):
 current=json.loads(raw("natural-exit-processes-"+str(attempt),["powershell.exe","-NoProfile","-NonInteractive","-Command",ps]).stdout.decode("utf-8-sig"));live={r["pid"] for r in current}
 if not owned&live:break
 assert time.monotonic()<deadline,"Owned emulator didnotnaturallyexit; noforcekill"
 time.sleep(1)
else:raise AssertionError("Owned emulator exitunknown")
refused=[]
for address,family in [("127.0.0.1",socket.AF_INET),("::1",socket.AF_INET6)]:
 for port in [18820,18821]:
  with socket.socket(family,socket.SOCK_STREAM) as endpoint:
   endpoint.settimeout(2);result=endpoint.connect_ex((address,port));assert result==10061,(address,port,result);refused.append({"address":address,"port":port,"result":result})
(P/"emulator-endpoints-closed.json").write_text(json.dumps(refused,indent=2),encoding="utf8")
raw("global-devices-after-emulator",[SDK,"-P","5037","devices","-l"])
for suffix in ["stdout","stderr"]:
 source=P.parent/("ux-f16-merged04-emulator-"+suffix+".log")
 if source.exists():
  first=source.read_bytes();time.sleep(.3);assert source.read_bytes()==first
  (P/("emulator-final-"+suffix+".log")).write_bytes(first)
  (P/("emulator-final-"+suffix+".json")).write_text(json.dumps({"original":str(source),"bytes":len(first),"sha256":hashlib.sha256(first).hexdigest(),"originalRetainedUntruncated":True}),encoding="utf8")
(P/"emulator-retired.json").write_text(json.dumps({"passed":True,"ownConsole18820Closed":True,"ownAdb18821Closed":True,"ownEmulatorAndChildrenNaturallyExited":sorted(owned),"fullOriginalDeviceStateVerifiedBeforeShutdown":True,"nativeInactiveAppStoppedUid2000":True,"installedApp":i.APP,"intendedTest":q.intended_installed(setup)[j.PACKAGE+".test"],"private66524StillRunning":True,"forceKilled":False},indent=2),encoding="utf8")
print("Owned18820 emulator+children naturallyexited; consoles18820/18821refused; finallogsretained")
