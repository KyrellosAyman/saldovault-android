from pathlib import Path
import subprocess,sys,json
queue=[('fixture09','NativeScreenSurveyPhase#categoryFixtureIsReady','1.0','pass'),('stats-before10','EntryEditorSurveyPhase#statisticsOverviewBaselineInFourModes','1.0','pass'),('stats-before11','EntryEditorSurveyPhase#statisticsOverviewBaselineInFourModes','2.0','pass'),('stats-red12','EntryEditorSurveyPhase#statisticsSummaryAndFiltersPreserveMoney','2.0','fail')]
p=Path('docs/evidence/ux01-audit/before-queue09.json');assert not p.exists();d={'queue':queue,'runs':[]}
for label,method,font,expected in queue:
 row={'label':label,'expectedNative':expected,'status':'running'};d['runs'].append(row);p.write_text(json.dumps(d,indent=2),encoding='utf-8');print('START',label,flush=True)
 log=Path('app/build')/(label+'.host.log')
 with log.open('wb')as f:r=subprocess.run([sys.executable,'app/build/ux01_native.py',label,method,font,expected],stdout=f,stderr=subprocess.STDOUT)
 row.update(exit=r.returncode,status='accepted expected failure'if r.returncode==0 and expected=='fail'else'passed'if r.returncode==0 else'failed');p.write_text(json.dumps(d,indent=2),encoding='utf-8');print(row['status'],label,flush=True)
 if r.returncode:print(log.read_text(encoding='utf-8')[-4000:],flush=True);sys.exit(r.returncode)
print('Current Statistics before matrix and expected failure verified',flush=True)
