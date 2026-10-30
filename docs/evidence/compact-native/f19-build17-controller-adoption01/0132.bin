"""Closed UX-F18 green host controller; earlier candidate red remains historical."""
import sys
if sys.flags.optimize:
    raise SystemExit('QA assertions require normal Python')
sys.dont_write_bytecode = True

from pathlib import Path
import hashlib
import io
import json
import os
import re
import subprocess
import types

ROOT = Path('D:/_Personal_Apps/SaldoVault/worktrees/compact-native-navigation')
EV = ROOT / 'docs/evidence/compact-native'
BASE_HELPER = Path('D:/_Personal_Apps/SaldoVault/artifacts/compact-f18-baseline02.py')
BASE_SHA = '3aea348cccc4211062a237ba12de52ed084944e42e41bfdd86958cd7c838e020'
OLD_PINS = EV / 'f18-integration-pins01.json'
OLD_PINS_SHA = '03cd04f1dd8c5a160b3e37bdd51343510d2c31bd7f9bfa376b368c1e86ce0116'
ARCHIVE = EV / 'f18-followup-controller04.py.txt'
EDITORS = 'app/src/main/java/com/saldovault/app/Editors.kt'
CANDIDATE_EDITORS_SHA = '6d1168f77a21857e176b7b316945c7f6d48d666b9889227d0fdc0b2a67c87616'
PRODUCER_SHA = 'cbc316ceca7a5d564771ae76faba05dac3456df49a63ec468d0c5bf857943b83'
GREEN_EDITORS_SHA = '49f36962b83e4b6c91eba81505f0f3485854ba85133df2bcfc912654454c6ccf'
RED = 'F18GoalsPhase#accountlessGoalsRequireFundingReviewInFourModes'
GREEN = 'F18GoalsPhase#goalCardAmountsAndFundingStatesAreExplicitInFourModes'
FIRST = 'accountless-full-en-dark'
RED_TEXT = 'Review funding'
RED_MARKER = FIRST + ' missing required accountless funding status: ' + RED_TEXT
MODES = ['en-dark', 'en-light', 'ar-dark', 'ar-light']
ORIGINAL_CASES = ['partial', 'zero', 'full', 'underfunded', 'archived', 'huge', 'empty']
ACCOUNTLESS = ['accountless-full', 'accountless-partial']
PINFILE = None
PIN_SHA = None
PINS = None
MODE = None


def digest(raw):
    return hashlib.sha256(raw).hexdigest()


raw = BASE_HELPER.read_bytes()
assert digest(raw) == BASE_SHA
b = types.ModuleType('f18_frozen_baseline02_followup01')
b.__file__ = str(BASE_HELPER)
exec(compile(raw, str(BASE_HELPER), 'exec'), b.__dict__)
q = b.q
original_bindings = q.bindings


def store(name, data):
    assert Path(name).name == name and name in namespaces(), ('Unreserved evidence output', name)
    with (EV / name).open('xb') as stream:
        stream.write((json.dumps(data, indent=2, ensure_ascii=False) + '\n').encode('utf-8'))
        stream.flush()
        os.fsync(stream.fileno())


def configure(mode, pin_sha):
    global MODE, PINFILE, PIN_SHA
    assert mode in ('candidate-red', 'green')
    assert re.fullmatch('[0-9a-f]{64}', pin_sha)
    MODE, PIN_SHA = mode, pin_sha
    red = mode == 'candidate-red'
    PINFILE = EV / ('f18-integration-pins02.json' if red else 'f18-integration-pins03.json')
    b.GOALS = {'f18-account-red01': RED} if red else {'f18-green-normal02': GREEN, 'f18-green-large02': GREEN}
    b.FONTS = {label: '2.0' if 'large' in label else '1.0' for label in b.GOALS}
    prefix, revision = ('f18-ar-wallet-', '01') if red else ('f18-gr-wallet-', '02')
    b.WALLETS = [prefix + name + revision for name in ['before', 'normal', 'large', 'spare', 'final']]
    b.LABELS = [*b.GOALS, *b.WALLETS]
    b.META = 'f18-account-native01' if red else 'f18-green-native02'
    b.RED, b.RED_TEXT, b.RED_MARKER = RED, RED_TEXT, RED_MARKER
    b.ROOT, b.EV, q.root, q.ev = ROOT, EV, ROOT, EV
    b.classify_red = classify_red
    q.bindings, q.store, q.run = bindings, store, bounded_run


def namespaces():
    return b.namespaces() | {b.META + '-followup-packet.json'}


def validate_pins():
    assert MODE in ('candidate-red', 'green')
    assert Path(__file__).read_bytes() == ARCHIVE.read_bytes(), 'Controller differs from immutable archive'
    assert digest(OLD_PINS.read_bytes()) == OLD_PINS_SHA
    assert digest(PINFILE.read_bytes()) == PIN_SHA, 'Immutable pinfile changed'
    pins = json.loads(PINFILE.read_text(encoding='utf-8'))
    rows = pins['files']
    files = {row['path']: row['sha256'] for row in rows}
    old_paths = {row['path'] for row in json.loads(OLD_PINS.read_text(encoding='utf-8'))['files']}
    assert len(old_paths) == 299
    assert len(rows) == len(files) == 299 and set(files) == old_paths, 'Incomplete or foreign frozen inputs'
    assert all(re.fullmatch('[0-9a-f]{64}', sha) for sha in files.values())
    expected_editor = CANDIDATE_EDITORS_SHA if MODE == 'candidate-red' else GREEN_EDITORS_SHA
    assert expected_editor is not None, 'Green disabled until a separate controller pins the built green Editors source'
    assert files[EDITORS] == expected_editor, 'Wrong production source for selected mode'
    assert files[b.PRODUCER] == PRODUCER_SHA, 'Wrong native producer source'
    assert {b.PRODUCER, b.PRODUCTION_APK, 'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'} <= files.keys()
    for relative, sha in files.items():
        path = (ROOT / relative).resolve()
        assert path.is_relative_to(ROOT.resolve()) and path.is_file()
        assert digest(path.read_bytes()) == sha, ('Frozen input changed', relative)
    return pins


def bindings(pins):
    current = validate_pins()
    assert current == pins == PINS, 'Invocation pins differ from admitted immutable pins'
    original_bindings(pins)


def require_clean_native_log(log):
    assert not re.search(r'Suppressed:|Caused by:|TimeoutException|timed out|unsafe native geometry|clipped text', log, re.I), 'Unexpected native failure or cleanup cause'


def bounded_run(label, selected, remote=None, flat=False, args=()):
    record = b.bounded_run(label, selected, remote, flat, args)
    # Native summaries omit late teardown failures; keep exports but refuse acceptance.
    require_clean_native_log((EV / (label + '.log')).read_text(encoding='utf-8'))
    return record


def classify_red(record, log, failure):
    assert record['expected'] == record['completed_cases'] == record['failed'] == 1
    assert record['runner_completed'] is True and record['all_passed'] is False
    assert record['passed'] == record['skipped'] == 0
    assert record['cases'] == [{'test': q.package + RED, 'status_code': -2, 'passed': False}]
    assert len(re.findall(r'(?m)^INSTRUMENTATION_STATUS_CODE: -2\s*$', log)) == 1
    assert re.findall(r'(?m)^INSTRUMENTATION_CODE: (-?\d+)\s*$', log) == ['-1']
    assert re.search(r'Tests run: 1,\s+Failures: 1\s', log)
    assert not re.search(r'INSTRUMENTATION_(?:FAILED|ABORTED)|shortMsg=|Process crash|INSTRUMENTATION_STATUS_CODE: -1', log)
    stack = failure['failure']
    assert stack.startswith('java.lang.AssertionError:') and RED_MARKER in stack and RED_MARKER in log
    assert 'assertExists' in stack and "Expected exactly '1' node but could not find any node" in stack
    assert 'com.saldovault.app.F18GoalsPhase.' in stack
    for emitted in (stack, log):
        require_clean_native_log(emitted)
    assert len(re.findall(r'(?m)^java\.lang\.AssertionError:', stack)) == 1
    rows = failure['observations']
    assert [row for row in rows if 'requiredStatus' in row] == [{'case': FIRST, 'requiredStatus': RED_TEXT, 'present': False}]
    assert [row['case'] for row in rows if 'copiedGoals' in row] == [FIRST]
    assert not [row for row in rows if any(field in row for field in ('requiredLabel', 'fullTextPaint', 'forbiddenText'))]
    return {'classification': 'expected_missing_accountless_funding_status_red', 'nativePassed': False,
            'selected': q.package + RED, 'firstCase': FIRST, 'missingExactStatus': RED_TEXT,
            'assertionMarker': RED_MARKER, 'runnerCompleted': True, 'failedSelectedMethods': 1}


def split_case(identity):
    mode = next(mode for mode in MODES if identity.endswith('-' + mode))
    return identity[:-len(mode) - 1], mode


def verify_fixture(row, before, font):
    from copy import deepcopy
    name, mode = split_case(row['case'])
    if name not in ACCOUNTLESS:
        b.verify_fixture(row, before, font)
        return
    expected_account = {'account': None} if name == 'accountless-full' else {}
    goal = row['copiedGoals'][0]
    assert len(row['copiedGoals']) == 1
    assert {key: value for key, value in goal.items() if key == 'account'} == expected_account
    normalized = deepcopy(row)
    original = 'full' if name == 'accountless-full' else 'partial'
    normalized['case'] = original + '-' + mode
    normalized['copiedGoals'][0]['name'] = 'F18 ' + original
    normalized['copiedGoals'][0]['account'] = next(account['id'] for account in before['accounts'] if account['name'] == 'Compact bank')
    assert goal['name'] == 'F18 ' + name
    b.verify_fixture(normalized, before, font)


def expected_labels(name, mode):
    target = '92233720368547758.07' if name == 'huge' else '50'
    allocated = '12.5' if name in ('partial', 'accountless-partial') else '50' if name in ('full', 'underfunded', 'archived', 'accountless-full') else '0'
    remaining = '37.5' if name in ('partial', 'accountless-partial') else '0' if allocated == '50' else target
    prefixes = ['الهدف: ', 'مدخرات مخصصة: ', 'المتبقي للتخصيص: '] if mode.startswith('ar-') else ['Target: ', 'Allocated existing savings: ', 'Remaining to allocate: ']
    return [] if name == 'empty' else [prefix + '\u2066' + number + ' EGP\u2069' for prefix, number in zip(prefixes, [target, allocated, remaining])]


def accountless_forbidden(mode):
    return ['مكتمل', 'جزئي', 'انخفضت المدخرات عن المخصصات. راجع التمويل.', 'Compact bank'] if mode.startswith('ar-') else ['Completed', 'Partial', 'Savings have fallen below your allocations. Review funding.', 'Compact bank']


def verify_green_rows(rows, before, font):
    identities = [case + '-' + mode for mode in MODES for case in ORIGINAL_CASES]
    identities += [case + '-' + mode for mode in MODES for case in ACCOUNTLESS]
    copied = [row for row in rows if 'copiedGoals' in row]
    assert [row['case'] for row in copied] == identities and len(copied) == 36
    for row in copied:
        verify_fixture(row, before, font)
    labels = [row for row in rows if 'requiredLabel' in row]
    assert len(labels) == 96
    paints = [row for row in rows if 'fullTextPaint' in row]
    assert paints and len({row['case'] for row in paints}) == len(paints)
    expected_pngs = set()
    for identity in identities:
        name, mode = split_case(identity)
        actual = [row for row in labels if row['case'] == identity]
        assert [row['requiredLabel'] for row in actual] == expected_labels(name, mode)
        assert all(row['present'] is True for row in actual)
        paint = [row for row in paints if row['case'].startswith(identity + '-text-')]
        assert paint
        assert [row['case'] for row in paint] == [identity + '-text-' + str(index) for index in range(len(paint))]
        for row in paint:
            assert all(row[field] == float(font) for field in ('expectedFontScale', 'actualContextFontScale', 'actualActivityFontScale', 'actualPaintFontScale'))
            assert all(row[field] is True for field in ('complete', 'activityFocused', 'isPlaced', 'touchClearOfIme', 'fullTextPaint'))
            assert row['activityImeVisible'] is False and row['ime'] == []
        texts = [row['text'] for row in paint]
        assert all(text in texts for text in expected_labels(name, mode))
        if name in ACCOUNTLESS:
            review = 'راجع التمويل' if mode.startswith('ar-') else RED_TEXT
            assert [row for row in rows if row.get('case') == identity and 'requiredStatus' in row] == [{'case': identity, 'requiredStatus': review, 'present': True}]
            forbidden = accountless_forbidden(mode)
            assert [row for row in rows if row.get('case') == identity and 'forbiddenText' in row] == [{'case': identity, 'forbiddenText': text, 'present': False} for text in forbidden]
            assert review in texts and all(text not in texts for text in forbidden)
        elif name not in ('empty', 'archived'):
            status = ('راجع التمويل' if name == 'underfunded' else 'مكتمل' if name == 'full' else 'جزئي') if mode.startswith('ar-') else ('Review funding' if name == 'underfunded' else 'Completed' if name == 'full' else 'Partial')
            assert status in texts
        expected_pngs.add(identity + '-before.png')
        expected_pngs.update(row['case'] + '.png' for row in paint)
    assert len([row for row in rows if 'requiredStatus' in row]) == 8
    assert len([row for row in rows if 'forbiddenText' in row]) == 32
    assert not [row for row in rows if 'unlabeledRatioPresent' in row]
    assert {row['case'] + '.png' for row in paints} <= expected_pngs
    return expected_pngs


def verify_exports(label, font, red=False):
    assert label in b.GOALS and font == b.FONTS[label] and red is (b.GOALS[label] == RED)
    folder = EV / label
    manifest = json.loads((folder / 'manifest.json').read_text(encoding='utf-8'))
    files = {path.relative_to(folder).as_posix(): path for path in folder.rglob('*') if path.is_file() and path.name != 'manifest.json'}
    assert len(manifest) == len(files) and len({row['path'] for row in manifest}) == len(manifest)
    assert {(ROOT / row['path']).resolve() for row in manifest} == {path.resolve() for path in files.values()}
    for row in manifest:
        path = (ROOT / row['path']).resolve()
        assert path.is_relative_to(folder.resolve()) and path.is_file()
        raw = path.read_bytes()
        assert len(raw) == row['bytes'] and digest(raw) == row['sha256']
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
    assert preimage['evaluationLabel'] == label and preimage['redContract'] is True
    assert all(preimage[field] == float(font) for field in ('fontScale', 'expectedFontScale', 'actualContextFontScale'))
    assert preimage['sourcePhase'] == 'copied presentation, no persistence claim'
    assert preimage['appearanceMutation'] is False and preimage['financialMutation'] is False
    assert preimage['originalBankBalance'] == 8750 and preimage['rawWallet'] == before
    b.verify_raw(before)
    assert guard['rawRowsUnchanged'] is True and guard['checkedBeforeActivityClose'] is True
    assert guard['beforeFingerprint'] == q.fingerprint and guard['after'] == before
    if red:
        assert set(files) == {'before.json', 'preimage.json', 'guard.json', 'failure.json', 'failure.png', FIRST + '-before.png'}
        failure = json.loads((folder / 'failure.json').read_text(encoding='utf-8'))
        copied = [row for row in failure['observations'] if 'copiedGoals' in row]
        assert len(copied) == 1
        verify_fixture(copied[0], before, font)
        return classify_red(json.loads((EV / (label + '.json')).read_text(encoding='utf-8')), (EV / (label + '.log')).read_text(encoding='utf-8'), failure)
    result = json.loads((folder / 'observations.json').read_text(encoding='utf-8'))
    assert result['sourcePhase'] == 'copied presentation, no persistence claim'
    expected_pngs = verify_green_rows(result['observations'], before, font)
    assert set(files) == {'before.json', 'preimage.json', 'guard.json', 'observations.json', *expected_pngs}
    return {'fontScale': float(font), 'modes': 4, 'copiedStates': 36, 'accountlessStates': 8,
            'exactAmountLabels': 96, 'nativeGeometryVerified': True, 'fullTextPaintVerified': True,
            'rawWalletUnchanged': True, 'persistenceQualified': False}


def main(mode, pin_sha):
    global PINS
    assert mode == 'green', 'Candidate red is historical; this controller admits green only'
    configure(mode, pin_sha)
    assert Path(__file__).read_bytes() == ARCHIVE.read_bytes()
    assert digest(b.REFERENCE.read_bytes()) == b.REFERENCE_SHA
    assert digest(b.IDLE_ORIGINAL.read_bytes()) == b.IDLE_SHA and b.activity_state(b.IDLE_ORIGINAL.read_bytes())['inactive']
    PINS = validate_pins()
    b.PINS = PINS
    for name in namespaces():
        assert not (EV / name).exists(), ('Refuse reused evidence namespace', name)
    b.require_inactive(b.META + '-admission-idle')
    bindings(PINS)
    before = q.snapshot()
    assert before['wm'] == {'size': 'Physical size: 540x1200', 'density': 'Physical density: 210', 'user-rotation': 'free', 'fixed-to-user-rotation': 'default'}
    assert before['system']['font_scale'] == {'exists': True, 'value': '1.0'}
    for key, values in [('enabled_accessibility_services', (None, '', 'null')), ('accessibility_enabled', (None, '0')), ('touch_exploration_enabled', (None, '0'))]:
        assert before['secure'][key]['value'] in values
    b.require_inactive(b.META + '-remote-idle')
    for label in b.GOALS:
        q.adb('shell', 'run-as', 'com.saldovault.app', 'test', '!', '-e', b.REMOTE + '/' + label)
    for label in b.WALLETS:
        q.adb('shell', 'run-as', 'com.saldovault.app', 'test', '!', '-e', 'files/qa-f02-' + label + '-wallet.json')
    store(b.META + '-environment-before.json', before)
    reference = json.loads(b.REFERENCE.read_text(encoding='utf-8'))
    original, primary, results, cleanup = None, None, [], []
    try:
        original = q.wallet(b.WALLETS[0])
        assert original == reference
        for index, (label, selected) in enumerate(b.GOALS.items()):
            font = b.FONTS[label]
            b.change_font(label, font, before, 'red' if mode == 'candidate-red' else 'large' if font == '2.0' else 'normal')
            q.run(label, [selected], b.REMOTE)
            results.append(verify_exports(label, font, mode == 'candidate-red'))
            assert q.wallet(b.WALLETS[index + 1]) == original
    except BaseException as error:
        primary = error
    finally:
        restoration = b.restore(before, original, reference, primary)
        cleanup = restoration['cleanupErrors']
        try:
            store(b.META + '-environment-restored.json', restoration)
        except BaseException as error:
            cleanup.append({'action': 'restoration receipt', 'failure': repr(error)})
    if primary is not None:
        for error in cleanup:
            primary.add_note(str(error))
        raise primary
    assert not cleanup and len(results) == len(b.GOALS), cleanup
    store(b.META + '-followup-packet.json', {'phase': mode, 'nativeAllPassed': mode == 'green',
        'results': results, 'restorationVerified': True, 'sourcePinsFile': PINFILE.name,
        'sourcePinsSha256': PIN_SHA, 'productionApkSha256': next(row['sha256'] for row in PINS['files'] if row['path'] == b.PRODUCTION_APK),
        'controllerSha256': digest(Path(__file__).read_bytes()), 'frozenBaselineHelperSha256': BASE_SHA,
        'persistenceQualified': False})


def selftest():
    from contextlib import ExitStack, redirect_stdout
    from copy import deepcopy
    from tempfile import TemporaryDirectory
    from unittest.mock import Mock, patch
    import runpy

    def refuses(action):
        try:
            action()
        except (AssertionError, KeyError, ValueError, StopIteration, FileNotFoundError):
            return
        raise AssertionError('Negative control admitted')

    inherited = subprocess.run([sys.executable, '-B', str(BASE_HELPER), '--self-test'], capture_output=True, timeout=60)
    assert inherited.returncode == 0, inherited.stderr.decode('utf-8')
    inherited_summary = json.loads(inherited.stdout)
    assert inherited_summary['adbInvocations'] == 0 and inherited_summary['selftest'] == 'pass'
    baseline = json.loads((EV / 'f18-base-normal01/before.json').read_text(encoding='utf-8'))
    b.verify_raw(baseline)
    original_names = {path.name for path in EV.iterdir() if path.name.startswith('f18-')}
    with patch.object(q, 'adb', side_effect=AssertionError('Selftest must never use ADB')) as adb_guard:
        configure('candidate-red', '1' * 64)
        reserved = namespaces()
        assert all(len(label) <= 24 and re.fullmatch('[a-z0-9-]+', label) for label in b.LABELS)
        refuses(lambda: main('candidate-red', '1' * 64))
        configure('green', '1' * 64)
        assert not reserved & namespaces() and not namespaces() & original_names
        refuses(lambda: configure('foreign', '1' * 64))
        refuses(lambda: configure('green', 'not-a-hash'))
        configure('candidate-red', '1' * 64)
        record = {'expected': 1, 'completed_cases': 1, 'passed': 0, 'failed': 1, 'skipped': 0,
                  'runner_completed': True, 'all_passed': False, 'cases': [{'test': q.package + RED, 'status_code': -2, 'passed': False}]}
        stack = 'java.lang.AssertionError: ' + RED_MARKER + '\nFailed: assertExists.\nReason: Expected exactly \'1\' node but could not find any node\n\tat com.saldovault.app.F18GoalsPhase.accountlessCases(F18GoalsPhase.kt:300)\n'
        failure = {'failure': stack, 'observations': [{'case': FIRST, 'copiedGoals': [{}]}, {'case': FIRST, 'requiredStatus': RED_TEXT, 'present': False}]}
        log = 'INSTRUMENTATION_STATUS: stack=' + stack + '\nINSTRUMENTATION_STATUS_CODE: -2\nFAILURES!!!\nTests run: 1,  Failures: 1\nINSTRUMENTATION_CODE: -1\n'
        assert classify_red(record, log, failure)['nativePassed'] is False
        for field in ('wrong-cause', 'suppressed-stack', 'suppressed-log', 'caused-log', 'timeout-log', 'wrong-case', 'passed', 'incomplete'):
            candidate, problem, text = deepcopy(record), deepcopy(failure), log
            if field == 'wrong-cause': problem['failure'] = stack.replace('assertExists', 'assertDoesNotExist')
            if field == 'suppressed-stack': problem['failure'] += '\nSuppressed: cleanup failed'
            if field == 'suppressed-log': text += '\nSuppressed: java.lang.RuntimeException: ActivityScenario.close failed'
            if field == 'caused-log': text += '\nCaused by: java.lang.RuntimeException: cleanup failed'
            if field == 'timeout-log': text += '\nSuppressed: java.util.concurrent.TimeoutException: cleanup timed out'
            if field == 'wrong-case': problem['observations'][1]['case'] = 'accountless-partial-en-dark'
            if field == 'passed': candidate['all_passed'] = True
            if field == 'incomplete': candidate['runner_completed'] = False
            refuses(lambda: classify_red(candidate, text, problem))
        rows = []
        bank = next(account['id'] for account in baseline['accounts'] if account['name'] == 'Compact bank')
        identities = [(case, mode) for mode in MODES for case in ORIGINAL_CASES] + [(case, mode) for mode in MODES for case in ACCOUNTLESS]
        for case, mode in identities:
            identity = case + '-' + mode
            goal = {'name': 'F18 ' + case, 'target': 9223372036854775807 if case == 'huge' else 5000,
                    'allocated': 1250 if case in ('partial', 'accountless-partial') else 5000 if case in ('full', 'underfunded', 'archived', 'accountless-full') else 0,
                    'currency': 'EGP', 'archived': case == 'archived'}
            if case != 'accountless-partial': goal['account'] = None if case == 'accountless-full' else bank
            entries = deepcopy([entry['journal'] for entry in baseline['entries']])
            if case == 'underfunded':
                next(entry for entry in entries if entry['kind'] == 'EXPENSE')['postings'] = [{'account': bank, 'minor': -6000, 'currency': 'EGP'}, {'account': 'food:EGP', 'minor': 6000, 'currency': 'EGP', 'category': 'food:EGP'}]
            rows.append({'case': identity, 'sourcePhase': 'copied presentation, no persistence claim',
                         'expectedFontScale': 1.0, 'actualContextFontScale': 1.0, 'actualActivityFontScale': 1.0,
                         'actualOriginalBankBalance': 8750, 'hypotheticalCopiedExpense': case == 'underfunded',
                         'copiedBankBalance': 4000 if case == 'underfunded' else 8750, 'copiedGoals': [] if case == 'empty' else [goal], 'copiedEntries': entries})
            texts = expected_labels(case, mode)
            rows.extend({'case': identity, 'requiredLabel': text, 'present': True} for text in texts)
            if case in ACCOUNTLESS:
                review = 'راجع التمويل' if mode.startswith('ar-') else RED_TEXT
                rows.append({'case': identity, 'requiredStatus': review, 'present': True})
                rows.extend({'case': identity, 'forbiddenText': text, 'present': False} for text in accountless_forbidden(mode))
                texts += [review]
            elif case not in ('empty', 'archived'):
                texts += [('راجع التمويل' if case == 'underfunded' else 'مكتمل' if case == 'full' else 'جزئي') if mode.startswith('ar-') else ('Review funding' if case == 'underfunded' else 'Completed' if case == 'full' else 'Partial')]
            if not texts: texts = ['New savings goal']
            rows.extend({'case': identity + '-text-' + str(index), 'text': text, 'complete': True, 'activityFocused': True, 'isPlaced': True,
                         'expectedFontScale': 1.0, 'actualContextFontScale': 1.0, 'actualActivityFontScale': 1.0, 'actualPaintFontScale': 1.0,
                         'activityImeVisible': False, 'ime': [], 'touchClearOfIme': True, 'fullTextPaint': True} for index, text in enumerate(texts))
        assert verify_green_rows(rows, baseline, '1.0')
        for field in ('missing-case', 'stale', 'failure', 'wrong-font', 'wrong-status', 'wrong-account', 'missing-label', 'unsafe-geometry'):
            candidate = deepcopy(rows)
            if field == 'missing-case': candidate = [row for row in candidate if row.get('case') != 'accountless-partial-ar-light']
            if field == 'stale': candidate = [row for row in candidate if not row.get('case', '').startswith('accountless-')]
            if field == 'failure': next(row for row in candidate if 'fullTextPaint' in row)['fullTextPaint'] = False
            if field == 'wrong-font': next(row for row in candidate if 'actualPaintFontScale' in row)['actualPaintFontScale'] = 2.0
            if field == 'wrong-status': next(row for row in candidate if 'requiredStatus' in row)['present'] = False
            if field == 'wrong-account': next(row for row in candidate if row.get('case') == FIRST and 'copiedGoals' in row)['copiedGoals'][0]['account'] = bank
            if field == 'missing-label': next(row for row in candidate if 'requiredLabel' in row)['present'] = False
            if field == 'unsafe-geometry': next(row for row in candidate if 'complete' in row)['complete'] = False
            refuses(lambda: verify_green_rows(candidate, baseline, '1.0'))
        for row in rows:
            for field in ('expectedFontScale', 'actualContextFontScale', 'actualActivityFontScale', 'actualPaintFontScale'):
                if field in row: row[field] = 2.0
        assert verify_green_rows(rows, baseline, '2.0')
        with TemporaryDirectory() as temp, ExitStack() as patches:
            temporary = Path(temp)
            patches.enter_context(patch(__name__ + '.ROOT', temporary))
            patches.enter_context(patch(__name__ + '.EV', temporary / 'evidence'))
            EV.mkdir()
            image = io.BytesIO();q.Image.new('RGB', (540, 1200), 'white').save(image, format='PNG')
            png = image.getvalue()
            def write_json(path, value):
                path.write_text(json.dumps(value, ensure_ascii=False), encoding='utf-8')
            def manifest(folder):
                write_json(folder / 'manifest.json', [{'path': path.relative_to(ROOT).as_posix(), 'sha256': digest(path.read_bytes()), 'bytes': path.stat().st_size}
                           for path in folder.iterdir() if path.name != 'manifest.json'])
            def envelope(label, font):
                folder = EV / label;folder.mkdir()
                write_json(folder / 'before.json', baseline)
                write_json(folder / 'guard.json', {'rawRowsUnchanged': True, 'checkedBeforeActivityClose': True, 'beforeFingerprint': q.fingerprint, 'after': baseline})
                write_json(folder / 'preimage.json', {'evaluationLabel': label, 'redContract': True,
                    'fontScale': font, 'expectedFontScale': font, 'actualContextFontScale': font,
                    'sourcePhase': 'copied presentation, no persistence claim', 'appearanceMutation': False,
                    'financialMutation': False, 'originalBankBalance': 8750, 'rawWallet': baseline})
                return folder
            configure('green', '1' * 64)
            folder = envelope('f18-green-large02', 2.0)
            result = {'sourcePhase': 'copied presentation, no persistence claim', 'observations': rows}
            write_json(folder / 'observations.json', result)
            for name in verify_green_rows(rows, baseline, '2.0'): (folder / name).write_bytes(png)
            manifest(folder)
            assert verify_exports('f18-green-large02', '2.0')['copiedStates'] == 36
            (folder / 'failure.json').write_text('{}', encoding='utf-8');manifest(folder)
            refuses(lambda: verify_exports('f18-green-large02', '2.0'))
            (folder / 'failure.json').unlink();manifest(folder)
            (folder / 'partial-en-dark-before.png').write_bytes(b'cat: no such file')
            manifest(folder);refuses(lambda: verify_exports('f18-green-large02', '2.0'))
            configure('candidate-red', '1' * 64)
            folder = envelope('f18-account-red01', 1.0)
            fixture = deepcopy(next(row for row in rows if row.get('case') == FIRST and 'copiedGoals' in row))
            for field in ('expectedFontScale', 'actualContextFontScale', 'actualActivityFontScale'): fixture[field] = 1.0
            problem = dict(failure, observations=[fixture, failure['observations'][1]])
            write_json(folder / 'failure.json', problem)
            for name in ('failure.png', FIRST + '-before.png'): (folder / name).write_bytes(png)
            write_json(EV / 'f18-account-red01.json', record)
            (EV / 'f18-account-red01.log').write_text(log, encoding='utf-8')
            manifest(folder)
            assert verify_exports('f18-account-red01', '1.0', True)['nativePassed'] is False
            (folder / 'failure.png').unlink();manifest(folder)
            refuses(lambda: verify_exports('f18-account-red01', '1.0', True))
        with TemporaryDirectory() as temp, ExitStack() as patches:
            temporary = Path(temp)
            patches.enter_context(patch(__name__ + '.ROOT', temporary))
            patches.enter_context(patch(__name__ + '.EV', temporary / 'evidence'))
            EV.mkdir()
            configure('candidate-red', '1' * 64)
            patches.enter_context(patch(__name__ + '.namespaces', return_value={'owned.json'}))
            store('owned.json', {'one': 1})
            refuses(lambda: store('unowned.json', {}))
            try: store('owned.json', {'two': 2})
            except FileExistsError: pass
            else: raise AssertionError('Durable output overwritten')
            assert json.loads((EV / 'owned.json').read_text(encoding='utf-8')) == {'one': 1}
        with TemporaryDirectory() as temp, ExitStack() as patches:
            temporary = Path(temp)
            patches.enter_context(patch(__name__ + '.ROOT', temporary))
            patches.enter_context(patch(__name__ + '.EV', temporary / 'evidence'))
            EV.mkdir()
            configure('candidate-red', '1' * 64)
            old_rows = json.loads(OLD_PINS.read_text(encoding='utf-8'))['files']
            frozen_rows = []
            for row in old_rows:
                path = ROOT / row['path']
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(b'fixture source')
                frozen_rows.append({'path': row['path'], 'sha256': digest(path.read_bytes())})
            fixture_old = temporary / 'old-pins.json'
            fixture_old.write_text(json.dumps({'files': old_rows}), encoding='utf-8')
            fixture_archive = temporary / 'controller.txt'
            fixture_archive.write_bytes(Path(__file__).read_bytes())
            patches.enter_context(patch(__name__ + '.ARCHIVE', fixture_archive))
            patches.enter_context(patch(__name__ + '.OLD_PINS', fixture_old))
            patches.enter_context(patch(__name__ + '.OLD_PINS_SHA', digest(fixture_old.read_bytes())))
            patches.enter_context(patch(__name__ + '.CANDIDATE_EDITORS_SHA', digest(b'fixture source')))
            patches.enter_context(patch(__name__ + '.PRODUCER_SHA', digest(b'fixture source')))
            pin_data = {'files': frozen_rows}
            PINFILE.write_text(json.dumps(pin_data), encoding='utf-8')
            patches.enter_context(patch(__name__ + '.PIN_SHA', digest(PINFILE.read_bytes())))
            assert validate_pins() == pin_data
            (ROOT / EDITORS).write_bytes(b'changed production source')
            refuses(validate_pins)
            (ROOT / EDITORS).write_bytes(b'fixture source')
            foreign = deepcopy(pin_data)
            foreign['files'].append({'path': 'app/src/main/unbound.kt', 'sha256': digest(b'unbound new source')})
            PINFILE.write_text(json.dumps(foreign), encoding='utf-8')
            with patch(__name__ + '.PIN_SHA', digest(PINFILE.read_bytes())): refuses(validate_pins)
            PINFILE.write_text(json.dumps(pin_data), encoding='utf-8')
            with patch(__name__ + '.PIN_SHA', '0' * 64): refuses(validate_pins)
            with patch(__name__ + '.CANDIDATE_EDITORS_SHA', '0' * 64): refuses(validate_pins)
            with patch(__name__ + '.PRODUCER_SHA', '0' * 64): refuses(validate_pins)
            with patch(__name__ + '.MODE', 'green'): refuses(validate_pins)
            with patch(__name__ + '.MODE', 'green'), patch(__name__ + '.GREEN_EDITORS_SHA', digest(b'fixture source')):
                assert validate_pins() == pin_data
            fixture_archive.write_bytes(b'changed controller archive')
            refuses(validate_pins)
        configure('candidate-red', '1' * 64)
        for selected, label, remote, budget in [([RED], 'f18-account-red01', b.REMOTE, 600), ([b.WALLET], b.WALLETS[0], None, 120)]:
            with TemporaryDirectory() as temp, ExitStack() as patches:
                patches.enter_context(patch.object(b, 'EV', Path(temp)))
                patches.enter_context(patch(__name__ + '.EV', Path(temp)))
                patches.enter_context(patch.object(q, 'ev', Path(temp)))
                patches.enter_context(patch.object(q, 'bindings'))
                patches.enter_context(patch.object(q, 'offline', return_value={}))
                patches.enter_context(patch.object(b, 'require_inactive'))
                patches.enter_context(patch.object(b, 'timeout_diagnostics'))
                export = patches.enter_context(patch.object(q, 'export'))
                process = Mock(pid=12345, wait=Mock(side_effect=subprocess.TimeoutExpired('mock native', budget)))
                patches.enter_context(patch.object(b.subprocess, 'Popen', return_value=process))
                try: q.run(label, selected, remote)
                except subprocess.TimeoutExpired: pass
                else: raise AssertionError('Native timeout admitted')
                process.wait.assert_called_once_with(timeout=budget)
                process.kill.assert_not_called();process.terminate.assert_not_called();export.assert_not_called()
        for state in (AssertionError('active'), ValueError('unknown')):
            with patch.object(b, 'require_inactive', side_effect=state), patch.object(q, 'mutate') as mutate, patch.object(q, 'wallet') as wallet, patch.object(q, 'bindings') as binding, patch.object(q, 'snapshot') as snapshot:
                restored = b.restore({'system': {'font_scale': {'exists': True, 'value': '1.0'}}}, {}, {}, RuntimeError('primary'))
                assert restored['restorationStatus'] == 'unverified_active_or_unknown_native_left_intact'
                assert restored['fontRestorationAttempted'] is False and restored['walletExactlyRestored'] is None
                for action in (mutate, wallet, binding, snapshot): action.assert_not_called()
        configure('green', '1' * 64)
        for label, change in [('f18-green-normal02', 'pass'), ('f18-green-large02', 'pass'),
                              ('f18-green-normal02', 'failed'), ('f18-green-normal02', 'incomplete'), ('f18-green-normal02', 'stale')]:
            with TemporaryDirectory() as temp, ExitStack() as patches:
                patches.enter_context(patch.object(b, 'EV', Path(temp)))
                patches.enter_context(patch(__name__ + '.EV', Path(temp)))
                patches.enter_context(patch.object(q, 'ev', Path(temp)))
                patches.enter_context(patch.object(q, 'bindings'))
                patches.enter_context(patch.object(q, 'offline', return_value={}))
                inactive = patches.enter_context(patch.object(b, 'require_inactive'))
                patches.enter_context(patch.object(q, 'export'))
                def spawn_green(command, stdout, stderr):
                    assert command[command.index('class') + 1] == q.package + GREEN
                    assert command[command.index('qaExpectedFontScale') + 1] == b.FONTS[label]
                    stdout.write(b'mocked complete green method\n')
                    return Mock(pid=12346, wait=Mock(return_value=0))
                spawn = patches.enter_context(patch.object(b.subprocess, 'Popen', side_effect=spawn_green))
                def summarize_green(command, **kwargs):
                    summary = dict(record, passed=1, failed=0, all_passed=True,
                                   cases=[{'test': q.package + GREEN, 'status_code': 0, 'passed': True}])
                    if change == 'failed': summary.update(passed=0, failed=1, all_passed=False, cases=[{'test': q.package + GREEN, 'status_code': -2, 'passed': False}])
                    if change == 'incomplete': summary.update(completed_cases=0, runner_completed=False)
                    if change == 'stale': summary['cases'][0]['test'] = q.package + RED
                    (EV / (label + '.json')).write_text(json.dumps(summary), encoding='utf-8')
                    return Mock(returncode=0)
                patches.enter_context(patch.object(b.subprocess, 'run', side_effect=summarize_green))
                with redirect_stdout(io.StringIO()):
                    if change == 'pass': assert q.run(label, [GREEN], b.REMOTE)['all_passed'] is True
                    else: refuses(lambda: q.run(label, [GREEN], b.REMOTE))
                spawn.assert_called_once()
                assert inactive.call_args_list[0].args == (label + '-idle-before',)
                assert inactive.call_args_list[-1].args == (label + '-idle-export',)
        late_causes = ['', '\tSuppressed: java.lang.RuntimeException: ActivityScenario.close failed',
                       '\tCaused by: java.lang.IllegalStateException: cleanup failed',
                       '\tSuppressed: java.util.concurrent.TimeoutException: cleanup timed out']
        for selected, label, remote in [(GREEN, 'f18-green-normal02', b.REMOTE), (b.WALLET, b.WALLETS[0], None)]:
            for cause in late_causes:
                with TemporaryDirectory() as temp, ExitStack() as patches:
                    patches.enter_context(patch.object(b, 'EV', Path(temp)))
                    patches.enter_context(patch(__name__ + '.EV', Path(temp)))
                    patches.enter_context(patch.object(q, 'ev', Path(temp)))
                    patches.enter_context(patch.object(q, 'bindings'))
                    patches.enter_context(patch.object(q, 'offline', return_value={}))
                    patches.enter_context(patch.object(b, 'require_inactive'))
                    patches.enter_context(patch.object(q, 'export'))
                    phase, method = selected.split('#')
                    fields = 'INSTRUMENTATION_STATUS: class=' + q.package + phase + '\nINSTRUMENTATION_STATUS: test=' + method + '\nINSTRUMENTATION_STATUS: numtests=1\n'
                    actual_log = fields + 'INSTRUMENTATION_STATUS_CODE: 1\n' + fields + 'INSTRUMENTATION_STATUS_CODE: 0\nINSTRUMENTATION_RESULT: stream=\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n' + cause + '\n'
                    def spawn_logged(command, stdout, stderr):
                        assert command[command.index('class') + 1] == q.package + selected
                        stdout.write(actual_log.encode('utf-8'))
                        return Mock(pid=12347, wait=Mock(return_value=0))
                    patches.enter_context(patch.object(b.subprocess, 'Popen', side_effect=spawn_logged))
                    def original_summarize(command, **kwargs):
                        with patch.object(sys, 'argv', command[2:]), redirect_stdout(io.StringIO()):
                            runpy.run_path(str(ROOT / 'scripts/summarize_android.py'), run_name='__main__')
                        summary = json.loads((EV / (label + '.json')).read_text(encoding='utf-8'))
                        assert summary['expected'] == summary['completed_cases'] == summary['passed'] == 1
                        assert summary['all_passed'] is True and summary['failed'] == summary['skipped'] == 0
                        return Mock(returncode=0)
                    summarize = patches.enter_context(patch.object(b.subprocess, 'run', side_effect=original_summarize))
                    with redirect_stdout(io.StringIO()):
                        try:
                            accepted = q.run(label, [selected], remote)
                        except AssertionError as error:
                            assert cause and str(error) == 'Unexpected native failure or cleanup cause', repr(error)
                        else:
                            assert not cause and accepted['all_passed'] is True
                    summarize.assert_called_once()
        b.TIMED_OUT.clear()
        adb_guard.assert_not_called()
    optimized = subprocess.run([sys.executable, '-O', '-B', __file__, '--self-test'], capture_output=True, timeout=20)
    assert optimized.returncode != 0 and b'QA assertions require normal Python' in optimized.stderr and not optimized.stdout
    print(json.dumps({'selftest': 'pass', 'adbInvocations': 0, 'inheritedBaselineControls': inherited_summary,
        'accountlessRedNegativeControls': 8, 'greenRowNegativeControls': 8, 'greenPositiveFonts': [1.0, 2.0],
        'sourceBindingNegativeControls': 7,
        'followupExportPositives': 2, 'followupExportNegativeControls': 3,
        'uniqueNamespaces': True, 'exclusiveDurableOutputs': True, 'activeUnknownRestorationRefusals': 2,
        'timeoutBudgets': [600, 120], 'timeoutTerminatesNative': False, 'greenProductSourceBound': GREEN_EDITORS_SHA is not None,
        'historicalCandidateLiveRefused': True, 'greenClosedInvocationPositives': 2, 'greenClosedInvocationNegatives': 3,
        'originalSummarizerCleanPositives': 2, 'originalSummarizerLateCauseNegatives': 6,
        'greenAndWalletFullLogGuard': True, 'lateCauseRejectionReason': 'Unexpected native failure or cleanup cause',
        'optimizedRefusal': True}))


if __name__ == '__main__':
    if sys.argv[1:] == ['--self-test']:
        selftest()
    else:
        assert len(sys.argv) == 3 and sys.argv[1] == 'green', 'Use green PINFILE_SHA256 or --self-test'
        main(sys.argv[1], sys.argv[2])
