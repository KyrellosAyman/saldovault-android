from pathlib import Path
import os,sys,json,hashlib,subprocess,time,re,xml.etree.ElementTree as E
if sys.flags.optimize:raise SystemExit('Run without -O; build provenance assertions are required')
label=sys.argv[1];assert re.fullmatch(r'[a-z0-9-]{1,32}',label)
nativeOnly=len(sys.argv)==3 and sys.argv[2]=='native';assert len(sys.argv)==2 or nativeOnly
assert os.path.samefile('S:/',Path.cwd())
os.environ['JAVA_HOME']=r'D:\_Personal_Apps\SaldoVault\toolchains\jdk-17.0.20.1+1';os.environ['PATH']=os.environ['JAVA_HOME']+r'\bin;'+os.environ['LOCALAPPDATA']+r'\Android\Sdk\cmake\3.22.1\bin;D:\_Personal_Apps\SaldoVault\toolchains\winlibs14\mingw64\bin;'+os.environ['PATH']
files=[p for root in ['app/src','core/src']for p in Path(root).rglob('*')if p.is_file()]+[Path(p)for p in ['app/build.gradle.kts','core/build.gradle.kts','build.gradle.kts','settings.gradle.kts','gradle.properties']]
pins={p.as_posix():hashlib.sha256(p.read_bytes()).hexdigest()for p in sorted(files)}
folder=Path('docs/evidence/ux01-audit')/label;assert not folder.exists();folder.mkdir()
(folder/'source.patch').write_bytes(subprocess.check_output(['git','diff','--binary','HEAD','--','app/src','core/src','app/build.gradle.kts','gradle.properties']))
start=time.monotonic()
if nativeOnly:
 previous=json.loads(Path('docs/evidence/ux01-audit/statistics13/result.json').read_text(encoding='utf-8'))
 assert all(pins[n]==h for n,h in previous['sources'].items()if '/androidTest/'not in n)
tasks=[':app:assembleDebug',':app:assembleDebugAndroidTest']+([]if nativeOnly else[':app:testDebugUnitTest','--rerun',':core:test','--rerun'])+[':app:lintDebug']
with (folder/'gradle.log').open('wb')as log:r=subprocess.run(['cmd.exe','/d','/c','gradlew.bat','--offline','--no-daemon','--console=plain','-Pandroid.injected.build.abi=x86_64',*tasks],cwd='S:/',stdout=log,stderr=subprocess.STDOUT)
d={'label':label,'baseCommit':subprocess.check_output(['git','rev-parse','HEAD']).decode().strip(),'exit':r.returncode,'elapsedSeconds':time.monotonic()-start,'sources':pins,'sourcesUnchanged':all(hashlib.sha256(Path(n).read_bytes()).hexdigest()==h for n,h in pins.items())}
if r.returncode==0:
 d['apks']={p.as_posix():hashlib.sha256(p.read_bytes()).hexdigest()for p in [Path('app/build/intermediates/apk/debug/app-x86_64-debug.apk'),Path('app/build/intermediates/apk/androidTest/debug/app-debug-androidTest.apk')]}
 d['jvm']={}
 if nativeOnly:d['jvm']=previous['jvm'];d['jvmReusedFrom']='statistics13/result.json'
 for module,variant in ([]if nativeOnly else[('app','testDebugUnitTest'),('core','test')]):
  counts={k:0 for k in ['tests','failures','errors','skipped']}
  for p in Path(module+'/build/test-results/'+variant).glob('TEST-*.xml'):
   x=E.parse(p).getroot()
   for k in counts:counts[k]+=int(x.attrib[k])
   (folder/(module+'-'+p.name)).write_bytes(p.read_bytes())
  assert counts['tests'] and not any(counts[k]for k in ['failures','errors','skipped']);d['jvm'][module]=counts
 p=Path('app/build/reports/lint-results-debug.xml');(folder/p.name).write_bytes(p.read_bytes());issues=E.parse(p).getroot().findall('issue');d['lint']={k:sum(i.attrib['severity']==k for i in issues)for k in ['Error','Fatal','Warning']};assert not d['lint']['Error']and not d['lint']['Fatal']
(folder/'result.json').write_text(json.dumps(d,indent=2),encoding='utf-8');print({k:v for k,v in d.items()if k not in ['sources','apks']},flush=True)
assert d['exit']==0 and d['sourcesUnchanged']
Path('app/build/ux01-latest-build.json').write_text(json.dumps(d,indent=2),encoding='utf-8')
