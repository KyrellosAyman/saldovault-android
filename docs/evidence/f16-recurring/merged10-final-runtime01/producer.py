import sys,json,hashlib,subprocess,datetime,os,re,copy,shutil
from pathlib import Path
from types import SimpleNamespace
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
import recurring_journey as j,merged10_install as i,recurring_reader_qa as q
P=Path(__file__).resolve().parent;SDK=j.ADB[0];j.ADB=[SDK,"-P","18828","-s","127.0.0.1:18821"];records=[]
def raw(name,args,check=False,host=False):
 command=args if host else j.ADB+["shell",*args]
 start=datetime.datetime.now(datetime.timezone.utc).isoformat();r=subprocess.run(command,capture_output=True,timeout=60)
 (P/(name+".stdout.raw")).write_bytes(r.stdout);(P/(name+".stderr.raw")).write_bytes(r.stderr)
 records.append({"name":name,"command":command,"startedUtc":start,"finishedUtc":datetime.datetime.now(datetime.timezone.utc).isoformat(),"exitCode":r.returncode,"stdoutBytes":len(r.stdout),"stderrBytes":len(r.stderr),"stdoutSha256":hashlib.sha256(r.stdout).hexdigest(),"recognizedEnvelopeNotCommandError":not bool(re.search(rb"(?i)unknown command|bad activity command|can't find service|permission denial|can't dump",r.stdout+r.stderr))})
 (P/"commands.json").write_text(json.dumps(records,indent=2),encoding="utf8")
 if check:r.check_returncode()
 return r
setup=json.loads((P.parent/"reader-test-install02/setup-intended-test02.json").read_bytes());expected=copy.deepcopy(setup["originalFullHost"]);expected["installedApkSha256"]=q.intended_installed(setup)
d=j.Device(SimpleNamespace(run=P.name,restore_only=True,app_apk=i.ARTIFACT/"app-x86_64-debug.apk",test_apk=Path("D:/_Personal_Apps/SaldoVault/artifacts/f16-recurring-reader-navigation02/test.apk")))
d.identity();before=i.host(d);assert before==expected;d.cold_stop();assert i.inventory(d)==[]
assert raw("uid-before",["id","-u"],True).stdout.strip()==b"2000"
parse=lambda b:dict(row.split("=",1) for row in b.decode("utf8").replace("\r\n","\n").splitlines())
secure=raw("secure-before",["settings","list","secure"],True).stdout
assert parse(secure)==parse((P.parent/"reader-setup-active03/before-nonroot-secure-list.raw").read_bytes())
known=Path("docs/evidence/f16-recurring/rec03-anr-events-before-green.txt");shutil.copyfile(known,P/"historical-known-positive-before.txt")
raw("logcat-capacity",["logcat","-g","-b","events","-b","crash","-b","main","-b","system"])
for buffer in ["events","crash","main","system"]:raw("logcat-"+buffer,["logcat","-d","-b",buffer,"-v","threadtime"])
raw("last-anr",["dumpsys","activity","lastanr"])
raw("app-exit-info",["dumpsys","activity","exit-info",j.PACKAGE])
raw("dropbox-summary",["dumpsys","dropbox"])
for tag in ["data_app_anr","data_app_crash","data_app_native_crash","system_app_anr","system_app_crash","system_app_native_crash"]:raw("dropbox-"+tag,["dumpsys","dropbox","--print",tag])
pids={int(json.loads(f.read_bytes())["pid"]) for f in (P.parent/"recurring-reader-m10r03").glob("*-process.json")}
pids.update(int(json.loads(f.read_bytes())["pid"]) for f in (P.parent/"maestro-f16-m10q04").glob("*-driver.json"))
pids.add(os.getpid());filter=" OR ".join("ProcessId = "+str(p) for p in sorted(pids))
ps="$ErrorActionPreference='Stop';[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false);$p=@(Get-CimInstance Win32_Process -Filter '"+filter+"');ConvertTo-Json -Depth 5 -Compress -InputObject @($p|ForEach-Object{@{pid=[int]$_.ProcessId;command=$_.CommandLine;executable=$_.ExecutablePath;created=$_.CreationDate.ToUniversalTime().ToString('o')}})"
process=raw("tracked-host-clients",["powershell.exe","-NoProfile","-NonInteractive","-Command",ps],True,True);rows=json.loads(process.stdout.decode("utf-8-sig"));own=[r for r in rows if r["pid"]==os.getpid()];assert len(own)==1 and own[0]["command"]
assert not [r for r in rows if r["pid"]!=os.getpid()],"A tracked PID is currently live; retain exact identity rather than kill"
raw("supported-full-activity",["dumpsys","activity"],True)
assert not j.target_instrumentation((P/"supported-full-activity.stdout.raw").read_text(encoding="utf8").replace("\r\n","\n"),d.uid)
assert not raw("app-pid-after",["pidof",j.PACKAGE]).stdout.strip()
assert raw("uid-after",["id","-u"],True).stdout.strip()==b"2000"
after=i.host(d);assert after==before;assert parse(raw("secure-after",["settings","list","secure"],True).stdout)==parse(secure)
(P/"after-full-host.json").write_text(json.dumps(after,indent=2),encoding="utf8")
summary={"scope":"Read-only final bounded runtime buffers, retained DropBox history and exact current closure; not a complete historical crash/ANR record","historicalKnownPositiveOnly":"rec03-anr-events-before-green.txt","historicalPositiveSha256":hashlib.sha256(known.read_bytes()).hexdigest(),"fullHostAndEntireSecureMapExact":True,"uid":2000,"appStopped":True,"nativeInactive":True,"trackedHostClientsAbsentPositiveSelfProcessWitness":True,"ownedPrivateAdbAndAvdRetained":True,"commands":records}
(P/"capture-result.json").write_text(json.dumps(summary,indent=2),encoding="utf8")
print(json.dumps({"captureComplete":True,"queries":len(records),"fullClosureExact":True,"trackedClientsAbsent":True,"runtimeClassificationPending":True}))
