from pathlib import Path
import json,re,hashlib,sys
if sys.flags.optimize:raise SystemExit('Assertions required')
root=Path('docs/evidence/ux01-audit')
read=lambda p:json.loads(p.read_text(encoding='utf-8'))
fingerprint=read(root/'fixture09/fixture.json')['fingerprint']
cases=['stats-restore34','stats-os35','stats-restore36','stats-os37','stats-os42']
for label in cases:
 d=read(root/label/'result.json');assert d['nativePassed']and d['walletGuard']['before']==d['walletGuard']['after']==fingerprint
 assert d['beforeSettings']==d['afterSettings']
guard=read(root/'reader51/guard.json');assert guard['walletUnchanged']and guard['before']==guard['after']==fingerprint
settings=read(root/'reader51-settings.json');assert settings['passed']and settings['beforeSecure']==settings['afterSecure']and settings['beforeFont']==settings['afterFont']=='1.0'
sys.path.insert(0,'scripts');import run_talkback_qa as q
reader=read(root/'reader51/result.json');q.verify_statistics_reader(reader)
assert 'OK (1 test)'in(root/'reader51/instrumentation.txt').read_text(encoding='utf-8')
before=root/'runtime24';after=root/'runtime52'
assert not(after/'crash.txt').read_bytes()
assert '<no ANR has occurred since boot>'in(after/'lastanr.txt').read_text(encoding='utf-8')
assert not re.search(r'\bam_anr\b',(after/'events.txt').read_text(encoding='utf-8'))
buckets={}
for tag in ['system_app_anr','system_server_watchdog','data_app_anr','data_app_crash']:
 a=(before/(tag+'.txt')).read_bytes().split(b'Searching for:',1)[1]
 b=(after/(tag+'.txt')).read_bytes().split(b'Searching for:',1)[1]
 assert a==b,tag
 buckets[tag]={'payloadUnchanged':True,'sha256':hashlib.sha256(b).hexdigest()}
reasons=re.findall(r'(?<!sub)reason=(\d+) \(', (after/'exit-info.txt').read_text(encoding='utf-8'));assert reasons and set(reasons)=={'10'}
pins=read(root/'reader50/result.json');old=read(root/'statistics13/result.json')
assert {n:h for n,h in pins['sources'].items()if '/androidTest/'not in n}=={n:h for n,h in old['sources'].items()if '/androidTest/'not in n}
assert {n:h for n,h in pins['apks'].items()if 'androidTest'not in n}=={n:h for n,h in old['apks'].items()if 'androidTest'not in n}
assert all(hashlib.sha256(Path(n).read_bytes()).hexdigest()==h for n,h in pins['sources'].items())
r={'scope':'UX-01.1 / UX-E27 bounded Statistics hierarchy acceptance; API36 x86_64 debug, software-rendered540x1200/210dpi, offline synthetic wallet','base':pins['baseCommit'],'productionBuild':'statistics13','currentNativeBuild':'reader50','apks':pins['apks'],'freshJvm':old['jvm'],'lint':pins['lint'],'nativeCases':cases,'actualReader':'reader51','readerModes':len(reader),'hardwareShortcuts':len(read(root/'reader51/keyboard.json')['events']),'exactWalletFingerprint':fingerprint,'postflight':'runtime52','buffersCleared':False,'failureBucketPayloads':buckets,'exitReasons':reasons,'retainedFailures':['stats-red12','stats-os25','stats-restore29','reader38','reader43','reader47 incomplete focused-child trace','historical306/422/429'],'limits':['Native page selection prepares TalkBack; summary traversal and filter roundtrip use actual hardware shortcuts','Tag restoration is not exercised on the no-tag fixture','Maestro is not rerun; the current actual-input path uses OS taps/swipes','No physical,acoustic,ARM,minified-runtime,release or whole UX-01 acceptance','Historical watchdog and teardown causes remain unresolved; no production crash fix is claimed']}
r['readerControllerSha256']=settings['controllerSha256'];assert hashlib.sha256((root/'reader51-controller.py').read_bytes()).hexdigest()==r['readerControllerSha256']
r['analysisControllerSha256']=hashlib.sha256(Path('scripts/run_talkback_qa.py').read_bytes()).hexdigest()
(root/'statistics-acceptance53.json').write_text(json.dumps(r,indent=2),encoding='utf-8')
print({k:r[k]for k in ['scope','readerModes','hardwareShortcuts','exactWalletFingerprint']})
