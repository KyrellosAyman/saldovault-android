import subprocess,sys
for label,method,font in [('stats-restore34','statisticsSummaryAndFiltersPreserveMoney','2.0'),('stats-os35','statisticsFiltersAndBalanceHistoryUseOsInput','2.0'),('stats-restore36','statisticsSummaryAndFiltersPreserveMoney','1.0'),('stats-os37','statisticsFiltersAndBalanceHistoryUseOsInput','1.0')]:
 print('Starting',label,flush=True)
 subprocess.run([sys.executable,'app/build/ux01_native.py',label,'EntryEditorSurveyPhase#'+method,font],check=True)
