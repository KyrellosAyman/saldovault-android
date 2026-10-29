import sys,json,hashlib,subprocess,time,copy,re
from pathlib import Path
from types import SimpleNamespace
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
import recurring_journey as j,merged10_install as i,recurring_reader_qa as q
P=Path(__file__).resolve().parent;SDK=j.ADB[0];PRIVATE=[SDK,"-P","18828","-s","127.0.0.1:18821"];j.ADB=PRIVATE
save=lambda name,obj:(P/name).write_text(json.dumps(obj,ensure_ascii=False,indent=2),encoding="utf8")
def raw(name,command,check=True):
 r=subprocess.run(command,capture_output=True,timeout=40);(P/(name+".stdout.raw")).write_bytes(r.stdout);(P/(name+".stderr.raw")).write_bytes(r.stderr)
 if check:r.check_returncode()
 return r
setup=json.loads((P.parent/"reader-test-install02/setup-intended-test02.json").read_bytes());expected=copy.deepcopy(setup["originalFullHost"]);expected["installedApkSha256"]=q.intended_installed(setup)
control=json.loads((P.parent/"recurring-reader-m10r03/controller.json").read_bytes());assert control["passed"] and control["hostSettingsRestored"] and not control["cleanupFailures"] and control["pendingProcess"] is None and control["requestedFontScales"]==control["completedFontScales"]==["2.0"]
d=j.Device(SimpleNamespace(run=P.name,restore_only=True,app_apk=i.ARTIFACT/"app-x86_64-debug.apk",test_apk=Path("D:/_Personal_Apps/SaldoVault/artifacts/f16-recurring-reader-navigation02/test.apk")))
d.identity();before=i.host(d);assert before==expected;d.cold_stop();assert i.inventory(d)==[]
save("before-unroot-full-host.json",before)
secure=raw("before-unroot-secure-list",PRIVATE+["shell","settings","list","secure"]).stdout
parse=lambda b:dict(row.split("=",1) for row in b.decode("utf8").replace("\r\n","\n").splitlines())
assert parse(secure)==parse((P.parent/"reader-setup-active03/before-nonroot-secure-list.raw").read_bytes())
raw("before-unroot-id",PRIVATE+["shell","id"])
raw("own-adbd-unroot",PRIVATE+["unroot"])
for attempt in range(8):
 raw("reconnect-"+str(attempt),[SDK,"-P","18828","connect","127.0.0.1:18821"],False)
 r=raw("after-unroot-avd-"+str(attempt),PRIVATE+["shell","getprop","ro.boot.qemu.avd_name"],False)
 if r.returncode==0 and r.stdout.strip()==b"SaldoVault_Recurring_API36":break
 time.sleep(.5)
else:raise AssertionError("Owned device didnotreconnect afterunroot")
assert raw("after-unroot-id",PRIVATE+["shell","id","-u"]).stdout.strip()==b"2000"
after=i.host(d);assert after==expected;d.cold_stop();assert i.inventory(d)==[]
save("after-unroot-full-host.json",after)
finalsecure=raw("after-unroot-secure-list",PRIVATE+["shell","settings","list","secure"]).stdout
assert parse(finalsecure)==parse(secure)
raw("after-unroot-package",PRIVATE+["shell","dumpsys","package",j.PACKAGE])
assert not raw("after-unroot-app-pid",PRIVATE+["shell","pidof",j.PACKAGE],False).stdout.strip()
dump=raw("after-unroot-full-activity",PRIVATE+["shell","dumpsys","activity"]).stdout.decode().replace("\r\n","\n")
assert not j.target_instrumentation(dump,d.uid)
assert raw("after-unroot-accessibility-enabled",PRIVATE+["shell","settings","get","secure","accessibility_enabled"]).stdout.strip()==b"0"
assert raw("after-unroot-enabled-services",PRIVATE+["shell","settings","get","secure","enabled_accessibility_services"]).stdout.strip()==b"null"
for key,name in [("final-restoration-guard-wallet.json","finalNativeGuard"),("after-large-wallet.json","afterLargeNativeGuard")]:
 guard=json.loads((P.parent/"recurring-reader-m10r03"/key).read_bytes());assert guard=={"exactOriginalWallet":True,"fingerprint":i.prior.BASELINE,"rawSha256":i.prior.RAW}
 frozen=json.loads((P.parent/"reader-setup-active03/source-pins.json").read_bytes());assert all(hashlib.sha256(Path(f).read_bytes()).hexdigest()==v for f,v in frozen.items())
save("closure.json",{"passed":True,"nativeAndAllTrackedClientsNaturallyCompleted":True,"nativeInactive":True,"appStoppedBeforeNetworkInOuter":True,"fullHostExactBeforeAndAfterUnroot":True,"entireSecureMapExactBeforeAndAfterUnroot":True,"nonrootUid":2000,"talkBackOff":True,"appStopped":True,"installedApp":i.APP,"intendedInstalledTest":expected["installedApkSha256"][j.PACKAGE+".test"],"trueOriginalTest":setup["original"]["installedApkSha256"][j.PACKAGE+".test"],"recoveryInventory":[],"privateServerRetained":66524,"ownedAvdRetained":True,"sourceClosureUnchanged":True})
print("Reader03 closed: exactwallet/fullOS/entiresecuremap, TalkBackOFF, appstopped, adbd2000; ownedserver/AVDretained")
