"""Prepared UX-F18 copied baseline and expected-red only; root owns live execution."""
import sys
if sys.flags.optimize:
    raise SystemExit('QA assertions require normal Python')
sys.dont_write_bytecode = True

from pathlib import Path
import hashlib
import io
import json
import re
import subprocess
import time
import types

ROOT = Path('D:/_Personal_Apps/SaldoVault/worktrees/compact-native-navigation')
EV = ROOT / 'docs/evidence/compact-native'
HELPER = Path('D:/_Personal_Apps/SaldoVault/artifacts/compact-f03-native03.py')
HELPER_SHA = '47c2bc7500b1cf68fdb03e11a812a41f6d1d4fe4449ab6500ee1804e7b7ab8d6'
ACTIVITY_HELPER = Path('D:/_Personal_Apps/SaldoVault/artifacts/compact-statistics-native13.py')
ACTIVITY_HELPER_SHA = '27ca2184799dc2720fc84b03b3c721e9d5b21ca115bd9c6aab1b49a4af7008b2'
REFERENCE = EV / 'f03-read-wallet-post10-wallet.json'
REFERENCE_SHA = 'f0712a1be3a9a441a73b9c99e76eda6eb1514fb9fb3a727604aab3688411a02a'
IDLE_ORIGINAL = EV / 'f03-statistics-controller-idle-activity13.txt'
IDLE_SHA = '554b126618d820bca48d57a3069315b8e4c76862fbcf5be42a0e6d258e7eea19'
ARCHIVE = EV / 'f18-baseline-controller02.py.txt'
PINFILE = EV / 'f18-integration-pins01.json'
PRODUCTION_APK = 'app/build/outputs/apk/debug/app-x86_64-debug.apk'
PRODUCTION_SHA = '1cc37c36500f74c1262ce13fbc1f2da0063055aff7428e874aad4fee46ef2b07'
EDITORS = 'app/src/main/java/com/saldovault/app/Editors.kt'
EDITORS_SHA = '2a1ff84016aab58e37857e88d5e139e1a95dfd78881e3ed83e9c68e8e0956ce0'
PRODUCER = 'app/src/androidTest/java/com/saldovault/app/F18GoalsPhase.kt'
BASELINE = 'F18GoalsPhase#captureGoalCardBaselineInFourModes'
RED = 'F18GoalsPhase#goalCardAmountsAndFundingStatesAreExplicitInFourModes'
WALLET = 'LocalizationWalletPhase#captureCurrentWalletReadOnly'
REMOTE = 'files/qa-f18-goals'
META = 'f18-baseline-native01'
GOALS = {'f18-base-normal01': BASELINE, 'f18-base-large01': BASELINE, 'f18-red-normal01': RED}
FONTS = {'f18-base-normal01': '1.0', 'f18-base-large01': '2.0', 'f18-red-normal01': '1.0'}
WALLETS = ['f18-wallet-before01', 'f18-wallet-normal01', 'f18-wallet-large01', 'f18-wallet-red01', 'f18-wallet-final01']
LABELS = [*GOALS, *WALLETS]
MODES = ['en-dark', 'en-light', 'ar-dark', 'ar-light']
CASES = ['partial', 'zero', 'full', 'underfunded', 'archived', 'huge', 'empty']
RED_TEXT = 'Target: \u206650 EGP\u2069'
RED_MARKER = 'partial-en-dark missing exact goal amount label 0: ' + RED_TEXT
PINS = None
TIMED_OUT = []


def frozen(path, sha, name):
    raw = path.read_bytes()
    assert hashlib.sha256(raw).hexdigest() == sha, ('Frozen helper changed', str(path))
    module = types.ModuleType(name)
    exec(compile(raw, str(path), 'exec'), module.__dict__)
    return module


# Importing these exact frozen files defines helpers only; neither main nor q.run executes.
q = frozen(HELPER, HELPER_SHA, 'f18_frozen_wallet_helpers01')
a = frozen(ACTIVITY_HELPER, ACTIVITY_HELPER_SHA, 'f18_frozen_activity_helpers01')
activity_state = a.activity_state


def identity():
    q.identity()
    assert q.prefix[1:] == ['-P', '5071', '-s', '127.0.0.1:18711']
    assert q.avd == 'SaldoVault_CompactEntry_API36'
    assert q.adb('shell', 'getprop', 'ro.hardware').strip() == b'ranchu'


def probe_activity(name):
    identity()
    raw = q.adb('shell', 'dumpsys', 'activity')
    with (EV / (name + '.txt')).open('xb') as stream:
        stream.write(raw)
    try:
        state = activity_state(raw)
    except BaseException as error:
        q.store(name + '.json', {'inactive': False, 'status': 'unknown_refuse', 'failure': repr(error),
                                 'activitySha256': hashlib.sha256(raw).hexdigest()})
        raise
    q.store(name + '.json', state)
    return state


def require_inactive(name):
    state = probe_activity(name)
    assert state['inactive'], ('Active or unknown native work; leave state intact', state)
    return state


def timeout_diagnostics(label, pid, budget, elapsed):
    record = {'hostAdbPid': pid, 'budgetSeconds': budget, 'elapsedSeconds': elapsed,
              'nativeStopped': False, 'activity': None, 'errors': []}
    for kind, command in [('activity', ('dumpsys', 'activity')), ('windows', ('dumpsys', 'window', 'windows'))]:
        try:
            identity()
            raw = q.adb('shell', *command)
            with (EV / (label + '-timeout-' + kind + '.txt')).open('xb') as stream:
                stream.write(raw)
            if kind == 'activity':
                record['activity'] = activity_state(raw)
        except BaseException as error:
            record['errors'].append({'diagnostic': kind, 'failure': repr(error)})
    q.store(label + '-timeout.json', record)
    return record


def classify_red(record, log, failure):
    selected = q.package + RED
    assert record['expected'] == record['completed_cases'] == record['failed'] == 1
    assert record['runner_completed'] is True and record['all_passed'] is False
    assert record['passed'] == record['skipped'] == 0
    assert record['cases'] == [{'test': selected, 'status_code': -2, 'passed': False}]
    assert len(re.findall(r'(?m)^INSTRUMENTATION_STATUS_CODE: -2\s*$', log)) == 1
    assert re.findall(r'(?m)^INSTRUMENTATION_CODE: (-?\d+)\s*$', log) == ['-1']
    assert re.search(r'Tests run: 1,\s+Failures: 1\s', log)
    assert not re.search(r'INSTRUMENTATION_(?:FAILED|ABORTED)|shortMsg=|Process crashed|Process crash|INSTRUMENTATION_STATUS_CODE: -1', log)
    stack = failure['failure']
    assert stack.startswith('java.lang.AssertionError:') and RED_MARKER in stack and RED_MARKER in log
    assert 'assertExists' in stack and "Expected exactly '1' node but could not find any node" in stack
    assert 'com.saldovault.app.F18GoalsPhase.contract(' in stack
    for emitted in (stack, log):
        assert not re.search(r'Suppressed:|Caused by:|TimeoutException|timed out|unsafe native geometry|clipped text', emitted, re.I), 'Unexpected native failure or cleanup cause'
    assert len(re.findall(r'(?m)^java\.lang\.AssertionError:', stack)) == 1
    rows = failure['observations']
    labels = [row for row in rows if 'requiredLabel' in row]
    assert labels == [{'case': 'partial-en-dark', 'requiredLabel': RED_TEXT, 'present': False}]
    assert [row['case'] for row in rows if 'copiedGoals' in row] == ['partial-en-dark']
    return {'classification': 'expected_missing_target_label_red', 'nativePassed': False,
            'selected': selected, 'firstCase': 'partial-en-dark', 'missingExactLabel': RED_TEXT,
            'assertionMarker': RED_MARKER, 'runnerCompleted': True, 'failedSelectedMethods': 1}


def bounded_run(label, selected, remote=None, flat=False, args=()):
    expected = GOALS.get(label, WALLET if label in WALLETS else None)
    assert expected is not None and selected == [expected]
    assert re.fullmatch('[a-z0-9-]{1,24}', label) and not flat and not args
    assert remote == (REMOTE if label in GOALS else None)
    require_inactive(label + '-idle-before')
    q.bindings(PINS)
    admission = q.offline()
    log, summary = EV / (label + '.log'), EV / (label + '.json')
    assert not log.exists() and not summary.exists() and not (EV / label).exists()
    q.store(label + '-admission.json', admission)
    budget = 600 if label in GOALS else 120
    command = q.prefix + ['shell', 'am', 'instrument', '-w', '-r', '-e', 'evaluationLabel', label,
                          *(['-e', 'qaExpectedFontScale', FONTS[label]] if label in GOALS else []),
                          '-e', 'class', q.package + expected,
                          'com.saldovault.app.test/com.saldovault.app.VaultTestRunner']
    started, errors, record, code = time.monotonic(), [], None, None
    try:
        with log.open('xb') as stream:
            process = subprocess.Popen(command, stdout=stream, stderr=subprocess.STDOUT)
            try:
                code = process.wait(timeout=budget)
            except subprocess.TimeoutExpired as error:
                # Never kill the client or native fixture; ownership must be proved before restoration.
                TIMED_OUT.append(process)
                try:
                    timeout_diagnostics(label, process.pid, budget, time.monotonic() - started)
                except BaseException as diagnostic_error:
                    error.add_note('Timeout diagnostics could not finish: ' + repr(diagnostic_error))
                raise
        q.store(label + '-duration.json', {'budgetSeconds': budget, 'elapsedSeconds': time.monotonic() - started, 'returncode': code})
        require_inactive(label + '-idle-after')
        subprocess.run([sys.executable, '-B', 'scripts/summarize_android.py', str(log), '--output', str(summary)],
                       cwd=ROOT, check=True, timeout=30)
        record = json.loads(summary.read_text(encoding='utf-8'))
        assert code == 0
        assert record['expected'] == record['completed_cases'] == 1 and record['runner_completed'] is True
        assert len(record['cases']) == 1 and record['cases'][0]['test'] == q.package + expected
        if expected != RED:
            assert record['all_passed'] is True and record['passed'] == 1 and record['failed'] == record['skipped'] == 0
            assert record['cases'][0]['status_code'] == 0 and record['cases'][0]['passed'] is True
    except BaseException as error:
        errors.append(error)
    if remote is not None and not any(isinstance(error, subprocess.TimeoutExpired) for error in errors):
        try:
            require_inactive(label + '-idle-export')
            q.export(remote + '/' + label, label)
        except BaseException as error:
            errors.append(error)
    if errors:
        for secondary in errors[1:]:
            errors[0].add_note('Evidence export/cleanup failure: ' + repr(secondary))
        raise errors[0]
    if expected == RED:
        failure = json.loads((EV / label / 'failure.json').read_text(encoding='utf-8'))
        classified = classify_red(record, log.read_text(encoding='utf-8'), failure)
        q.store(label + '-expected-red.json', classified)
        print(label, 'EXPECTED RED (native test failed)', flush=True)
    else:
        if expected == WALLET:
            require_inactive(label + '-idle-readback')
        print(label, 'PASS', 1, flush=True)
    return record


q.run = bounded_run


def namespaces():
    nested = set()
    for label in LABELS:
        assert len(label) <= 24
        nested.update(label + suffix for suffix in ['', '.log', '.json', '-admission.json', '-duration.json',
            '-wallet.json', '-expected-red.json', '-idle-before.txt', '-idle-before.json', '-idle-after.txt',
            '-idle-after.json', '-idle-export.txt', '-idle-export.json', '-idle-readback.txt', '-idle-readback.json',
            '-font-idle.txt', '-font-idle.json', '-timeout-activity.txt', '-timeout-windows.txt', '-timeout.json'])
    outer = {META + suffix for suffix in ['-admission-idle.txt', '-admission-idle.json', '-remote-idle.txt', '-remote-idle.json',
        '-environment-before.json', '-environment-restored.json', '-baseline-packet.json', '-red-packet.json',
        '-final-idle.txt', '-final-idle.json', '-bindings-idle.txt', '-bindings-idle.json', '-os-idle.txt', '-os-idle.json',
        '-profile-normal.json', '-profile-large.json', '-profile-red.json']}
    assert not nested & outer
    return nested | outer


def verify_raw(raw):
    reference = json.loads(REFERENCE.read_text(encoding='utf-8'))
    assert raw['fingerprint'] == reference['fingerprint'] == q.fingerprint
    assert raw['documents'] == reference['documents'] and len(raw['documents']) == 14
    tables = {row['table']: row for row in json.loads(reference['financialRows'])}
    assert len(raw['accounts']) == 34 and len(raw['entries']) == 2
    accounts = [[row['id'], row['name'], row['currency'], row['type'], '1' if row['archived'] else '0'] for row in raw['accounts']]
    assert accounts == tables['accounts']['rows']
    entries, postings = [], []
    for row in raw['entries']:
        entry = row['rawEntry']
        entries.append([None if entry[name] is None else str(entry[name]) for name in tables['entries']['columns']])
        postings.extend([[None if posting[name] is None else str(posting[name]) for name in tables['postings']['columns']] for posting in row['rawPostings']])
        journal = row['journal']
        assert (journal['id'], journal['key'], journal['kind'], journal['at'], journal['note']) == (entry['id'], entry['idempotencyKey'], entry['kind'], entry['occurredAt'], entry['note'])
        for journal_key, entry_key in [('fx', 'fxId'), ('evidence', 'evidenceId'), ('reverses', 'reversesId')]:
            assert journal.get(journal_key) == entry[entry_key]
        expected_postings = [{'account': p['accountId'], 'minor': p['signedMinor'], 'currency': p['currency'],
                              **({'category': p['categoryId']} if p['categoryId'] is not None else {})} for p in row['rawPostings']]
        assert sorted(journal['postings'], key=lambda p: p['account']) == sorted(expected_postings, key=lambda p: p['account'])
    assert entries == tables['entries']['rows']
    assert len(postings) == 4 and sorted(postings) == tables['postings']['rows']


def verify_fixture(row, before, font):
    name = row['case'].split('-')[0]
    assert name in CASES
    for field in ['expectedFontScale', 'actualContextFontScale', 'actualActivityFontScale']:
        assert row[field] == float(font)
    assert row['actualOriginalBankBalance'] == 8750
    assert row['sourcePhase'] == 'copied presentation, no persistence claim'
    assert row['hypotheticalCopiedExpense'] is (name == 'underfunded')
    assert row['copiedBankBalance'] == (4000 if name == 'underfunded' else 8750)
    bank = next(account['id'] for account in before['accounts'] if account['name'] == 'Compact bank')
    goal = {'name': 'F18 ' + name, 'target': 9223372036854775807 if name == 'huge' else 5000,
            'allocated': 1250 if name == 'partial' else 5000 if name in ['full', 'underfunded', 'archived'] else 0,
            'currency': 'EGP', 'account': bank, 'archived': name == 'archived'}
    assert row['copiedGoals'] == ([] if name == 'empty' else [goal])
    expected = json.loads(json.dumps([entry['journal'] for entry in before['entries']]))
    if name == 'underfunded':
        expense = next(entry for entry in expected if entry['kind'] == 'EXPENSE')
        expense['postings'] = [{'account': bank, 'minor': -6000, 'currency': 'EGP'},
                               {'account': 'food:EGP', 'minor': 6000, 'currency': 'EGP', 'category': 'food:EGP'}]
    def normalized(entries):
        return {entry['id']: dict(entry, postings=sorted(entry['postings'], key=lambda posting: posting['account'])) for entry in entries}
    assert len(row['copiedEntries']) == 2 and normalized(row['copiedEntries']) == normalized(expected)


def verify_exports(label, font, red=False):
    assert label in GOALS and font == FONTS[label] and red is (GOALS[label] == RED)
    folder = EV / label
    manifest = json.loads((folder / 'manifest.json').read_text(encoding='utf-8'))
    files = {str(path.relative_to(folder)).replace('\\', '/'): path for path in folder.rglob('*') if path.is_file() and path.name != 'manifest.json'}
    assert len(manifest) == len(files) and len({row['path'] for row in manifest}) == len(manifest)
    assert {(ROOT / row['path']).resolve() for row in manifest} == {path.resolve() for path in files.values()}
    for row in manifest:
        path = (ROOT / row['path']).resolve()
        assert path.is_relative_to(folder.resolve()) and path.is_file()
        raw = path.read_bytes()
        assert len(raw) == row['bytes'] and hashlib.sha256(raw).hexdigest() == row['sha256']
        assert str(path.relative_to(folder.resolve())).replace('\\', '/') in files
        if path.suffix == '.png':
            assert raw.startswith(b'\x89PNG\r\n\x1a\n')
            with q.Image.open(io.BytesIO(raw)) as image:
                assert image.format == 'PNG' and image.size == (540, 1200)
                image.verify()
        else:
            assert path.suffix == '.json'
            json.loads(raw)
    preimage = json.loads((folder / 'preimage.json').read_text(encoding='utf-8'))
    before = json.loads((folder / 'before.json').read_text(encoding='utf-8'))
    guard = json.loads((folder / 'guard.json').read_text(encoding='utf-8'))
    assert preimage['evaluationLabel'] == label and preimage['fontScale'] == float(font) and preimage['redContract'] is red
    assert preimage['expectedFontScale'] == preimage['actualContextFontScale'] == float(font)
    assert preimage['sourcePhase'] == 'copied presentation, no persistence claim'
    assert preimage['appearanceMutation'] is False and preimage['financialMutation'] is False
    assert preimage['originalBankBalance'] == 8750 and preimage['rawWallet'] == before
    verify_raw(before)
    assert guard['rawRowsUnchanged'] is True and guard['checkedBeforeActivityClose'] is True
    assert guard['beforeFingerprint'] == q.fingerprint and guard['after'] == before
    if red:
        assert set(files) == {'before.json', 'preimage.json', 'guard.json', 'failure.json', 'failure.png', 'partial-en-dark-before.png'}
        assert 'observations.json' not in files and 'failure.json' in files and 'failure.png' in files
        assert 'partial-en-dark-before.png' in files
        failure = json.loads((folder / 'failure.json').read_text(encoding='utf-8'))
        copied = [row for row in failure['observations'] if 'copiedGoals' in row]
        assert len(copied) == 1
        verify_fixture(copied[0], before, font)
        return classify_red(json.loads((EV / (label + '.json')).read_text(encoding='utf-8')),
                            (EV / (label + '.log')).read_text(encoding='utf-8'), failure)
    assert 'failure.json' not in files and 'failure.png' not in files
    result = json.loads((folder / 'observations.json').read_text(encoding='utf-8'))
    assert result['sourcePhase'] == 'copied presentation, no persistence claim'
    rows = result['observations']
    identities = [case + '-' + mode for mode in MODES for case in CASES]
    copied = [row for row in rows if 'copiedGoals' in row]
    assert [row['case'] for row in copied] == identities and len(copied) == 28
    for row in copied:
        verify_fixture(row, before, font)
    labels = [row for row in rows if 'requiredLabel' in row]
    assert len(labels) == 72
    for identity_name in identities:
        name = identity_name.split('-')[0]
        mode = identity_name[len(name) + 1:]
        actual = [row for row in labels if row['case'] == identity_name]
        target = '92233720368547758.07' if name == 'huge' else '50'
        allocated = '12.5' if name == 'partial' else '50' if name in ['full', 'underfunded', 'archived'] else '0'
        remaining = '37.5' if name == 'partial' else '0' if name in ['full', 'underfunded', 'archived'] else target
        prefixes = ['الهدف: ', 'مدخرات مخصصة: ', 'المتبقي للتخصيص: '] if mode.startswith('ar-') else ['Target: ', 'Allocated existing savings: ', 'Remaining to allocate: ']
        expected = [prefix + '\u2066' + number + ' EGP\u2069' for prefix, number in zip(prefixes, [target, allocated, remaining])]
        assert [row['requiredLabel'] for row in actual] == ([] if name == 'empty' else expected)
        assert all(type(row['present']) is bool for row in actual)
        assert identity_name + '-before.png' in files
        paint = [row for row in rows if row.get('case', '').startswith(identity_name + '-text-')]
        assert paint
        for row in paint:
            for field in ['expectedFontScale', 'actualContextFontScale', 'actualActivityFontScale', 'actualPaintFontScale']:
                assert row[field] == float(font)
            assert row['complete'] is True and row['activityFocused'] is True and row['isPlaced'] is True
            assert row['activityImeVisible'] is False and row['ime'] == [] and row['touchClearOfIme'] is True
            assert type(row['fullTextPaint']) is bool
            assert row['case'] + '.png' in files
    ratios = [row for row in rows if 'unlabeledRatioPresent' in row]
    assert len(ratios) == 24 and {row['case'] for row in ratios} == {identity_name for identity_name in identities if not identity_name.startswith('empty-')}
    assert all(row['unlabeledRatioPresent'] is True for row in ratios)
    paint_names = [row['case'] + '.png' for row in rows if 'fullTextPaint' in row]
    assert len(paint_names) == len(set(paint_names))
    assert set(files) == {'before.json', 'preimage.json', 'guard.json', 'observations.json',
                          *(identity_name + '-before.png' for identity_name in identities), *paint_names}
    return {'fontScale': float(font), 'modes': 4, 'copiedStates': 28, 'rawWalletUnchanged': True,
            'missingDesiredLabels': sum(not row['present'] for row in labels),
            'incompletePaintObservations': sum(not row['fullTextPaint'] for row in rows if 'fullTextPaint' in row),
            'nativeGeometryVerified': True, 'persistenceQualified': False}


def change_font(label, font, before, suffix):
    require_inactive(label + '-font-idle')
    q.bindings(PINS)
    q.mutate('settings', 'put', 'system', 'font_scale', font)
    assert q.adb('shell', 'settings', 'get', 'system', 'font_scale').decode().strip() == font
    profile = q.snapshot()
    expected = json.loads(json.dumps(before))
    expected['system']['font_scale'] = {'exists': True, 'value': font}
    assert profile == expected
    q.store(META + '-profile-' + suffix + '.json', profile)


def restore(before, original, reference, primary):
    cleanup, after_wallet, after = [], None, None
    def attempt(name, action):
        try:
            return action()
        except BaseException as error:
            cleanup.append({'action': name, 'failure': repr(error)})
            return None
    released = attempt('prove native inactive before owned font restoration', lambda: require_inactive(META + '-final-idle'))
    if released is not None:
        row = before['system']['font_scale']
        attempt('restore only exact original font row', lambda: q.mutate('settings', 'put', 'system', 'font_scale', row['value']) if row['exists'] else q.mutate('settings', 'delete', 'system', 'font_scale'))
        after_wallet = attempt('independent final full raw SQL wallet', lambda: q.wallet(WALLETS[4]))
        if original is None or after_wallet != original or after_wallet != reference:
            cleanup.append({'action': 'full original wallet', 'failure': 'Unverified or different; no financial restoration/replay attempted'})
        released_bindings = attempt('prove native inactive before final bindings', lambda: require_inactive(META + '-bindings-idle'))
        if released_bindings is not None:
            attempt('final source and installed APK bindings', lambda: q.bindings(PINS))
        released_os = attempt('prove native inactive before full OS readback', lambda: require_inactive(META + '-os-idle'))
        if released_os is not None:
            after = attempt('exact full OS snapshot', q.snapshot)
        if after != before:
            cleanup.append({'action': 'exact full OS', 'failure': 'Before/after differs or readback failed'})
    return {'before': before, 'after': after, 'matchesOriginal': None if after is None else after == before,
        'fontRestorationAttempted': released is not None,
        'walletExactlyRestored': None if after_wallet is None else original is not None and after_wallet == original == reference,
        'restorationStatus': 'unverified_active_or_unknown_native_left_intact' if released is None else 'verified' if not cleanup else 'failed_or_unverified',
        'nativeStopped': False, 'timedOutHostAdbPids': [process.pid for process in TIMED_OUT],
        'primaryFailure': repr(primary) if primary else None, 'cleanupErrors': cleanup}


def main():
    global PINS
    assert Path(__file__).read_bytes() == ARCHIVE.read_bytes()
    assert hashlib.sha256(REFERENCE.read_bytes()).hexdigest() == REFERENCE_SHA
    assert hashlib.sha256(IDLE_ORIGINAL.read_bytes()).hexdigest() == IDLE_SHA and activity_state(IDLE_ORIGINAL.read_bytes())['inactive']
    for name in namespaces():
        assert not (EV / name).exists(), ('Refuse reused evidence namespace', name)
    PINS = json.loads(PINFILE.read_text(encoding='utf-8'))
    files = {row['path']: row['sha256'] for row in PINS['files']}
    assert len(files) == len(PINS['files']) == 299
    assert {PRODUCER, PRODUCTION_APK, EDITORS,
            'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'} <= files.keys()
    assert files[PRODUCTION_APK] == PRODUCTION_SHA and files[EDITORS] == EDITORS_SHA
    require_inactive(META + '-admission-idle')
    q.bindings(PINS)
    before = q.snapshot()
    assert before['wm'] == {'size': 'Physical size: 540x1200', 'density': 'Physical density: 210', 'user-rotation': 'free', 'fixed-to-user-rotation': 'default'}
    assert before['system']['font_scale'] == {'exists': True, 'value': '1.0'}
    assert before['secure']['enabled_accessibility_services']['value'] in (None, '', 'null')
    assert before['secure']['accessibility_enabled']['value'] in (None, '0')
    assert before['secure']['touch_exploration_enabled']['value'] in (None, '0')
    require_inactive(META + '-remote-idle')
    for label in GOALS:
        q.adb('shell', 'run-as', 'com.saldovault.app', 'test', '!', '-e', REMOTE + '/' + label)
    for label in WALLETS:
        q.adb('shell', 'run-as', 'com.saldovault.app', 'test', '!', '-e', 'files/qa-f02-' + label + '-wallet.json')
    q.store(META + '-environment-before.json', before)
    reference = json.loads(REFERENCE.read_text(encoding='utf-8'))
    original, primary, cleanup, red_result = None, None, [], None
    baseline_results = []
    try:
        original = q.wallet(WALLETS[0])
        assert original == reference
        for font, suffix, label, wallet_label in [('1.0', 'normal', 'f18-base-normal01', WALLETS[1]), ('2.0', 'large', 'f18-base-large01', WALLETS[2])]:
            change_font(label, font, before, suffix)
            q.run(label, [BASELINE], REMOTE)
            baseline_results.append(verify_exports(label, font))
            assert q.wallet(wallet_label) == original
        q.store(META + '-baseline-packet.json', {'phase': 'copied_goal_baseline', 'nativeAllPassed': True,
            'results': baseline_results, 'sourcePinsFile': PINFILE.name, 'productionApkSha256': PRODUCTION_SHA})
        change_font('f18-red-normal01', '1.0', before, 'red')
        q.run('f18-red-normal01', [RED], REMOTE)
        red_result = verify_exports('f18-red-normal01', '1.0', True)
        assert q.wallet(WALLETS[3]) == original
    except BaseException as error:
        primary = error
    finally:
        restoration = restore(before, original, reference, primary)
        cleanup = restoration['cleanupErrors']
        try:
            q.store(META + '-environment-restored.json', restoration)
        except BaseException as error:
            cleanup.append({'action': 'restoration receipt', 'failure': repr(error)})
    if primary is not None:
        for error in cleanup:
            primary.add_note(str(error))
        raise primary
    assert not cleanup and red_result is not None and len(baseline_results) == 2, cleanup
    q.store(META + '-red-packet.json', {'phase': 'prechange_expected_red', 'nativeAllPassed': False,
        'result': red_result, 'restorationVerified': True, 'sourcePinsFile': PINFILE.name,
        'productionApkSha256': PRODUCTION_SHA, 'persistenceQualified': False})


def selftest():
    from contextlib import ExitStack, redirect_stdout
    from copy import deepcopy
    from tempfile import TemporaryDirectory
    from unittest.mock import Mock, patch

    def refuses(action):
        try:
            action()
        except (AssertionError, KeyError, ValueError, FileNotFoundError, UnicodeError):
            return
        raise AssertionError('Negative control admitted')

    def write_json(path, value):
        path.write_bytes((json.dumps(value, ensure_ascii=False) + '\n').encode('utf-8'))

    def raw_fixture():
        reference = json.loads(REFERENCE.read_text(encoding='utf-8'))
        tables = {row['table']: row for row in json.loads(reference['financialRows'])}
        accounts = [dict(zip(tables['accounts']['columns'], row)) for row in tables['accounts']['rows']]
        for account in accounts:
            account['archived'] = account['archived'] == '1'
        entries = []
        for row in tables['entries']['rows']:
            entry = dict(zip(tables['entries']['columns'], row))
            entry['occurredAt'] = int(entry['occurredAt'])
            postings = [dict(zip(tables['postings']['columns'], item)) for item in tables['postings']['rows'] if item[1] == entry['id']]
            for posting in postings:
                posting['signedMinor'] = int(posting['signedMinor'])
            journal = {'id': entry['id'], 'key': entry['idempotencyKey'], 'kind': entry['kind'], 'at': entry['occurredAt'], 'note': entry['note'],
                       'postings': [{'account': p['accountId'], 'minor': p['signedMinor'], 'currency': p['currency'],
                                     **({'category': p['categoryId']} if p['categoryId'] is not None else {})} for p in postings]}
            entries.append({'rawEntry': entry, 'rawPostings': postings, 'journal': journal})
        return {'fingerprint': reference['fingerprint'], 'accounts': accounts, 'entries': entries, 'documents': reference['documents']}

    def manifest(folder):
        records = []
        for path in folder.rglob('*'):
            if path.is_file() and path.name != 'manifest.json':
                raw = path.read_bytes()
                records.append({'path': str(path.relative_to(ROOT)).replace('\\', '/'), 'bytes': len(raw), 'sha256': hashlib.sha256(raw).hexdigest()})
        write_json(folder / 'manifest.json', records)

    raw = IDLE_ORIGINAL.read_bytes()
    assert hashlib.sha256(raw).hexdigest() == IDLE_SHA and activity_state(raw)['inactive']
    assert q.run is bounded_run and a.activity_state is activity_state
    assert q.run.__code__ is not a.q.run.__code__
    marker = b'  mForceBackgroundCheck=false'
    for control in [b'  Active instrumentation:\n    ActiveInstrumentation{abc com.saldovault.app.test/com.saldovault.app.VaultTestRunner finished=false}\n',
                    b'  Active instrumentation:\n    ActiveInstrumentation{abc foreign.test/foreign.Runner finished=false}\n',
                    b'  mActiveInstrumentation=ActiveInstrumentation{abc finished=true}\n']:
        assert not activity_state(raw.replace(marker, control + marker))['inactive']
    for bad in [b'Unknown command: instrumentation\n', raw[:raw.index(marker)], raw[raw.index(b'ACTIVITY MANAGER RUNNING PROCESSES'):], raw.replace(b'  UID states:\r\n', b'')]:
        refuses(lambda candidate=bad: activity_state(candidate))
    reserved = namespaces()
    for label in LABELS:
        for stage in ['idle-before', 'idle-after', 'idle-export', 'idle-readback', 'font-idle', 'timeout-activity', 'timeout-windows']:
            assert {label + '-' + stage + suffix for suffix in (['.txt'] if stage.startswith('timeout-') else ['.txt', '.json'])} <= reserved
    output = io.BytesIO()
    q.Image.new('RGB', (540, 1200), 'white').save(output, format='PNG')
    png = output.getvalue()
    record = {'expected': 1, 'completed_cases': 1, 'passed': 0, 'failed': 1, 'skipped': 0,
              'runner_completed': True, 'all_passed': False,
              'cases': [{'test': q.package + RED, 'status_code': -2, 'passed': False}]}
    stack = ('java.lang.AssertionError: ' + RED_MARKER + '\nFailed: assertExists.\n'
             "Reason: Expected exactly '1' node but could not find any node that satisfies: (Text = '[" + RED_TEXT + "]')\n"
             '\tat com.saldovault.app.F18GoalsPhase.contract(F18GoalsPhase.kt:250)\n')
    failure = {'failure': stack, 'observations': [{'case': 'partial-en-dark', 'copiedGoals': [{}]},
               {'case': 'partial-en-dark', 'requiredLabel': RED_TEXT, 'present': False}]}
    log = ('INSTRUMENTATION_STATUS: stack=' + stack + '\nINSTRUMENTATION_STATUS_CODE: -2\n'
           'FAILURES!!!\nTests run: 1,  Failures: 1\nINSTRUMENTATION_CODE: -1\n')
    assert classify_red(record, log, failure)['nativePassed'] is False
    for change in ['incomplete', 'extra-failure', 'wrong-method', 'passed', 'wrong-cause', 'suppressed', 'wrong-label', 'crash', 'wrong-status']:
        candidate, text, problem = deepcopy(record), log, deepcopy(failure)
        if change == 'incomplete': candidate['runner_completed'] = False
        if change == 'extra-failure': candidate['failed'] = 2
        if change == 'wrong-method': candidate['cases'][0]['test'] = q.package + BASELINE
        if change == 'passed': candidate['all_passed'] = True
        if change == 'wrong-cause': problem['failure'] = stack.replace('assertExists', 'assertDoesNotExist')
        if change == 'suppressed': problem['failure'] += '\nSuppressed: cleanup failed'
        if change == 'wrong-label': problem['observations'][1]['requiredLabel'] = 'wrong'
        if change == 'crash': text += 'INSTRUMENTATION_FAILED: Process crashed\n'
        if change == 'wrong-status': text = text.replace('STATUS_CODE: -2', 'STATUS_CODE: -1')
        refuses(lambda: classify_red(candidate, text, problem))
    for late_cause in ['\tSuppressed: java.lang.RuntimeException: ActivityScenario.close failed',
                       '\tSuppressed: java.util.concurrent.TimeoutException: cleanup timed out']:
        late_log = log.replace('\nINSTRUMENTATION_STATUS_CODE:', '\n' + late_cause + '\nINSTRUMENTATION_STATUS_CODE:')
        assert failure['failure'] == stack and late_cause not in failure['failure']
        try:
            classify_red(record, late_log, failure)
        except AssertionError as error:
            assert str(error) == 'Unexpected native failure or cleanup cause'
        else:
            raise AssertionError('Log-only cleanup failure admitted as expected red')
    assert classify_red(record, log, failure)['nativePassed'] is False

    with patch.object(q, 'adb', side_effect=AssertionError('Selftest must never use ADB')) as adb_guard:
        with TemporaryDirectory() as temp, ExitStack() as patches:
            temporary = Path(temp)
            patches.enter_context(patch(__name__ + '.ROOT', temporary))
            patches.enter_context(patch(__name__ + '.EV', temporary / 'evidence'))
            EV.mkdir()
            wallet_raw = raw_fixture()
            verify_raw(wallet_raw)
            invalid = deepcopy(wallet_raw);invalid['entries'][0]['rawPostings'][0]['id'] += '-changed'
            refuses(lambda: verify_raw(invalid))
            label = 'f18-base-normal01'
            folder = EV / label;folder.mkdir()
            write_json(folder / 'before.json', wallet_raw)
            write_json(folder / 'guard.json', {'rawRowsUnchanged': True, 'checkedBeforeActivityClose': True,
                                              'beforeFingerprint': q.fingerprint, 'after': wallet_raw})
            preimage = {'evaluationLabel': label, 'fontScale': 1.0, 'expectedFontScale': 1.0, 'actualContextFontScale': 1.0, 'redContract': False,
                        'sourcePhase': 'copied presentation, no persistence claim', 'appearanceMutation': False,
                        'financialMutation': False, 'originalBankBalance': 8750, 'rawWallet': wallet_raw}
            write_json(folder / 'preimage.json', preimage)
            rows = []
            for mode in MODES:
                for case in CASES:
                    name = case + '-' + mode
                    bank = next(account['id'] for account in wallet_raw['accounts'] if account['name'] == 'Compact bank')
                    goal = {'name': 'F18 ' + case, 'target': 9223372036854775807 if case == 'huge' else 5000,
                            'allocated': 1250 if case == 'partial' else 5000 if case in ['full', 'underfunded', 'archived'] else 0,
                            'currency': 'EGP', 'account': bank, 'archived': case == 'archived'}
                    copied_entries = deepcopy([entry['journal'] for entry in wallet_raw['entries']])
                    if case == 'underfunded':
                        expense = next(entry for entry in copied_entries if entry['kind'] == 'EXPENSE')
                        expense['postings'] = [{'account': bank, 'minor': -6000, 'currency': 'EGP'},
                                               {'account': 'food:EGP', 'minor': 6000, 'currency': 'EGP', 'category': 'food:EGP'}]
                    rows.append({'case': name, 'sourcePhase': 'copied presentation, no persistence claim',
                                 'expectedFontScale': 1.0, 'actualContextFontScale': 1.0, 'actualActivityFontScale': 1.0,
                                 'actualOriginalBankBalance': 8750, 'hypotheticalCopiedExpense': case == 'underfunded',
                                 'copiedBankBalance': 4000 if case == 'underfunded' else 8750,
                                 'copiedGoals': [] if case == 'empty' else [goal], 'copiedEntries': copied_entries})
                    if case != 'empty':
                        target = '92233720368547758.07' if case == 'huge' else '50'
                        allocated = '12.5' if case == 'partial' else '50' if case in ['full', 'underfunded', 'archived'] else '0'
                        remaining = '37.5' if case == 'partial' else '0' if case in ['full', 'underfunded', 'archived'] else target
                        prefixes = ['الهدف: ', 'مدخرات مخصصة: ', 'المتبقي للتخصيص: '] if mode.startswith('ar-') else ['Target: ', 'Allocated existing savings: ', 'Remaining to allocate: ']
                        rows.extend({'case': name, 'requiredLabel': prefix + '\u2066' + number + ' EGP\u2069', 'present': False} for prefix, number in zip(prefixes, [target, allocated, remaining]))
                        rows.append({'case': name, 'unlabeledRatioPresent': True})
                    rows.append({'case': name + '-text-0', 'complete': True, 'activityFocused': True, 'isPlaced': True,
                                 'expectedFontScale': 1.0, 'actualContextFontScale': 1.0, 'actualActivityFontScale': 1.0, 'actualPaintFontScale': 1.0,
                                 'activityImeVisible': False, 'ime': [], 'touchClearOfIme': True, 'fullTextPaint': False})
                    (folder / (name + '-before.png')).write_bytes(png)
                    (folder / (name + '-text-0.png')).write_bytes(png)
            result = {'sourcePhase': 'copied presentation, no persistence claim', 'observations': rows}
            write_json(folder / 'observations.json', result);manifest(folder)
            qualified = verify_exports(label, '1.0')
            assert qualified['missingDesiredLabels'] == 72 and qualified['incompletePaintObservations'] == 28
            for change in ['wrong-font', 'wrong-case-font', 'wrong-paint-font', 'wrong-goal', 'missing-case', 'wrong-label', 'unsafe-geometry', 'false-guard', 'missing-original', 'fake-png', 'bad-hash']:
                candidate = deepcopy(result)
                if change == 'wrong-font':
                    value = deepcopy(preimage);value['fontScale'] = 2.0;write_json(folder / 'preimage.json', value)
                if change == 'missing-case': candidate['observations'] = [row for row in candidate['observations'] if row.get('case') != 'empty-ar-light']
                if change == 'wrong-case-font': next(row for row in candidate['observations'] if 'copiedGoals' in row)['actualActivityFontScale'] = 2.0
                if change == 'wrong-paint-font': next(row for row in candidate['observations'] if 'complete' in row)['actualPaintFontScale'] = 2.0
                if change == 'wrong-goal': next(row for row in candidate['observations'] if 'copiedGoals' in row)['copiedGoals'][0]['allocated'] = 1251
                if change == 'wrong-label': next(row for row in candidate['observations'] if 'requiredLabel' in row)['requiredLabel'] = 'wrong'
                if change == 'unsafe-geometry': next(row for row in candidate['observations'] if 'complete' in row)['complete'] = False
                if change == 'false-guard': write_json(folder / 'guard.json', {'rawRowsUnchanged': False})
                if change == 'missing-original': (folder / 'partial-en-dark-before.png').unlink()
                if change == 'fake-png': (folder / 'partial-en-dark-before.png').write_bytes(b'cat: no such file\n')
                write_json(folder / 'observations.json', candidate);manifest(folder)
                if change == 'bad-hash':
                    rows_manifest = json.loads((folder / 'manifest.json').read_text(encoding='utf-8'))
                    rows_manifest[0]['sha256'] = '0' * 64;write_json(folder / 'manifest.json', rows_manifest)
                refuses(lambda: verify_exports(label, '1.0'))
                write_json(folder / 'observations.json', result);write_json(folder / 'preimage.json', preimage)
                write_json(folder / 'guard.json', {'rawRowsUnchanged': True, 'checkedBeforeActivityClose': True,
                                                  'beforeFingerprint': q.fingerprint, 'after': wallet_raw})
                (folder / 'partial-en-dark-before.png').write_bytes(png);manifest(folder)
            red_folder = EV / 'f18-red-normal01';red_folder.mkdir()
            write_json(red_folder / 'before.json', wallet_raw)
            write_json(red_folder / 'guard.json', {'rawRowsUnchanged': True, 'checkedBeforeActivityClose': True,
                                                  'beforeFingerprint': q.fingerprint, 'after': wallet_raw})
            red_preimage = dict(preimage, evaluationLabel='f18-red-normal01', redContract=True)
            failure['observations'][0] = deepcopy(rows[0])
            write_json(red_folder / 'preimage.json', red_preimage);write_json(red_folder / 'failure.json', failure)
            (red_folder / 'failure.png').write_bytes(png);(red_folder / 'partial-en-dark-before.png').write_bytes(png)
            write_json(EV / 'f18-red-normal01.json', record);(EV / 'f18-red-normal01.log').write_bytes(log.encode('utf-8'));manifest(red_folder)
            assert verify_exports('f18-red-normal01', '1.0', True)['nativePassed'] is False
            (red_folder / 'failure.png').unlink();manifest(red_folder)
            refuses(lambda: verify_exports('f18-red-normal01', '1.0', True))

        for selected, label, remote, budget in [([BASELINE], 'f18-base-normal01', REMOTE, 600), ([WALLET], WALLETS[0], None, 120)]:
            with TemporaryDirectory() as temp, ExitStack() as patches:
                patches.enter_context(patch(__name__ + '.EV', Path(temp)))
                patches.enter_context(patch.object(q, 'ev', Path(temp)))
                patches.enter_context(patch.object(q, 'bindings'))
                patches.enter_context(patch.object(q, 'offline', return_value={}))
                export = patches.enter_context(patch.object(q, 'export'))
                patches.enter_context(patch(__name__ + '.require_inactive'))
                diagnostics = patches.enter_context(patch(__name__ + '.timeout_diagnostics'))
                spawn = patches.enter_context(patch(__name__ + '.subprocess.Popen'))
                process = Mock(pid=12345);process.wait.side_effect = subprocess.TimeoutExpired('mock instrumentation', budget);spawn.return_value = process
                if selected == [WALLET]: diagnostics.side_effect = OSError('mock diagnostic failure')
                try:
                    bounded_run(label, selected, remote)
                except subprocess.TimeoutExpired as error:
                    if selected == [WALLET]: assert any('Timeout diagnostics could not finish' in note for note in error.__notes__)
                else:
                    raise AssertionError('Timeout was lost')
                process.wait.assert_called_once_with(timeout=budget)
                process.kill.assert_not_called();process.terminate.assert_not_called();export.assert_not_called();diagnostics.assert_called_once()
                assert diagnostics.call_args.args[:3] == (label, 12345, budget)
        for selected, label, remote in [([BASELINE], 'f18-base-normal01', REMOTE), ([BASELINE], 'f18-base-large01', REMOTE), ([RED], 'f18-red-normal01', REMOTE), ([WALLET], WALLETS[0], None)]:
            with TemporaryDirectory() as temp, ExitStack() as patches:
                patches.enter_context(patch(__name__ + '.EV', Path(temp)))
                patches.enter_context(patch.object(q, 'ev', Path(temp)))
                patches.enter_context(patch.object(q, 'bindings'))
                patches.enter_context(patch.object(q, 'offline', return_value={}))
                inactive = patches.enter_context(patch(__name__ + '.require_inactive'))
                def mock_export(remote_path, export_label):
                    assert remote_path == REMOTE + '/' + export_label and export_label == label
                    folder = EV / label;folder.mkdir()
                    write_json(folder / 'failure.json', failure)
                export = patches.enter_context(patch.object(q, 'export', side_effect=mock_export if selected == [RED] else None))
                def mock_spawn(command, stdout, stderr):
                    assert command[command.index('class') + 1] == q.package + selected[0]
                    assert command[-1] == 'com.saldovault.app.test/com.saldovault.app.VaultTestRunner'
                    if selected == [WALLET]:
                        assert 'qaExpectedFontScale' not in command
                    else:
                        assert command[command.index('qaExpectedFontScale') + 1] == FONTS[label]
                    stdout.write(log.encode('utf-8') if selected == [RED] else b'mocked completed native pass\n')
                    return Mock(pid=12346, wait=Mock(return_value=0))
                spawn = patches.enter_context(patch(__name__ + '.subprocess.Popen', side_effect=mock_spawn))
                def mock_summarize(command, **kwargs):
                    assert command[3] == str(EV / (label + '.log'))
                    summary = deepcopy(record)
                    if selected != [RED]:
                        summary.update(passed=1, failed=0, all_passed=True,
                                       cases=[{'test': q.package + selected[0], 'status_code': 0, 'passed': True}])
                    write_json(EV / (label + '.json'), summary)
                    return Mock(returncode=0)
                patches.enter_context(patch(__name__ + '.subprocess.run', side_effect=mock_summarize))
                with redirect_stdout(io.StringIO()):
                    actual = bounded_run(label, selected, remote)
                assert actual['all_passed'] is (selected != [RED])
                spawn.assert_called_once()
                assert inactive.call_args_list[0].args == (label + '-idle-before',)
                if selected == [WALLET]:
                    export.assert_not_called()
                    assert inactive.call_args_list[-1].args == (label + '-idle-readback',)
                else:
                    export.assert_called_once()
                    assert inactive.call_args_list[-1].args == (label + '-idle-export',)
        with patch(__name__ + '.subprocess.Popen') as spawn:
            for selected, label, remote, args in [([RED], 'f18-base-normal01', REMOTE, ()), ([BASELINE], 'foreign-label', REMOTE, ()),
                    ([WALLET], WALLETS[0], REMOTE, ()), ([BASELINE], 'f18-base-normal01', 'files/other', ()),
                    ([BASELINE], 'f18-base-normal01', REMOTE, ('-e', 'qaExpectedFontScale', '2.0'))]:
                refuses(lambda: bounded_run(label, selected, remote, args=args))
            spawn.assert_not_called()
        for failure_kind in [AssertionError('active'), ValueError('unknown')]:
            with patch(__name__ + '.require_inactive', side_effect=failure_kind), patch.object(q, 'mutate') as mutate, patch.object(q, 'wallet') as wallet, patch.object(q, 'bindings') as binding, patch.object(q, 'snapshot') as snapshot:
                restoration = restore({'system': {'font_scale': {'exists': True, 'value': '1.0'}}}, {}, {}, RuntimeError('primary'))
                assert restoration['restorationStatus'] == 'unverified_active_or_unknown_native_left_intact'
                assert restoration['fontRestorationAttempted'] is False and restoration['walletExactlyRestored'] is None
                assert restoration['primaryFailure'] == "RuntimeError('primary')"
                for action in [mutate, wallet, binding, snapshot]: action.assert_not_called()
        original_os = {'system': {'font_scale': {'exists': True, 'value': '1.0'}}, 'untouched': 'exact original'}
        for change in ['none', 'wallet-mismatch', 'os-mismatch', 'font-error']:
            with patch(__name__ + '.require_inactive', return_value={'inactive': True}) as inactive, patch.object(q, 'mutate') as mutate, patch.object(q, 'wallet', return_value={} if change != 'wallet-mismatch' else {'unexpected': True}) as wallet, patch.object(q, 'bindings') as binding, patch.object(q, 'snapshot', return_value=original_os if change != 'os-mismatch' else {'unexpected': True}) as snapshot:
                if change == 'font-error': mutate.side_effect = OSError('owned font write failed')
                restoration = restore(original_os, {}, {}, RuntimeError('primary'))
                mutate.assert_called_once_with('settings', 'put', 'system', 'font_scale', '1.0')
                wallet.assert_called_once_with(WALLETS[-1]);binding.assert_called_once_with(PINS);snapshot.assert_called_once_with()
                assert [call.args for call in inactive.call_args_list] == [(META + '-final-idle',), (META + '-bindings-idle',), (META + '-os-idle',)]
                assert restoration['primaryFailure'] == "RuntimeError('primary')"
                assert restoration['restorationStatus'] == ('verified' if change == 'none' else 'failed_or_unverified')
                assert restoration['walletExactlyRestored'] is (change != 'wallet-mismatch')
                assert restoration['matchesOriginal'] is (change != 'os-mismatch')
        adb_guard.assert_not_called()
    TIMED_OUT.clear()
    optimized = subprocess.run([sys.executable, '-O', '-B', __file__, '--self-test'], capture_output=True, timeout=20)
    assert optimized.returncode != 0 and b'QA assertions require normal Python' in optimized.stderr and not optimized.stdout
    print(json.dumps({'selftest': 'pass', 'observedIdle': True, 'busyNegativeControls': 3, 'malformedNegativeControls': 4,
        'baselineExportNegativeControls': 11, 'redClassifierNegativeControls': 11, 'logOnlyCleanupNegativeControls': 2, 'redMissingOriginalNegative': True,
        'rawPostingIdentityNegative': True, 'activeUnknownRestorationRefusals': 2, 'timeoutBudgets': [600, 120],
        'positiveClosedInvocations': 4, 'closedInvocationRefusals': 5, 'goalFontArgumentBound': True, 'walletArgumentsUnchanged': True,
        'exactFontOnlyRestorationPositive': True, 'restorationMismatchControls': 3,
        'timeoutTerminatesNative': False, 'diagnosticFailurePreservesTimeout': True, 'optimizedRefusal': True, 'adbInvocations': 0}))


if __name__ == '__main__':
    assert sys.argv[1:] in ([], ['--self-test'])
    if sys.argv[1:]:
        selftest()
    else:
        main()
