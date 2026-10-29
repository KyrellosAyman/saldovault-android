from pathlib import Path
import os,sys,json,subprocess,hashlib
if sys.flags.optimize:raise SystemExit('Assertions required')
os.environ['ADB_SERVER_SOCKET']='tcp:127.0.0.1:5081'
sys.path.insert(0,str(Path('scripts').resolve()));import run_talkback_qa as q
q.SERIAL='emulator-18920';q.AVD='SaldoVault_UX01_Audit_API36'
pins=json.loads(Path('app/build/ux01-latest-build.json').read_text());assert pins['label']=='reader50'
old=json.loads(Path('docs/evidence/ux01-audit/final33/result.json').read_text())
assert {n:h for n,h in pins['sources'].items()if '/androidTest/'not in n}=={n:h for n,h in old['sources'].items()if '/androidTest/'not in n}
for apk,h in pins['apks'].items():
 assert hashlib.sha256(Path(apk).read_bytes()).hexdigest()==h
 if 'androidTest'in apk:
  q.guard_boot_identity()
  with Path('docs/evidence/ux01-audit/reader51-install.txt').open('wb')as log:subprocess.run([str(q.ADB),'-s',q.SERIAL,'install','-r','-t',apk],env=os.environ,stdout=log,stderr=subprocess.STDOUT,check=True,timeout=180)
 else:
  assert old['apks'][apk]==h
  remote=q.adb('shell','pm','path',q.PACKAGE).decode().strip()[8:];assert q.adb('shell','sha256sum',remote).decode().split()[0]==h
subprocess.run([sys.executable,'app/build/ux01_reader38.py','reader51'],check=True)
