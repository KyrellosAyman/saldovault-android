from pathlib import Path
import subprocess,os,json
sdk=Path(os.environ['LOCALAPPDATA'])/'Android/Sdk';name='SaldoVault_UX01_Audit_API36';folder=Path(r'D:/_Personal_Apps/SaldoVault/avds')/(name+'.avd');descriptor=Path.home()/'.android/avd'/(name+'.ini')
assert not folder.exists()and not descriptor.exists()
os.environ['JAVA_HOME']=r'D:\_Personal_Apps\SaldoVault\toolchains\jdk-17.0.20.1+1';os.environ['PATH']=os.environ['JAVA_HOME']+r'\bin;'+os.environ['PATH']
assert (sdk/'system-images/android-36/google_apis/x86_64/package.xml').exists()
with Path('docs/evidence/ux01-audit/emulator-create02.log').open('wb')as log:subprocess.run(['cmd.exe','/d','/c',str(sdk/'cmdline-tools/latest/bin/avdmanager.bat'),'create','avd','-n',name,'-k','system-images;android-36;google_apis;x86_64','-p',str(folder)],input=b'no\n',stdout=log,stderr=subprocess.STDOUT,check=True,timeout=120)
p=folder/'config.ini';lines=p.read_text(encoding='utf-8').splitlines();changes={'hw.lcd.width':'540','hw.lcd.height':'1200','hw.lcd.density':'210','hw.ramSize':'3072','hw.cpu.ncore':'2','hw.keyboard':'yes','disk.dataPartition.size':'6G','showDeviceFrame':'no','fastboot.forceColdBoot':'yes'}
lines=[s for s in lines if s.split('=',1)[0]not in changes]+[k+'='+v for k,v in changes.items()];p.write_text('\n'.join(lines)+'\n',encoding='utf-8')
command=[str(sdk/'emulator/emulator.exe'),'-avd',name,'-port','18920','-no-window','-no-audio','-no-snapshot','-no-boot-anim','-gpu','software','-no-metrics','-memory','3072','-cores','2']
with Path('app/build/ux01-emulator.log').open('wb')as log:process=subprocess.Popen(command,stdout=log,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
Path('docs/evidence/ux01-audit/emulator02.json').write_text(json.dumps({'avd':name,'root':str(folder),'descriptor':str(descriptor),'pid':process.pid,'command':command,'serial':'127.0.0.1:18921','adbServerPort':5081,'preimage':'Fresh owned synthetic AVD; prior UX01 AVD and its failed state were not modified.'},indent=2),encoding='utf-8');print('Owned emulator launched',process.pid)
