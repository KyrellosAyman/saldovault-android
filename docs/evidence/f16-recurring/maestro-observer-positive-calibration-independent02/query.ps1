$ErrorActionPreference='Stop'
[Console]::OutputEncoding=[System.Text.UTF8Encoding]::new($false)
$ports=@(18826,5037)
$native=@([System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners() | Where-Object {$_.Port -in $ports} | ForEach-Object {[pscustomobject]@{address=$_.Address.ToString();port=$_.Port}})
$net=@(& "$env:SystemRoot\System32\netstat.exe" -ano -p tcp);$netExit=$LASTEXITCODE
$selected=@($net | Where-Object {$_ -match '^\s*TCP\s+\S+:(5037|18826)\s+\S+\s+LISTENING\s+\d+\s*$'})
$ownerIds=@($selected | ForEach-Object {[int]($_.Trim() -split '\s+')[-1]} | Sort-Object -Unique)
$providers=@()
foreach($port in $ports){
 foreach($kind in @('cimPort','cimPortState','cmdletListen')){
  $timer=[Diagnostics.Stopwatch]::StartNew()
  try{
   if($kind -eq 'cimPort'){$rows=@(Get-CimInstance -Namespace root/StandardCimv2 -ClassName MSFT_NetTCPConnection -Filter "LocalPort = $port" -ErrorAction Stop)}
   elseif($kind -eq 'cimPortState'){$rows=@(Get-CimInstance -Namespace root/StandardCimv2 -ClassName MSFT_NetTCPConnection -Filter "LocalPort = $port AND State = 2" -ErrorAction Stop)}
   else{$rows=@(Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction Stop)}
   $linked=@($rows | Where-Object {[int]$_.OwningProcess -in $ownerIds} | ForEach-Object {[pscustomobject]@{address=$_.LocalAddress;port=[int]$_.LocalPort;state=[int]$_.State;pid=[int]$_.OwningProcess}})
   $providers+=([pscustomobject]@{kind=$kind;port=$port;success=$true;totalRows=$rows.Count;nativeOwnerLinkedRows=$linked;otherRowCount=@($rows | Where-Object {[int]$_.OwningProcess -notin $ownerIds}).Count;elapsedMs=$timer.ElapsedMilliseconds})
  }catch{$providers+=([pscustomobject]@{kind=$kind;port=$port;success=$false;errorType=$_.Exception.GetType().FullName;errorId=$_.FullyQualifiedErrorId;message=$_.Exception.Message;elapsedMs=$timer.ElapsedMilliseconds})}
 }
}
$owners=@($ownerIds | ForEach-Object {Get-CimInstance Win32_Process -Filter "ProcessId = $_" -ErrorAction Stop} | ForEach-Object {[pscustomobject]@{pid=[int]$_.ProcessId;name=$_.Name;executable=$_.ExecutablePath;created=if($_.CreationDate){$_.CreationDate.ToString('o')}else{$null};commandKnown=[bool]$_.CommandLine;commandSha256=if($_.CommandLine){([BitConverter]::ToString([Security.Cryptography.SHA256]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes($_.CommandLine)))).Replace('-','').ToLowerInvariant()}else{$null}}})
ConvertTo-Json -Depth 8 -Compress -InputObject ([pscustomobject]@{utc=[DateTime]::UtcNow.ToString('o');nativeDotNet=$native;filteredNetstatListening=$selected;netstatExit=$netExit;providers=$providers;owners=$owners})
