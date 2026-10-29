import sys,json,hashlib,subprocess,time,re,copy,xml.etree.ElementTree as ET
from pathlib import Path
from types import SimpleNamespace
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
import recurring_journey as j,merged10_install as i,recurring_reader_qa as q
P=Path(__file__).resolve().parent;SDK=j.ADB[0];PRIVATE=[SDK,"-P","18828","-s","127.0.0.1:18821"]
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
save=lambda name,obj:(P/name).write_text(json.dumps(obj,ensure_ascii=False,indent=2),encoding="utf8")
def raw(name,command,check=True,timeout=40):
 r=subprocess.run(command,capture_output=True,timeout=timeout)
 (P/(name+".stdout.raw")).write_bytes(r.stdout);(P/(name+".stderr.raw")).write_bytes(r.stderr)
 if check:r.check_returncode()
 return r
setup=json.loads((P.parent/"reader-test-install02/setup-intended-test02.json").read_bytes());q.validate_setup(setup)
sourcefiles=[P.parent/"recurring_reader_qa.py",P.parent/"recurring_reader_qa_selfcheck.py",P.parent/"recurring_maestro_qa.py",P.parent/"recurring_journey.py",j.ROOT/"scripts/run_talkback_qa.py",j.ROOT/"app/src/androidTest/java/com/saldovault/app/RecurringTalkBackPhase.kt"]
pins={str(f):sha(f) for f in sourcefiles};save("source-pins.json",pins)
for f in sourcefiles:(P/(f.name+".frozen")).write_bytes(f.read_bytes())
assert sha(Path(SDK))=="56656270da132f44e9cb4fb86a12ba965635c80423d43dcdd944d9fec4ab4622"
assert sha(j.ROOT/"app/src/androidTest/java/com/saldovault/app/RecurringTalkBackPhase.kt")=="eeec2b3b105d7cec0ebe8c08f0422165a3cfb3d87ce56665570ebc34a235e961"
d=j.Device(SimpleNamespace(run=P.name,restore_only=True,app_apk=i.ARTIFACT/"app-x86_64-debug.apk",test_apk=Path("D:/_Personal_Apps/SaldoVault/artifacts/f16-recurring-reader-navigation02/test.apk")))
d.identity();before=i.host(d);d.cold_stop();assert before==json.loads((P.parent/"maestro-f16-m10q04-outer/after-full-host.json").read_bytes()) and i.inventory(d)==[]
assert d.shell("id","-u").decode().strip()=="2000";save("before-full-host.json",before)
secure=d.shell("settings","list","secure");(P/"before-nonroot-secure-list.raw").write_bytes(secure)
def smap(raw):return dict(row.split("=",1) for row in raw.decode("utf8").replace("\r\n","\n").splitlines())
assert smap(secure)==smap((P.parent/"reader-test-install02/before-secure-list.raw").read_bytes())
command="$ErrorActionPreference='Stop';[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false);$p=Get-CimInstance Win32_Process -Filter 'ProcessId = 66524';$e=@(Get-CimInstance -Namespace root/StandardCimv2 -ClassName MSFT_NetTCPConnection -Filter 'LocalPort = 18828');ConvertTo-Json -Depth 5 -Compress -InputObject @{process=@($p|ForEach-Object{@{pid=$_.ProcessId;command=$_.CommandLine;created=$_.CreationDate.ToUniversalTime().ToString('o');executable=$_.ExecutablePath}});endpoints=@($e|ForEach-Object{@{pid=$_.OwningProcess;address=$_.LocalAddress;port=$_.LocalPort;remoteAddress=$_.RemoteAddress;remotePort=$_.RemotePort}})}"
r=raw("private-authority",["powershell.exe","-NoProfile","-NonInteractive","-Command",command],timeout=20);owner=json.loads(r.stdout.decode("utf-8-sig"));assert len(owner["process"])==1
proc=owner["process"][0];assert proc["pid"]==66524 and "-L tcp:18828 fork-server server --reply-fd 700" in proc["command"] and proc["created"].startswith("2026-10-29T17:55:04.841497")
assert any(e["pid"]==66524 and e["port"]==18828 and e["address"]=="127.0.0.1" and e["remotePort"]==0 and e["remoteAddress"]=="0.0.0.0" for e in owner["endpoints"])
status=raw("server-status",[SDK,"-P","18828","server-status"]);assert b"36.0.2" in status.stdout
raw("private-connect",[SDK,"-P","18828","connect","127.0.0.1:18821"])
assert raw("before-root-avd",PRIVATE+["shell","getprop","ro.boot.qemu.avd_name"]).stdout.strip()==b"SaldoVault_Recurring_API36"
assert raw("before-root-hardware",PRIVATE+["shell","getprop","ro.hardware"]).stdout.strip()==b"ranchu"
assert raw("before-root-build",PRIVATE+["shell","getprop","ro.build.type"]).stdout.strip()==b"userdebug"
assert raw("before-root-debuggable",PRIVATE+["shell","getprop","ro.debuggable"]).stdout.strip()==b"1"
d.shell("cmd","connectivity","airplane-mode","enable");d.shell("svc","wifi","disable");d.wait_setting("global","airplane_mode_on","1");d.wait_setting("global","wifi_on","0")
guard=d.adb("exec-out","run-as",j.PACKAGE,"cat","files/qa-f16-journey/"+i.prior.GUARD_LABEL+"/cold-restored.json")
i.prior.guard(d,"wallet-before-reader",guard);d.cold_stop()
raw("own-adbd-root",PRIVATE+["root"])
for attempt in range(8):
 raw("reconnect-"+str(attempt),[SDK,"-P","18828","connect","127.0.0.1:18821"],check=False)
 r=raw("after-root-avd-"+str(attempt),PRIVATE+["shell","getprop","ro.boot.qemu.avd_name"],check=False)
 if r.returncode==0 and r.stdout.strip()==b"SaldoVault_Recurring_API36":break
 time.sleep(.5)
else:raise AssertionError("Owned AVD did not reconnect; no service enabled")
assert raw("after-root-id",PRIVATE+["shell","id","-u"]).stdout.strip()==b"0"
inputs=raw("fresh-input-devices",PRIVATE+["shell","getevent","-lp"]).stdout
assert raw("fresh-event13-name",PRIVATE+["shell","cat","/sys/class/input/event13/device/name"]).stdout.strip()==b"qwerty2"
assert re.search(rb"add device[^\r\n]+/dev/input/event13[\s\S]{0,180}name:[^\r\n]*qwerty2",inputs)
layout=raw("fresh-qwerty2-layout",PRIVATE+["shell","cat","/vendor/usr/keylayout/qwerty2.kl"]).stdout.decode()
for key,name in [(29,"CTRL_LEFT"),(56,"ALT_LEFT"),(105,"DPAD_LEFT"),(106,"DPAD_RIGHT"),(28,"ENTER")]:assert re.search(r"(?m)^key\s+"+str(key)+r"\s+"+name+r"\b",layout)
package=raw("talkback-package",PRIVATE+["shell","dumpsys","package",q.TALKBACK]).stdout
assert b"com.google.android.marvin.talkback/.TalkBackService" in package
location=raw("talkback-path",PRIVATE+["shell","pm","path",q.TALKBACK]).stdout.decode().strip();path=q.talkback_apk_path(location)
assert raw("talkback-installed-sha",PRIVATE+["shell","sha256sum",path]).stdout.decode().split()[0]==setup["talkBack"]["sha256"]
assert sha(Path(setup["talkBack"]["cachedApk"]))==setup["talkBack"]["sha256"]
assert raw("offline-airplane",PRIVATE+["shell","settings","get","global","airplane_mode_on"]).stdout.strip()==b"1"
assert raw("offline-wifi",PRIVATE+["shell","settings","get","global","wifi_on"]).stdout.strip()==b"0"
raw("enable-actual-service",PRIVATE+["shell","settings","put","secure","enabled_accessibility_services",setup["talkBack"]["service"]])
raw("enable-accessibility",PRIVATE+["shell","settings","put","secure","accessibility_enabled","1"])
for attempt in range(10):
 acc=raw("bound-accessibility-"+str(attempt),PRIVATE+["shell","dumpsys","accessibility"]).stdout.decode()
 if "Bound services:{Service[label=TalkBack" in acc and setup["talkBack"]["service"] in acc:break
 time.sleep(.5)
else:raise AssertionError("Actual declared TalkBack did not bind")
prefs=raw("actual-talkback-prefs",PRIVATE+["shell","cat","/data/user_de/0/com.google.android.marvin.talkback/shared_prefs/com.google.android.marvin.talkback_preferences.xml"]).stdout
values={e.get("name"):e.get("value",e.text) for e in ET.fromstring(prefs)}
assert values["pref_select_keymap"]=="default_keymap" and values["pref_default_keymap_trigger_modifier"]=="trigger_modifier_alt" and values["has_training_exit"]=="true" and values["first_time_user"]=="false"
for name,expected in [("navigate_previous_default","21"),("navigate_next_default","22"),("perform_click","66"),("navigate_first","17592186044437"),("navigate_last","17592186044438")]:assert values["default_key_combo_model|keycombo_shortcut_"+name]==expected
assert all(sha(Path(f))==v for f,v in pins.items())
save("setup-ready.json",{"passed":True,"currentApp":i.APP,"intendedTest":q.intended_installed(setup)[j.PACKAGE+".test"],"root":True,"qwerty2":"/dev/input/event13","keymap":"default_keymap","modifier":"trigger_modifier_alt","actualDeclaredService":setup["talkBack"]["service"],"offlineBeforeEnable":True,"guessedPreferencesWritten":False,"freshBeforeNativeWalletGuardPassed":True,"entireSecureMapExactAtNonrootBeforeRoot":True})
print("Reader03 setupready: own18828/root/event13/declaredTalkBack/actualkeymap/offline verified")
