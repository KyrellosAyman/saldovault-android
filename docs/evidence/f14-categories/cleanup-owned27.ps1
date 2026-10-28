$ErrorActionPreference='Stop'
$ownedRoot='D:\_Personal_Apps\SaldoVault\worktrees\categories-vocabulary'
$evidenceRoot=Join-Path $ownedRoot 'docs\evidence\f14-categories'
$privateRoot='D:\_Personal_Apps\SaldoVault\artifacts\f14-categories'
$ownedAvd='C:\Users\User\.android\avd\SaldoVault_Categories_API36.avd'
$ownedIni='C:\Users\User\.android\avd\SaldoVault_Categories_API36.ini'
function AssertPlainPath([string]$Target,[string]$Boundary) {
  $resolved=[IO.Path]::GetFullPath($Target)
  $bound=[IO.Path]::GetFullPath($Boundary).TrimEnd('\')+'\'
  if (-not $resolved.StartsWith($bound,[StringComparison]::OrdinalIgnoreCase)) {throw "Outside owned boundary: $resolved"}
  $cursor=Get-Item -LiteralPath $Target -Force
  while ($null -ne $cursor) {
    if ($cursor.Attributes -band [IO.FileAttributes]::ReparsePoint) {throw "Reparse point: $($cursor.FullName)"}
    $cursor=if ($cursor.PSIsContainer) {$cursor.Parent} else {$cursor.Directory}
  }
  $links=if ((Get-Item -LiteralPath $Target -Force).PSIsContainer) {@(Get-ChildItem -LiteralPath $Target -Recurse -Force -Attributes ReparsePoint)} else {@()}
  if ($links.Count) {throw "Reparse descendants under $Target"}
}
function FreeBytes { @{'C'=[IO.DriveInfo]::new('C').AvailableFreeSpace;'D'=[IO.DriveInfo]::new('D').AvailableFreeSpace} }
AssertPlainPath $privateRoot 'D:\_Personal_Apps\SaldoVault\artifacts'
AssertPlainPath $ownedAvd 'C:\Users\User\.android\avd'
AssertPlainPath $ownedIni 'C:\Users\User\.android\avd'
if (-not ((Get-Content -LiteralPath $ownedIni) -contains "path=$ownedAvd")) {throw 'AVD path mismatch'}
$ownedProcess=Get-CimInstance Win32_Process -Filter 'ProcessId=41656'
if ($ownedProcess.CommandLine -notmatch '-avd SaldoVault_Categories_API36\b' -or $ownedProcess.CommandLine -notmatch '18680') {throw 'Owned emulator process mismatch'}
$children=@(Get-CimInstance Win32_Process -Filter 'ParentProcessId=41656' | Select-Object ProcessId,Name)
$preview=Get-CimInstance Win32_Process -Filter 'ProcessId=62544'
if ($preview.CommandLine -notmatch 'http.server 18714' -or $preview.CommandLine -notlike "*$ownedRoot*") {throw 'Preview identity mismatch'}
$buildPaths=@('.gradle','.kotlin','app/.cxx','app/build','core/build')
foreach ($rel in $buildPaths) {AssertPlainPath (Join-Path $ownedRoot $rel) $ownedRoot}
$privateFiles=@(Get-ChildItem -LiteralPath $privateRoot -Recurse -Force -File)
$privateDirs=@(Get-ChildItem -LiteralPath $privateRoot -Recurse -Force -Directory)
if (@($privateDirs | Where-Object Name -eq '.git').Count -or @($privateFiles | Where-Object Name -eq '.git').Count) {throw 'Unexpected Git checkout in private artifacts'}
foreach($dir in $privateDirs) {if ((Test-Path -LiteralPath (Join-Path $dir.FullName 'HEAD')) -and (Test-Path -LiteralPath (Join-Path $dir.FullName 'objects'))) {throw 'Unexpected bare Git repository'}}
$receipt=@{before=FreeBytes;ownedEmulator=@{pid=41656;command=$ownedProcess.CommandLine;children=$children};previewPid=62544;privateManifest=@($privateFiles | Select-Object FullName,Length,LastWriteTimeUtc);buildRoots=$buildPaths;avd=$ownedAvd;dockerUsed=$false}
$receipt | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath (Join-Path $evidenceRoot 'cleanup-before27.json') -Encoding utf8
$env:JAVA_HOME='D:\_Personal_Apps\SaldoVault\toolchains\jdk-17.0.20.1+1'
$qemu=@(Get-CimInstance Win32_Process -Filter 'ParentProcessId=41656' | Where-Object {$_.Name -eq 'qemu-system-x86_64-headless.exe'})
if ($qemu.Count -ne 1 -or $qemu[0].CommandLine -notmatch '-avd SaldoVault_Categories_API36\b' -or $qemu[0].CommandLine -notmatch '-port 18680\b') {throw 'Owned QEMU identity mismatch'}
Stop-Process -Id $qemu[0].ProcessId
Start-Sleep -Seconds 2
$remaining=Get-CimInstance Win32_Process -Filter 'ProcessId=41656'
if ($remaining) {
  if ($remaining.CreationDate -ne $ownedProcess.CreationDate -or $remaining.CommandLine -ne $ownedProcess.CommandLine) {throw 'Launcher identity changed'}
  Stop-Process -Id 41656
}
Start-Sleep -Seconds 2
foreach($child in $children) {
  $remaining=Get-CimInstance Win32_Process -Filter "ProcessId=$($child.ProcessId)"
  if ($remaining) {
    if ($remaining.ParentProcessId -ne 41656 -or $remaining.Name -notin @('conhost.exe','crashpad_handler.exe')) {throw 'Unexpected remaining child'}
    Stop-Process -Id $child.ProcessId
  }
}
$priorSocket=$env:ADB_SERVER_SOCKET
try {
  $env:ADB_SERVER_SOCKET='tcp:127.0.0.1:18728'
  & 'C:\Users\User\AppData\Local\Android\Sdk\platform-tools\adb.exe' kill-server
} finally {$env:ADB_SERVER_SOCKET=$priorSocket}
$probe=[Net.Sockets.TcpClient]::new()
try {$probe.Connect('127.0.0.1',18728);throw 'Owned ADB server still listening'} catch [Net.Sockets.SocketException] {} finally {$probe.Dispose()}
if (Get-Process -Id 41656 -ErrorAction SilentlyContinue) {throw 'Owned emulator still running'}
& 'C:\Users\User\AppData\Local\Android\Sdk\cmdline-tools\latest\bin\avdmanager.bat' delete avd --name SaldoVault_Categories_API36
if ($LASTEXITCODE -ne 0 -or (Test-Path -LiteralPath $ownedAvd) -or (Test-Path -LiteralPath $ownedIni)) {throw 'AVD retirement incomplete'}
$dry=@(& git -C $ownedRoot clean -ndX -- .gradle .kotlin app/.cxx app/build core/build)
if ($LASTEXITCODE -ne 0) {throw 'Git clean preview failed'}
$dry | Set-Content -LiteralPath (Join-Path $evidenceRoot 'cleanup-git-preview27.txt') -Encoding utf8
foreach($rel in $buildPaths) {AssertPlainPath (Join-Path $ownedRoot $rel) $ownedRoot}
& git -C $ownedRoot clean -fdX -- .gradle .kotlin app/.cxx app/build core/build
if ($LASTEXITCODE -ne 0) {throw 'Git clean failed'}
foreach($file in $privateFiles) {
  $fresh=Get-Item -LiteralPath $file.FullName -Force
  if ($fresh.Length -ne $file.Length -or $fresh.LastWriteTimeUtc -ne $file.LastWriteTimeUtc) {throw 'Private artifact changed during cleanup'}
  Remove-Item -LiteralPath $file.FullName -Force
}
foreach($dir in ($privateDirs | Sort-Object {$_.FullName.Length} -Descending)) {Remove-Item -LiteralPath $dir.FullName -Force}
Remove-Item -LiteralPath $privateRoot -Force
$receipt.after=FreeBytes
$receipt.removedAvd= -not (Test-Path -LiteralPath $ownedAvd)
$receipt.removedPrivateArtifacts= -not (Test-Path -LiteralPath $privateRoot)
$receipt.generatedRootsAbsent=@($buildPaths | ForEach-Object { @{path=$_;absent= -not (Test-Path -LiteralPath (Join-Path $ownedRoot $_))} })
$receipt.previewRetained=[bool](Get-Process -Id 62544 -ErrorAction SilentlyContinue)
$receipt.reclaimedDriveBytes=@{'C'=($receipt.after.C - $receipt.before.C);'D'=($receipt.after.D - $receipt.before.D)}
$receipt.note='Free-space deltas also include concurrent work. Shared SDK images, Gradle caches, other worktrees/devices and preview server retained. No Docker used.'
$receipt | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath (Join-Path $evidenceRoot 'cleanup-result27.json') -Encoding utf8
$receipt | Select-Object removedAvd,removedPrivateArtifacts,previewRetained,reclaimedDriveBytes | ConvertTo-Json -Depth 4
