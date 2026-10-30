$ErrorActionPreference = 'Stop'
$evidence = Join-Path (Get-Location).Path 'docs/evidence/ux-f21/destination01'
$receipt = Join-Path $evidence 'retirement42'
$owner = Get-Content -LiteralPath (Join-Path $evidence 'emulator.json') -Raw | ConvertFrom-Json
$target = [IO.Path]::GetFullPath('D:\_Personal_Apps\SaldoVault\avds\SaldoVault_UXF21_Restore_API36.avd')
$descriptor = [IO.Path]::GetFullPath('C:\Users\User\.android\avd\SaldoVault_UXF21_Restore_API36.ini')
if ($owner.avd -ne 'SaldoVault_UXF21_Restore_API36' -or [IO.Path]::GetFullPath($owner.root) -ne $target -or [IO.Path]::GetFullPath($owner.descriptor) -ne $descriptor -or $owner.adbServerPort -ne 5083) { throw 'Ownership manifest differs' }
if ((Get-Content -LiteralPath (Join-Path $evidence 'postflight41/result.json') -Raw | ConvertFrom-Json).status -ne 'verified') { throw 'Cold verification incomplete' }
$active = @(Get-CimInstance Win32_Process | Where-Object { $_.Name -in @('emulator.exe','qemu-system-x86_64.exe') -and $_.CommandLine.Contains($owner.avd) })
if ($active.Count) { throw 'Owned emulator has not stopped' }
foreach ($path in @($target,$descriptor)) {
    $entry = Get-Item -LiteralPath $path -Force
    while ($null -ne $entry) {
        if ($entry.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "Reparse point: $($entry.FullName)" }
        $entry = if ($entry -is [IO.FileInfo]) { $entry.Directory } else { $entry.Parent }
    }
}
$descriptorText = Get-Content -LiteralPath $descriptor -Raw
if (-not $descriptorText.Contains("path=$target")) { throw 'AVD descriptor points elsewhere' }
$beforeNames = @(Get-ChildItem -LiteralPath (Split-Path $target) -Directory | Select-Object -ExpandProperty Name | Sort-Object)
$files = [Collections.Generic.List[object]]::new()
$directories = [Collections.Generic.List[string]]::new()
$pending = [Collections.Generic.Stack[string]]::new()
$pending.Push($target)
while ($pending.Count) {
    $directory = $pending.Pop();$directories.Add($directory)
    foreach ($entry in Get-ChildItem -LiteralPath $directory -Force) {
        if ($entry.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "Linked entry: $($entry.FullName)" }
        if ($entry.Name -in @('.git','HEAD','objects','refs')) { throw 'Unexpected repository metadata in disposable AVD' }
        if ($entry.PSIsContainer) { $pending.Push($entry.FullName) }
        else { $files.Add([pscustomobject]@{path=$entry.FullName;length=$entry.Length;mtime=$entry.LastWriteTimeUtc.Ticks}) }
    }
}
$entry=Get-Item -LiteralPath $descriptor
$files.Add([pscustomobject]@{path=$entry.FullName;length=$entry.Length;mtime=$entry.LastWriteTimeUtc.Ticks})
$manifest=[ordered]@{reason='Completed, stopped, independent synthetic restore AVD; all original evidence and cold readback retained';root=$target;descriptor=$descriptor;files=$files;logicalBytes=($files | Measure-Object length -Sum).Sum}
$manifest | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath (Join-Path $receipt 'cleanup-manifest.json') -Encoding utf8
$deleted=[Collections.Generic.List[string]]::new()
foreach ($item in $files) {
    $path=[IO.Path]::GetFullPath($item.path)
    if (-not ($path.StartsWith($target+'\',[StringComparison]::OrdinalIgnoreCase) -or $path -eq $descriptor)) { throw 'Deletion path escapes admitted roots' }
    $current=Get-Item -LiteralPath $path -Force
    if (($current.Attributes -band [IO.FileAttributes]::ReparsePoint) -or $current.Length -ne $item.length -or $current.LastWriteTimeUtc.Ticks -ne $item.mtime) { throw "Admitted file changed: $path" }
    $handle=[IO.File]::Open($path,[IO.FileMode]::Open,[IO.FileAccess]::Read,[IO.FileShare]::None);$handle.Dispose()
    Remove-Item -LiteralPath $path -Force
    $deleted.Add($path)
    $deleted | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $receipt 'deleted-files.json') -Encoding utf8
}
foreach ($directory in $directories | Sort-Object Length -Descending) {
    if (@(Get-ChildItem -LiteralPath $directory -Force).Count) { throw "Directory not empty: $directory" }
    Remove-Item -LiteralPath $directory
}
if ((Test-Path -LiteralPath $target) -or (Test-Path -LiteralPath $descriptor)) { throw 'Owned AVD remains' }
$afterNames=@(Get-ChildItem -LiteralPath (Split-Path $target) -Directory | Select-Object -ExpandProperty Name | Sort-Object)
if (Compare-Object @($beforeNames | Where-Object { $_ -ne (Split-Path $target -Leaf) }) $afterNames) { throw 'Other AVD inventory changed during cleanup' }
$adb='C:\Users\User\AppData\Local\Android\Sdk\platform-tools\adb.exe'
$devices=& $adb -P 5083 devices
if ($LASTEXITCODE -ne 0 -or @($devices | Where-Object { $_.Trim() -and $_ -notmatch '^List of devices attached' }).Count) { throw 'Private ADB server is not empty' }
& $adb -P 5083 kill-server
if ($LASTEXITCODE -ne 0) { throw 'Owned ADB server shutdown failed' }
[ordered]@{status='verified';deletedFiles=$deleted.Count;logicalBytes=$manifest.logicalBytes;ownedAvdRemoved=$true;descriptorRemoved=$true;otherAvdDirectoriesUnchanged=$true;privateAdbServerStopped=5083;dockerUsed=$false;qualification='Logical lengths are not a measured Windows free-space gain.'} | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $receipt 'cleanup-result.json') -Encoding utf8
Write-Output 'Owned restore AVD, descriptor and empty private ADB server retired; other AVD directories retained'
