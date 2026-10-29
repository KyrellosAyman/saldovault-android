from pathlib import Path
import os,sys,json,hashlib,datetime
if sys.flags.optimize:raise SystemExit('Assertions required')
os.environ['ADB_SERVER_SOCKET']='tcp:127.0.0.1:5081'
sys.path.insert(0,str(Path('scripts').resolve()));import run_talkback_qa as q
q.SERIAL='emulator-18920';q.AVD='SaldoVault_UX01_Audit_API36'
label=sys.argv[1];assert label.isalnum()
folder=Path('docs/evidence/ux01-audit')/label;folder.mkdir(exist_ok=False)
commands={'crash':['logcat','-d','-b','crash','-v','epoch'],'events':['logcat','-d','-b','events','-v','epoch'],'lastanr':['shell','dumpsys','activity','lastanr'],'exit-info':['shell','dumpsys','activity','exit-info',q.PACKAGE],'dropbox':['shell','dumpsys','dropbox'],'uptime':['shell','cat','/proc/uptime'],'boot':['shell','getprop','ro.boot.qemu.avd_name']}
for tag in ['system_app_anr','system_server_watchdog','data_app_anr','data_app_crash']:
 commands[tag]=['shell','dumpsys','dropbox','--print',tag]
r={'utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'serial':q.SERIAL,'avd':q.AVD,'buffersCleared':False,'files':{}}
for key,command in commands.items():
 b=q.adb(*command);(folder/(key+'.txt')).write_bytes(b);r['files'][key]={'sha256':hashlib.sha256(b).hexdigest(),'bytes':len(b)}
r['deviceSettings']={key:q.adb('shell','settings','get','system',key).decode().strip()for key in ['font_scale','user_rotation','accelerometer_rotation']}
(folder/'result.json').write_text(json.dumps(r,indent=2),encoding='utf-8')
print(label,{key:value['bytes']for key,value in r['files'].items()})
