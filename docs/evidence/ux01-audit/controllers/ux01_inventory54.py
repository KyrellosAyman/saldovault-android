from pathlib import Path
import re,json,hashlib,subprocess
root=Path('app/src/main/java/com/saldovault/app');out=Path('docs/evidence/ux01-audit')
data=json.loads(re.search(r'<script type="application/json" id="feature-data">(.*?)</script>',Path('features_progress.html').read_text(encoding='utf8'),re.S)[1]);features={f['id']:f for f in data['features']}
routes={'home':['F06'],'stats':['F20','F18'],'accounts':['F05','F07','F19'],'more':['F01'],'rates':['F15'],'settings':['F01','F02','F03','F04','F11','F12','F24','F25','F27'],'categories':['F14'],'audit':['F06'],'review':['F13','F08'],'bills':['F16'],'budgets':['F17'],'goals':['F18','F19'],'rules':['F09'],'backup':['F21','F22','F23','F25'],'voice':['F10','F11','F12']}
editors={'account':['F05'],'accountDetail':['F05','F07','F19'],'entry':['F06'],'detail':['F06','F08'],'correct':['F06'],'split':['F06'],'reconcile':['F06'],'transfer':['F06','F07'],'capture':['F13'],'category':['F14'],'recurring':['F16'],'settle':['F16'],'budgets':['F17'],'goals':['F18']}
fileOwners={'AccessSetup.kt':['F04'],'AccountDetails.kt':['F05','F07'],'BudgetDetails.kt':['F17'],'CategoryStudio.kt':['F14'],'DiaryTranscriptEditor.kt':['F10','F12','F13'],'EntryDetails.kt':['F06','F08','F19'],'ImportPage.kt':['F20'],'IntegrationPages.kt':['F21','F22','F23','F25'],'LicensesDialog.kt':['F25','F27'],'MainActivity.kt':['F01','F04','F21','F22','F24'],'SplitEditor.kt':['F06'],'TimeZoneChoice.kt':['F02','F25'],'Ui.kt':['F01','F02','F03'],'VoiceSessions.kt':['F10','F12'],'ReportPrinter.kt':['F20']}
editorOwners={'AccountEditor':['F05'],'EntryEditor':['F06'],'TransferEditor':['F06','F07'],'CaptureEditor':['F13'],'BillsPage':['F16'],'RecurringEditor':['F16'],'SettleEditor':['F16'],'PlanEditor':['F17','F18'],'ReconcileEditor':['F06'],'AuditPage':['F06']}
routes['backup'].append('F20');fileOwners['MainActivity.kt'].append('F20')
fileOwners.update({'VaultJobs.kt':['F16','F17','F25'],'DiaryService.kt':['F10','F12','F25']})
states={
'F01':'Startup loading and empty accounts; all15 routes,return,recreation and retained editor state; global feedback.',
'F02':'English/Arabic,mixed amounts/dates,timezone choice and localized Android/provider surfaces.',
'F03':'Normal/140/200%,compact/landscape,light/dark/system,contrast,48dp,real reader and keyboard/IME.',
'F04':'First launch,skip,individual/all/none access,denial,retry,busy/cancel and returning Android permission dialogs.',
'F05':'Empty/native/partial-valued accounts; detail,rename,instrument and missing-rate states.',
'F06':'Empty/search/calendar/pagination; draft validation,split,transfer,correction,reversal,reconciliation and cancel/undo.',
'F07':'Unknown/empty/overdue/partial statements; payment allocation review,errors,cancel and exact saved readback.',
'F08':'Empty/ambiguous/duplicate evidence; link reasons,unlink/cancel and preserved originals.',
'F09':'No permission,empty/unsupported SMS/rules,scan retry and restricted installer/provider-preservation gates.',
'F10':'Idle/recording/interrupted/paused,playback,edit transcript,confirmed audio deletion and storage/process recovery.',
'F11':'Bundled model loading/ready/error,offline backend fallback and unsupported resource targets.',
'F12':'Language/backend choice,uncertain/mixed transcript,short/long speech,correction and acoustic/accuracy gates.',
'F13':'Empty/uncertain Review,manual capture,field correction,duplicate handling,learning and undo.',
'F14':'Search/no result,category validation,hierarchy/aliases,icon/emoji,photo error/preview/picker/cancel/save.',
'F15':'Unavailable/stale/partial/complete FX,refresh busy/error,offline worker and historical rate gaps.',
'F16':'Empty/invalid recurrence,due/overdue/partial/confirmed payment,matching,funding warnings,retry and correction.',
'F17':'Empty/invalid budget,month selector,rollover/history/drill-down and original intermittent-loading condition.',
'F18':'Empty/invalid/overallocated goal,account selection; balance history gaps/native currency and missing rates.',
'F19':'Manual valuations,liabilities,reimbursements and reusable plans need their owning implementation/design audit.',
'F20':'Spending scopes/empty/invalid dates,CSV preview/atomic errors and actual English/Arabic native PDF output.',
'F21':'No copy,wrong secret/corruption,file-picker cancel,confirmed replacement,large/independent-device recovery.',
'F22':'No connection,Google cancel/account switch/expired scope,offline errors,copy verification/retention/live restore.',
'F23':'Busy/interrupted checkpoint,resume/retry/cancel/restart,ownership and safe abandoned-stage cleanup.',
'F24':'Locked/unlock cancel/fallback,secure window,background return,key loss and causal privacy/storage failures.',
'F25':'Notification refusal/stale action,worker generations/cancel/failure,schedules,costs and licenses.',
'F26':'Current compatibility matrix,resource pressure,ARM/16KB/minified runtime and retained crash/ANR causes.',
'F27':'Development/TEST/final guidance,licenses,owner signing,update/recovery and private distribution.'}
assert set(states)==set(features)
ui=(root/'Ui.kt').read_text(encoding='utf8')
def cases(block):return {x for m in re.finditer(r'(?m)^\s*((?:"\w+"\s*,?\s*)+)->',block)for x in re.findall(r'"(\w+)"',m[1])}
assert cases(ui.split('when(route) {',1)[1].split('if(route in',1)[0])==set(routes)
assert cases(ui.split('when(editor) {',1)[1].split('\n            }',1)[0])==set(editors)
dialogs=[];platform=[];hashes={}
for path in sorted(root.rglob('*.kt')):
 text=path.read_text(encoding='utf8');hashes[path.as_posix()]=hashlib.sha256(path.read_bytes()).hexdigest();function='class scope'
 for lineNumber,line in enumerate(text.splitlines(),1):
  f=re.match(r'^(?:@\w+(?:\([^\n]*\))?\s+)*(?:(?:internal|private|public|override|suspend)\s+)*fun\s+(\w+)\s*\(',line)
  if f:function=f[1]
  if line.lstrip().startswith(('import ','//')):continue
  for call in re.finditer(r'\b(Editor|VaultDialog|AlertDialog|BasicAlertDialog|Dialog|ModalBottomSheet|Popup|DropdownMenu|DatePickerDialog|TimePickerDialog)\s*\(',line):
   if re.search(r'\bfun\s+$',line[:call.start()]):continue
   owners=editorOwners[function]if path.name=='Editors.kt'else fileOwners.get(path.name)
   assert owners,(path,function,lineNumber)
   dialogs.append({'source':path.as_posix(),'line':lineNumber,'surface':function,'primitive':call[1],'features':owners,'designOwners':[features[f]['designTicket']for f in owners]})
  for call in re.finditer(r'\b(registerForActivityResult|rememberLauncherForActivityResult|BiometricPrompt|createConfirmDeviceCredentialIntent|startActivity)\s*\(|\b(manager\.print|NotificationCompat\.Builder)\s*\(',line):
   owners=fileOwners.get(path.name);assert owners,path
   platform.append({'source':path.as_posix(),'line':lineNumber,'api':call[1]or call[2],'features':owners,'designOwners':[features[f]['designTicket']for f in owners]})
owners=[]
for feature in data['features']:
 ticket=next(t for t in feature['tickets']if t['id']==feature['designTicket'])
 owners.append({'feature':feature['id'],'name':feature['name'],'designOwner':ticket['id'],'designStatus':ticket['status'],'statesToReview':states[feature['id']],'missingEvidence':('Owning design ticket remains unverified; required states and shared acceptance need its current native evidence.'if ticket['status']!='verified'else'No new owning-ticket failure asserted. Prior scoped acceptance remains scoped; this inventory is not a rerun of all states.'),'evidence':ticket.get('evidence',[])})
assert len(dialogs)==31 and len(routes)==15 and len(editors)==14 and platform
result={'scope':'UX-01.2 static native route/dialog ownership and state inventory; not runtime acceptance','base':subprocess.check_output(['git','rev-parse','HEAD']).decode().strip(),'sourceSha256':hashes,'routes':[{'route':r,'features':fs,'designOwners':[features[f]['designTicket']for f in fs]}for r,fs in routes.items()],'editorRoutes':[{'route':r,'features':fs,'designOwners':[features[f]['designTicket']for f in fs]}for r,fs in editors.items()],'dialogCallSites':dialogs,'platformSurfaces':platform,'featureStates':owners,'crossCuttingOwners':['UX-F26','UX-F27'],'limits':['Static call-site closure does not cover SDK internals or every runtime state','Conditional states such as account allocation,backup confirmation,photo picker and permissions remain listed under their owners','No new feature-design ticket is accepted by this inventory']}
(out/'inventory54.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf8')
rows=['# UX-01 native surface inventory','', 'This inventory, dated 29 October 2026, binds the current working source on main base `a8f74bb2`. It covers 15 routes, 14 editor routes, 31 native dialog/sheet call sites and 14 Android/provider/notification entry points. Ownership and missing state evidence are separate from acceptance. [Exact source catalog](evidence/ux01-audit/inventory54.json).','', '| Route | Design owners |','| --- | --- |']
rows += ['| '+r+' | '+', '.join(features[f]['designTicket']for f in fs)+' |'for r,fs in routes.items()]
rows += ['', 'Each dialog call site is listed with its source, line, primitive and design owners in the catalog. Shared Choice, Editor and VaultDialog implementations belong to UX-01 with F02/F03 acceptance; their callers retain their owning feature. Account details include allocation/statement/instrument branches; backup confirmations include restart, local restore and Drive replacement. The Backup route and shared file pickers also serve CSV import/export under UX-F20. Category icons/timezone choices and provider/photo/print/credential surfaces remain explicit. Financial notifications and voice Stop/Pause/Resume notification actions belong to their finance/voice features and UX-F25; denial, stale action, background/process return and privacy evidence remain required.','', '| Feature / owner | Recorded design status | States and missing evidence |','| --- | --- | --- |']
rows += ['| '+o['feature']+' / '+o['designOwner']+' | '+o['designStatus']+' | '+o['statesToReview']+' '+o['missingEvidence']+' |'for o in owners]
rows += ['', 'UX-01.4 cannot close until every owning design ticket and the shared language/accessibility matrices have qualifying evidence. The inventory does not promote historical component checks into a new whole-app pass. Live Google,restricted installation,physical/acoustic,owner-signing and representative runtime gates keep their existing requirements.']
Path('docs/UX01_NATIVE_INVENTORY.md').write_text('\n'.join(rows)+'\n',encoding='utf8')
print({'routes':len(routes),'editorRoutes':len(editors),'dialogSites':len(dialogs),'platformSurfaces':len(platform),'featureOwners':len(owners)})
