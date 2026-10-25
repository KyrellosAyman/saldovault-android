import sys,json,hashlib,shutil,zipfile,struct,subprocess,re,xml.etree.ElementTree as ET
from pathlib import Path
if sys.flags.optimize:raise RuntimeError('Refuse optimized qualification')
root=Path.cwd(); out=root.parent/'artifacts/perm03-green04'; ev=root/'docs/evidence/perm03-lifecycle'
log=(ev/'full-build-03.log').read_text(encoding='utf-8-sig');assert 'BUILD SUCCESSFUL' in log and 'BUILD FAILED' not in log
out.mkdir(exist_ok=False)
def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def save(name,obj):
 p=ev/name;assert not p.exists();p.write_text(json.dumps(obj,indent=2)+'\n',encoding='utf-8')
files={}
for src in [root/'app/build/outputs/apk/debug/app-x86_64-debug.apk',root/'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk',*sorted((root/'app/build/outputs/apk/release').glob('*.apk'))]:
 dst=out/src.name;shutil.copy2(src,dst);assert digest(src)==digest(dst);files[src.name]={'path':str(dst),'bytes':dst.stat().st_size,'sha256':digest(dst)}
assert len(files)==4
sources={}
for rel in ['app/src/main/java/com/saldovault/app/MainActivity.kt','app/src/main/java/com/saldovault/app/AccessSetup.kt','app/src/main/java/com/saldovault/app/Ui.kt','app/src/main/AndroidManifest.xml','app/src/androidTest/java/com/saldovault/app/PermissionFlowPhase.kt','app/src/androidTest/java/com/saldovault/app/LiveCapturePhase.kt']:
 src=root/rel; sources[rel]=digest(src);shutil.copy2(src,ev/('source-green-04-'+src.name+'.txt'))
old=json.loads((root/'docs/evidence/link03-events/pins-green-01.json').read_text());pack={};tools=Path('C:/Users/User/AppData/Local/Android/Sdk/build-tools/36.0.0')
for name,info in files.items():
 if 'release' not in name:continue
 assert info['bytes']<150_000_000
 with zipfile.ZipFile(info['path']) as z,zipfile.ZipFile(old['artifacts'][name]['path']) as prior:
  names=[n for n in z.namelist() if not n.endswith('/') and (n.startswith('lib/') or (n.startswith('assets/') and not n.startswith('assets/dexopt/')))]
  oldnames=[n for n in prior.namelist() if not n.endswith('/') and (n.startswith('lib/') or (n.startswith('assets/') and not n.startswith('assets/dexopt/')))]
  assert len(names)==37 and sorted(names)==sorted(oldnames)
  assert all(z.read(n)==prior.read(n) for n in names)
  elf=[]
  for n in names:
   if not n.startswith('lib/'):continue
   b=z.read(n);assert b[:6]==b'\x7fELF\x02\x01';h=struct.unpack_from('<HHIQQQIHHHHHH',b,16);offset=h[4];size=h[8];count=h[9]
   align=[struct.unpack_from('<IIQQQQQQ',b,offset+i*size)[-1] for i in range(count) if struct.unpack_from('<I',b,offset+i*size)[0]==1];assert align and min(align)>=16384;elf.append({'path':n,'alignments':align})
  assert len(elf)==11
  profiles=[n for n in z.namelist() if n.startswith('assets/dexopt/') and not n.endswith('/') and z.read(n)!=prior.read(n)]
 result=subprocess.run([str(tools/'zipalign.exe'),'-c','-P','16','4',info['path']],capture_output=True,text=True);assert result.returncode==0,result.stderr
 pack[name]={'bundledInputsByteExact':37,'comparison':'LINK03green01','elf':elf,'zip16KB':True,'generatedProfilesChanged':profiles}
for kind,name in [('debug','app-x86_64-debug.apk'),('test','app-debug-androidTest.apk')]:
 result=subprocess.run([str(tools/'apksigner.bat'),'verify','--print-certs',files[name]['path']],capture_output=True,text=True);assert result.returncode==0,result.stderr;assert '9a964fb2a68c063b3eb4190720c5ca4d35672f7e85b7f9ff96a533a763583379' in result.stdout.lower();(ev/f'signature-{kind}-04.txt').write_text(result.stdout,encoding='utf-8')
r=subprocess.run([str(tools/'aapt.exe'),'dump','badging',files['app-x86_64-debug.apk']['path']],capture_output=True,text=True);assert r.returncode==0;assert "name='com.saldovault.app' versionCode='25' versionName='0.1.0-dev.25'" in r.stdout;(ev/'apk-badging-04.txt').write_text(r.stdout,encoding='utf-8')
jvm={}
for module,expected in [('core',155),('app',35)]:
 reports=list((root/module/'build/test-results').rglob('TEST-*.xml'));assert reports
 sums={k:0 for k in ['tests','failures','errors','skipped']}
 for p in reports:
  t=ET.parse(p).getroot()
  for k in sums:sums[k]+=int(t.attrib.get(k,0))
 assert sums==dict(tests=expected,failures=0,errors=0,skipped=0),sums;jvm[module]=sums
lint=root/'app/build/reports/lint-results-debug.xml';issues=ET.parse(lint).getroot().findall('issue');counts={k:sum(x.get('severity')==k for x in issues) for k in ['Error','Warning','Fatal']};assert counts=={'Error':0,'Warning':23,'Fatal':0};shutil.copy2(lint,ev/'lint-debug-04.xml')
assert ':core:test UP-TO-DATE' in log and re.search(r'> Task :app:testDebugUnitTest\s*\n',log)
pins={'base':'afaeab9ee0696331cdc5e8d466a0edd623afaf17','buildSeconds':int(re.search(r'BUILD SUCCESSFUL in (\d+)m (\d+)s',log)[1])*60+int(re.search(r'BUILD SUCCESSFUL in (\d+)m (\d+)s',log)[2]),'artifacts':files,'sourceHashes':sources,'jvm':jvm,'jvmScope':'155 unchanged core reports up-to-date;35 app tests executed in final build01;190 total0failure/error/skip.','lint':counts,'packaging':pack,'releaseAuthorized':False}
save('pins-green-04.json',pins);print(json.dumps({k:info['bytes'] for k,info in files.items()}));print('190 JVM, lint0errors23warnings, 37 unchanged bundled/native inputs and11 aligned ELF perABI qualified; unsigned packaging only')
