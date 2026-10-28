"""One current OS-input save/revisit and cold exact-wallet guard on the owned AVD."""
import hashlib, json, pathlib, shlex, sys
ROOT=pathlib.Path('D:/_Personal_Apps/SaldoVault/worktrees/categories-vocabulary')
sys.path.insert(0,str(ROOT/'docs/evidence/f14-categories'))
from os_gui import Device, transport
transport.ADB_ENV=transport.adb_environment(18728)
assert transport.adb('shell','settings','get','secure','enabled_accessibility_services').strip() in (b'null',b'')
assert transport.adb('shell','settings','get','secure','accessibility_enabled').strip()==b'0'
transport.adb('shell','wm','size','480x1000');transport.adb('shell','settings','put','system','font_scale','1.0')
label='os-final27';name='F14 GUI Final27';device=Device(label)
def phase(method,output):
    command=['am','instrument','-w','-r','-e','class','com.saldovault.app.CategoryPhotoMaestroPhase#'+method,'-e','evaluationLabel',label,'-e','categoryName',name,'com.saldovault.app.test/com.saldovault.app.VaultTestRunner']
    data=transport.adb('shell',shlex.join(command));(device.folder/output).write_bytes(data)
    assert b'OK (1 test)' in data and b'FAILURES!!!' not in data
def search_name():
    tree=device.observe()
    current=[n for n in tree.iter('node') if n.get('class')=='android.widget.EditText']
    assert len(current)==1
    value=current[0].get('text','')
    if value!=name:
        assert value in ('','Search categories')
        device.tap('Search categories');device.type(name);device.hide_keyboard()
    tree=device.observe();assert any(n.get('text')==name for n in tree.iter('node'))
phase('prepare','prepare.txt')
transport.adb('shell','am','force-stop','com.saldovault.app')
transport.adb('shell','am','start','-W','-n','com.saldovault.app/.MainActivity')
device.tap('More');device.tap('Categories & icons',scroll='down');device.tap('New category')
device.tap('English name');device.type(name);device.hide_keyboard()
device.tap('Choose an icon');device.tap('Search in Arabic or English');device.type('Wallet');device.hide_keyboard()
device.tap('Wallet',exclude_editable=True,scroll='down');device.capture('selected-wallet')
device.tap('Save');search_name();device.capture('saved')
device.tap('Records');device.tap('More');device.tap('Categories & icons',scroll='down');search_name()
device.tap('Edit category: '+name,description=True,prefix=True)
tree=device.observe();values=[n.get('text') for n in tree.iter('node') if n.get('class')=='android.widget.EditText']
assert values.count(name)==2
device.capture('reopened-editor');device.tap('Cancel');device.tap('Records');device.capture('returned-records')
old=transport.adb('shell','pidof','com.saldovault.app').decode('utf-8').strip();assert old.isdigit()
transport.adb('shell','am','force-stop','com.saldovault.app')
assert 'com.saldovault.app' not in transport.adb('shell','ps','-A','-o','NAME').decode('utf-8').splitlines()
phase('verifyCreatedCategoryAndRestore','cold.txt')
result=json.loads(transport.adb('exec-out','run-as','com.saldovault.app','cat','files/qa-category-photo-'+label+'-result.json'))
assert result['created']==1 and result['fullWalletRestored']
receipt={'inputPath':'Fresh native XML and real OS input on the guarded owned ADB endpoint','name':name,'savedAndRevisited':True,'bothNameValuesReadBack':True,'coldProcessBoundary':True,'oldPid':old,'wallet':result,'apks':{}}
for rel in ['app/build/outputs/apk/debug/app-x86_64-debug.apk','app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk']:
    receipt['apks'][rel]=hashlib.sha256((ROOT/rel).read_bytes()).hexdigest()
(device.folder/'receipt.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf-8')
print(json.dumps(receipt),flush=True)
