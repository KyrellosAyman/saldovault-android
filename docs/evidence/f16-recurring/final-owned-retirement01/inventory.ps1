$ErrorActionPreference='Stop'
$retireRoot='R:\docs\evidence\f16-recurring\final-owned-retirement01'
$ownedAvd='D:\_Personal_Apps\SaldoVault\avds\SaldoVault_Recurring_API36.avd'
$ownedIni='C:\Users\User\.android\avd\SaldoVault_Recurring_API36.ini'
if ((Resolve-Path -LiteralPath $ownedAvd).Path -cne $ownedAvd) {throw 'Unexpected AVD resolution'}
foreach($target in @($ownedAvd,$ownedIni)) {
 $item=Get-Item -LiteralPath $target -Force
 do {
  if (($item.Attributes -band [IO.FileAttributes]::ReparsePoint) -ne 0) {throw "Reparse ancestor $($item.FullName)"}
  $parent=[IO.Directory]::GetParent($item.FullName)
  if ($null -eq $parent) {break}
  $item=Get-Item -LiteralPath $parent.FullName -Force
 } while($true)
}
$children=@(Get-ChildItem -LiteralPath $ownedAvd -Force -Recurse)
if (@($children|Where-Object {($_.Attributes -band [IO.FileAttributes]::ReparsePoint) -ne 0}).Count) {throw 'Reparse child'}
if (@($children|Where-Object {$_.Name -eq '.git'}).Count) {throw 'Git marker'}
$procs=@(Get-CimInstance Win32_Process)
$selected=@($procs|Where-Object {$_.ProcessId -in @(40460,66524,48240,64364,30332,1324) -or $_.ParentProcessId -eq 40460 -or $_.CommandLine -match 'SaldoVault_Recurring_API36'}|ForEach-Object {@{pid=[int]$_.ProcessId;parent=[int]$_.ParentProcessId;name=$_.Name;path=$_.ExecutablePath;command=$_.CommandLine;createdUtc=$_.CreationDate.ToUniversalTime().ToString('o')}})
$ports=@(Get-CimInstance -Namespace root/StandardCimv2 -ClassName MSFT_NetTCPConnection -Filter 'LocalPort = 18820 OR LocalPort = 18821 OR LocalPort = 18828 OR LocalPort = 5037 OR LocalPort = 5071 OR LocalPort = 5082 OR LocalPort = 18826 OR LocalPort = 18840 OR LocalPort = 18920'|ForEach-Object {@{pid=[int]$_.OwningProcess;port=[int]$_.LocalPort;address=$_.LocalAddress;remotePort=[int]$_.RemotePort;remoteAddress=$_.RemoteAddress;observedState=[int]$_.State}})
$otherInis=@(Get-ChildItem -LiteralPath 'C:\Users\User\.android\avd' -Filter '*.ini' -File|Where-Object {$_.FullName -cne $ownedIni}|ForEach-Object {@{path=$_.FullName;sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant()}})
$data=@{ownedAvd=$ownedAvd;ownedIni=$ownedIni;canonicalNoReparse=$true;fileCount=@($children|Where-Object {-not $_.PSIsContainer}).Count;logicalBytes=[long](($children|Where-Object {-not $_.PSIsContainer}|Measure-Object -Property Length -Sum).Sum);files=@($children|Where-Object {-not $_.PSIsContainer}|ForEach-Object {@{path=$_.FullName;length=[long]$_.Length;modifiedUtc=$_.LastWriteTimeUtc.ToString('o')}});processes=$selected;endpoints=$ports;otherIniPins=$otherInis;freeD=[IO.DriveInfo]::new('D:\').AvailableFreeSpace;freeC=[IO.DriveInfo]::new('C:\').AvailableFreeSpace}
$data|ConvertTo-Json -Depth 8|Set-Content -LiteralPath "$retireRoot\initial-owner-path-inventory.json" -Encoding utf8
@{files=$data.fileCount;logicalBytes=$data.logicalBytes;freeD=$data.freeD;processes=@($selected|ForEach-Object {@{pid=$_.pid;name=$_.name;parent=$_.parent}})}|ConvertTo-Json -Depth 4
