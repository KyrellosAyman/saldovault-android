"""Prepared combined Compact native qualification01; root owns live admission."""
import sys
if sys.flags.optimize:
    raise SystemExit('QA assertions require normal Python')

from pathlib import Path
import hashlib, io, json, re, shlex, subprocess, time
from PIL import Image

root = Path('D:/_Personal_Apps/SaldoVault/worktrees/compact-native-navigation')
ev = root / 'docs/evidence/compact-native'
prefix = [r'C:\Users\User\AppData\Local\Android\Sdk\platform-tools\adb.exe', '-P', '5071', '-s', '127.0.0.1:18711']
avd = 'SaldoVault_CompactEntry_API36'
pinfile = ev / 'f03-integration-pins01.json'
fingerprint = '09d83781d4e1f6adbee8f4099d2ab38f10b44848034a791e75dc1f2a7bb37a4d'
package = 'com.saldovault.app.'
fx = {
    'FxProviderTest': ['primaryAndCompleteFreeFallbackNeverMixQuotes', 'exhaustedFallbackKeepsProviderDeadlinesIndependent', 'cancellationDoesNotTryAnotherProvider', 'successfulFallbackRetainsPrimaryCooldownAcrossTheNextPublication', 'persistedCooldownPreservesCacheAndSerializesConcurrentRecovery'],
    'FxRefreshTest': ['futureClientClockCannotPublishFutureQuotes', 'racingStaleResponseAndRevisionNeverReplaceNewerHistory'],
    'FxValuationTest': ['fx01SalaryRevaluesWithoutRepostingOrRewritingHistory', 'fx02ActualSettlementFeesReversalAndCorrectionBalancePerCurrency', 'fx04ExpiredQuoteCannotResolveANewBackdatedPayment', 'fx04MissingHistoricalRatesStayUnresolvedAndNativeMoneyStaysExact'],
}
audit = ['auditRowsAndReversalConfirmationsIdentifyExactRecord', 'cancellingReasonDoesNotPrefillDifferentRecord', 'menuChevronPointsInPhysicalNavigationDirection']
ui_cases = [
    ('ledger', ['LedgerViewsPhase#actualCombinedScopeSurvivesSettingsRecreationAndTabs'], 'files/qa-ledger-views', False),
    ('private', ['AmountPrivacyPhase#hiddenAmountsProtectRecordsAccountsEditorsAndRecents'], 'files/qa-amount-privacy', True),
    ('pending', ['AmountPrivacyPhase#pendingPrivacyWriteKeepsImmediateScreenshotProtection'], 'files/qa-amount-privacy', True),
    ('audit', ['CompactAuditNavigationPhase#' + name for name in audit], 'files/qa-compact-audit', False),
]
secure_keys = ['enabled_accessibility_services', 'accessibility_enabled', 'touch_exploration_enabled', 'accessibility_shortcut_target_service']
permissions = ['READ_SMS', 'RECEIVE_SMS', 'RECORD_AUDIO', 'POST_NOTIFICATIONS']


def adb(*args):
    return subprocess.check_output(prefix + list(args), timeout=40)


def identity():
    assert adb('shell', 'getprop', 'ro.boot.qemu.avd_name').strip() == avd.encode()
    assert adb('shell', 'getprop', 'ro.hardware').strip() in (b'ranchu', b'goldfish')
    assert adb('shell', 'getprop', 'ro.build.version.sdk').strip() == b'36'
    assert adb('shell', 'getprop', 'ro.product.cpu.abi').strip() == b'x86_64'
    assert adb('shell', 'id').decode().startswith('uid=2000(shell)')
    app = adb('shell', 'dumpsys', 'package', 'com.saldovault.app').decode()
    assert re.search(r'(?:pkgFlags|flags)=\[[^\]]*\bDEBUGGABLE\b', app)


def mutate(*args):
    identity()
    return adb('shell', *args)


def rows(namespace, names):
    values = dict(x.split('=', 1) for x in adb('shell', 'settings', 'list', namespace).decode().splitlines() if '=' in x)
    return {k: {'exists': k in values, 'value': values.get(k)} for k in names}


def offline():
    states = []
    for _ in range(3):
        settings = rows('global', ['wifi_on', 'mobile_data', 'airplane_mode_on'])
        assert settings['wifi_on'] == {'exists': True, 'value': '0'}, settings
        assert settings['mobile_data'] == {'exists': True, 'value': '0'}, settings
        connectivity = adb('shell', 'dumpsys', 'connectivity').decode()
        active = re.findall(r'(?m)^\s*Active default network:\s*(\S+)\s*$', connectivity)
        assert active in (['none'], ['null']), ('No unambiguous absent active network', active)
        states.append({'global': settings, 'activeDefaultNetwork': active[0]})
        time.sleep(.2)
    assert states[0] == states[1] == states[2]
    return states[-1]


def snapshot():
    app = adb('shell', 'dumpsys', 'package', 'com.saldovault.app').decode()
    grants = {}
    for name in permissions:
        found = re.findall(r'android\.permission\.' + name + r': granted=(true|false), flags=(\[[^\]]*\])', app)
        assert len(found) == 1 and found[0][0] == 'false', (name, found)
        grants[name] = {'granted': False, 'flags': found[0][1]}
    return {'wm': {x: adb('shell', 'wm', x).decode().strip() for x in ['size', 'density', 'user-rotation', 'fixed-to-user-rotation']},
            'system': rows('system', ['font_scale', 'accelerometer_rotation', 'user_rotation']),
            'secure': rows('secure', secure_keys), 'offline': offline(), 'permissions': grants,
            'uid': adb('shell', 'id').decode().strip()}


def store(name, data):
    path = ev / name
    assert not path.exists(), path
    path.write_text(json.dumps(data, indent=2) + '\n', encoding='utf-8')


def bindings(pins):
    identity()
    assert pins['files'] and len({x['path'] for x in pins['files']}) == len(pins['files'])
    expected = {}
    for row in pins['files']:
        path = (root / row['path']).resolve()
        assert path.is_relative_to(root) and path.is_file()
        assert hashlib.sha256(path.read_bytes()).hexdigest() == row['sha256'], row['path']
        expected[row['path']] = row['sha256']
    required = {'app/src/androidTest/java/com/saldovault/app/' + name + '.kt' for name in [*fx, 'LedgerViewsPhase', 'AmountPrivacyPhase', 'CompactAuditNavigationPhase', 'LocalizationWalletPhase', 'CategoryJourneyTest']}
    assert required <= expected.keys(), ('Missing selected producers in frozen inputs', required - expected.keys())
    for name, artifact in [('com.saldovault.app', 'app/build/outputs/apk/debug/app-x86_64-debug.apk'), ('com.saldovault.app.test', 'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk')]:
        path = adb('shell', 'pm', 'path', name).decode().strip()
        assert re.fullmatch(r'package:/data/app/[A-Za-z0-9_+/=~.\-]+/base.apk', path), path
        assert adb('shell', 'sha256sum', path[8:]).decode().split()[0] == expected[artifact]


def export(remote_root, label, flat=False):
    out = ev / label
    out.mkdir(exist_ok=False)
    records = []
    paths = adb('exec-out', 'run-as', 'com.saldovault.app', 'find', remote_root, '-type', 'f').decode('utf-8').splitlines()
    for remote in paths:
        rel = Path(remote).relative_to(remote_root)
        assert rel.parts and '..' not in rel.parts and not rel.is_absolute()
        if flat and not (rel.parts[0] == label or rel.name.startswith(label + '-')):
            continue
        raw = adb('exec-out', 'run-as', 'com.saldovault.app', 'cat', remote)
        dest = out / rel
        if dest.suffix == '.json':
            json.loads(raw)
        elif dest.suffix == '.png':
            with Image.open(io.BytesIO(raw)) as image:
                image.verify()
        elif dest.suffix in ('.txt', '.xml'):
            raw.decode('utf-8')
        else:
            raise AssertionError('Unexpected original type: ' + str(rel))
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(raw)
        records.append({'path': str(dest.relative_to(root)).replace('\\', '/'), 'sha256': hashlib.sha256(raw).hexdigest(), 'bytes': len(raw)})
    assert records
    (out / 'manifest.json').write_text(json.dumps(records, indent=2) + '\n', encoding='utf-8')


def run(label, selected, remote=None, flat=False, args=()):
    identity()
    admission = offline()
    assert re.fullmatch('[a-z0-9-]{1,24}', label) and len(selected) == len(set(selected))
    log, summary = ev / (label + '.log'), ev / (label + '.json')
    assert not log.exists() and not summary.exists() and not (ev / label).exists()
    store(label + '-admission.json', admission)
    errors = []
    try:
        with log.open('xb') as stream:
            # Let fixture finally/After finish; do not kill or replay a mutating case.
            result = subprocess.run(prefix + ['shell', 'am', 'instrument', '-w', '-r', '-e', 'evaluationLabel', label, *args, '-e', 'class', ','.join(package + x for x in selected), 'com.saldovault.app.test/com.saldovault.app.VaultTestRunner'], stdout=stream, stderr=subprocess.STDOUT)
        subprocess.run([sys.executable, 'scripts/summarize_android.py', str(log), '--output', str(summary)], cwd=root, check=True)
        record = json.loads(summary.read_text(encoding='utf-8'))
        assert result.returncode == 0 and record['expected'] == len(selected) and record['completed_cases'] == len(selected) and record['all_passed'], record
        assert {x['test'] for x in record['cases']} == {package + x for x in selected}, record
    except BaseException as error:
        errors.append(error)
    if remote is not None:
        try:
            identity()
            export(remote if flat else remote + '/' + label, label, flat)
        except BaseException as error:
            errors.append(error)
    if errors:
        for secondary in errors[1:]:
            errors[0].add_note('Evidence export/cleanup failure: ' + repr(secondary))
        raise errors[0]
    print(label, 'PASS', len(selected), flush=True)


def wallet(label):
    run(label, ['LocalizationWalletPhase#captureCurrentWalletReadOnly'])
    raw = adb('exec-out', 'run-as', 'com.saldovault.app', 'cat', 'files/qa-f02-' + label + '-wallet.json')
    data = json.loads(raw)
    path = ev / (label + '-wallet.json')
    assert not path.exists()
    path.write_bytes(raw)
    reference = json.loads((ev / 'audit-context17-normal/context/before.json').read_text(encoding='utf-8'))
    assert data['fingerprint'] == reference['fingerprint'] == fingerprint
    assert data['documents'] == reference['documents']
    tables = {x['table']: x for x in json.loads(data['financialRows'])}
    accounts = [[x['id'], x['name'], x['currency'], x['type'], '1' if x['archived'] else '0'] for x in reference['accounts']]
    entries, postings = [], []
    for entry in reference['entries']:
        x = entry['journal']
        entries.append([x['id'], x['key'], x['kind'], str(x['at']), x['note'], x.get('fxId'), x.get('evidenceId'), x.get('reversesId')])
        postings.extend([[None if x.get(c) is None else str(x[c]) for c in tables['postings']['columns']] for x in entry['rawPostings']])
    for name, columns, expected in [('accounts', ['id', 'name', 'currency', 'type', 'archived'], accounts), ('entries', ['id', 'idempotencyKey', 'kind', 'occurredAt', 'note', 'fxId', 'evidenceId', 'reversesId'], entries), ('postings', ['id', 'entryId', 'accountId', 'signedMinor', 'currency', 'categoryId'], postings)]:
        assert tables[name]['columns'] == columns and tables[name]['rows'] == sorted(expected, key=lambda x: x[0])
    assert set(tables) == {'accounts', 'entries', 'postings'}
    return data


def main():
    pins = json.loads(pinfile.read_text(encoding='utf-8'))
    bindings(pins)
    before = snapshot()
    assert before['wm'] == {'size': 'Physical size: 540x1200', 'density': 'Physical density: 210', 'user-rotation': 'free', 'fixed-to-user-rotation': 'default'}, before
    assert before['system']['font_scale'] == {'exists': True, 'value': '1.0'}
    assert before['secure']['enabled_accessibility_services']['value'] in (None, '', 'null')
    assert before['secure']['accessibility_enabled']['value'] in (None, '0')
    store('f03-integration-environment-before03.json', before)
    original, primary, cleanup = None, None, []
    try:
        original = wallet('f03-wallet-before03')
        run('f03-fx-private03', [name + '#' + method for name, methods in fx.items() for method in methods])
        assert wallet('f03-wallet-fxafter03') == original
        for font, suffix in [('1.0', 'normal03'), ('2.0', 'large03')]:
            bindings(pins)
            mutate('settings', 'put', 'system', 'font_scale', font)
            assert adb('shell', 'settings', 'get', 'system', 'font_scale').decode().strip() == font
            store('f03-profile-' + suffix + '.json', snapshot())
            for name, selected, remote, flat in ui_cases:
                run('f03-' + name + '-' + suffix, selected, remote, flat)
            run('f03-category-' + suffix, ['CategoryJourneyTest#captureExistingCategoryPageInFourModes'], 'files/qa-f14', args=('-e', 'f14OwnedAvd', avd))
    except BaseException as error:
        primary = error
    finally:
        def attempt(name, action):
            try:
                return action()
            except BaseException as error:
                cleanup.append({'action': name, 'failure': repr(error)})
                return None
        for command in [('wm', 'size', 'reset'), ('wm', 'density', 'reset'), ('wm', 'user-rotation', 'free'), ('wm', 'fixed-to-user-rotation', 'default')]:
            attempt('restore ' + ' '.join(command), lambda c=command: mutate(*c))
        for name, row in before['system'].items():
            attempt('restore ' + name, lambda n=name, r=row: mutate('settings ' + ('put system ' + n + ' ' + shlex.quote(r['value']) if r['exists'] else 'delete system ' + n)))
        after_wallet = attempt('independent final raw-wallet readback', lambda: wallet('f03-wallet-after03'))
        if original is not None and after_wallet != original:
            cleanup.append({'action': 'full raw wallet', 'failure': 'Before/after JSON differs; no wallet replay attempted'})
        attempt('final frozen/installed bindings', lambda: bindings(pins))
        after = attempt('final full OS readback', snapshot)
        if after != before:
            cleanup.append({'action': 'full OS', 'failure': 'Original OS snapshot differs; network/permissions/reader were never toggled'})
        attempt('restoration receipt', lambda: store('f03-integration-environment-restored03.json', {'before': before, 'after': after, 'matchesOriginal': before == after, 'walletExactlyRestored': original is not None and after_wallet == original, 'primaryFailure': repr(primary) if primary else None, 'cleanupErrors': cleanup}))
    if primary is not None:
        for error in cleanup:
            primary.add_note(str(error))
        raise primary
    assert not cleanup, cleanup


if __name__ == '__main__':
    main()
