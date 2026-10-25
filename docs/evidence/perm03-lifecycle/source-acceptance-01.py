import hashlib,json,pathlib,re,sys,xml.etree.ElementTree as ET
if sys.flags.optimize: raise RuntimeError('Assertions must be active')
r=pathlib.Path('D:/_Personal_Apps/SaldoVault/SaldoVault-Git');e=r/'docs/evidence/perm03-lifecycle'
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
pins=json.loads((e/'pins-green-04.json').read_text());six=json.loads((e/'test-pins-06.json').read_text());five=json.loads((e/'test-pins-05.json').read_text())
for name,item in pins['artifacts'].items(): assert sha(pathlib.Path(item['path']))==item['sha256'],name
for name,h in pins['sourceHashes'].items():
 if not name.endswith('PermissionFlowPhase.kt'): assert sha(r/name)==h,name
assert sha(r/five['onlyChangedPinnedSource']['path'])==five['onlyChangedPinnedSource']['sha256']
assert sha(r/'app/src/androidTest/java/com/saldovault/app/SmsDeviceFlowTest.kt')==six['smsHarnessSha256']
assert sha(pathlib.Path(six['testApk']['path']))==six['testApk']['sha256']
assert all(pins['artifacts'][n]['bytes']<150000000 for n in pins['artifacts'] if 'release' in n)
native={}
for path in sorted(e.glob('native-*.json')):
 j=json.loads(path.read_text())
 if 'completed_cases' not in j: continue
 raw=(e/(path.stem+'.log')).read_text(encoding='utf-8-sig')
 assert j['runner_completed'] and j['expected']==j['completed_cases'] and j['skipped']==0
 assert len(j['cases'])==j['completed_cases']
 if j['all_passed']: assert re.search(r'OK \('+str(j['expected'])+r' tests?\)',raw)
 else: assert 'FAILURES!!!' in raw and j['failed']==1
 native[path.stem]={'passed':j['passed'],'failed':j['failed'],'skipped':j['skipped'],'cases':[x['test'] for x in j['cases']],'seconds':float(re.search(r'^Time: ([\d.]+)',raw,re.M)[1])}
assert {n for n,j in native.items() if j['failed']}=={'native-current-denial-01','native-sms-duplicate-01'}
assert sum(x['passed'] for x in native.values())==42 and sum(x['failed'] for x in native.values())==2
matrix=[]
for permission,prefix in [('microphone','mic'),('sms','sms'),('notifications','notifications')]:
 for mode in ['foreground','background','locked']:
  label=f'{prefix}-{mode}-'+('02' if prefix=='mic' and mode=='locked' else '01')
  if prefix=='mic' and mode!='locked':
   final='native-resumed-'+label; safe='mic-foreground-resumed-verified-01.json' if mode=='foreground' else final+'-safe.json'
   before=f'{prefix}-{mode}-before-services-01.log';ps=f'{prefix}-{mode}-after-processes-01.log';svc=f'{prefix}-{mode}-after-services-01.log'
  else:
   final='native-final-'+label;safe=final+'-safe.json';before=label+'-before-services.log';ps=label+'-after-processes.log';svc=label+'-after-services.log'
  assert native['native-prepare-'+label]['passed']==1 and native['native-interrupted-'+label]['passed']==1 and native[final]['passed']==1
  j=json.loads((e/safe).read_text());assert j['verified'] and j['entriesUnchanged']==2 and j['newSessions']==1 and j['status']=='partial' and j['priorVoicesAndAudioPreserved'] and j['encryptedChunks']>0 and j['decryptedPcmBytes']>0
  before=(e/before).read_text();after=(e/svc).read_text();process=(e/ps).read_text()
  assert 'DiaryService' in before and 'isForeground=true' in before and 'DiaryService' not in after
  assert re.search(r'USER\s+PID',process) and len(process.splitlines())>10 and not re.search(r'\scom\.saldovault\.app\s*$',process,re.M)
  if mode=='locked':
   policy=(e/(label+'-before-policy.log' if prefix!='mic' else 'mic-locked-02-before-policy.log')).read_text()
   trust=(e/(label+'-before-trust.log' if prefix!='mic' else 'mic-locked-02-before-trust.log')).read_text()
   assert 'showing=true' in policy and 'secure=true' in policy and 'deviceLocked=1' in trust
  matrix.append({'permission':permission,'mode':mode,'label':label,'outcome':'Actual process/service stopped; real UI interrupted/resume; native saved-audio/ledger preservation','encryptedChunks':j['encryptedChunks'],'decryptedPcmBytes':j['decryptedPcmBytes'],'readback':safe})
maestro={}
for path in sorted(e.glob('maestro-*/result.xml')):
 s=ET.parse(path).getroot().find('testsuite');case=s.find('testcase');status=case.get('status')
 assert s.get('tests')=='1' and status in ['SUCCESS','ERROR']
 assert (s.get('failures')=='0')==(status=='SUCCESS')
 if status=='ERROR':assert case.find('failure') is not None
 maestro[path.parent.name]={'status':status,'seconds':float(s.get('time')),'device':s.get('device')}
assert {n for n,j in maestro.items() if j['status']=='ERROR'}=={'maestro-ask-every-time-red-01','maestro-resume-mic-locked-hostrecovery-05'}
assert len(maestro)==47 and sum(j['status']=='SUCCESS' for j in maestro.values())==45
for name in ['maestro-current-guidance-en-01','maestro-current-notifications-ar-01','maestro-sms-regrant-01','maestro-notification-regrant-01','maestro-expired-retry-04']:assert maestro[name]['status']=='SUCCESS'
for name in ['native-sms-duplicate-02','native-sms-regrant-duplicate-01','native-sms-revoked-import-01','native-current-denial-02','native-current-first-run-01','native-current-origin-tabs-02','native-current-saved-processing-01']:assert native[name]['passed']>0 and native[name]['failed']==0
expiry=json.loads((e/'one-time-expiry-04.json').read_text());assert expiry['actualExpired'] and expiry['processAbsent'] and not expiry['timersChanged']
assert len(re.findall(r'^Row:',(e/'sms-provider-after-regrant-01.log').read_text(),re.M))==3
assert not re.search(r'FATAL EXCEPTION|Fatal signal',(e/'allow-crash-buffer-01.log').read_text())
reviewed=['maestro-resume-mic-locked-hostrecovery-06/saved-processing-complete.png','maestro-interrupted-notifications-locked-01/interrupted-audio-retained.png','maestro-resume-sms-locked-01/saved-processing-complete.png','maestro-current-denial-en-01/first-refusal-guidance.png','maestro-current-notifications-ar-01/arabic-refusal-guidance.png','maestro-current-guidance-en-01/english-refusal-guidance.png','maestro-sms-regrant-01/native-sms-regrant.png']
for name in reviewed:assert (e/name).read_bytes().startswith(b'\x89PNG\r\n\x1a\n')
record={'ticket':'PERM-03','criteriaAcceptedWithinScope':True,'base':pins['base'],'scope':'Development25/schema1/API36x86_64/debug/4KB; dedicated retained synthetic permission AVDs; hostGPU graphics. Virtual microphone silence, not speech accuracy.','productionBuildPins':'pins-green-04.json','testHarnessPins':['pins-green-04.json','test-pins-05.json','test-pins-06.json'],'currentSourceHashes':{str(p.relative_to(r)).replace('\\','/'):sha(p) for p in [r/'app/src/main/java/com/saldovault/app/MainActivity.kt',r/'app/src/androidTest/java/com/saldovault/app/LiveCapturePhase.kt',r/'app/src/androidTest/java/com/saldovault/app/PermissionFlowPhase.kt',r/'app/src/androidTest/java/com/saldovault/app/SmsDeviceFlowTest.kt']},'native':native,'nativeTotals':{'passingCases':42,'retainedFailedCases':2,'skips':0},'revocationMatrix':matrix,'maestro':maestro,'maestroTotals':{'passingPhases':45,'retainedErrors':2,'currentProductionPassingPhases':44,'historicalBaselineOnly':'maestro-settings-preflight-01:5s, excluded from current-production pass count'},'temporaryAccess':{'naturalExpirySeconds':expiry['seconds'],'beforePid':expiry['beforePid'],'retrySeconds':22,'timersChanged':False},'sms':{'providerOriginalsRetained':3,'verifiedExpenseCount':1,'expenseMinor':25000,'bankBalanceMinor':75000,'readOnlyProviderImport':True,'scope':'Receiver first delivery, intentional instrumentation interruption/provider recovery, denied import and actual native UI regrant; not uninterrupted duplicate-broadcast acceptance','clockLimit':'Emulator date_sent is about1h after provider date; phone date/timezone acceptance remains open'},'screenshotsReviewed':reviewed,'screenshotLimit':'One English initial original is expected privacy-black; later dedicated English22s capture is readable. Arabic38s is readable. Privacy restored by real GUI. This is not the full font/theme/accessibility matrix.','retainedHostFailures':'controller-refusals-05.json; original SDK-controller emulator fatal, same-AVD recovery and clean locked retry remain separately scoped; root cause unknown. Empty origin-tabs01 was a host adb connection refusal, not a passed native case.','review':'Independent read-only review found no scoped P1/P2; both corrected test-only waits/source pins reviewed; this publisher revalidates actual consolidated receipts.','releaseAuthorized':False,'remainingGates':['Current owner-signed/minified runtime/update/independent encrypted recovery','ARM/low-end/16KB kernel','Physical SMS installer access','Natural held-out mixed speech and long-session hardware performance','Full UX/localization/accessibility matrix','WorkManager scheduling/lifecycle','Owner Cloud OAuth/liveDrive last']}
output=e/'acceptance-01.json';assert not output.exists();output.write_text(json.dumps(record,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps({'native':record['nativeTotals'],'maestro':record['maestroTotals'],'matrix':len(matrix),'releaseAuthorized':False}))
