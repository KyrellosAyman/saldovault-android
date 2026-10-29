from pathlib import Path
import os,sys,subprocess,json,time
if sys.flags.optimize:raise SystemExit('Run without -O; owned-device assertions required')
os.environ['ADB_SERVER_SOCKET']='tcp:127.0.0.1:5081';sys.path.insert(0,str(Path('scripts').resolve()));import run_talkback_qa as q
q.SERIAL='127.0.0.1:18921';q.AVD='SaldoVault_UX01_Audit_API36'
subprocess.run([str(q.ADB),'-P','5081','start-server'],env=os.environ,check=True,capture_output=True)
subprocess.run([str(q.ADB),'-P','5081','connect',q.SERIAL],env=os.environ,check=True,capture_output=True)
deadline=time.monotonic()+180
while True:
 try:
  q.guard_boot_identity()
  if q.adb('shell','getprop','sys.boot_completed').strip()==b'1':break
 except subprocess.SubprocessError:pass
 if time.monotonic()>deadline:raise TimeoutError('Owned emulator did not boot')
 time.sleep(2)
assert q.adb('shell','getprop','ro.hardware').strip()in [b'ranchu',b'goldfish']
q.adb('root');time.sleep(3)
subprocess.run([str(q.ADB),'-P','5081','connect',q.SERIAL],env=os.environ,check=True,capture_output=True)
q.guard_boot_identity();assert b'uid=0(root)'in q.adb('shell','id')
for args in [('shell','svc','wifi','disable'),('shell','svc','data','disable'),('shell','settings','put','global','airplane_mode_on','1'),('shell','am','broadcast','-a','android.intent.action.AIRPLANE_MODE','--ez','state','true'),('shell','settings','put','system','font_scale','1.0'),('shell','settings','put','system','user_rotation','0'),('shell','settings','put','system','accelerometer_rotation','1'),('shell','cmd','uimode','night','no')]:q.adb(*args)
d={'avd':q.AVD,'serial':q.SERIAL,'serverSocket':os.environ['ADB_SERVER_SOCKET'],'hardware':q.adb('shell','getprop','ro.hardware').decode().strip(),'sdk':q.adb('shell','getprop','ro.build.version.sdk').decode().strip(),'size':q.adb('shell','wm','size').decode().strip(),'density':q.adb('shell','wm','density').decode().strip(),'fontScale':q.adb('shell','settings','get','system','font_scale').decode().strip(),'night':q.adb('shell','cmd','uimode','night').decode().strip(),'network':{k:q.adb('shell','settings','get','global',k).decode().strip()for k in ['wifi_on','mobile_data','airplane_mode_on']},'root':True}
assert d['network']=={'wifi_on':'0','mobile_data':'0','airplane_mode_on':'1'}
Path('docs/evidence/ux01-audit/device05.json').write_text(json.dumps(d,indent=2),encoding='utf-8');print(d,flush=True)
