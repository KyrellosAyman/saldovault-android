import json,subprocess,time,hashlib,urllib.request
from pathlib import Path
P=Path(__file__).resolve().parent;SDK="C:/Users/User/AppData/Local/Android/Sdk/platform-tools/adb.exe"
initial=json.loads((P/"initial-owner-path-inventory.json").read_text(encoding="utf-8-sig"));before={r["pid"]:r for r in initial["processes"]}
def raw(name,cmd,check=True):
 r=subprocess.run(cmd,capture_output=True,timeout=40);(P/(name+".stdout.raw")).write_bytes(r.stdout);(P/(name+".stderr.raw")).write_bytes(r.stderr)
 if check:r.check_returncode()
 return r
ps=r"$ErrorActionPreference='Stop';[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false);$p=@(Get-CimInstance Win32_Process|Where-Object {$_.Name -match '^(emulator|qemu-system.*|adb|python)\.exe$'}|ForEach-Object {@{pid=[int]$_.ProcessId;parent=[int]$_.ParentProcessId;name=$_.Name;path=$_.ExecutablePath;command=$_.CommandLine;createdUtc=$_.CreationDate.ToUniversalTime().ToString('o')}});$e=@(Get-CimInstance -Namespace root/StandardCimv2 -ClassName MSFT_NetTCPConnection -Filter 'LocalPort = 18820 OR LocalPort = 18821 OR LocalPort = 18828 OR LocalPort = 5037 OR LocalPort = 5071 OR LocalPort = 5082 OR LocalPort = 18826 OR LocalPort = 18840 OR LocalPort = 18920'|ForEach-Object {@{pid=[int]$_.OwningProcess;port=[int]$_.LocalPort;address=$_.LocalAddress;remotePort=[int]$_.RemotePort;remoteAddress=$_.RemoteAddress;observedState=[int]$_.State}});ConvertTo-Json -Depth 6 -Compress -InputObject @{processes=$p;endpoints=$e}"
def snap(name):return json.loads(raw(name,["powershell.exe","-NoProfile","-NonInteractive","-Command",ps]).stdout.decode("utf-8-sig"))
fresh=snap("alternative-closure-before-private-stop");by={r["pid"]:r for r in fresh["processes"]}
assert all(pid not in by for pid in [40460,56348,50840,52024])
assert not [r for r in fresh["processes"] if r["name"].startswith(("emulator","qemu")) and r["command"] and ('SaldoVault_Recurring_API36' in r["command"] or '18820' in r["command"])]
assert not [e for e in fresh["endpoints"] if e["port"] in [18820,18821] and e["remotePort"]==0]
for pid in [66524,48240,64364,30332,1324]:
 assert pid in by and all(by[pid][k]==before[pid][k] for k in ['path','command','createdUtc'])
assert any(e["port"]==18828 and e["pid"]==66524 and e["remotePort"]==0 and e["remoteAddress"]=="0.0.0.0" for e in fresh["endpoints"])
assert hashlib.sha256(Path(SDK).read_bytes()).hexdigest()=="56656270da132f44e9cb4fb86a12ba965635c80423d43dcdd944d9fec4ab4622"
devices=raw("alternative-supported-global-devices",[SDK,"-P","5037","devices","-l"]).stdout.decode().replace("\r","")
original=(P/"global-devices-before.stdout.raw").read_text().replace("\r","")
def serials(s):return {line.split()[0] for line in s.splitlines() if line.startswith("emulator-") and line.split()[1]=="device"}
assert serials(original)==serials(devices)|{"emulator-18820"} and serials(devices)=={"emulator-18710","emulator-18860"}
console=raw("alternative-supported-console-refusal",[SDK,"-P","5037","-s","emulator-18820","emu","avd","name"],False)
assert console.returncode==1 and b"10061" in console.stderr
with urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:18826/features_progress.html",method="HEAD"),timeout=10) as response:assert response.status==200
(P/"alternative-emulator-closure.json").write_text(json.dumps({"qualified":True,"pythonSocketNegativeUnknownAndExcluded":True,"supportedConsole10061Refusal":True,"supportedGlobalOtherDevicesPositive":sorted(serials(devices)),"ownedAvdProcessGenerationGone":True,"unfilteredCimNoOwnedConsoleOrAdbBoundEndpoint":True,"beforePositiveOwnedPortPidRetained":True},indent=2),encoding="utf8")
# Stop only the freshly proven private server, never query it after shutdown.
raw("private-sdk-kill-server",[SDK,"-P","18828","kill-server"])
for attempt in range(10):
 after=snap("private-server-exit-"+str(attempt));by={r["pid"]:r for r in after["processes"]}
 if 66524 not in by:break
 time.sleep(.5)
else:raise AssertionError("Private SDKserverdidnotnaturallyexit")
assert not [e for e in after["endpoints"] if e["port"]==18828 and e["remotePort"]==0]
for pid in [48240,64364,30332,1324]:assert pid in by and all(by[pid][k]==before[pid][k] for k in ['path','command','createdUtc'])
(P/"private-server-retired.json").write_text(json.dumps({"passed":True,"privateServerPid":66524,"privatePort":18828,"supportedSdkKillServerOnly":True,"ownerGenerationGone":True,"unfilteredPositiveOtherServicesPreserved":True,"noPrivateCommandAfterKill":True,"socketUnknownNotUsed":True},indent=2),encoding="utf8")
print("Alternativeownedemulatorclosurequalified; private18828SDK66524stoppedonly; sharedSDK+HTTPidentitiespreserved")
