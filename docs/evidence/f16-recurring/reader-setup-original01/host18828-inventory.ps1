$ErrorActionPreference='Stop'
[Console]::OutputEncoding=[System.Text.UTF8Encoding]::new($false)
$all=@(Get-CimInstance Win32_Process -Filter "Name = 'adb.exe'")
if(@($all | Where-Object {-not $_.CommandLine}).Count){throw 'Cannot identify an existing Java process'}
$java=@($all | ForEach-Object {[pscustomobject]@{pid=[int]$_.ProcessId;commandLine=$_.CommandLine;executable=$_.ExecutablePath;created=$_.CreationDate.ToString('o')}})
$listen=@(Get-CimInstance -Namespace root/StandardCimv2 -ClassName MSFT_NetTCPConnection -Filter "LocalPort = 18828 AND State = 2" -ErrorAction Stop | ForEach-Object {[pscustomobject]@{pid=[int]$_.OwningProcess;port=[int]$_.LocalPort;address=$_.LocalAddress}})
ConvertTo-Json -Depth 5 -Compress -InputObject ([pscustomobject]@{java=$java;listeners=$listen})
