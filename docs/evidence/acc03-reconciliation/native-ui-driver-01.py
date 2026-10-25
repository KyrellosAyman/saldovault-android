"""One-off native UI driver for the isolated synthetic debug AVD."""
import argparse, json, pathlib, re, subprocess, sys, uuid, xml.etree.ElementTree as ET

ADB=r'C:\Users\User\AppData\Local\Android\Sdk\platform-tools\adb.exe'
SERIAL='emulator-18566'
AVD='SaldoVault_Feature_QA_API36'

def center(bounds):
    values=[int(x) for x in re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]',bounds).groups()]
    x,y,right,bottom=values
    if right<=x or bottom<=y:raise ValueError('Empty UI bounds')
    return str((x+right)//2),str((y+bottom)//2)

def adb(*args):
    identity=subprocess.check_output([ADB,'-s',SERIAL,'emu','avd','name'],text=True,timeout=30)
    if AVD not in identity.splitlines():raise RuntimeError('Refusing unverified QA emulator')
    return subprocess.check_output([ADB,'-s',SERIAL,*args],timeout=30)

def validate_dump(reply,path):
    if b'ERROR' in reply or path.encode() not in reply:
        raise RuntimeError('Fresh native UI dump failed; no saved tree may be reused')

def tree():
    path='/data/local/tmp/saldovault-ui-'+uuid.uuid4().hex+'.xml'
    validate_dump(adb('shell','uiautomator','dump',path),path)
    return ET.fromstring(adb('exec-out','cat',path))

def row_target(root,label):
    parents={child:parent for parent in root.iter() for child in parent}
    matches=[n for n in root.iter('node') if n.get('text')==label]
    if len(matches)!=1:raise RuntimeError('A unique visible row label is required')
    row=matches[0]
    while row.get('clickable')!='true':
        if row not in parents:raise RuntimeError('No clickable account row')
        row=parents[row]
    if row.get('enabled')!='true':raise RuntimeError('Account row disabled')
    left,top,right,bottom=map(int,re.findall(r'\d+',row.get('bounds')))
    x,y=right-6,bottom-6
    if not(left<x<right and top<y<bottom):raise RuntimeError('Account row too small')
    for node in row.iter('node'):
        if node.get('text'):
            l,t,r,b=map(int,re.findall(r'\d+',node.get('bounds')))
            if l<=x<r and t<=y<b:raise RuntimeError('Probe must be outside all row text')
    return {'label':label,'rowBounds':row.get('bounds'),'x':x,'y':y,'outsideAllText':True}

p=argparse.ArgumentParser();p.add_argument('action',choices=['self-test','tree','tap','tap-row','text','back','scroll','screenshot']);p.add_argument('value',nargs='?');a=p.parse_args()
if a.action=='self-test':
    if center('[10,20][50,80]')!=('30','50'):raise RuntimeError('Bounds self-check failed')
    try:center('[10,20][10,80]')
    except ValueError:pass
    else:raise RuntimeError('Empty bounds accepted')
    validate_dump(b'UI hierchary dumped to: /fresh.xml', '/fresh.xml')
    for message in [b'ERROR: null root node returned by UiTestAutomationBridge.',b'UI hierchary dumped to: /old.xml']:
        try:validate_dump(message,'/fresh.xml')
        except RuntimeError:pass
        else:raise RuntimeError('Failed/stale native tree accepted')
    fixture=ET.fromstring('<hierarchy><node clickable="true" enabled="true" bounds="[0,0][300,100]"><node text="Account" bounds="[16,16][220,80]"/></node></hierarchy>')
    if row_target(fixture,'Account')['x']!=294:raise RuntimeError('Row probe self-check failed')
    fixture[0][0].set('bounds','[0,0][300,100]')
    try:row_target(fixture,'Account')
    except RuntimeError:pass
    else:raise RuntimeError('Text-overlapping row probe accepted')
    fixture[0].set('clickable','false')
    try:row_target(fixture,'Account')
    except RuntimeError:pass
    else:raise RuntimeError('Non-clickable row probe accepted')
    print('Bounds and whole-row checks passed');sys.exit()
if a.action=='tree':
    for n in tree().iter('node'):
        if n.get('text') or n.get('content-desc') or n.get('class','').endswith('EditText'):
            print({k:n.get(k) for k in ('text','content-desc','class','enabled','bounds','resource-id')})
elif a.action=='tap':
    nodes=[n for n in tree().iter('node') if a.value in (n.get('text'),n.get('content-desc'),n.get('resource-id'))]
    if len(nodes)!=1:raise RuntimeError(f'Expected one exact UI match, got {len(nodes)}')
    if nodes[0].get('enabled')!='true':raise RuntimeError('Target disabled')
    print(adb('shell','input','tap',*center(nodes[0].get('bounds'))).decode())
elif a.action=='text':print(adb('shell','input','text',a.value.replace(' ','%s')).decode())
elif a.action=='tap-row':
    target=row_target(tree(),a.value)
    adb('shell','input','tap',str(target['x']),str(target['y']))
    print(json.dumps(target,ensure_ascii=False))
elif a.action=='back':print(adb('shell','input','keyevent','4').decode())
elif a.action=='scroll':
    nodes=[n for n in tree().iter('node') if n.get('scrollable')=='true']
    if not nodes:raise RuntimeError('No native scroll area')
    n=nodes[0];x,y=center(n.get('bounds'));v=[int(x) for x in re.findall(r'\d+',n.get('bounds'))];delta=(v[3]-v[1])//3
    if a.value=='up':delta=-delta
    print(adb('shell','input','swipe',x,str(int(y)+delta),x,str(int(y)-delta),'400').decode())
elif a.action=='screenshot':pathlib.Path(a.value).write_bytes(adb('exec-out','screencap','-p'))
