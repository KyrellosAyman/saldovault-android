import json,subprocess,hashlib,os,urllib.request,shutil
from pathlib import Path
P=Path(__file__).resolve().parent;NAME="SaldoVault_Recurring_API36";TARGET=Path("D:/_Personal_Apps/SaldoVault/avds/SaldoVault_Recurring_API36.avd");INI=Path("C:/Users/User/.android/avd/SaldoVault_Recurring_API36.ini");MANAGER=Path("C:/Users/User/AppData/Local/Android/Sdk/cmdline-tools/latest/bin/avdmanager.bat")
assert json.loads((P/"alternative-emulator-closure.json").read_bytes())["qualified"] and json.loads((P/"private-server-retired.json").read_bytes())["passed"]
def raw(name,cmd,check=True,timeout=60):
 r=subprocess.run(cmd,capture_output=True,timeout=timeout);(P/(name+".stdout.raw")).write_bytes(r.stdout);(P/(name+".stderr.raw")).write_bytes(r.stderr)
 if check:r.check_returncode()
 return r
assert TARGET.resolve(strict=True)==TARGET and INI.resolve(strict=True)==INI and TARGET.parent==Path("D:/_Personal_Apps/SaldoVault/avds") and TARGET.name==NAME+".avd"
ini=dict(line.split("=",1) for line in INI.read_text(encoding="utf8").splitlines() if '=' in line);assert Path(ini["path"])==TARGET
for source in [INI,TARGET/"config.ini",TARGET/"emulator-user.ini"]:
 if source.exists():shutil.copyfile(source,P/("retired-"+source.name))
listing=raw("avdmanager-list-before02",["cmd.exe","/d","/c",str(MANAGER),"list","avd"])
text=listing.stdout.decode("utf8");assert text.count("Name: "+NAME)==1 and str(TARGET) in text
ps=r"$ErrorActionPreference='Stop';[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false);$target='D:\_Personal_Apps\SaldoVault\avds\SaldoVault_Recurring_API36.avd';$ini='C:\Users\User\.android\avd\SaldoVault_Recurring_API36.ini';foreach($path in @($target,$ini)){$item=Get-Item -LiteralPath $path -Force;do{if(($item.Attributes-band[IO.FileAttributes]::ReparsePoint)-ne0){throw 'Reparseancestor'};$parent=[IO.Directory]::GetParent($item.FullName);if($null-eq$parent){break};$item=Get-Item -LiteralPath $parent.FullName -Force}while($true)};$children=@(Get-ChildItem -LiteralPath $target -Force -Recurse);if(@($children|Where-Object{($_.Attributes-band[IO.FileAttributes]::ReparsePoint)-ne0}).Count){throw 'Reparsechild'};if(@($children|Where-Object{$_.Name-eq'.git'}).Count){throw 'Gitmarker'};$procs=@(Get-CimInstance Win32_Process|Where-Object{$_.Name-match'^(emulator|qemu-system.*|adb|python)\.exe$'}|ForEach-Object{@{pid=[int]$_.ProcessId;name=$_.Name;path=$_.ExecutablePath;command=$_.CommandLine;createdUtc=$_.CreationDate.ToUniversalTime().ToString('o')}});$other=@(Get-ChildItem -LiteralPath 'C:\Users\User\.android\avd' -Filter '*.ini' -File|Where-Object{$_.FullName-cne$ini}|ForEach-Object{@{path=$_.FullName;sha256=([BitConverter]::ToString([Security.Cryptography.SHA256]::Create().ComputeHash([IO.File]::ReadAllBytes($_.FullName)))).Replace('-','').ToLowerInvariant()}});ConvertTo-Json -Depth 6 -Compress -InputObject @{target=(Resolve-Path -LiteralPath $target).Path;ini=(Resolve-Path -LiteralPath $ini).Path;files=@($children|Where-Object{-not$_.PSIsContainer}|ForEach-Object{@{path=$_.FullName;length=[long]$_.Length;modifiedUtc=$_.LastWriteTimeUtc.ToString('o')}});logicalBytes=[long](($children|Where-Object{-not$_.PSIsContainer}|Measure-Object -Property Length -Sum).Sum);freeD=[IO.DriveInfo]::new('D:\').AvailableFreeSpace;freeC=[IO.DriveInfo]::new('C:\').AvailableFreeSpace;processes=$procs;otherIniPins=$other}"
guard=json.loads(raw("fresh-sdk-delete-guard02",["powershell.exe","-NoProfile","-NonInteractive","-Command",ps]).stdout.decode("utf-8-sig"))
assert Path(guard["target"])==TARGET and Path(guard["ini"])==INI
assert not [r for r in guard["processes"] if r["name"].startswith(("emulator","qemu")) and r["command"] and (NAME in r["command"] or '18820' in r["command"])]
assert 66524 not in {r["pid"] for r in guard["processes"]}
initial=json.loads((P/"initial-owner-path-inventory.json").read_text(encoding="utf-8-sig"));expectedIni={r["path"]:r["sha256"] for r in initial["otherIniPins"]};assert {r["path"]:r["sha256"] for r in guard["otherIniPins"]}==expectedIni
assert all(Path(f["path"]).is_file() and Path(f["path"]).stat().st_size==f["length"] for f in guard["files"])
raw("sdk-delete-owned-avd",["cmd.exe","/d","/c",str(MANAGER),"delete","avd","-n",NAME])
assert not TARGET.exists() and not INI.exists()
assert all(Path(f).is_file() and hashlib.sha256(Path(f).read_bytes()).hexdigest()==v for f,v in expectedIni.items())
afterListing=raw("avdmanager-list-after",["cmd.exe","/d","/c",str(MANAGER),"list","avd"]);assert ("Name: "+NAME) not in afterListing.stdout.decode("utf8")
space=raw("free-space-after",["powershell.exe","-NoProfile","-NonInteractive","-Command","ConvertTo-Json -Compress @{freeD=[IO.DriveInfo]::new('D:\\').AvailableFreeSpace;freeC=[IO.DriveInfo]::new('C:\\').AvailableFreeSpace}"])
free=json.loads(space.stdout.decode("utf-8-sig"))
with urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:18826/features_progress.html",method="HEAD"),timeout=10) as response:assert response.status==200
raw("subst-after",["subst.exe"])
result={"passed":True,"supportedSdkDeleteOnly":True,"removedAvdName":NAME,"avdPath":str(TARGET),"iniPath":str(INI),"bothPathsAbsent":True,"otherIniHashesExact":len(expectedIni),"logicalAvdBytesBeforeDelete":guard["logicalBytes"],"logicalAvdFileCount":len(guard["files"]),"freeDBefore":guard["freeD"],"freeDAfter":free["freeD"],"observedFreeDDelta":free["freeD"]-guard["freeD"],"freeCBefore":guard["freeC"],"freeCAfter":free["freeC"],"byteInterpretation":"Logicalfilelengths differfromphysicalallocation; observeddrivefreedelta alsoincludesconcurrenthostactivity. Noexactreclaimedspaceattribution.","previewHead200":True,"noDockerCommands":True,"sourceWorktreeAndArchivesOutsideDeleteScope":True,"firstSocketRefusalRetained":True}
(P/"avd-deleted.json").write_text(json.dumps(result,indent=2),encoding="utf8");print(json.dumps(result))
