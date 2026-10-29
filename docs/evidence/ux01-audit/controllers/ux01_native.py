from pathlib import Path
import os,sys,subprocess,json,hashlib,re,struct
if sys.flags.optimize:raise SystemExit('Run without -O; device and provenance guards required')
os.environ['ADB_SERVER_SOCKET']='tcp:127.0.0.1:5081';sys.path.insert(0,str(Path('scripts').resolve()));import run_talkback_qa as q
q.SERIAL='emulator-18920';q.AVD='SaldoVault_UX01_Audit_API36'
label,method,font=sys.argv[1:4];expected=sys.argv[4]if len(sys.argv)>4 else'pass'
assert re.fullmatch(r'[a-z0-9-]{1,24}',label)and font in ['1.0','1.4','2.0']and expected in ['pass','fail']
assert method in ['NativeScreenSurveyPhase#categoryFixtureIsReady','EntryEditorSurveyPhase#statisticsOverviewBaselineInFourModes','EntryEditorSurveyPhase#statisticsSummaryAndFiltersPreserveMoney','EntryEditorSurveyPhase#statisticsFiltersAndBalanceHistoryUseOsInput']
pins=json.loads(Path('app/build/ux01-latest-build.json').read_text(encoding='utf-8'));assert pins['exit']==0 and pins['sourcesUnchanged']and all(hashlib.sha256(Path(n).read_bytes()).hexdigest()==h for n,h in pins['sources'].items())
folder=Path('docs/evidence/ux01-audit')/label;assert not folder.exists();folder.mkdir()
a=q.adb;q.guard_boot_identity();before={k:a('shell','settings','get','system',k).decode().strip()for k in ['font_scale','user_rotation','accelerometer_rotation']};assert before=={'font_scale':'1.0','user_rotation':'0','accelerometer_rotation':'1'}
r={'label':label,'method':method,'fontScale':font,'expected':expected,'build':pins['label'],'sources':pins['sources'],'apks':pins['apks'],'controllerSha256':hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),'guardControllerSha256':hashlib.sha256(Path('scripts/run_talkback_qa.py').read_bytes()).hexdigest(),'beforeSettings':before}
for apk,h in pins['apks'].items():
 assert hashlib.sha256(Path(apk).read_bytes()).hexdigest()==h
 package=q.PACKAGE+('.test'if 'androidTest'in apk else'')
 present='package:'+package in a('shell','pm','list','packages',package).decode().splitlines()
 old=a('shell','pm','path',package).decode().strip()if present else''
 if not old.startswith('package:')or a('shell','sha256sum',old[8:]).decode().split()[0]!=h:
  q.guard_boot_identity()
  with (folder/('install-test.txt'if package.endswith('.test')else'install-app.txt')).open('wb')as installLog:
   subprocess.run([str(q.ADB),'-s',q.SERIAL,'install','-r','-t',apk],env=os.environ,stdout=installLog,stderr=subprocess.STDOUT,check=True,timeout=180)
 installed=a('shell','pm','path',package).decode().strip();assert installed.startswith('package:')and a('shell','sha256sum',installed[8:]).decode().split()[0]==h
def restore():
 for k,v in before.items():a('shell','settings','put','system',k,v)
 r['afterSettings']={k:a('shell','settings','get','system',k).decode().strip()for k in before}
 assert r['afterSettings']==before
try:
 a('shell','settings','put','system','font_scale',font);assert a('shell','settings','get','system','font_scale').decode().strip()==font
 q.guard_boot_identity()
 with (folder/'instrumentation.txt').open('wb')as log:result=subprocess.run([str(q.ADB),'-s',q.SERIAL,'shell','am','instrument','-w','-r','-e','evaluationLabel',label,'-e','class',q.PACKAGE+'.'+method,q.PACKAGE+'.test/'+q.PACKAGE+'.VaultTestRunner'],env=os.environ,stdout=log,stderr=subprocess.STDOUT,timeout=900)
 log=(folder/'instrumentation.txt').read_text(encoding='utf-8',errors='replace');r['adbExit']=result.returncode;r['nativePassed']=result.returncode==0 and'OK (1 test)'in log and'FAILURES'not in log
except BaseException as e:r['primaryFailure']=repr(e);raise
finally:
 try:
  restore()
  if method.startswith('NativeScreenSurveyPhase'):
   b=a('exec-out','run-as',q.PACKAGE,'cat','files/qa-f14-fixture-'+label+'.json');fixture=json.loads(b);assert re.fullmatch('[0-9a-f]{64}',fixture['fingerprint'])and fixture['entries']==3 and fixture['egp']==96500 and fixture['eur']==10000;(folder/'fixture.json').write_bytes(b)
  else:
   remote='files/qa-ux01-editors/'+label+'/'+font
   names=[n for n in a('shell','run-as',q.PACKAGE,'ls',remote).decode().splitlines()if n]
   for n in names:
    assert re.fullmatch('[A-Za-z0-9_.-]+',n)
    b=a('exec-out','run-as',q.PACKAGE,'cat',remote+'/'+n)
    if n.endswith('.png'):assert b.startswith(b'\x89PNG\r\n\x1a\n')and b[-8:]==b'IEND\xaeB`\x82'and struct.unpack('>II',b[16:24])==(540,1200)
    (folder/n).write_bytes(b)
   g=json.loads((folder/'wallet-guard.json').read_text(encoding='utf-8'));assert g['walletUnchanged']and g['before']==g['after']==json.loads(Path('docs/evidence/ux01-audit/fixture09/fixture.json').read_text())['fingerprint'];r['walletGuard']=g
 finally:
  restore();(folder/'result.json').write_text(json.dumps(r,indent=2),encoding='utf-8')
assert (r['nativePassed']if expected=='pass'else not r['nativePassed']and 'assertDoesNotExist'in log)
print({k:v for k,v in r.items()if k not in ['sources','apks']},flush=True)
