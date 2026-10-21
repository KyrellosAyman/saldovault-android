#!/usr/bin/env python3
"""JSON-line QA host. Keep adb/emulator in one session; stream command evidence to files.

Inputs: {"action":"boot"}, {"action":"adb","args":[...],"output":"file.txt","timeout":180},
{"action":"pull","remote":"...","output":"..."}, {"action":"stop"}.
No private message bodies or account data belong in evidence. Use synthetic fixtures.
"""
import os,sys,json,pathlib,subprocess,time,threading
sdk=pathlib.Path(os.environ['ANDROID_SDK_ROOT']);adb=str(sdk/'platform-tools/adb');process=None
root=pathlib.Path(__file__).resolve().parents[1];evidence=root/'docs/evidence';evidence.mkdir(exist_ok=True)
env=os.environ.copy();env['ANDROID_AVD_HOME']=str(sdk.parent/'qa-avd');env['ANDROID_EMULATOR_HOME']=str(sdk.parent/'qa-emulator-home')
avd_name=os.environ.get('SALDOVAULT_QA_AVD','qa30')
if not avd_name.replace('_','').replace('-','').isalnum():raise SystemExit('Invalid QA AVD name')
api_level=int(os.environ.get('SALDOVAULT_QA_API','30'))
if api_level not in (30,36):raise SystemExit('Use a provisioned QA API:30 or36')
image_tag='google_apis' if api_level==36 else 'default'
image_dir=sdk/f'system-images/android-{api_level}/{image_tag}/x86_64'
qa_memory=os.environ.get('SALDOVAULT_QA_MEMORY','2048' if api_level==36 else '1536')
qa_cores=int(os.environ.get('SALDOVAULT_QA_CORES','2'))
if qa_memory not in ('1536','2048','3072') or qa_cores not in (2,4):raise SystemExit('Use bounded QA memory/cores:1536/2048/3072MiB and2/4 cores')
pathlib.Path(env['ANDROID_AVD_HOME']).mkdir(exist_ok=True);pathlib.Path(env['ANDROID_EMULATOR_HOME']).mkdir(exist_ok=True)
def emit(value):print(json.dumps(value),flush=True)
def command(args,output,timeout=120,binary=False):
 path=evidence/output;path.parent.mkdir(parents=True,exist_ok=True);started=time.monotonic()
 with path.open('wb') as stream:
  child=subprocess.Popen([adb]+args,stdin=subprocess.DEVNULL,stdout=stream,stderr=subprocess.STDOUT,env=env)
  try:code=child.wait(timeout=timeout);timed_out=False
  except subprocess.TimeoutExpired:
   child.kill();child.wait();code=-1;timed_out=True
 result={'args':args,'exit_code':code,'timed_out':timed_out,'seconds':round(time.monotonic()-started,2),'output':str(path)}
 if not binary:result['tail']=path.read_text(errors='replace')[-5000:]
 return result
for line in sys.stdin:
 try:
  req=json.loads(line);action=req['action']
  if action=='boot':
   avd=pathlib.Path(env['ANDROID_AVD_HOME']);folder=avd/(avd_name+'.avd');folder.mkdir(exist_ok=True)
   (avd/(avd_name+'.ini')).write_text(f'avd.ini.encoding=UTF-8\npath={folder}\ntarget=android-{api_level}\n')
   (folder/'config.ini').write_text(f'''AvdId={avd_name}
avd.ini.displayname=SaldoVault QA {api_level}
abi.type=x86_64
hw.cpu.arch=x86_64
hw.cpu.ncore={qa_cores}
hw.ramSize={qa_memory}
hw.lcd.width=480
hw.lcd.height=1000
hw.lcd.density=200
hw.keyboard=yes
hw.gpu.enabled=yes
hw.gpu.mode=swiftshader_indirect
hw.audioInput=no
hw.audioOutput=no
hw.camera.back=none
hw.camera.front=none
image.sysdir.1={image_dir}/
tag.id={image_tag}
tag.display={image_tag}
PlayStore.enabled=false
disk.dataPartition.size=2048M
showDeviceFrame=no
''')
   log=(evidence/'emulator-current.log').open('wb')
   process=subprocess.Popen([str(sdk/'emulator/emulator'),'-avd',avd_name,'-no-window','-no-audio','-no-boot-anim','-gpu','swiftshader_indirect','-accel','off','-no-snapshot','-cores',str(qa_cores),'-memory',qa_memory,'-feature','-Vulkan','-no-metrics'],env=env,stdin=subprocess.DEVNULL,stdout=log,stderr=subprocess.STDOUT)
   emit({'pid':process.pid,'log':str(evidence/'emulator-current.log')})
  elif action=='adb':
   def run_request(request):emit(command(request['args'],request.get('output','android-current.txt'),request.get('timeout',120),request.get('binary',False)))
   if req.get('async'):
    threading.Thread(target=run_request,args=(req,),daemon=True).start();emit({'started':req.get('output','android-current.txt')})
   else:run_request(req)
  elif action=='pull':emit(command(['pull',req['remote'],str(evidence/req['output'])],req['output']+'.pull.txt',60))
  elif action=='stop':
   emit(command(['emu','kill'],'emulator-stop-current.txt',15))
   if process:
    try:process.wait(timeout=15)
    except subprocess.TimeoutExpired:process.kill()
   break
  else:emit({'error':'Unknown action'})
 except Exception as e:emit({'error':type(e).__name__+': '+str(e)})
