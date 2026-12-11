"""BUILD12 actual-current More baseline. Only Root may dispatch to the owned AVD."""
import sys
if sys.flags.optimize:
    raise SystemExit('QA assertions require normal Python')
sys.dont_write_bytecode = True

from pathlib import Path
import argparse
import io
import json
import re
import subprocess
import time
import types
import uuid
import xml.etree.ElementTree as ET
from PIL import Image

ART = Path('D:/_Personal_Apps/SaldoVault/artifacts')
LIBRARY = ART / 'compact-f17-combined-native05.py'
LIBRARY_SHA = '1209751ae4adf90f2a662e92f0060b2a4e4134b8d9cd5b6080e6797752a076d5'
import hashlib
assert hashlib.sha256(LIBRARY.read_bytes()).hexdigest() == LIBRARY_SHA
c = types.ModuleType('f19_frozen_combined05')
c.__file__ = str(LIBRARY)
exec(compile(LIBRARY.read_bytes(), str(LIBRARY), 'exec'), c.__dict__)
PIN_SHA = '9ea93a2b89319c02277d63628ae4ebd1f33f2d76af3b8c1ae793378f345ec837'
BUILD_SHA = 'ed02879cbe6afce125346f809fa6365523d593300af04fb6996b7c8c9b19c559'
SOURCE_SHA = '0f0025558b7a19667d5d429e287468b366d30336b0a6870093a39abf855276de'
PACKAGE = 'com.saldovault.app'
COMPONENT = PACKAGE + '/.MainActivity'
GROUPS = [('Capture', ['Voice diary', 'Review inbox', 'Read-only bank messages']),
          ('Plan & organize', ['Recurring expenses', 'Categories & icons', 'Budgets', 'Savings goals']),
          ('Manage', ['Currencies & rates', 'Backup & restore', 'Corrections & history', 'Settings'])]
ABSENT = ['Manual valuations', 'Reimbursements', 'Reusable plans']
STAGES = ['before-input', *('more-' + str(i) for i in range(6))]
RUN_UUID = None
ORIGINAL_WALLET = c.wallet


def wallet(label):
    value = ORIGINAL_WALLET(label)
    assert (c.EV / (label + '-wallet.json')).read_bytes() == c.b.REFERENCE.read_bytes(), 'Full original raw wallet bytes differ; never replay financial data'
    return value


c.wallet = wallet


def configure(run_id):
    global RUN_UUID
    c.configure(run_id)
    RUN_UUID = str(uuid.UUID(run_id))
    c.EV = c.BASE_EV / ('f19-baseline02-' + RUN_UUID)
    c.JOBS = {label: method for label, method in c.JOBS.items() if label.endswith(('-w0', '-w8'))}
    assert len(c.JOBS) == 2 and set(c.JOBS.values()) == {c.WALLET}
    c.FONTS = {}
    for module in c.MODULES:
        for key in ('EV', 'ev'):
            if hasattr(module, key): setattr(module, key, c.EV)
        for key in ('ROOT', 'root'):
            if hasattr(module, key): setattr(module, key, c.ROOT)
        if hasattr(module, 'store'): module.store = c.store
    c.g.GOALS = {};c.h.GOALS = {};c.b.FONTS = {}
    c.RESERVED = {'controller.py.txt', 'library.py.txt', 'environment-before.json', 'environment-restored.json', 'packet.json',
                  'source-identity.json', 'resolve.txt', 'package.txt', 'launch.txt', 'tap.txt', 'baseline.json', 'output-readback.json'}
    for name in ('admission-idle', 'final-idle'):
        c.RESERVED |= {name + suffix for suffix in ('.txt', '.json')}
    admissions = {'remote-preflight', 'restore', 'final-bindings', 'final-os', 'budget-db-before', 'budget-db-final', 'ui-launch', 'ui-tap'}
    admissions |= {label + suffix for label in c.JOBS for suffix in ('-before', '-postcheck')}
    for name in admissions:
        c.RESERVED |= {name + suffix for suffix in ('-idle.txt', '-idle.json', '-admission.json')}
    for name in ('budget-db-before', 'budget-db-final'):
        c.RESERVED |= {name + suffix for suffix in ('.txt', '.json')}
    for label in c.JOBS:
        c.RESERVED |= {label + suffix for suffix in ('.log', '.json', '-duration.json', '-wallet.json', '-after-idle.txt', '-after-idle.json',
            '-read-idle.txt', '-read-idle.json', '-timeout-activity.txt', '-timeout-windows.txt', '-timeout.json')}
    c.RESERVED |= {stage + suffix for stage in STAGES for suffix in ('-window-before.txt', '-window-after.txt', '.xml', '.png', '-capture.json', '-dump.txt')}
    for name in ('launch', 'tap'):
        c.RESERVED |= {name + suffix for suffix in ('.log', '-duration.json', '-timeout-activity.txt', '-timeout-windows.txt', '-timeout.json')}
    for name in ('launch', 'tap', *(stage + '-dump' for stage in STAGES)):
        c.RESERVED |= {name + suffix for suffix in ('-command-idle.txt', '-command-idle.json')}
    for stage in STAGES:
        c.RESERVED |= {stage + '-dump' + suffix for suffix in ('.log', '-duration.json', '-timeout-activity.txt', '-timeout-windows.txt', '-timeout.json')}
    assert all(module.store is c.store and module.store.__globals__['EV'] == c.EV for module in c.MODULES if hasattr(module, 'store'))


def window(raw, uid):
    text = raw.decode('utf-8').replace('\r\n', '\n')
    assert 'WINDOW MANAGER WINDOWS (dumpsys window windows)' in text, 'Incomplete native window dump'
    current = re.findall(r'(?m)^\s*mCurrentFocus=Window\{([^\n}]+)\}\s*$', text)
    focused = re.findall(r'(?m)^\s*mFocusedApp=ActivityRecord\{([^\n}]+)\}\s*$', text)
    assert len(current) == len(focused) == 1, 'Ambiguous native focus'
    assert re.fullmatch(r'[0-9a-f]+ u0 com\.saldovault\.app/(?:com\.saldovault\.app\.)?MainActivity', current[0]), 'Wrong foreground window'
    assert re.fullmatch(r'[0-9a-f]+ u0 com\.saldovault\.app/\.MainActivity t\d+', focused[0]), 'Wrong focused Activity'
    identifier = current[0].split()[0]
    blocks = re.findall(r'(?ms)^  Window #\d+ Window\{([^\n}]+)\}:\r?\n(.*?)(?=^  Window #|\Z)', text)
    own = [body for title, body in blocks if title == current[0]]
    assert len(own) == 1, 'Focused native window body missing'
    body = own[0]
    assert re.findall(r'(?m)^\s*mOwnerUid=(\d+) .*package=([^\s]+) ', body) == [(str(uid), PACKAGE)], 'Window package/UID differs'
    assert 'mHasSurface=true isReadyForDisplay()=true' in body and 'isOnScreen=true' in body and 'isVisible=true' in body, 'Stale native window'
    assert re.findall(r'\bmImeShowing=(true|false)', text) == ['false'], 'IME showing or ambiguous'
    assert not re.search(r'type=ime[^\n]*visible=true', text), 'Visible IME insets'
    return {'windowId': identifier, 'focus': current[0], 'activity': focused[0], 'uid': uid, 'imeVisible': False}


def rect(value):
    match = re.fullmatch(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', value)
    assert match, 'Malformed native bounds'
    left, top, right, bottom = map(int, match.groups())
    # shortcut: calibrated BUILD12 portrait bars only; requalify for another display profile.
    assert 0 <= left < right <= 540 and 32 <= top < bottom <= 1168, 'Target outside usable native display'
    assert right - left >= 63 and bottom - top >= 63, 'Target below 48dp at210dpi'
    return [left, top, right, bottom]


def more_target(raw):
    tree = ET.fromstring(raw)
    assert tree.tag == 'hierarchy' and tree.attrib.get('rotation') == '0'
    parents = {child: parent for parent in tree.iter() for child in parent}
    leaves = [n for n in tree.iter('node') if n.get('text') == 'More' or n.get('content-desc') == 'More']
    targets = set()
    for leaf in leaves:
        node = leaf
        while node.get('clickable') != 'true' and node in parents: node = parents[node]
        if node.get('clickable') == 'true': targets.add(node)
    assert len(leaves) == len(targets) == 1, 'More target missing or ambiguous'
    node = targets.pop()
    assert all(n.get('package') == PACKAGE and n.get('enabled') == 'true' for n in node.iter('node')), 'Wrong target package or disabled subtree'
    assert all(n.get('visible-to-user', 'true') == 'true' for n in node.iter('node')), 'Hidden More target'
    labels = [n.get('text') for n in node.iter('node') if n.get('text')]
    assert labels == ['More'], 'More is not an isolated native navigation subtree'
    parent = parents[node]
    navigation = {n.get('text') for n in parent.iter('node') if n.get('text')}
    assert navigation == {'Records', 'Statistics', 'Accounts', 'More'}, 'More outside native navigation'
    box = rect(node.attrib['bounds'])
    assert box[1] >= 900, 'More is not in the original bottom navigation'
    leafbox = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', leaves[0].get('bounds', ''))
    assert leafbox
    l, t, r, b = map(int, leafbox.groups())
    assert box[0] <= l < r <= box[2] and box[1] <= t < b <= box[3], 'More label outside its target'
    return {'bounds': box, 'tap': [(box[0] + box[2]) // 2, (box[1] + box[3]) // 2], 'label': 'More', 'minimumDp': 48}


def baseline(raw):
    tree = ET.fromstring(raw)
    assert tree.tag == 'hierarchy' and tree.attrib.get('rotation') == '0'
    scrolls = [n for n in tree.iter('node') if n.get('class') == 'android.widget.ScrollView' and n.get('package') == PACKAGE]
    assert len(scrolls) == 1, 'Missing unique native More content'
    scroll = scrolls[0]
    labels = [n.get('text') for n in scroll.iter('node') if n.get('text') and n.get('text') != '›']
    expected = [label for group, rows in GROUPS for label in [group, *rows]]
    assert labels == expected, ('Current More groups/rows differ', labels)
    all_labels = [n.get('text', '') + '\n' + n.get('content-desc', '') for n in tree.iter('node')]
    assert not any(label in content for label in ABSENT for content in all_labels), 'Unexpected F19 destination'
    assert all(n.get('package') == PACKAGE and n.get('enabled') == 'true' for n in scroll.iter('node')), 'Foreign or disabled More content'
    return {'groups': [{'title': group, 'rows': rows} for group, rows in GROUPS], 'absentDestinations': ABSENT,
            'appearance': {'language': 'en', 'theme': 'light', 'fontScale': '1.0'},
            'limits': 'Actual current route only. Absent destinations have no empty/error/editor/persistence acceptance.'}


def capture(stage, uid):
    assert stage in STAGES
    c.require_clients_completed();c.identity()
    before = c.q.adb('shell', 'dumpsys', 'window');c.raw_store(stage + '-window-before.txt', before)
    state = window(before, uid)
    remote = '/data/local/tmp/f19-baseline02-' + RUN_UUID + '-' + stage + '.xml'
    c.q.adb('shell', 'test', '!', '-e', remote)
    c.raw_store(stage + '-dump.txt', mutation(stage + '-dump', ('uiautomator', 'dump', remote)))
    raw = c.q.adb('exec-out', 'cat', remote);c.raw_store(stage + '.xml', raw)
    tree_at = time.monotonic()
    after = c.q.adb('shell', 'dumpsys', 'window');c.raw_store(stage + '-window-after.txt', after)
    assert window(after, uid) == state, 'Native window changed across tree capture'
    png = c.q.adb('exec-out', 'screencap', '-p');c.raw_store(stage + '.png', png)
    with Image.open(io.BytesIO(png)) as image:
        assert image.format == 'PNG' and image.size == (540, 1200)
        image.verify()
    c.store(stage + '-capture.json', {'window': state, 'xmlSha256': c.digest(raw), 'pngSha256': c.digest(png), 'nativeTreeAgeSeconds': time.monotonic() - tree_at})
    return raw, state, tree_at


def actual_more():
    c.admit('ui-launch')
    package = c.q.adb('shell', 'dumpsys', 'package', PACKAGE);c.raw_store('package.txt', package)
    uid = re.findall(rb'(?m)^\s*userId=(\d+)\s*$', package)
    assert len(uid) == 1 and 10000 <= int(uid[0]) < 20000, 'Ambiguous installed application UID'
    uid = int(uid[0])
    resolved = c.q.adb('shell', 'cmd', 'package', 'resolve-activity', '--brief', '-a', 'android.intent.action.MAIN', '-c', 'android.intent.category.LAUNCHER', PACKAGE)
    c.raw_store('resolve.txt', resolved)
    assert resolved.decode('utf-8').strip() in (COMPONENT, PACKAGE + '/' + PACKAGE + '.MainActivity'), 'Launcher is not the real MainActivity'
    c.require_clients_completed()
    launch = mutation('launch', ('am', 'start', '-W', '-n', COMPONENT));c.raw_store('launch.txt', launch)
    launch_text = launch.decode('utf-8').replace('\r\n', '\n')
    assert re.findall(r'(?m)^Status: (\w+)\s*$', launch_text) == ['ok'] and not re.search(r'Error|Exception', launch_text), 'Owned Activity launch failed'
    c.time.sleep(.5)
    raw, state, tree_at = capture('before-input', uid)
    target = more_target(raw)
    c.admit('ui-tap')
    c.require_clients_completed()
    assert time.monotonic() - tree_at <= 15, 'Stale native tree before input'
    fresh = c.q.adb('shell', 'dumpsys', 'window')
    c.raw_store('tap.txt', fresh)
    assert window(fresh, uid) == state, 'Stale native window before input'
    c.require_clients_completed()
    mutation('tap', ('input', 'tap', *(str(value) for value in target['tap'])))
    previous = None;failures = []
    for index in range(6):
        c.time.sleep(.35)
        raw, _, _ = capture('more-' + str(index), uid)
        try: record = baseline(raw)
        except AssertionError as error:
            failures.append(repr(error));previous = None;continue
        if previous == raw:
            record.update({'routeTarget': target, 'osRoutedTaps': 1, 'stableCapture': 'more-' + str(index), 'settleRejectedFrames': failures})
            c.store('baseline.json', record)
            return record
        previous = raw
    raise AssertionError('Current More did not settle within six retained frames: ' + repr(failures))


def mutation(label, command):
    dumps = {stage + '-dump': '/data/local/tmp/f19-baseline02-' + RUN_UUID + '-' + stage + '.xml' for stage in STAGES}
    assert (label == 'launch' and command == ('am', 'start', '-W', '-n', COMPONENT)) or (label == 'tap' and len(command) == 4 and command[:2] == ('input', 'tap')) or (label in dumps and command == ('uiautomator', 'dump', dumps[label]))
    c.require_clients_completed();c.identity()
    c.inactive(label + '-command-idle')
    start = time.monotonic()
    with (c.EV / (label + '.log')).open('xb') as stream:
        c.require_clients_completed()
        process = subprocess.Popen(c.q.prefix + ['shell', *command], stdout=stream, stderr=subprocess.STDOUT)
        try: code = process.wait(timeout=40)
        except subprocess.TimeoutExpired as first:
            c.TIMED_OUT.append(process)
            try: c.timeout_diagnostics(label, process, 40)
            except BaseException as secondary: first.add_note('Timeout diagnostics failed: ' + repr(secondary))
            try: process.wait(timeout=60)
            except subprocess.TimeoutExpired: pass
            except BaseException as secondary: first.add_note('Natural rollback grace wait failed: ' + repr(secondary))
            raise
    c.store(label + '-duration.json', {'returncode': code, 'elapsedSeconds': time.monotonic() - start, 'budgetSeconds': 40})
    assert code == 0, 'Owned OS input failed; never replay'
    return (c.EV / (label + '.log')).read_bytes()


def main(args):
    c.PIN_SHA, c.BUILD_SHA, c.SOURCE_SHA = PIN_SHA, BUILD_SHA, SOURCE_SHA
    configure(args.run_uuid)
    assert not c.EV.exists(), 'Fresh full UUID host namespace required'
    pins = c.validate_profile()
    assert c.digest(c.b.REFERENCE.read_bytes()) == c.b.REFERENCE_SHA and len(c.b.REFERENCE.read_bytes()) == 7165
    c.EV.mkdir()
    c.raw_store('controller.py.txt', Path(__file__).read_bytes())
    c.raw_store('library.py.txt', LIBRARY.read_bytes())
    c.identity();c.inactive('admission-idle');c.bindings()
    c.OS_BEFORE = c.q.snapshot();c.CURRENT_FONT = '1.0'
    assert c.OS_BEFORE['wm'] == {'size': 'Physical size: 540x1200', 'density': 'Physical density: 210', 'user-rotation': 'free', 'fixed-to-user-rotation': 'default'}
    assert c.OS_BEFORE['system']['font_scale'] == {'exists': True, 'value': '1.0'}
    for key, allowed in [('enabled_accessibility_services', (None, '', 'null')), ('accessibility_enabled', (None, '0')), ('touch_exploration_enabled', (None, '0'))]:
        assert c.OS_BEFORE['secure'][key]['value'] in allowed
    c.store('environment-before.json', c.OS_BEFORE)
    c.store('source-identity.json', {'sourcePinsSha256': SOURCE_SHA, 'pinsSha256': PIN_SHA, 'buildReceiptSha256': BUILD_SHA,
        'controllerSha256': c.digest(Path(__file__).read_bytes()), 'librarySha256': LIBRARY_SHA,
        'sourceBindings': 303, 'totalBindings': len(pins['files']), 'jobs': c.JOBS, 'runUUID': RUN_UUID})
    primary = None;original = database_before = result = None
    try:
        c.remote_preflight()
        original = c.wallet(next(label for label in c.JOBS if label.endswith('-w0')))
        settings = {row['id']: row['payload'] for row in original['documents'] if row['kind'] == 'setting'}
        assert settings['setting:language'] == 'en' and settings['setting:theme'] == 'light', 'Baseline requires actual original EN/light preferences'
        database_before = c.budget_files('budget-db-before')
        result = actual_more()
    except BaseException as error: primary = error
    try: restored = c.restore(original, database_before, primary)
    except BaseException as secondary:
        if primary is None: raise
        primary.add_note('Restoration receipt/cleanup failure: ' + repr(secondary));raise primary
    if primary is not None:
        for error in restored['cleanupErrors']: primary.add_note(str(error))
        raise primary
    assert restored['restorationStatus'] == 'verified' and not restored['cleanupErrors'] and not c.timed_out_clients(), 'Baseline restoration failed or unverified: ' + repr(restored['cleanupErrors'])
    c.store('packet.json', {'baseline': result, 'walletAndOsVerified': True, 'walletRawBytesVerified': True, 'readOnlyWalletInvocations': 2,
        'sameValueFontRestorationWrite': True, 'sourceBindings': 303, 'totalBindings': 305,
        'limits': 'BUILD12 current More in original EN/light/font1 only; one OS-routed route tap. No F17 matrix, Budget/F18 cases, financial actions, reader/editor/persistence, physical-device or release claim.'})
    files = sorted(path for path in c.EV.iterdir() if path.is_file())
    c.store('output-readback.json', {'files': [{'path': path.name, 'bytes': path.stat().st_size, 'sha256': c.digest(path.read_bytes())} for path in files],
        'selfExcluded': 'output-readback.json'})
    print(json.dumps({'status': 'passed', 'evidence': str(c.EV), 'scope': 'actual-current More baseline only'}))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--run-uuid', required=True)
    main(parser.parse_args())
