$ErrorActionPreference='Stop'
[Console]::OutputEncoding=[System.Text.UTF8Encoding]::new($false)
$rows=@(Get-CimInstance -Namespace root/StandardCimv2 -ClassName MSFT_NetTCPConnection -Filter "LocalPort = 2843" -ErrorAction Stop | ForEach-Object {[pscustomobject]@{pid=[int]$_.OwningProcess;localAddress=$_.LocalAddress;localPort=[int]$_.LocalPort;remoteAddress=$_.RemoteAddress;remotePort=[int]$_.RemotePort;state=[int]$_.State}})
$owner=Get-CimInstance Win32_Process -Filter "ProcessId = 4680" -ErrorAction Stop
if(-not $owner.CommandLine){throw 'Owned calibration process identity unknown'}
ConvertTo-Json -Depth 5 -Compress -InputObject ([pscustomobject]@{rows=$rows;owner=[pscustomobject]@{pid=[int]$owner.ProcessId;executable=$owner.ExecutablePath;created=$owner.CreationDate.ToString('o');commandSha256=([BitConverter]::ToString([Security.Cryptography.SHA256]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes($owner.CommandLine)))).Replace('-','').ToLowerInvariant()}})
