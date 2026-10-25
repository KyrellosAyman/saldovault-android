import sys
assert not sys.flags.optimize
import subprocess,pathlib,json,re,hashlib
adb='C:/Users/User/AppData/Local/Android/Sdk/platform-tools/adb.exe';e=pathlib.Path('docs/evidence/ux01-editors');out=e/'shared-actions-postflight49';assert not out.exists();out.mkdir()
def call(name,*args):
 assert 'SaldoVault_UX01_API36' in subprocess.check_output([adb,'-s','emulator-18576','emu','avd','name'],text=True).splitlines()
 b=subprocess.check_output([adb,'-s','emulator-18576',*args]);(out/(name+'.txt')).write_bytes(b);return b.decode('utf8')
assert call('font','shell','settings','get','system','font_scale').strip()=='1.0'
package=call('package','shell','dumpsys','package','com.saldovault.app');assert 'versionCode=25'in package and 'versionName=0.1.0-dev.25'in package
for permission in ['READ_SMS','RECEIVE_SMS','RECORD_AUDIO','POST_NOTIFICATIONS']:
 assert re.search(r'android.permission.'+permission+r': granted=false',package),permission
assert call('wifi','shell','settings','get','global','wifi_on').strip()=='0'
assert call('cell','shell','settings','get','global','mobile_data').strip()=='0'
assert 'Active default network: none'in call('network','shell','dumpsys','connectivity')
pins=json.loads((e/'shared-actions-pins-build-46.json').read_text());test=json.loads((e/'shared-actions-pins-test-49.json').read_text());installed={}
for kind,pkg,expected in [('product','com.saldovault.app',pins['artifacts']['app-x86_64-debug.apk']['sha256']),('test','com.saldovault.app.test',test['test']['sha256'])]:
 path=call(kind+'-path','shell','pm','path',pkg).strip();assert path.startswith('package:')and len(path.splitlines())==1
 digest=call(kind+'-hash','shell','sha256sum',path[8:]).split()[0];assert digest==expected;installed[pkg]=digest
crash=call('crash-buffer','logcat','-b','crash','-d');processes=call('processes','shell','ps','-A');exits=call('app-exits','shell','dumpsys','activity','exit-info','com.saldovault.app')
assert not re.search(r'Process: com[.]saldovault[.]app(?:,|$)',crash,re.M)
for reason in re.findall(r'reason=(\d+)',exits):assert reason in ['10','15'],reason
receipt={'installedSha256':installed,'fontScale':1.0,'optionalPermissions':'all4 denied','offline':True,'crashBufferBytes':len(crash.encode()),'appCrashEntryObserved':False,'availableExitReasons':re.findall(r'reason=(\d+)',exits),'privacy':'Off on this synthetic screenshot fixture;no secure-window acceptance','scope':'Current emulator metadata only;native methods separately assert full wallet fingerprints;Maestro cancels and checks original balance','files':{p.name:hashlib.sha256(p.read_bytes()).hexdigest()for p in out.iterdir()},'releaseAuthorized':False}
if '282' in crash:receipt['systemEntryClassification']='PID282: '+next((line for line in processes.splitlines()if len(line.split())>1 and line.split()[1]=='282'),'not present in current ps')
(e/'shared-actions-postflight49.json').write_text(json.dumps(receipt,indent=2)+'\n');print(json.dumps(receipt))
