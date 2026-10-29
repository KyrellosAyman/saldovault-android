"""Authorized owned ephemeral socket calibration; no device, Java, or7001 listener."""
import datetime,hashlib,json,os,socket,subprocess,time,traceback
from pathlib import Path
OUT=Path(__file__).resolve().parent
records=[];primary=None

def snapshot(port,stem):
    script=f"""$ErrorActionPreference='Stop'
[Console]::OutputEncoding=[System.Text.UTF8Encoding]::new($false)
$rows=@(Get-CimInstance -Namespace root/StandardCimv2 -ClassName MSFT_NetTCPConnection -Filter \"LocalPort = {port}\" -ErrorAction Stop | ForEach-Object {{[pscustomobject]@{{pid=[int]$_.OwningProcess;localAddress=$_.LocalAddress;localPort=[int]$_.LocalPort;remoteAddress=$_.RemoteAddress;remotePort=[int]$_.RemotePort;state=[int]$_.State}}}})
$owner=Get-CimInstance Win32_Process -Filter \"ProcessId = {os.getpid()}\" -ErrorAction Stop
if(-not $owner.CommandLine){{throw 'Owned calibration process identity unknown'}}
ConvertTo-Json -Depth 5 -Compress -InputObject ([pscustomobject]@{{rows=$rows;owner=[pscustomobject]@{{pid=[int]$owner.ProcessId;executable=$owner.ExecutablePath;created=$owner.CreationDate.ToString('o');commandSha256=([BitConverter]::ToString([Security.Cryptography.SHA256]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes($owner.CommandLine)))).Replace('-','').ToLowerInvariant()}}}})
"""
    script=script.replace('\"','"')
    (OUT/(stem+'.ps1')).write_text(script,encoding='utf8')
    try:r=subprocess.run(['powershell.exe','-NoProfile','-NonInteractive','-Command',script],capture_output=True,timeout=20)
    except subprocess.TimeoutExpired as e:
        (OUT/(stem+'.stdout.raw')).write_bytes(e.output or b'');(OUT/(stem+'.stderr.raw')).write_bytes(e.stderr or b'');raise
    (OUT/(stem+'.stdout.raw')).write_bytes(r.stdout);(OUT/(stem+'.stderr.raw')).write_bytes(r.stderr)
    r.check_returncode();value=json.loads(r.stdout.decode('utf-8-sig'));assert value['owner']['pid']==os.getpid()
    return value

def owned_socket(family):
    s=socket.socket(family,socket.SOCK_STREAM)
    try:
        s.setsockopt(socket.SOL_SOCKET,socket.SO_EXCLUSIVEADDRUSE,1)
        if family==socket.AF_INET6:s.setsockopt(socket.IPPROTO_IPV6,socket.IPV6_V6ONLY,1)
        return s
    except BaseException:s.close();raise

try:
    assert os.name=='nt' and hasattr(socket,'SO_EXCLUSIVEADDRUSE')
    for name,family,address in [('ipv4',socket.AF_INET,'127.0.0.1'),('ipv6',socket.AF_INET6,'::1')]:
        s=owned_socket(family);port=None
        try:
            s.bind((address,0));port=s.getsockname()[1];assert port!=7001;s.listen(1)
            positive=snapshot(port,name+'-open')
            bound=[r for r in positive['rows'] if r['remotePort']==0 and r['remoteAddress'] in ['0.0.0.0','::']]
            assert len(bound)==1 and bound[0]['pid']==os.getpid() and bound[0]['localAddress']==address
            second=owned_socket(family)
            try:
                try:second.bind((address,port))
                except OSError as error:refusal={'errno':error.errno,'winerror':error.winerror,'message':str(error)}
                else:raise AssertionError('Occupied owned endpoint accepted second exclusive bind')
            finally:second.close()
        finally:s.close()
        negative=snapshot(port,name+'-closed')
        assert not [r for r in negative['rows'] if r['pid']==os.getpid() and r['remotePort']==0 and r['remoteAddress'] in ['0.0.0.0','::']]
        second=owned_socket(family)
        try:second.bind((address,port));after_close_free=True
        finally:second.close()
        records.append({'family':name,'port':port,'ownedPid':os.getpid(),'open':positive,'occupiedRefusal':refusal,'closed':negative,'afterCloseExclusiveBindPassed':after_close_free})
    req=__import__('urllib.request',fromlist=['Request','urlopen'])
    with req.urlopen(req.Request('http://127.0.0.1:18826/features_progress.html',method='HEAD'),timeout=10) as response:
        assert response.status==200;http={'status':response.status,'server':response.headers.get('Server'),'utc':datetime.datetime.now(datetime.timezone.utc).isoformat()}
    probe=owned_socket(socket.AF_INET)
    try:
        try:probe.bind(('0.0.0.0',18826))
        except OSError as error:http['occupiedExclusiveBindRefusal']={'errno':error.errno,'winerror':error.winerror,'message':str(error)}
        else:raise AssertionError('FreshHTTP200 known occupied port accepted exclusive wildcard bind')
    finally:probe.close()
    records.append({'knownExistingHttp18826':http})
except BaseException as error:
    primary=error
finally:
    result={'scope':'Owned OS-assigned ephemeral v4/v6 listener positive and after-close negative calibration; known occupied HTTP18826 bind refusal; no7001 listener/device/Java/foreignprocess mutation','passed':primary is None,'primaryFailure':repr(primary) if primary else None,'records':records}
    (OUT/'result.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8')
    (OUT/'evidence-sha256.json').write_text(json.dumps({p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(OUT.iterdir()) if p.is_file() and p.name!='evidence-sha256.json'},indent=2)+'\n',encoding='utf8')
if primary:raise primary
print(json.dumps({'passed':True,'families':[r['family'] for r in records if 'family' in r],'result':str(OUT/'result.json')}))
