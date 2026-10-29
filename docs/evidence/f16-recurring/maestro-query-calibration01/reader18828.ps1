$ErrorActionPreference='Stop'
[Console]::OutputEncoding=[System.Text.UTF8Encoding]::new($false)
$clock=[Diagnostics.Stopwatch]::StartNew()
$all=@(Get-CimInstance Win32_Process -Filter "Name = 'java.exe' OR Name = 'javaw.exe'")
if(@($all | Where-Object {-not $_.CommandLine}).Count){throw 'Cannot identify an existing Java process'}
[Console]::Error.WriteLine('processCimMs='+$clock.ElapsedMilliseconds)
$java=@($all | Where-Object {$_.CommandLine -match '(?i)(maestro\.cli\.AppKt|[\\/]\.maestro[\\/]|maestro-cli)'} | ForEach-Object {[pscustomobject]@{pid=[int]$_.ProcessId;commandSha256=([BitConverter]::ToString([Security.Cryptography.SHA256]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes($_.CommandLine)))).Replace('-','').ToLowerInvariant();executable=$_.ExecutablePath;created=$_.CreationDate.ToString('o')}})
$listen=@(Get-CimInstance -Namespace root/StandardCimv2 -ClassName MSFT_NetTCPConnection -Filter "LocalPort = 18828 AND State = 2" -ErrorAction Stop | ForEach-Object {[pscustomobject]@{pid=[int]$_.OwningProcess;port=[int]$_.LocalPort;address=$_.LocalAddress}})
[Console]::Error.WriteLine('completeMs='+$clock.ElapsedMilliseconds)
ConvertTo-Json -Depth 5 -Compress -InputObject ([pscustomobject]@{java=$java;listeners=$listen})
