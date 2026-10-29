param([ValidateSet('Inventory','Retire','Generated','SelfTest','TransportSelfTest')][string]$Phase,[switch]$ResumeAfterArchive)
$ErrorActionPreference='Stop'
$taskRoot='D:\_Personal_Apps\SaldoVault\worktrees\ux-f27-delivery'
$proofRoot=Join-Path $taskRoot 'docs\evidence\ux-integration\owned-cleanup01'
$ownedAvd='D:\_Personal_Apps\SaldoVault\avds\SaldoVault_UXF20_Reports_API36.avd'
$ownedIni='C:\Users\User\.android\avd\SaldoVault_UXF20_Reports_API36.ini'
$sdkRoot='C:\Users\User\AppData\Local\Android\Sdk'
$adb=Join-Path $sdkRoot 'platform-tools\adb.exe'
$avdName='SaldoVault_UXF20_Reports_API36'
$archiveRoot='D:\_Personal_Apps\SaldoVault\artifacts\ux01-design-delivery01'
$generated=@("$taskRoot\app\build","$taskRoot\core\build","$taskRoot\app\.cxx","$taskRoot\.gradle","$taskRoot\docs\evidence\ux-integration\controllers\__pycache__","$taskRoot\docs\evidence\ux-f21\controllers\__pycache__")
function Save-Json($name,$value) {
 $path=Join-Path $proofRoot $name
 if(Test-Path -LiteralPath $path){throw "Evidence exists: $path"}
 [IO.File]::WriteAllText($path,($value|ConvertTo-Json -Depth 12),[Text.UTF8Encoding]::new($false))
}
function Hash-File($path) {
 $stream=[IO.File]::OpenRead($path);$engine=[Security.Cryptography.SHA256]::Create()
 try {([BitConverter]::ToString($engine.ComputeHash($stream))).Replace('-','').ToLowerInvariant()} finally {$stream.Dispose();$engine.Dispose()}
}
function No-Reparse($path) {
 $item=Get-Item -LiteralPath $path -Force
 do {
  if(($item.Attributes-band[IO.FileAttributes]::ReparsePoint)-ne0){throw "Reparse path: $($item.FullName)"}
  $parent=[IO.Directory]::GetParent($item.FullName)
  if($null-eq$parent){break};$item=Get-Item -LiteralPath $parent.FullName -Force
 }while($true)
}
function Admit-Generated($path) {
 $full=[IO.Path]::GetFullPath($path)
 if($generated -cnotcontains $full){throw "Not an exact owned generated root: $full"}
 if(-not $full.StartsWith($taskRoot+'\',[StringComparison]::OrdinalIgnoreCase)){throw 'Outside task root'}
 No-Reparse $full
}
function Inventory-Tree($path) {
 No-Reparse $path
 $files=[Collections.Generic.List[object]]::new();$dirs=[Collections.Generic.List[string]]::new()
 $stack=[Collections.Generic.Stack[string]]::new();$stack.Push($path)
 while($stack.Count) {
  $dir=$stack.Pop();$dirs.Add($dir)
  if([IO.File]::Exists("$dir\.git")-or[IO.Directory]::Exists("$dir\.git")-or
     ([IO.File]::Exists("$dir\HEAD")-and[IO.Directory]::Exists("$dir\objects")-and[IO.Directory]::Exists("$dir\refs"))){throw "Repository in disposable root: $dir"}
  foreach($entry in [IO.Directory]::EnumerateFileSystemEntries($dir)) {
   $attrs=[IO.File]::GetAttributes($entry)
   if(($attrs-band[IO.FileAttributes]::ReparsePoint)-ne0){throw "Reparse child: $entry"}
   if(($attrs-band[IO.FileAttributes]::Directory)-ne0){$stack.Push($entry)}
   else {$info=[IO.FileInfo]::new($entry);$files.Add(@{path=$entry;length=$info.Length;modifiedTicks=$info.LastWriteTimeUtc.Ticks})}
  }
 }
 @{root=$path;files=@($files);directories=@($dirs);logicalBytes=[long](($files|Measure-Object length -Sum).Sum)}
}
function Process-Record($p) {
 @{pid=[int]$p.ProcessId;parent=[int]$p.ParentProcessId;name=$p.Name;path=$p.ExecutablePath;command=$p.CommandLine;createdTicks=$p.CreationDate.ToUniversalTime().Ticks}
}
function Require-Generation($record) {
 $fresh=Get-CimInstance Win32_Process -Filter "ProcessId = $($record.pid)"
 if($null-eq$fresh-or$fresh.ExecutablePath-cne$record.path-or$fresh.CommandLine-cne$record.command-or$fresh.CreationDate.ToUniversalTime().Ticks-ne$record.createdTicks){throw "Process generation changed: $($record.pid)"}
}
function Foreign-Inis {
 @(Get-ChildItem -LiteralPath 'C:\Users\User\.android\avd' -Filter '*.ini' -File|Where-Object {$_.FullName-cne$ownedIni}|ForEach-Object {@{path=$_.FullName;sha256=Hash-File $_.FullName}})
}
function Console-OwnerMatches([string]$raw) {
 $lf=[string][char]10;$cr=[string][char]13
 $normal=$raw.Replace($cr+$cr+$lf,$lf).Replace($cr+$lf,$lf)
 $normal-ceq($avdName+$lf+'OK'+$lf)
}
if((Resolve-Path -LiteralPath $taskRoot).Path-cne$taskRoot){throw 'Wrong worktree'}
if($Phase-eq'TransportSelfTest') {
 $lf=[string][char]10;$cr=[string][char]13
 $valid=$avdName+$lf+'OK'+$lf
 foreach($wire in @($valid,$valid.Replace($lf,$cr+$lf),[IO.File]::ReadAllText("$proofRoot\console-name.txt"))){if(-not(Console-OwnerMatches $wire)){throw 'Known console wire refused'}}
 $refusals=0
 $badWires=@(($valid.Replace($avdName,'Other')),($valid.Replace('OK','')),($valid+'OK'+$lf),($valid+$lf),($valid.Replace('UXF20','UXF'+$cr+'20')),($valid+'foreign'))
 if($badWires.Count-ne6){throw 'Malformed refusal fixture count'}
 foreach($bad in $badWires){
  if(Console-OwnerMatches $bad){throw 'Unsafe console wire accepted'};$refusals++
 }
 Save-Json 'transport-self-test02.json' @{passed=$true;actualRawSha256=(Hash-File "$proofRoot\console-name.txt");positives=3;refusals=$refusals;deviceCalls=0;rawBytesRetained=$true}
 Write-Output 'Actual CRCRLF plus LF/CRLF console owners pass; six malformed/foreign controls refuse';exit
}
if($Phase-eq'SelfTest') {
 $refused=0
 foreach($bad in @('D:\_Personal_Apps\SaldoVault\SaldoVault-Git',"$taskRoot\app\src","$taskRoot-other\app\build","$taskRoot\app\build\..\src")) {
  try {Admit-Generated $bad}catch {$refused++}
 }
 if($refused-ne4){throw 'Unsafe generated-root admitted'}
 Save-Json 'self-test.json' @{passed=$true;outsideSiblingSourceTraversalRefusals=$refused;deviceCalls=0;deletions=0}
 Write-Output 'Four exact-root refusals pass; zero device calls/deletions';exit
}
if($Phase-eq'Inventory') {
 No-Reparse $ownedIni
 if((Resolve-Path -LiteralPath $ownedAvd).Path-cne$ownedAvd){throw 'Unexpected AVD resolution'}
 if(-not([IO.File]::ReadAllText($ownedIni).Contains("path=$ownedAvd"))){throw 'AVD descriptor points elsewhere'}
 $all=@(Get-CimInstance Win32_Process)
 $launcher=$all|Where-Object ProcessId -eq 53488;$qemu=$all|Where-Object ProcessId -eq 67820;$server=$all|Where-Object ProcessId -eq 30332
 if($launcher.Name-cne'emulator.exe'-or$launcher.CommandLine-notmatch' -avd SaldoVault_UXF20_Reports_API36 -port 19020 '-or$qemu.ParentProcessId-ne53488-or$server.CommandLine-cne'adb -L tcp:5082 fork-server server --reply-fd 740'){throw 'Owned process identity mismatch'}
 $owned=[Collections.Generic.List[object]]::new();$pending=[Collections.Generic.Queue[int]]::new();$pending.Enqueue(53488)
 while($pending.Count){$id=$pending.Dequeue();$p=$all|Where-Object ProcessId -eq $id;$owned.Add((Process-Record $p));foreach($child in $all|Where-Object ParentProcessId -eq $id){$pending.Enqueue([int]$child.ProcessId)}}
 $trees=@()
 foreach($path in $generated){if(Test-Path -LiteralPath $path){Admit-Generated $path;$trees+=Inventory-Tree $path}}
 Save-Json 'inventory.json' @{worktree=$taskRoot;avd=(Inventory-Tree $ownedAvd);ini=$ownedIni;iniSha256=(Hash-File $ownedIni);ownedEmulatorProcesses=@($owned);privateServer=(Process-Record $server);foreignIniPins=(Foreign-Inis);generated=$trees;freeD=[IO.DriveInfo]::new('D:\').AvailableFreeSpace;archive=$archiveRoot}
 Write-Output "Owned manifest recorded: $($trees.Count) generated roots; emulator53488/private30332";exit
}
$initial=Get-Content -LiteralPath "$proofRoot\inventory.json" -Raw|ConvertFrom-Json
if($Phase-eq'Retire') {
 if((Test-Path -LiteralPath "$proofRoot\console-kill.txt")-or(Test-Path -LiteralPath "$proofRoot\retired.json")){throw 'Retirement already advanced; reconcile before resuming'}
 $postLabel=if($ResumeAfterArchive){'postflight04'}else{'postflight03'}
 $postPath="$taskRoot\docs\evidence\ux-integration\$postLabel\result.json"
 $post=Get-Content -LiteralPath $postPath -Raw|ConvertFrom-Json
 if($post.status-ne'verified'-or-not$post.exactFullWalletPreserved-or-not$post.completeIdleRuntimeBeforeAndAfter-or$post.crashBufferMentionsTarget-or([DateTime]::UtcNow-(Get-Item -LiteralPath $postPath).LastWriteTimeUtc).TotalSeconds-gt120){throw 'Fresh complete postflight required'}
 if(@(Get-CimInstance Win32_Process -Filter "Name='adb.exe'"|Where-Object {$_.CommandLine-match'-P\s+5082.*\bam\s+instrument\b'}).Count){throw 'Native host client pending'}
 foreach($p in $initial.ownedEmulatorProcesses){Require-Generation $p};Require-Generation $initial.privateServer
 $saved=@()
 if($ResumeAfterArchive) {
  No-Reparse $archiveRoot
  $saved=@(Get-Content -LiteralPath "$proofRoot\preserved-apks.json" -Raw|ConvertFrom-Json)
  if($saved.Count-ne2-or@(Get-ChildItem -LiteralPath $archiveRoot -File).Count-ne2){throw 'Unqualified archive shape'}
  foreach($entry in $post.installedApks.PSObject.Properties) {
   $source=Join-Path $taskRoot $entry.Name;$dest=Join-Path $archiveRoot ([IO.Path]::GetFileName($source))
   $match=@($saved|Where-Object {$_.original-ceq$source-and$_.preserved-ceq$dest-and$_.sha256-ceq$entry.Value})
   if($match.Count-ne1-or(Hash-File $source)-cne$entry.Value-or(Hash-File $dest)-cne$entry.Value){throw 'Archive/source APK mismatch'}
  }
 } else {
  if(Test-Path -LiteralPath $archiveRoot){throw 'Archive exists'}
  No-Reparse ([IO.Directory]::GetParent($archiveRoot).FullName)
  [IO.Directory]::CreateDirectory($archiveRoot)|Out-Null
  foreach($entry in $post.installedApks.PSObject.Properties) {
   $source=Join-Path $taskRoot $entry.Name
   if((Hash-File $source)-cne$entry.Value){throw 'APK changed'}
   $dest=Join-Path $archiveRoot ([IO.Path]::GetFileName($source))
   [IO.File]::Copy($source,$dest,$false)
   if((Hash-File $dest)-cne$entry.Value){throw 'APK preservation failed'}
   $saved+=@{original=$source;preserved=$dest;sha256=$entry.Value;bytes=(Get-Item -LiteralPath $dest).Length}
  }
  Save-Json 'preserved-apks.json' $saved
  [IO.File]::Copy($ownedIni,"$proofRoot\retired-avd.ini",$false)
  [IO.File]::Copy("$ownedAvd\config.ini","$proofRoot\retired-config.ini",$false)
 }
 $console=if($ResumeAfterArchive){'console-name-recovery02'}else{'console-name'}
 if($ResumeAfterArchive-and(Test-Path -LiteralPath "$proofRoot\$console.txt")){throw 'Recovery console proof exists'}
 & $adb -P 5082 -s emulator-19020 emu avd name 1>"$proofRoot\$console.txt" 2>"$proofRoot\$console.stderr"
 if($LASTEXITCODE-ne0-or-not(Console-OwnerMatches ([IO.File]::ReadAllText("$proofRoot\$console.txt")))){throw 'Console owner mismatch'}
 foreach($p in $initial.ownedEmulatorProcesses){Require-Generation $p}
 & $adb -P 5082 -s emulator-19020 emu kill 1>"$proofRoot\console-kill.txt" 2>"$proofRoot\console-kill.stderr"
 if($LASTEXITCODE-ne0){throw 'Supported console shutdown failed'}
 $deadline=[DateTime]::UtcNow.AddSeconds(45)
 do {
  $live=@(Get-CimInstance Win32_Process|Where-Object {$_.ProcessId-in$initial.ownedEmulatorProcesses.pid})
  if(-not$live.Count){break}
  if([DateTime]::UtcNow-gt$deadline){throw 'Owned emulator exit unresolved; no force kill'}
  Start-Sleep -Milliseconds 500
 }while($true)
 foreach($port in @(19020,19021)) {
  $client=[Net.Sockets.TcpClient]::new()
  try {$client.Connect('127.0.0.1',$port);throw "Owned endpoint remains reachable: $port"}
  catch [Net.Sockets.SocketException] {if($_.Exception.SocketErrorCode-ne[Net.Sockets.SocketError]::ConnectionRefused){throw}}
  finally {$client.Dispose()}
 }
 $liveLog="$taskRoot\docs\evidence\ux-f25\cold-restart01\emulator-start.log"
 [IO.File]::Copy($liveLog,"$proofRoot\emulator-final.log",$false)
 if((Hash-File $liveLog)-cne(Hash-File "$proofRoot\emulator-final.log")){throw 'Final stream preservation failed'}
 & $adb -P 5082 devices -l 1>"$proofRoot\private-devices-after.txt" 2>"$proofRoot\private-devices-after.stderr"
 if($LASTEXITCODE-ne0-or@(Get-Content -LiteralPath "$proofRoot\private-devices-after.txt"|Where-Object {$_-match'\s(device|offline|unauthorized)\b'}).Count){throw 'Private server has remaining/unknown devices'}
 Require-Generation $initial.privateServer
 & $adb -P 5082 kill-server 1>"$proofRoot\private-server-stop.txt" 2>"$proofRoot\private-server-stop.stderr"
 if($LASTEXITCODE-ne0){throw 'Private server stop failed'}
 Start-Sleep -Milliseconds 500
 if(Get-CimInstance Win32_Process -Filter "ProcessId = $($initial.privateServer.pid)"){throw 'Private server exit unresolved'}
 No-Reparse $ownedAvd;No-Reparse $ownedIni
 if((Hash-File $ownedIni)-cne$initial.iniSha256){throw 'Owned descriptor changed'}
 foreach($pin in $initial.foreignIniPins){if((Hash-File $pin.path)-cne$pin.sha256){throw 'Foreign descriptor changed; retain owned AVD'}}
 $freshAvd=Inventory-Tree $ownedAvd
 Save-Json 'avd-before-sdk-delete.json' $freshAvd
 $env:JAVA_HOME='D:\_Personal_Apps\SaldoVault\toolchains\jdk-17.0.20.1+1'
 $env:ANDROID_AVD_HOME='C:\Users\User\.android\avd'
 & "$sdkRoot\cmdline-tools\latest\bin\avdmanager.bat" delete avd -n $avdName 1>"$proofRoot\sdk-delete.txt" 2>"$proofRoot\sdk-delete.stderr"
 if($LASTEXITCODE-ne0-or(Test-Path -LiteralPath $ownedAvd)-or(Test-Path -LiteralPath $ownedIni)){throw 'SDK deletion incomplete'}
 foreach($pin in $initial.foreignIniPins){if((Hash-File $pin.path)-cne$pin.sha256){throw 'Foreign descriptor changed'}}
 No-Reparse $liveLog
 Remove-Item -LiteralPath $liveLog
 Save-Json 'retired.json' @{passed=$true;ownedEmulatorNaturallyExited=@($initial.ownedEmulatorProcesses.pid);privateServerExited=$initial.privateServer.pid;avdAndDescriptorAbsent=$true;foreignIniHashesPreserved=$initial.foreignIniPins.Count;logicalAvdBytes=$freshAvd.logicalBytes;preservedApks=$saved;finalLogSha256=(Hash-File "$proofRoot\emulator-final.log");liveUntrackedStreamRemoved=$true;forcedProcessKills=0;dockerUsed=$false}
 Write-Output 'Owned emulator/AVD/private server retired; APKs/final stream preserved; foreign descriptors exact';exit
}
if($Phase-eq'Generated') {
 $retired=Get-Content -LiteralPath "$proofRoot\retired.json" -Raw|ConvertFrom-Json
 if(-not$retired.passed){throw 'Retirement not verified'}
 if(Test-Path -LiteralPath "$proofRoot\file-removals.jsonl"){throw 'Existing removal log; preserve and reconcile before resuming'}
 $writer=[IO.StreamWriter]::new("$proofRoot\file-removals.jsonl",$false,[Text.UTF8Encoding]::new($false))
 $removed=0L;$bytes=0L;$failures=[Collections.Generic.List[object]]::new();$deletedRoots=@()
 try {
  foreach($tree in $initial.generated) {
   Admit-Generated $tree.root
   foreach($file in $tree.files) {
    try {
     $info=[IO.FileInfo]::new($file.path)
     if(-not$info.Exists-or$info.Length-ne$file.length-or$info.LastWriteTimeUtc.Ticks-ne$file.modifiedTicks){throw 'Missing/changed file since admission'}
     No-Reparse $file.path
     $lease=[IO.File]::Open($file.path,[IO.FileMode]::Open,[IO.FileAccess]::Read,[IO.FileShare]::None);$lease.Dispose()
     Remove-Item -LiteralPath $file.path -Force
     $removed++;$bytes+=$file.length;$writer.WriteLine((@{path=$file.path;status='removed';bytes=$file.length}|ConvertTo-Json -Compress))
     if($removed%100-eq0){$writer.Flush()}
    }catch {$failures.Add(@{path=$file.path;error=$_.Exception.Message});$writer.WriteLine((@{path=$file.path;status='retained';error=$_.Exception.Message}|ConvertTo-Json -Compress));$writer.Flush()}
   }
   foreach($dir in $tree.directories|Sort-Object Length -Descending) {try {[IO.Directory]::Delete($dir,$false)}catch {$failures.Add(@{path=$dir;error=$_.Exception.Message})}}
   if(-not(Test-Path -LiteralPath $tree.root)){$deletedRoots+=$tree.root}
  }
 }finally {$writer.Flush();$writer.Dispose()}
 foreach($entry in $retired.preservedApks){if((Hash-File $entry.preserved)-cne$entry.sha256){throw 'Preserved APK drift'}}
 foreach($pin in $initial.foreignIniPins){if((Hash-File $pin.path)-cne$pin.sha256){throw 'Foreign descriptor drift'}}
 $after=[IO.DriveInfo]::new('D:\').AvailableFreeSpace
 Save-Json 'generated-cleanup.json' @{passed=($failures.Count-eq0);removedFiles=$removed;removedLogicalBytes=$bytes;removedRoots=$deletedRoots;retained=$failures;freeDBefore=$initial.freeD;freeDAfter=$after;observedFreeDDelta=($after-$initial.freeD);spaceQualification='Logical lengths can differ from allocation; observed free-space delta includes concurrent host activity.';sourceWorktreeAndPreviewRetained=$true;sharedSdkCachesAndOtherWorktreesOutsideScope=$true;dockerUsed=$false}
 Write-Output "Removed $removed owned generated files ($bytes logical bytes); retained failures $($failures.Count)"
 if($failures.Count){throw 'Some admitted files retained; inspect receipt'}
}
