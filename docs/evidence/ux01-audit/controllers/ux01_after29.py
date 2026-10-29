import subprocess,sys
for label,method,font in [('stats-restore29','statisticsSummaryAndFiltersPreserveMoney','2.0'),('stats-os30','statisticsFiltersAndBalanceHistoryUseOsInput','1.0'),('stats-restore31','statisticsSummaryAndFiltersPreserveMoney','1.0')]:
 print('Starting',label,flush=True)
 subprocess.run([sys.executable,'app/build/ux01_native.py',label,'EntryEditorSurveyPhase#'+method,font],check=True)
