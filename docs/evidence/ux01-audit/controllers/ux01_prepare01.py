from pathlib import Path
import subprocess,json,hashlib,re
root=Path(r'D:/_Personal_Apps/SaldoVault/SaldoVault-Git');target=Path.cwd();out=target/'docs/evidence/ux01-audit';out.mkdir(parents=True,exist_ok=True)
assert subprocess.check_output(['git','rev-parse','HEAD']).decode().strip()=='a8f74bb27eacae7546c966fd2276d7a4295c0463'
tracked=['.maestro/led01-expense-repayment.yaml','.maestro/led04-large-wallet-ar.yaml','.maestro/led04-large-wallet.yaml','.maestro/ux01-report-filter-en.yaml','app/src/androidTest/java/com/saldovault/app/EntryEditorSurveyPhase.kt','app/src/androidTest/java/com/saldovault/app/NewScreensTest.kt','app/src/main/java/com/saldovault/app/ReportsPage.kt']
patch=subprocess.check_output(['git','diff','--binary','HEAD','--',*tracked],cwd=root);(out/'original-statistics-draft01.patch').write_bytes(patch)
tests=tracked[4:6];testpatch=subprocess.check_output(['git','diff','--binary','HEAD','--',*tests],cwd=root);(out/'statistics-test-draft01.patch').write_bytes(testpatch)
rows=[]
for name in tracked:
 b=(root/name).read_bytes();rows.append({'path':name,'sha256':hashlib.sha256(b).hexdigest()})
 if name.endswith('ReportsPage.kt'):(out/'original-statistics-source01.kt').write_bytes(b)
names=subprocess.check_output(['git','ls-files','--others','--exclude-standard','-z'],cwd=root).decode('utf-8').strip('\0').split('\0')
selected=[n for n in names if n=='.maestro/ux01-statistics-design.yaml'or n=='docs/UX01_STATISTICS_DESIGN.md'or re.match(r'docs/evidence/ux01-editors/(statistics-|native-statistics-|maestro-statistics-)',n)]
for name in selected:
 b=(root/name).read_bytes();p=target/name
 if p.exists():assert p.read_bytes()==b,'Different existing evidence: '+name
 else:p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(b)
 assert (root/name).read_bytes()==b;rows.append({'path':name,'sha256':hashlib.sha256(b).hexdigest()})
(out/'draft-import01.json').write_text(json.dumps({'sourceRoot':str(root),'sourceBase':subprocess.check_output(['git','rev-parse','HEAD'],cwd=root).decode().strip(),'targetBase':'a8f74bb2','sourceUntouched':True,'copiedHistoricalFiles':len(selected),'files':rows,'scope':'Existing Statistics draft and failed evidence retained. Only native-test delta is applied before current production baseline; production draft is not yet adopted.'},indent=2),encoding='utf-8')
subprocess.run(['git','apply','--3way','--index',str(out/'statistics-test-draft01.patch')],check=True)
Path('local.properties').write_text('sdk.dir=C:/Users/User/AppData/Local/Android/Sdk\n',encoding='utf-8')
assert not any(x.startswith('S:')for x in subprocess.check_output(['subst']).decode().splitlines());subprocess.run(['subst','S:',str(target)],check=True)
print('Preserved historical draft/evidence',len(selected),'files; native tests reconciled; production remains baseline')
