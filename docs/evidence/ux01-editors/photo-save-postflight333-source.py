import sys
if sys.flags.optimize:raise RuntimeError('Assertions required')
import hashlib,json,re,subprocess
from pathlib import Path
r=Path.cwd();e=r/'docs/evidence/ux01-editors';out=e/'photo-save-postflight333';assert not out.exists();out.mkdir()
adb='C:/Users/User/AppData/Local/Android/Sdk/platform-tools/adb.exe'
def call(name,*args):
 assert 'SaldoVault_UX01_API36'in subprocess.check_output([adb,'-s','emulator-18576','emu','avd','name'],text=True).splitlines()
 b=subprocess.check_output([adb,'-s','emulator-18576',*args]);(out/(name+'.txt')).write_bytes(b);return b.decode('utf8').replace('\r\n','\n')
assert call('font','shell','settings','get','system','font_scale').strip()=='1.0'
package=call('package','shell','dumpsys','package','com.saldovault.app');assert 'versionCode=25'in package and 'versionName=0.1.0-dev.25'in package
for permission in ['READ_SMS','RECEIVE_SMS','RECORD_AUDIO','POST_NOTIFICATIONS']:assert re.search(r'android.permission.'+permission+r': granted=false',package),permission
assert call('wifi','shell','settings','get','global','wifi_on').strip()=='0'
assert call('cell','shell','settings','get','global','mobile_data').strip()=='0'
assert 'Active default network: none'in call('network','shell','dumpsys','connectivity')
pins=json.loads((e/'photo-valid-pins-build298.json').read_text());current=json.loads((e/'photo-save-pins324.json').read_text());pins['artifacts']['app-debug-androidTest.apk']['sha256']=current['testSha256'];pins['sourceHashes'].update(current['sourceHashes']);pins['sourceHashes']['.maestro/ux01-photo-save.yaml']=json.loads((e/'photo-save-flow328.json').read_text())['sha256'];installed={}
for kind,pkg,name in [('product','com.saldovault.app','app-x86_64-debug.apk'),('test','com.saldovault.app.test','app-debug-androidTest.apk')]:
 path=call(kind+'-path','shell','pm','path',pkg).strip();assert path.startswith('package:')and len(path.splitlines())==1
 digest=call(kind+'-hash','shell','sha256sum',path[8:]).split()[0];assert digest==pins['artifacts'][name]['sha256'];installed[pkg]=digest
for path,expected in pins['sourceHashes'].items():
 assert hashlib.sha256((r/path).read_bytes()).hexdigest()==expected,path
fixture=call('fixture-hash','shell','sha256sum','/sdcard/Download/SaldoVault-QA-valid-287.png').split()[0]
assert fixture==json.loads((e/'photo-valid-fixture287.json').read_text())['sha256']

gfx=call('gfxinfo','shell','dumpsys','gfxinfo','com.saldovault.app')
crash=call('crash-buffer','logcat','-b','crash','-d');processes=call('processes','shell','ps','-A');exits=call('app-exits','shell','dumpsys','activity','exit-info','com.saldovault.app')
assert not re.search(r'Process: com[.]saldovault[.]app(?:,|$)',crash,re.M)
assert "\n".join(crash.splitlines()).strip()=="--------- beginning of crash\n10-26 14:45:59.092   268   268 F libc    : Unwind request: crash_dump helper failed to exec, or was killed"
assert re.search(r'^keystore\s+268\s+1\s+.* keystore2$',processes,re.M)
anrs=call('anr-events','logcat','-b','events','-d','-v','threadtime','-s','am_anr')
assert anrs.count(' I am_anr ')==1 and '14:45:33.885' in anrs and 'com.saldovault.app' in anrs
last=call('last-anr','shell','dumpsys','activity','lastanr');assert 'Waited 5002ms for FocusEvent(hasFocus=true)' in last

reasons=[]
for block in re.split(r'ApplicationExitInfo #\d+:',exits)[1:]:
 match=re.search(r'(?<!\w)reason=(\d+) \(([^)]+)\)',block);assert match
 reason=int(match[1]);name=match[2]
 assert (reason==10 and name=='USER REQUESTED')or(reason==16 and name=='PACKAGE UPDATED'and'installPackageLI'in block),(reason,name)
 reasons.append({'reason':reason,'classification':name})
assert reasons



result=dict(productBuild=298,testBuild=324,installedSha256=installed,fontScale=1.0,optionalPermissions='all4 denied',offline=True,currentSourcesPinned=True,validFixtureSha256=fixture,graphicsPipeline=re.findall(r'Pipeline=.*',gfx),crashBufferBytes=len(crash.encode()),appCrashEntryObserved=False,availableExits=reasons,files={p.name:hashlib.sha256(p.read_bytes()).hexdigest()for p in out.iterdir()},nativeWalletAndAppearance='Each native case restores full original fingerprint and original appearance rows.',guiDataScope='Two actual category Saves per complete Maestro flow;independent native phase checks revisions,image and complete original wallet restoration. Native matrix exercises Save,recreation,reopen and Cancel.',releaseAuthorized=False,cleanRuntimeAccepted=False,newAnrEvents=0,originalAnrObserved=True,anrScope='One app focus-event timeout at200% during Maestro306;main stack blocked in HardwareRenderer.nSyncAndDrawFrame. System PID268 is keystore2 with failed unwind;no proven root cause or dismissal.308 remains a failed postflight;308b qualifies identity only,not clean runtime.')
(e/'photo-save-postflight333.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf8');print(json.dumps(dict(installed=installed,fontScale=1.0,offline=True,crashBufferBytes=result['crashBufferBytes'],exits=len(reasons),newAnrEvents=0,originalAnrStillOpen=True)))
