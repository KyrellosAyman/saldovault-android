"""Temporary controller for the one owned synthetic F14 emulator."""
import argparse, hashlib, io, json, os, pathlib, subprocess, sys, tarfile, time
ROOT=pathlib.Path('D:/_Personal_Apps/SaldoVault/worktrees/categories-vocabulary').resolve()
if pathlib.Path('D:/_Personal_Apps/SaldoVault/artifacts/f14-categories/stop-next-native').exists():
    print('Superseded before any device operation; previous native run cleanup was allowed to finish',flush=True)
    sys.exit(2)
sys.path.insert(0,str(ROOT/'scripts'))
import run_talkback_qa as transport
transport.SERIAL='127.0.0.1:18681';transport.AVD='SaldoVault_Categories_API36'
transport.ADB_ENV=transport.adb_environment(18728)
p=argparse.ArgumentParser();p.add_argument('label');p.add_argument('classes');p.add_argument('--font',default='1.0');p.add_argument('--size',default='480x1000');a=p.parse_args()
assert __import__('re').fullmatch('[a-z0-9-]{1,24}',a.label)
assert a.font in ('1.0','1.4','2.0') and a.size in ('480x1000','1000x480','400x900')
out=ROOT/'docs/evidence/f14-categories';log=out/(a.label+'.txt');assert not log.exists()
transport.adb('shell','wm','size',a.size);transport.adb('shell','settings','put','system','font_scale',a.font)
pins={'label':a.label,'classes':a.classes,'font':a.font,'size':a.size,'head':subprocess.check_output(['git','rev-parse','HEAD'],cwd=ROOT,text=True).strip(),'apks':{},'sources':{}}
for rel in ['app/build/outputs/apk/debug/app-x86_64-debug.apk','app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk']:
    f=ROOT/rel;assert f.is_file(),f;pins['apks'][rel]=hashlib.sha256(f.read_bytes()).hexdigest()
for f in list((ROOT/'app/src').rglob('*.kt'))+list((ROOT/'core/src').rglob('*.kt')):
    pins['sources'][f.relative_to(ROOT).as_posix()]=hashlib.sha256(f.read_bytes()).hexdigest()
(out/(a.label+'-pins.json')).write_text(json.dumps(pins,indent=2)+'\n',encoding='utf-8')
args=[str(transport.ADB),'-s',transport.SERIAL,'shell','am','instrument','-w','-r','-e','class',a.classes,'-e','evaluationLabel',a.label,'-e','f14OwnedAvd',transport.AVD,'com.saldovault.app.test/com.saldovault.app.VaultTestRunner']
before_exports={}
if '.LedgerActionLayoutTest#' in a.classes:
    for remote in ['files/qa-cat01a','files/qa-cat01b']:
        before_exports[remote]=transport.adb('shell','run-as','com.saldovault.app','ls','-1',remote).decode('utf-8').splitlines()
    (out/(a.label+'-exports-before.json')).write_text(json.dumps(before_exports,indent=2)+'\n',encoding='utf-8')
transport.guard_boot_identity();start=time.monotonic()
with log.open('wb') as stream:
    child=subprocess.Popen(args,stdout=stream,stderr=subprocess.STDOUT,env=transport.ADB_ENV)
    code=child.wait()
print(json.dumps({'runnerExit':code,'seconds':round(time.monotonic()-start,3),'log':str(log)}),flush=True)
subprocess.run([sys.executable,str(ROOT/'scripts/summarize_android.py'),str(log),'--output',str(out/(a.label+'.json'))],cwd=ROOT,check=True)
for remote,suffix in [('files/qa-f14/'+a.label,'native'),('files/qa-ux01-editors/'+a.label,'survey')]:
    found=transport.adb('shell','run-as','com.saldovault.app','ls','-d',remote,missing_ok=True)
    if not found.strip():continue
    raw=transport.adb('exec-out','run-as','com.saldovault.app','tar','-cf','-','-C',remote,'.')
    folder=(out/(a.label+'-'+suffix)).resolve();folder.mkdir(exist_ok=False)
    with tarfile.open(fileobj=io.BytesIO(raw)) as archive:
        for member in archive.getmembers():
            target=(folder/member.name).resolve();assert target.is_relative_to(folder)
            assert member.isdir() or member.isfile()
            if member.isdir():target.mkdir(parents=True,exist_ok=True)
            else:
                target.parent.mkdir(parents=True,exist_ok=True)
                target.write_bytes(archive.extractfile(member).read())
    from PIL import Image
    for frame in folder.rglob('*.png'):
        with Image.open(frame) as image:image.verify()
metrics=out/(a.label+'-metrics');metrics.mkdir(exist_ok=True)
for name in transport.adb('shell','run-as','com.saldovault.app','ls','-1','files').decode('utf-8').splitlines():
    if name.startswith('qa-ux01-') and a.label in name and name.endswith('.txt'):
        assert pathlib.Path(name).name==name
        (metrics/name).write_bytes(transport.adb('exec-out','run-as','com.saldovault.app','cat','files/'+name))
for remote,old in before_exports.items():
    folder=out/(a.label+'-'+remote.rsplit('/',1)[1]);folder.mkdir(exist_ok=True)
    for name in transport.adb('shell','run-as','com.saldovault.app','ls','-1',remote).decode('utf-8').splitlines():
        if name in old:continue
        assert pathlib.Path(name).name==name
        target=folder/name;target.write_bytes(transport.adb('exec-out','run-as','com.saldovault.app','cat',remote+'/'+name))
        if target.suffix=='.png':
            with Image.open(target) as image:image.verify()
print('Native originals exported and PNGs verified',flush=True)
result=json.loads((out/(a.label+'.json')).read_text(encoding='utf-8'))
sys.exit(0 if result['all_passed'] else 1)
