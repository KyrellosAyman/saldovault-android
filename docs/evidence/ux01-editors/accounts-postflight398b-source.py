import sys
if sys.flags.optimize:raise RuntimeError('Assertions required')
import datetime,hashlib,json,re,subprocess
from pathlib import Path
r=Path.cwd();e=r/'docs/evidence/ux01-editors';out=e/'accounts-postflight398b';out.mkdir()
adb='C:/Users/User/AppData/Local/Android/Sdk/platform-tools/adb.exe'
def call(name,*args):
 assert 'SaldoVault_UX01_API36'in subprocess.check_output([adb,'-s','emulator-18576','emu','avd','name'],text=True).splitlines()
 raw=subprocess.check_output([adb,'-s','emulator-18576',*args]);(out/(name+'.txt')).write_bytes(raw);return raw.decode('utf8').replace('\r\n','\n')
pins=json.loads((e/'accounts-pins389.json').read_text());installed={}
assert call('font','shell','settings','get','system','font_scale').strip()=='1.0'
package=call('package','shell','dumpsys','package','com.saldovault.app');assert 'versionCode=25'in package and 'versionName=0.1.0-dev.25'in package
for permission in ['READ_SMS','RECEIVE_SMS','RECORD_AUDIO','POST_NOTIFICATIONS']:assert re.search(r'android.permission.'+permission+r': granted=false',package)
assert call('wifi','shell','settings','get','global','wifi_on').strip()=='0'
assert call('cell','shell','settings','get','global','mobile_data').strip()=='0'
assert 'Active default network: none'in call('network','shell','dumpsys','connectivity')
for kind,pkg,name in [('product','com.saldovault.app','app-x86_64-debug.apk'),('test','com.saldovault.app.test','app-debug-androidTest.apk')]:
 path=call(kind+'-path','shell','pm','path',pkg).strip();assert path.startswith('package:')and len(path.splitlines())==1
 digest=call(kind+'-hash','shell','sha256sum',path[8:]).split()[0];assert digest==pins['artifacts'][name]['sha256'];installed[pkg]=digest
for path,expected in pins['sourceHashes'].items():assert hashlib.sha256((r/path).read_bytes()).hexdigest()==expected,path
gfx=call('gfxinfo','shell','dumpsys','gfxinfo','com.saldovault.app');crash=call('crash','logcat','-b','crash','-d');events=call('events','logcat','-b','events','-d','-v','epoch');call('exits','shell','dumpsys','activity','exit-info','com.saldovault.app');call('last-anr','shell','dumpsys','activity','lastanr')
start=datetime.datetime.fromisoformat(pins['runtimeStartUtc']).timestamp();stamps=[float(m[1])for line in events.splitlines()if(m:=re.match(r'^\s*(\d+[.]\d+)\s',line))];assert stamps and min(stamps)<=start<=max(stamps)
new=[line for line in events.splitlines()if 'am_anr'in line and 'com.saldovault.app'in line and(m:=re.match(r'^\s*(\d+[.]\d+)\s',line))and float(m[1])>=start];assert not new,new
assert 'com.saldovault.app'not in crash
flow=r/'.maestro/ux01-accounts-design.yaml';assert all((e/name/'source.yaml').read_bytes()==flow.read_bytes()for name in ['maestro-accounts-normal394','maestro-accounts-200395'])
nav=r/'.maestro/ux01c-navigation.yaml';assert (e/'maestro-accounts-navigation396/source.yaml').read_bytes()==nav.read_bytes()
result=dict(productBuild=387,testBuild=389,installedSha256=installed,currentSourcesPinned=True,fontScale=1.0,optionalPermissions='all4 denied',offline=True,graphicsPipeline=re.findall(r'Pipeline=.*',gfx),runtimeStartUtc=pins['runtimeStartUtc'],eventWindowUtc=[datetime.datetime.fromtimestamp(t,datetime.timezone.utc).isoformat()for t in [min(stamps),max(stamps)]],eventWindowCoversStart=True,currentWindowNewAppAnrEvents=0,currentCrashBufferContainsAppName=False,original306AnrStillOpen=True,cleanLongRunAccepted=False,releaseAuthorized=False,sourceFlowHashes={str(p.relative_to(r)):hashlib.sha256(p.read_bytes()).hexdigest()for p in [flow,nav]},scope='Bounded Accounts and navigation checks only; native exact wallet restoration, no independent GUI full-wallet fingerprint; no speech/ARM/OAuth acceptance.',files={p.name:hashlib.sha256(p.read_bytes()).hexdigest()for p in out.iterdir()})
(e/'accounts-postflight398b.json').write_text(json.dumps(result,indent=2)+'\n');print(json.dumps({k:result[k]for k in ['productBuild','testBuild','eventWindowCoversStart','currentWindowNewAppAnrEvents','original306AnrStillOpen']}))
