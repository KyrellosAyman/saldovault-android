$ErrorActionPreference='Stop'
[Console]::OutputEncoding=[System.Text.UTF8Encoding]::new($false)
$all=@([pscustomobject]@{ProcessId=101;CommandLine=$null;ExecutablePath='java.exe';CreationDate=[datetime]'2026-10-29T00:00:00Z'})
if(@($all | Where-Object {-not $_.CommandLine}).Count){throw 'Cannot identify an existing Java process'}
$java=@($all | Where-Object {$_.CommandLine -match '(?i)(maestro\.cli\.AppKt|[\\/]\.maestro[\\/]|maestro-cli)'} | ForEach-Object {[pscustomobject]@{pid=[int]$_.ProcessId;commandSha256=([BitConverter]::ToString([Security.Cryptography.SHA256]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes($_.CommandLine)))).Replace('-','').ToLowerInvariant();executable=$_.ExecutablePath;created=$_.CreationDate.ToString('o')}})
$listen=@([pscustomobject]@{pid=101;port=7001;address='127.0.0.1'})
ConvertTo-Json -Depth 5 -Compress -InputObject ([pscustomobject]@{java=$java;listeners=$listen})