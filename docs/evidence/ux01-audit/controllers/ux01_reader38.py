from pathlib import Path
import os,sys,json,subprocess,time,hashlib
if sys.flags.optimize:raise SystemExit('Assertions required')
os.environ['ADB_SERVER_SOCKET']='tcp:127.0.0.1:5081'
sys.path.insert(0,str(Path('scripts').resolve()));import run_talkback_qa as q
q.SERIAL='emulator-18920';q.AVD='SaldoVault_UX01_Audit_API36'
for label in ['stats-restore34','stats-os35','stats-restore36','stats-os37']:
 r=json.loads((Path('docs/evidence/ux01-audit')/label/'result.json').read_text());assert r['nativePassed']and r['walletGuard']['walletUnchanged']
pins=json.loads(Path('app/build/ux01-latest-build.json').read_text());assert pins['label']=='reader50' and all(hashlib.sha256(Path(n).read_bytes()).hexdigest()==h for n,h in pins['sources'].items())
for apk,h in pins['apks'].items():
 package=q.PACKAGE+('.test'if 'androidTest'in apk else'');path=q.adb('shell','pm','path',package).decode().strip()[8:];assert q.adb('shell','sha256sum',path).decode().split()[0]==h
label=sys.argv[1]if len(sys.argv)>1 else'reader38';assert label.isalnum()
folder=Path('docs/evidence/ux01-audit')/label;assert not folder.exists()
secure=['enabled_accessibility_services','accessibility_enabled','touch_exploration_enabled'];before={k:q.adb('shell','settings','get','secure',k).decode().strip()for k in secure};font=q.adb('shell','settings','get','system','font_scale').decode().strip();assert font=='1.0'
guard=Path('docs/evidence/ux01-audit')/(label+'-settings.json');report={'beforeSecure':before,'beforeFont':font,'build':pins['label'],'apks':pins['apks'],'controllerSha256':hashlib.sha256(Path('scripts/run_talkback_qa.py').read_bytes()).hexdigest(),'wrapperSha256':hashlib.sha256(Path(__file__).read_bytes()).hexdigest()}
guard.write_text(json.dumps(report,indent=2))
q.adb('root')
deadline=time.monotonic()+20
while True:
 try:
  q.guard_boot_identity()
  if b'uid=0(root)'in q.adb('shell','id'):break
 except subprocess.SubprocessError:pass
 if time.monotonic()>deadline:raise TimeoutError('Owned adb did not return rooted')
 time.sleep(.5)
try:
 q.adb('shell','settings','put','secure','enabled_accessibility_services','com.google.android.marvin.talkback/.TalkBackService')
 q.adb('shell','settings','put','secure','accessibility_enabled','1');q.adb('shell','settings','put','secure','touch_exploration_enabled','1')
 q.adb('shell','settings','put','system','font_scale','2.0')
 subprocess.run([sys.executable,'scripts/run_talkback_qa.py','--serial',q.SERIAL,'--avd',q.AVD,'--adb-server-port','5081','--phase','accessibility-statistics','--output-dir',str(folder)],check=True)
 wallet=json.loads((folder/'guard.json').read_text());assert wallet['walletUnchanged']and wallet['before']==wallet['after']==json.loads(Path('docs/evidence/ux01-audit/fixture09/fixture.json').read_text())['fingerprint'];report['wallet']=wallet
 report['passed']=True
finally:
 q.adb('shell','settings','put','system','font_scale',font)
 for k,v in before.items():q.adb('shell','settings','delete','secure',k)if v=='null'else q.adb('shell','settings','put','secure',k,v)
 report['afterSecure']={k:q.adb('shell','settings','get','secure',k).decode().strip()for k in secure};report['afterFont']=q.adb('shell','settings','get','system','font_scale').decode().strip()
 guard.write_text(json.dumps(report,indent=2));assert report['afterSecure']==before and report['afterFont']==font
print('Reader completed with exact host-setting restoration',flush=True)
