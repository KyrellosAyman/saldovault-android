import sys,json,hashlib,subprocess,copy,traceback
from pathlib import Path
from types import SimpleNamespace
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
import recurring_journey as j,merged10_install as i,recurring_reader_qa as q
P=Path(__file__).resolve().parent
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
save=lambda name,obj:(P/name).write_text(json.dumps(obj,ensure_ascii=False,indent=2),encoding="utf8")
OLD="4b44ad90d53340eddb1e8e4f202e435adc91f6ecf532e26a23fd9bdab23e798f"
NEW="d6f84efc5b880fd6d02d17de93ac0da3b523085aa30d8969e1ee99826d519bff"
artifact=Path("D:/_Personal_Apps/SaldoVault/artifacts/f16-recurring-reader-navigation02/test.apk")
oldartifact=Path("D:/_Personal_Apps/SaldoVault/artifacts/f16-recurring-reader-oracle01/test.apk")
assert sha(artifact)==NEW and sha(oldartifact)==OLD
setup=json.loads((P.parent/"reader-switch-oracle-build01/setup-intended-test01.json").read_bytes())
setup["intendedTestArtifact"]={"originalSha256":setup["original"]["installedApkSha256"][j.PACKAGE+".test"],"installedSha256":NEW,"readerSourceSha256":sha(j.ROOT/"app/src/androidTest/java/com/saldovault/app/RecurringTalkBackPhase.kt")}
q.validate_setup(setup);assert setup["intendedTestArtifact"]["readerSourceSha256"]=="eeec2b3b105d7cec0ebe8c08f0422165a3cfb3d87ce56665570ebc34a235e961"
save("setup-intended-test02.json",setup)
files=[j.ROOT/"app/src/androidTest/java/com/saldovault/app/RecurringTalkBackPhase.kt",j.ROOT/"scripts/run_talkback_qa.py",P.parent/"recurring_reader_qa.py",P.parent/"recurring_reader_qa_selfcheck.py",P.parent/"recurring_maestro_qa.py",P.parent/"recurring_journey.py"]
pins={str(f):sha(f) for f in files};save("source-pins.json",pins)
for f in files:(P/(f.name+".frozen")).write_bytes(f.read_bytes())
options=SimpleNamespace(run=P.name,restore_only=True,app_apk=i.ARTIFACT/"app-x86_64-debug.apk",test_apk=oldartifact)
d=j.Device(options);d.identity();before=i.host(d);d.cold_stop()
expected=copy.deepcopy(setup["originalFullHost"]);expected["installedApkSha256"]=dict(setup["original"]["installedApkSha256"]);expected["installedApkSha256"][j.PACKAGE+".test"]=OLD
assert before==expected and d.shell("id","-u").decode().strip()=="2000" and i.inventory(d)==[]
save("before-full-host.json",before)
secure=d.shell("settings","list","secure");(P/"before-secure-list.raw").write_bytes(secure)
def smap(raw):
 rows=raw.decode("utf8").replace("\r\n","\n").splitlines();result={}
 for row in rows:
  key,sep,value=row.partition("=");assert sep and key and key not in result;result[key]=value
 return result
securemap=smap(secure)
for key,entry in setup["originalSecurePresence"].items():assert (key in securemap)==entry["present"] and securemap.get(key)==entry["value"]
command="$ErrorActionPreference='Stop';[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false);$p=Get-CimInstance Win32_Process -Filter 'ProcessId = 66524';$e=@(Get-CimInstance -Namespace root/StandardCimv2 -ClassName MSFT_NetTCPConnection -Filter 'LocalPort = 18828');ConvertTo-Json -Depth 5 -Compress -InputObject @{process=@($p|ForEach-Object{@{pid=$_.ProcessId;command=$_.CommandLine;created=$_.CreationDate.ToUniversalTime().ToString('o');executable=$_.ExecutablePath}});endpoints=@($e|ForEach-Object{@{pid=$_.OwningProcess;address=$_.LocalAddress;port=$_.LocalPort;remoteAddress=$_.RemoteAddress;remotePort=$_.RemotePort}})}"
r=subprocess.run(["powershell.exe","-NoProfile","-NonInteractive","-Command",command],capture_output=True,timeout=20)
(P/"private-owner.stdout.raw").write_bytes(r.stdout);(P/"private-owner.stderr.raw").write_bytes(r.stderr);r.check_returncode();owner=json.loads(r.stdout.decode("utf-8-sig"))
assert len(owner["process"])==1
process=owner["process"][0]
assert process["pid"]==66524 and "-L tcp:18828 fork-server server --reply-fd 700" in process["command"] and process["created"].startswith("2026-10-29T17:55:04.841497")
assert any(e["pid"]==66524 and e["address"]=="127.0.0.1" and e["port"]==18828 and e["remoteAddress"]=="0.0.0.0" and e["remotePort"]==0 for e in owner["endpoints"])
status=subprocess.run([j.ADB[0],"-P","18828","server-status"],capture_output=True,timeout=15)
(P/"server-status.stdout.raw").write_bytes(status.stdout);(P/"server-status.stderr.raw").write_bytes(status.stderr);status.check_returncode();assert b"36.0.2" in status.stdout
remote="files/qa-f16-journey/"+i.prior.GUARD_LABEL+"/cold-restored.json"
original_guard=d.adb("exec-out","run-as",j.PACKAGE,"cat",remote)
assert json.loads(original_guard)=={"exactOriginalWallet":True,"fingerprint":i.prior.BASELINE,"rawSha256":i.prior.RAW}
installed=dict(before["installedApkSha256"]);primary=None;errors=[];done=False
try:
 d.shell("cmd","connectivity","airplane-mode","enable");d.shell("svc","wifi","disable");d.wait_setting("global","wifi_on","0");d.wait_setting("global","airplane_mode_on","1")
 i.prior.guard(d,"wallet-before-install",original_guard);d.cold_stop()
 r=subprocess.run([*j.ADB,"install","-r",str(artifact)],capture_output=True,timeout=120)
 (P/"test-install.stdout.raw").write_bytes(r.stdout);(P/"test-install.stderr.raw").write_bytes(r.stderr);r.check_returncode();assert b"Success" in r.stdout
 installed[j.PACKAGE+".test"]=NEW;options.test_apk=artifact;assert d.installed_pins()==installed
 i.prior.guard(d,"wallet-after-install",original_guard);assert i.inventory(d)==[];done=True
except BaseException as failure:primary=traceback.format_exc()
finally:
 try:
  d.restore_host(before["settings"],before["permissions"],installed)
  after=i.host(d);save("after-full-host.json",after)
  expected=copy.deepcopy(before);expected["installedApkSha256"]=installed
  assert after==expected and smap(d.shell("settings","list","secure"))==securemap
  assert d.shell("id","-u").decode().strip()=="2000" and not d.shell("pidof",j.PACKAGE,check=False).strip()
  assert all(sha(Path(f))==v for f,v in pins.items())
 except BaseException:errors.append(traceback.format_exc())
 save("result.json",{"passed":done and primary is None and not errors,"primaryFailure":primary,"cleanupErrors":errors,"trueOriginalInstalledApks":setup["original"]["installedApkSha256"],"previousIntendedInstalledApks":before["installedApkSha256"],"intendedInstalledApks":installed,"trueOriginalOsAndPermissionsRestored":not errors,"onlyTestApkInstalled":True,"targetAppUnchanged":True,"freshBeforeAndAfterNativeWalletGuards":done,"appStoppedBeforeOriginalNetworkRestore":not errors,"originalTestRestoredClaimed":False})
assert done and primary is None and not errors
print("guarded test-only4b-to-d6 update passed; exactoriginalOS/secure andwallet, app2c unchanged")
