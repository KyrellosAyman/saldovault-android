$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
$qaAdb='C:/Users/User/AppData/Local/Android/Sdk/platform-tools/adb.exe'
$qaOut='B:/docs/evidence/f17-budgets/maestro67'
$qaAvd='SaldoVault_Budgets_API36_20261029'
$env:ADB_SERVER_SOCKET='tcp:127.0.0.1:5094'
$env:ANDROID_ADB_SERVER_PORT='5094'
$env:JAVA_HOME='D:/_Personal_Apps/SaldoVault/toolchains/jdk-17.0.20.1+1'
$env:ANDROID_HOME='C:/Users/User/AppData/Local/Android/Sdk'
$env:ANDROID_SDK_ROOT=$env:ANDROID_HOME
$env:MAESTRO_CLI_NO_ANALYTICS='true'
$env:MAESTRO_CLI_ANALYSIS_NOTIFICATION_DISABLED='true'
$env:MAESTRO_OPTS='-Djava.net.preferIPv4Stack=true'
function Invoke-BudgetAdb([string[]]$Arguments) {
    $qaBoot=(& $qaAdb -P 5094 -s emulator-18840 shell getprop ro.boot.qemu.avd_name).Trim()
    if($qaBoot-ne$qaAvd){throw 'Refuse foreign emulator'}
    & $qaAdb -P 5094 -s emulator-18840 @Arguments
}
$qaMutex=[System.Threading.Mutex]::new($false,'Local\SaldoVault_Maestro_7001')
$qaHeld=$false
try {
    $qaHeld=$qaMutex.WaitOne(0)
    if(!$qaHeld){throw 'Maestro7001 lease is busy'}
    if(@([System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners()|Where-Object Port -eq 7001).Count-ne0){throw 'An existing driver owns port7001; no replacement allowed'}
    if(Test-Path -LiteralPath $qaOut){throw 'Evidence output exists'}
    New-Item -ItemType Directory -Path $qaOut|Out-Null
    Copy-Item -LiteralPath '.maestro/f17-budget-source.yaml' -Destination "$qaOut/source.yaml"
    @{at=[DateTimeOffset]::Now.ToString('o');pid=$PID;avd=$qaAvd;host='127.0.0.1';port=18841;mutex='Local\SaldoVault_Maestro_7001';driverPort=7001;existingListener=$false;defaultAdbUntouched=$true}|ConvertTo-Json|Set-Content -LiteralPath "$qaOut/lease.json" -Encoding utf8NoBOM
    Invoke-BudgetAdb @('shell','am','force-stop','com.saldovault.app')|Out-Null
    Invoke-BudgetAdb @('shell','am','start','-W','-n','com.saldovault.app/.MainActivity')|Set-Content -LiteralPath "$qaOut/activity-start.txt" -Encoding utf8NoBOM
    & 'C:/Users/User/.maestro/bin/maestro.bat' --host 127.0.0.1 --port 18841 test --format JUNIT --output "$qaOut/result.xml" --debug-output $qaOut -e 'BUDGET_ACTION=\u062a\u0627\u0631\u064a\u062e \u0627\u0644\u0645\u064a\u0632\u0627\u0646\u064a\u0629 \u0648\u0627\u0644\u0631\u0633\u0645: Budget 67b67eae' -e "ARTIFACT_DIR=$qaOut" '.maestro/f17-budget-source.yaml' *> "$qaOut/console.log"
    [xml]$qaResult=Get-Content -Raw -LiteralPath "$qaOut/result.xml"
    $qaSuite=$qaResult.testsuites.testsuite
    if($qaSuite.tests-ne'1'-or$qaSuite.failures-ne'0'-or$qaSuite.testcase.status-ne'SUCCESS'){throw 'Maestro flow did not complete successfully'}
    "Maestro67 passed in $($qaSuite.time)s on $($qaSuite.device)"
} finally {
    if($qaHeld){$qaMutex.ReleaseMutex()}
    $qaMutex.Dispose()
}
