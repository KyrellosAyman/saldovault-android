"""Final actual reader modes, exact key trace and original image export."""
import collections, hashlib, io, json, pathlib, re, subprocess, sys
from PIL import Image
ROOT=pathlib.Path('D:/_Personal_Apps/SaldoVault/worktrees/categories-vocabulary')
sys.path.insert(0,str(ROOT/'scripts'))
import run_talkback_qa as t
t.SERIAL='127.0.0.1:18681';t.AVD='SaldoVault_Categories_API36';t.ADB_ENV=t.adb_environment(18728)
base=ROOT/'docs/evidence/f14-categories'
batch=json.loads((base/'final-batch25.json').read_text(encoding='utf-8'))
assert len(batch)==6 and all(row['state']=='passed' for row in batch)
prior={key:t.adb('shell','settings','get','secure',key).decode('utf-8').strip() for key in ['enabled_accessibility_services','accessibility_enabled']}
assert prior=={'enabled_accessibility_services':'null','accessibility_enabled':'0'}
font=t.adb('shell','settings','get','system','font_scale').decode('utf-8').strip()
t.adb('shell','wm','size','480x1000')
component='com.google.android.marvin.talkback/com.google.android.marvin.talkback.TalkBackService'
try:
    t.adb('shell','settings','put','secure','enabled_accessibility_services',component)
    t.adb('shell','settings','put','secure','accessibility_enabled','1')
    for label,scale in [('reader-normal27','1.0'),('reader-large27','2.0')]:
        t.adb('shell','settings','put','system','font_scale',scale)
        out=base/label
        subprocess.run([sys.executable,str(ROOT/'scripts/run_talkback_qa.py'),'--serial',t.SERIAL,'--avd',t.AVD,'--adb-server-port','18728','--phase','categories','--output-dir',str(out)],cwd=ROOT,check=True)
        subprocess.run([sys.executable,str(ROOT/'scripts/summarize_android.py'),str(out/'instrumentation.txt'),'--output',str(out/'summary.json')],cwd=ROOT,check=True)
        requests=json.loads((out/'keyboard.json').read_text(encoding='utf-8'));events=requests['events'];assert events
        expected=collections.Counter(KEY_LEFTALT=len(events));keynames={21:'KEY_LEFT',22:'KEY_RIGHT',66:'KEY_ENTER'}
        for event in events:
            expected[keynames[event['key']]]+=1
            if event.get('control',False):expected['KEY_LEFTCTRL']+=1
        observed=collections.Counter(re.findall(r'\bEV_KEY\s+([A-Z0-9_]+)\s+DOWN\b',(out/'kernel-keys.log').read_text(encoding='utf-8')))
        assert observed==expected,(observed,expected)
        result=json.loads((out/'result.json').read_text(encoding='utf-8'));assert len(result)==4
        frames=[]
        for row in result:
            name=row['language']+'-'+row['theme']+'.png'
            raw=t.adb('exec-out','run-as','com.saldovault.app','cat','files/qa03-'+requests['runId']+'-'+name)
            if not raw.startswith(b'\x89PNG\r\n\x1a\n'):
                (out/(name+'-invalid.bin')).write_bytes(raw)
                raise AssertionError('Missing or invalid original native frame: '+name)
            with Image.open(io.BytesIO(raw)) as image:
                assert image.size==(480,1000);image.verify()
            (out/name).write_bytes(raw);frames.append({'path':name,'sha256':hashlib.sha256(raw).hexdigest()})
        wallet=json.loads((out/'wallet.json').read_text(encoding='utf-8'));assert wallet['exactWalletRestored'] and wallet['before']==wallet['after']
        receipt={'requests':len(events),'expectedKeyDowns':dict(expected),'observedKeyDowns':dict(observed),'fourModes':True,'nativeIconAndEmojiChosen':all(r['nativeIconChosen'] and r['emojiChosen'] for r in result),'exactWalletRestored':True,'frames':frames,'font':scale,'audioEvaluated':False}
        (out/'acceptance.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf-8')
        print(label+' verified with '+str(len(events))+' exact hardware shortcuts',flush=True)
finally:
    t.adb('shell','settings','delete','secure','enabled_accessibility_services')
    t.adb('shell','settings','put','secure','accessibility_enabled','0')
    t.adb('shell','settings','put','system','font_scale',font)
    after={key:t.adb('shell','settings','get','secure',key).decode('utf-8').strip() for key in prior}
    assert after==prior
    (base/'reader-settings-final27.json').write_text(json.dumps({'before':prior,'after':after,'fontRestored':font},indent=2)+'\n',encoding='utf-8')
