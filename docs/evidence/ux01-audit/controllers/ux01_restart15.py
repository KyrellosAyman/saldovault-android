from pathlib import Path
import subprocess,os,sys,json,time
if sys.flags.optimize:raise SystemExit('Run without -O; isolated-device assertions required')
os.environ['ADB_SERVER_SOCKET']='tcp:127.0.0.1:5081';sys.path.insert(0,str(Path('scripts').resolve()));import run_talkback_qa as q
q.SERIAL='127.0.0.1:18921';q.AVD='SaldoVault_UX01_Audit_API36'
old=json.loads(Path('docs/evidence/ux01-audit/emulator02.json').read_text(encoding='utf-8'))
with Path('app/build/ux01-emulator-isolated15.log').open('wb')as log:process=subprocess.Popen(old['command'],env=os.environ,stdout=log,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
r={'pid':process.pid,'command':old['command'],'serverSocketInheritedByEmulatorAndChildren':os.environ['ADB_SERVER_SOCKET'],'priorWallet':json.loads(Path('docs/evidence/ux01-audit/fixture09/fixture.json').read_text())['fingerprint'],'noDataReset':True,'walletReadbackPending':True}
Path('docs/evidence/ux01-audit/emulator15.json').write_text(json.dumps(r,indent=2),encoding='utf-8')
deadline=time.monotonic()+180
while True:
 subprocess.run([str(q.ADB),'-P','5081','connect',q.SERIAL],env=os.environ,check=True,capture_output=True)
 try:
  q.guard_boot_identity()
  if q.adb('shell','getprop','sys.boot_completed').strip()==b'1':break
 except subprocess.SubprocessError:pass
 if time.monotonic()>deadline:raise TimeoutError('Owned isolated reboot did not finish')
 time.sleep(2)
if b'uid=0(root)'not in q.adb('shell','id'):
 q.adb('root');time.sleep(3);subprocess.run([str(q.ADB),'-P','5081','connect',q.SERIAL],env=os.environ,check=True,capture_output=True)
q.guard_boot_identity();assert b'uid=0(root)'in q.adb('shell','id')
r['previousShowImeWithHardwareKeyboard']=q.adb('shell','settings','get','secure','show_ime_with_hard_keyboard').decode().strip();q.adb('shell','settings','put','secure','show_ime_with_hard_keyboard','1')
r['network']={k:q.adb('shell','settings','get','global',k).decode().strip()for k in ['wifi_on','mobile_data','airplane_mode_on']};assert r['network']=={'wifi_on':'0','mobile_data':'0','airplane_mode_on':'1'}
r['showImeWithHardwareKeyboard']=q.adb('shell','settings','get','secure','show_ime_with_hard_keyboard').decode().strip();assert r['showImeWithHardwareKeyboard']=='1'
Path('docs/evidence/ux01-audit/emulator15.json').write_text(json.dumps(r,indent=2),encoding='utf-8');print('Owned emulator restarted with private SDK helper environment',r,flush=True)
