"""Closed future build08 copied-goal qualification; root owns build and execution."""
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
import types

ART = Path('D:/_Personal_Apps/SaldoVault/artifacts')
ROOT = Path('D:/_Personal_Apps/SaldoVault/worktrees/compact-native-navigation')
EV = ROOT / 'docs/evidence/compact-native'
HELPER = ART / 'compact-f18-history02.py'
HELPER_SHA = 'b2cda424b7f106e232f1df07f9fa88a98392e9500f1af7228c9f18067bb79b45'
ARCHIVE = EV / 'f18-goal-green-controller02.py.txt'
RECEIPT = EV / 'f18-reservation-fix-build08.json'
PINFILE = EV / 'f18-integration-pins08.json'
FUTURE_SOURCE = EV / 'f18-source-pins08.json'
OLD_PINS = EV / 'f18-integration-pins07.json'
OLD_PIN_SHA = 'e571fbb4e626d7f7e55b65432f77ecff2babe6901bdc166bdfbb8d6d536d17be'
SOURCE = EV / 'f18-source-pins07.json'
SOURCE_SHA = '91a3274dc2583a326207d80935fa0feac4c3481648452472c4ba49ecf615d35c'
EDITOR_SHA = 'be11eab5bdec7b57cc5ca3a28c97d02e6841f1e1aa46493b9f92c992cbe9ba21'
PRODUCER_SHA = '73bf80f067593000b4f02786a17226622826f7e6f5121ef8ba9ef86390644528'
ORDINARY = 'F18GoalsPhase#goalCardAmountsAndFundingStatesAreExplicitInFourModes'
AGGREGATE = 'F18GoalsPhase#aggregateGoalReservationsRequireFundingReviewInFourModes'
META = 'f18-goal-green-native02'
GOALS = {'f18-goal-green-normal02': ORDINARY, 'f18-goal-green-large02': ORDINARY,
         'f18-res-green-normal02': AGGREGATE, 'f18-res-green-large02': AGGREGATE}
WALLETS = ['f18-ggw-before02', 'f18-ggw-ordinary-n02', 'f18-ggw-ordinary-l02',
           'f18-ggw-res-n02', 'f18-ggw-final02', 'f18-ggw-res-l02']
BETWEEN = [WALLETS[1], WALLETS[2], WALLETS[3], WALLETS[5]]
MAX = 9223372036854775807
PINS = None
RECEIPT_SHA = None
PIN_SHA = None


def digest(raw): return hashlib.sha256(raw).hexdigest()


raw = HELPER.read_bytes();assert digest(raw) == HELPER_SHA
h = types.ModuleType('f18_goal_green_frozen_history02');h.__file__ = str(HELPER)
exec(compile(raw, str(HELPER), 'exec'), h.__dict__)
f, b, q = h.f, h.b, h.q


def configure():
    h.ROOT, h.EV, f.ROOT, f.EV, b.ROOT, b.EV, q.root, q.ev = ROOT, EV, ROOT, EV, ROOT, EV, ROOT, EV
    b.GOALS, b.FONTS = GOALS, {label: '2.0' if 'large' in label else '1.0' for label in GOALS}
    b.RED = f.RED
    b.WALLETS, b.LABELS, b.META = WALLETS, [*GOALS, *WALLETS], META
    f.namespaces = namespaces
    q.store, q.bindings, q.run = f.store, bindings, bounded_run


def namespaces():
    names = b.namespaces() | {META + '-packet.json'}
    for label in GOALS:
        names |= {META + '-profile-' + label + '.json'}
        names |= {label + '-post-wallet-idle' + suffix for suffix in ('.txt', '.json')}
        names |= {label + '-post-os-idle' + suffix for suffix in ('.txt', '.json')}
    return names


def future_sources():
    assert digest(SOURCE.read_bytes()) == SOURCE_SHA and digest(OLD_PINS.read_bytes()) == OLD_PIN_SHA
    rows = json.loads(SOURCE.read_bytes())['files'];old = json.loads(OLD_PINS.read_bytes())['files']
    source = {row['path']: row['sha256'] for row in rows}
    previous = {row['path']: row['sha256'] for row in old}
    assert len(rows) == len(source) == 300 and len(old) == len(previous) == 302
    assert source[b.PRODUCER] == PRODUCER_SHA and source[b.EDITORS] == f.GREEN_EDITORS_SHA
    assert previous == {**source, b.PRODUCTION_APK: h.APP_SHA, h.TEST_APK: h.TEST_SHA}
    return {**source, b.EDITORS: EDITOR_SHA}


def validate_manifest(pins, sources, app_sha, test_sha):
    rows = pins['files'];files = {row['path']: row['sha256'] for row in rows}
    assert len(rows) == len(files) == 302 and files == {**sources, b.PRODUCTION_APK: app_sha, h.TEST_APK: test_sha}, 'Foreign future build population'
    assert all(re.fullmatch('[0-9a-f]{64}', sha) for sha in files.values())
    return files


def validate_pins():
    assert RECEIPT_SHA is not None and PIN_SHA is not None, 'Pending explicit root build08 receipt and manifest SHA'
    assert Path(__file__).read_bytes() == ARCHIVE.read_bytes(), 'Controller differs from immutable archive'
    assert digest(RECEIPT.read_bytes()) == RECEIPT_SHA, 'Root build08 receipt changed'
    receipt = json.loads(RECEIPT.read_bytes())
    assert receipt['exitCode'] == 0 and receipt['all300SourceInputsMatch'] is True
    assert receipt['sourcePins'] == FUTURE_SOURCE.name and receipt['productionAPKUnchanged'] is False
    assert receipt['nativeExecuted'] is False and receipt['jvmExecuted'] is False
    assert receipt['tasks'] == [':app:assembleDebug', ':app:assembleDebugAndroidTest', ':app:lintDebug']
    assert receipt['compilerExecutionStrategy'] == 'in-process'
    assert isinstance(receipt['lint'], dict) and all(key in ('Warning', 'Information', 'Error', 'Fatal') and type(value) is int and value >= 0 for key, value in receipt['lint'].items())
    assert not receipt['lint'].get('Error', 0) and not receipt['lint'].get('Fatal', 0)
    log = receipt['log'];assert set(log) == {'path', 'sha256'}
    log_path = (ROOT / log['path']).resolve()
    assert log_path.is_relative_to(EV.resolve()) and log_path.is_file() and digest(log_path.read_bytes()) == log['sha256']
    assert digest(PINFILE.read_bytes()) == PIN_SHA, 'Immutable build08 manifest changed'
    artifact_rows = receipt['files'];artifacts = {row['path']: row['sha256'] for row in artifact_rows}
    assert len(artifact_rows) == len(artifacts) == 2 and set(artifacts) == {b.PRODUCTION_APK, h.TEST_APK}
    assert all(re.fullmatch('[0-9a-f]{64}', sha) for sha in artifacts.values())
    assert all(type(row['bytes']) is int and row['bytes'] > 0 and (ROOT / row['path']).stat().st_size == row['bytes'] for row in artifact_rows)
    assert artifacts[b.PRODUCTION_APK] != h.APP_SHA, 'Future production APK still equals b7 baseline'
    pins = json.loads(PINFILE.read_bytes())
    sources = future_sources();source_rows = json.loads(FUTURE_SOURCE.read_bytes())['files']
    assert len(source_rows) == 300 and {row['path']: row['sha256'] for row in source_rows} == sources, 'Foreign build08 source map'
    assert pins['sourcePins'] == FUTURE_SOURCE.name
    files = validate_manifest(pins, sources, artifacts[b.PRODUCTION_APK], artifacts[h.TEST_APK])
    for relative, sha in files.items():
        path = (ROOT / relative).resolve()
        assert path.is_relative_to(ROOT.resolve()) and path.is_file()
        assert digest(path.read_bytes()) == sha, ('Frozen build08 input changed', relative)
    return pins


def bindings(pins):
    assert validate_pins() == pins == PINS
    f.original_bindings(pins)


def bounded_run(label, selected, remote=None, flat=False, args=()):
    try:
        record = b.bounded_run(label, selected, remote, flat, args)
    except BaseException as primary:
        log = EV / (label + '.log')
        if log.is_file():
            try: f.require_clean_native_log(log.read_text(encoding='utf-8'))
            except BaseException as secondary: primary.add_note('Complete native log refusal: ' + repr(secondary))
        raise
    f.require_clean_native_log((EV / (label + '.log')).read_text(encoding='utf-8'))
    return record


def geometry(row):
    assert all(row[key] is True for key in ('complete', 'activityFocused', 'isPlaced', 'touchContained', 'touchClearOfIme'))
    assert row['activityImeVisible'] is False and row['ime'] == []
    native, viewport, visual, touch = (h.rect(row[key]) for key in ('nativeWindow', 'viewport', 'visual', 'touch'))
    assert native == (0, 0, 540, 1200) and viewport == (0, 32, 540, 1168)
    assert h.contains(viewport, visual) and h.contains(viewport, touch)
    assert type(row['windowId']) is int and row['windowId'] >= 0
    assert touch[2] - touch[0] + .5 >= 63 and touch[3] - touch[1] + .5 >= 63


def verify_raw(before):
    b.verify_raw(before)
    assert all(type(row['archived']) is bool for row in before['accounts'])
    bank = next(row['id'] for row in before['accounts'] if row['name'] == 'Compact bank')
    postings = []
    for row in before['entries']:
        assert type(row['rawEntry']['occurredAt']) is int and type(row['journal']['at']) is int
        assert all(type(posting['signedMinor']) is int for posting in row['rawPostings'])
        assert all(type(posting['minor']) is int for posting in row['journal']['postings'])
        postings.extend(row['rawPostings'])
    assert sum(row['signedMinor'] for row in postings if row['accountId'] == bank) == 8750


def ordinary_rows(rows, before, font):
    pngs = f.verify_green_rows(rows, before, font)
    identities = [case + '-' + mode for mode in f.MODES for case in f.ORIGINAL_CASES]
    identities += [case + '-' + mode for mode in f.MODES for case in f.ACCOUNTLESS]
    paints = [row for row in rows if 'fullTextPaint' in row]
    for row in paints: h.verify_paint(row, font)
    routes = [row for row in rows if 'routing' in row]
    assert [row['case'] for row in routes] == ['archived-' + mode for mode in f.MODES], 'Wrong archived routing count'
    for row in routes:
        assert row['routing'] == 'Guarded OS tap on Show archived toggle only; never Archive/Restore'
        geometry(row)
    for identity in identities:
        name, mode = f.split_case(identity);ar = mode.startswith('ar-')
        texts = [row['text'] for row in paints if row['case'].startswith(identity + '-text-')]
        status = ['مكتمل', 'جزئي', 'راجع التمويل'] if ar else ['Completed', 'Partial', 'Review funding']
        if name == 'empty':
            assert texts.count('هدف ادخار جديد' if ar else 'New savings goal') == 1
            assert not any(text in texts for text in status)
        else:
            expected = None if name == 'archived' else status[2] if name in ('underfunded', *f.ACCOUNTLESS) else status[0] if name == 'full' else status[1]
            assert all(texts.count(text) == (1 if text == expected else 0) for text in status), 'Wrong goal status paint'
            if name == 'archived': assert texts.count('مؤرشفة · التاريخ محفوظ' if ar else 'Archived · history retained') == 1
    for row in rows:
        assert row.get('case') in identities or ('fullTextPaint' in row and any(row['case'].startswith(identity + '-text-') for identity in identities)), 'Foreign ordinary case'
        assert sum(key in row for key in ('copiedGoals', 'requiredLabel', 'fullTextPaint', 'requiredStatus', 'forbiddenText', 'routing', 'preparation')) == 1, 'Foreign ordinary observation'
        if 'preparation' in row: assert row['preparation'] == 'Compose performScrollTo only; no activation/persistence claim'
    return pngs


def aggregate_texts(mode):
    ar = mode.startswith('ar-');money = '\u206692233720368547758.07 EGP\u2069'
    return [prefix + amount for prefix, amount in zip(['الهدف: ', 'مدخرات مخصصة: ', 'المتبقي للتخصيص: '] if ar else ['Target: ', 'Allocated existing savings: ', 'Remaining to allocate: '], [money, money, '\u20660 EGP\u2069'])] + [
        'راجع التمويل' if ar else 'Review funding', 'انخفضت المدخرات عن المخصصات. راجع التمويل.' if ar else 'Savings have fallen below your allocations. Review funding.', 'Compact bank',
        'التخصيص يصف مدخرات موجودة ولا يخلق أموالاً.' if ar else 'Allocation labels existing savings; it does not create money.', 'تعديل الخطة' if ar else 'Edit plan', 'أرشفة الخطة' if ar else 'Archive plan']


def aggregate_rows(rows, before, font):
    identities = ['reservation-overflow-' + mode for mode in f.MODES]
    fixtures = [row for row in rows if 'copiedGoals' in row]
    assert [row['case'] for row in fixtures] == identities, 'Missing aggregate case'
    bank = next(row['id'] for row in before['accounts'] if row['name'] == 'Compact bank')
    pngs = set();paints = [row for row in rows if 'fullTextPaint' in row]
    assert len({row['case'] for row in paints}) == len(paints)
    for fixture, mode in zip(fixtures, f.MODES):
        identity = fixture['case']
        assert all(fixture[key] == float(font) for key in ('expectedFontScale', 'actualContextFontScale', 'actualActivityFontScale'))
        assert fixture['sourcePhase'] == h.PHASE and fixture['copiedBankBalance'] == fixture['actualOriginalBankBalance'] == 8750
        assert fixture['copiedGoals'] == [{'name': 'F18 reservation overflow ' + str(index), 'target': MAX, 'allocated': MAX, 'currency': 'EGP', 'account': bank, 'archived': False} for index in (1, 2)], 'Wrong aggregate MAX fixture'
        def normalized(entries):
            return {entry['id']: dict(entry, postings=sorted(entry['postings'], key=lambda posting: posting['account'])) for entry in entries}
        expected = [row['journal'] for row in before['entries']]
        assert len(fixture['copiedEntries']) == len(expected) == 2 and normalized(fixture['copiedEntries']) == normalized(expected), 'Copied aggregate journals changed'
        texts = aggregate_texts(mode)
        assert [row for row in rows if row.get('case') == identity and 'requiredText' in row] == [{'case': identity, 'requiredText': text, 'expectedCount': 2, 'actualCount': 2} for text in texts], 'Wrong aggregate exact label/status count'
        forbidden = ['مكتمل', 'جزئي'] if mode.startswith('ar-') else ['Completed', 'Partial']
        assert [row for row in rows if row.get('case') == identity and 'forbiddenText' in row] == [{'case': identity, 'forbiddenText': text, 'actualCount': 0} for text in forbidden]
        current = [row for row in paints if row['case'].startswith(identity + '-text-')]
        assert current and [row['case'] for row in current] == [identity + '-text-' + str(index) for index in range(len(current))]
        for row in current: h.verify_paint(row, font)
        actual = [row['text'] for row in current]
        assert all(actual.count(text) == 2 for text in texts), 'Aggregate text missing from native paint'
        assert all(actual.count('F18 reservation overflow ' + str(index)) == 1 for index in (1, 2))
        assert all(text not in actual for text in forbidden)
        pngs.add(identity + '-before.png');pngs.update(row['case'] + '.png' for row in current)
    assert len(rows) == len(fixtures) + len(paints) + sum('requiredText' in row for row in rows) + sum('forbiddenText' in row for row in rows) + sum('preparation' in row for row in rows), 'Foreign aggregate observation'
    for row in rows:
        assert row.get('case') in identities or ('fullTextPaint' in row and any(row['case'].startswith(identity + '-text-') for identity in identities))
        if 'preparation' in row: assert set(row) == {'case', 'preparation'} and row['preparation'] == 'Compose performScrollTo only; no activation/persistence claim'
    return pngs


def verify_exports(label, font):
    assert label in GOALS and font == b.FONTS[label]
    files = h.bundle(label)
    before, preimage, guard = (json.loads(files[name].read_bytes()) for name in ('before.json', 'preimage.json', 'guard.json'))
    verify_raw(before)
    assert preimage['evaluationLabel'] == label and preimage['redContract'] is True
    assert all(preimage[key] == float(font) for key in ('fontScale', 'expectedFontScale', 'actualContextFontScale'))
    assert preimage['sourcePhase'] == h.PHASE and preimage['rawWallet'] == before and preimage['originalBankBalance'] == 8750
    assert preimage['appearanceMutation'] is False and preimage['financialMutation'] is False and preimage['activityCloseLimit'] == h.CLOSE_LIMIT
    assert guard['rawRowsUnchanged'] is True and guard['checkedBeforeActivityClose'] is True
    assert guard['beforeFingerprint'] == q.fingerprint and guard['after'] == before
    result = json.loads(files['observations.json'].read_bytes());assert result['sourcePhase'] == h.PHASE
    validate = ordinary_rows if GOALS[label] == ORDINARY else aggregate_rows
    pngs = validate(result['observations'], before, font)
    assert set(files) == {'before.json', 'preimage.json', 'guard.json', 'observations.json', *pngs}
    return {'label': label, 'fontScale': float(font), 'copiedCases': 36 if GOALS[label] == ORDINARY else 4,
        'nativeAllPassed': True, 'nativePaintGeometryAndExactLabelsVerified': True, 'allOriginalPngsDecodedAndHashed': True,
        'sourceGuardBeforeActivityCloseOnly': True, 'persistenceQualified': False}


def remote_namespaces():
    for label in GOALS: q.adb('shell', 'run-as', 'com.saldovault.app', 'test', '!', '-e', b.REMOTE + '/' + label)
    for label in WALLETS: q.adb('shell', 'run-as', 'com.saldovault.app', 'test', '!', '-e', 'files/qa-f02-' + label + '-wallet.json')


def main(receipt_sha, pin_sha):
    global PINS, RECEIPT_SHA, PIN_SHA
    assert re.fullmatch('[0-9a-f]{64}', receipt_sha) and re.fullmatch('[0-9a-f]{64}', pin_sha), 'Supply explicit root build08 receipt and manifest SHA'
    RECEIPT_SHA, PIN_SHA = receipt_sha, pin_sha;configure();PINS = validate_pins();b.PINS = PINS
    assert digest(b.REFERENCE.read_bytes()) == b.REFERENCE_SHA and digest(b.IDLE_ORIGINAL.read_bytes()) == b.IDLE_SHA
    assert b.activity_state(b.IDLE_ORIGINAL.read_bytes())['inactive']
    for name in namespaces(): assert not (EV / name).exists(), ('Refuse reused evidence namespace', name)
    b.require_inactive(META + '-admission-idle');bindings(PINS)
    before = q.snapshot()
    assert before['wm'] == {'size': 'Physical size: 540x1200', 'density': 'Physical density: 210', 'user-rotation': 'free', 'fixed-to-user-rotation': 'default'}
    assert before['system']['font_scale'] == {'exists': True, 'value': '1.0'}
    for key, values in [('enabled_accessibility_services', (None, '', 'null')), ('accessibility_enabled', (None, '0')), ('touch_exploration_enabled', (None, '0'))]: assert before['secure'][key]['value'] in values
    b.require_inactive(META + '-remote-idle')
    remote_namespaces()
    f.store(META + '-environment-before.json', before)
    reference = json.loads(b.REFERENCE.read_bytes());original = None;primary = None;results = []
    try:
        original = q.wallet(WALLETS[0]);assert original == reference
        for (label, method), wallet_label in zip(GOALS.items(), BETWEEN):
            font = b.FONTS[label]
            b.change_font(label, font, before, label)
            q.run(label, [method], b.REMOTE)
            results.append(verify_exports(label, font))
            b.require_inactive(label + '-post-wallet-idle');assert q.wallet(wallet_label) == original == reference
            b.require_inactive(label + '-post-os-idle');assert q.snapshot() == h.profile(before, font)
    except BaseException as error:
        primary = error
    finally:
        # Independent read-only recovery requires fresh supported inactivity; never continue a failed journey.
        restoration = b.restore(before, original, reference, primary);cleanup = restoration['cleanupErrors']
        try: f.store(META + '-environment-restored.json', restoration)
        except BaseException as error: cleanup.append({'action': 'restoration receipt', 'failure': repr(error)})
    if primary is not None:
        for error in cleanup: primary.add_note(str(error))
        raise primary
    assert not cleanup and len(results) == 4, cleanup
    f.store(META + '-packet.json', {'phase': 'build08 copied goal green', 'nativeAllPassed': True, 'results': results,
        'ordinaryCases': 72, 'aggregateCases': 8, 'independentFullWalletAndExactOsVerified': True,
        'rootReceiptSha256': RECEIPT_SHA, 'manifestSha256': PIN_SHA, 'controllerSha256': digest(Path(__file__).read_bytes()),
        'persistenceQualified': False, 'readerQualified': False, 'pointerQualified': False})


def selftest():
    from contextlib import ExitStack, contextmanager, redirect_stdout
    from copy import deepcopy
    from tempfile import TemporaryDirectory
    from unittest.mock import Mock, patch
    import runpy
    import shutil
    import unicodedata
    configure()
    real_ev = EV
    real_files = {path.relative_to(real_ev).as_posix() for path in real_ev.rglob('*') if path.is_file()}
    reserved = {name for name in namespaces() if (real_ev / name).exists()}
    ordinary = {}
    for font, source in [('1.0', 'f18-green-normal02'), ('2.0', 'f18-green-large02')]:
        folder = real_ev / source
        ordinary[font] = (json.loads((folder / 'observations.json').read_bytes())['observations'],
                          json.loads((folder / 'before.json').read_bytes()), folder)
    checks = []
    def refuses(name, action):
        try: action()
        except (AssertionError, KeyError, ValueError, FileNotFoundError): checks.append(name);return
        raise AssertionError('Negative control admitted: ' + name)
    @contextmanager
    def fenced():
        with TemporaryDirectory() as temp, ExitStack() as stack:
            root = Path(temp);out = root / 'evidence';out.mkdir()
            modules = [(sys.modules[__name__], 'EV'), (h, 'EV'), (f, 'EV'), (b, 'EV'), (b.a, 'EV'), (q, 'ev'), (b.a.q, 'ev')]
            for module, key in modules: stack.enter_context(patch.object(module, key, out))
            for module, key in [(sys.modules[__name__], 'ROOT'), (h, 'ROOT'), (f, 'ROOT'), (b, 'ROOT'), (q, 'root'), (b.a, 'ROOT'), (b.a.q, 'root')]: stack.enter_context(patch.object(module, key, root))
            adbs = [stack.enter_context(patch.object(module, 'adb', side_effect=AssertionError('Selftest must never use ADB'))) for module in (q, b.a.q)]
            assert all(getattr(module, key) == out for module, key in modules)
            assert q.store.__globals__['EV'] == out and b.a.q.store.__globals__['ev'] == out
            try: yield root, out, stack
            finally:
                for adb in adbs: adb.assert_not_called()
    def serialized(value): return json.loads(json.dumps(value, ensure_ascii=False))
    def aggregate(before, actual_rows, template, font):
        rows = [];bank = next(row['id'] for row in before['accounts'] if row['name'] == 'Compact bank')
        copied_entries = next(row['copiedEntries'] for row in actual_rows if row.get('case') == 'partial-en-dark' and 'copiedGoals' in row)
        assert [row['id'] for row in copied_entries] != [row['journal']['id'] for row in before['entries']], 'Actual ordering regression fixture no longer differs'
        for mode in f.MODES:
            identity = 'reservation-overflow-' + mode;texts = aggregate_texts(mode)
            rows.append({'case': identity, 'expectedFontScale': float(font), 'actualContextFontScale': float(font), 'actualActivityFontScale': float(font),
                'sourcePhase': h.PHASE, 'copiedBankBalance': 8750, 'actualOriginalBankBalance': 8750,
                'copiedGoals': [{'name': 'F18 reservation overflow ' + str(index), 'target': MAX, 'allocated': MAX, 'currency': 'EGP', 'account': bank, 'archived': False} for index in (1, 2)],
                'copiedEntries': copied_entries})
            rows.extend({'case': identity, 'requiredText': text, 'expectedCount': 2, 'actualCount': 2} for text in texts)
            rows.extend({'case': identity, 'forbiddenText': text, 'actualCount': 0} for text in (['مكتمل', 'جزئي'] if mode.startswith('ar-') else ['Completed', 'Partial']))
            for index, text in enumerate(texts * 2 + ['F18 reservation overflow 1', 'F18 reservation overflow 2']):
                paint = deepcopy(template);length = len(text.encode('utf-16-le')) // 2
                paint.update(case=identity + '-text-' + str(index), text=text,
                    glyphBounds=['Rect.fromLTRB(0.0, 0.0, 12.0, 28.0)'] * sum(not char.isspace() and unicodedata.category(char) != 'Cf' for char in text),
                    lines=[{'start': 0, 'end': length, 'visibleEnd': length, 'ellipsized': False, 'left': 0, 'right': 12, 'top': 0, 'bottom': 28}])
                rows.append(paint)
        return serialized(rows)
    with fenced() as (root, out, stack):
        for font, (rows, before, _) in ordinary.items():
            verify_raw(before);ordinary_rows(serialized(rows), before, font)
        rows, before, _ = ordinary['1.0'];template = next(row for row in rows if 'fullTextPaint' in row)
        agg = aggregate(before, rows, template, '1.0');aggregate_rows(agg, before, '1.0')
        reordered = deepcopy(agg)
        for fixture in (row for row in reordered if 'copiedGoals' in row):
            fixture['copiedEntries'].reverse()
            for entry in fixture['copiedEntries']: entry['postings'].reverse()
        aggregate_rows(reordered, before, '1.0')
        for name in ('changed-journal', 'missing-journal', 'extra-journal', 'duplicate-journal', 'changed-posting', 'missing-posting', 'extra-posting'):
            changed = deepcopy(agg);entries = changed[0]['copiedEntries']
            if name == 'changed-journal': entries[0]['note'] += ' changed'
            elif name == 'missing-journal': entries.pop()
            elif name == 'extra-journal': entries.append(deepcopy(entries[0]))
            elif name == 'duplicate-journal': entries[1] = deepcopy(entries[0])
            elif name == 'changed-posting': entries[0]['postings'][0]['minor'] += 1
            elif name == 'missing-posting': entries[0]['postings'].pop()
            else: entries[0]['postings'].append(deepcopy(entries[0]['postings'][0]))
            refuses(name, lambda: aggregate_rows(changed, before, '1.0'))
        for name in ('clipped-glyph', 'wrong-label', 'wrong-status', 'wrong-font', 'missing-case', 'wrong-max', 'foreign-observation'):
            changed = deepcopy(agg);paint = next(row for row in changed if 'fullTextPaint' in row)
            if name == 'clipped-glyph': paint['glyphBounds'][0] = 'Rect.fromLTRB(0.0, 0.0, 1000.0, 28.0)'
            elif name == 'wrong-label': next(row for row in changed if 'requiredText' in row)['requiredText'] = 'Wrong label'
            elif name == 'wrong-status': next(row for row in changed if 'forbiddenText' in row)['actualCount'] = 1
            elif name == 'wrong-font': paint['actualActivityFontScale'] = 2
            elif name == 'missing-case': changed = [row for row in changed if row['case'] != 'reservation-overflow-en-light' and not row['case'].startswith('reservation-overflow-en-light-text-')]
            elif name == 'wrong-max': changed[0]['copiedGoals'][1]['allocated'] = 0
            else: changed.append({'case': 'reservation-overflow-en-dark', 'unrelated': True})
            refuses(name, lambda: aggregate_rows(changed, before, '1.0'))
        for name in ('archived-route', 'ordinary-status', 'accountless-forbidden', 'ordinary-clip', 'ordinary-missing'):
            changed = deepcopy(rows)
            if name == 'archived-route': changed = [row for row in changed if 'routing' not in row]
            elif name == 'ordinary-status': next(row for row in changed if row.get('text') == 'Partial')['text'] = 'Completed'
            elif name == 'accountless-forbidden': next(row for row in changed if 'forbiddenText' in row)['present'] = True
            elif name == 'ordinary-clip': next(row for row in changed if 'fullTextPaint' in row)['complete'] = False
            else: changed.pop(0)
            refuses(name, lambda: ordinary_rows(changed, before, '1.0'))
        wrong = deepcopy(before);wrong['entries'][0]['rawPostings'][0]['id'] += '-wrong'
        refuses('posting-id', lambda: verify_raw(wrong))
        wrong = deepcopy(before);wrong['entries'][0]['rawPostings'][0]['signedMinor'] = float(wrong['entries'][0]['rawPostings'][0]['signedMinor'])
        refuses('typed-money', lambda: verify_raw(wrong))
        for label, method in GOALS.items():
            font = b.FONTS[label];actual, before, source = ordinary[font]
            current = serialized(actual) if method == ORDINARY else aggregate(before, actual, next(row for row in actual if 'fullTextPaint' in row), font)
            expected = ordinary_rows(current, before, font) if method == ORDINARY else aggregate_rows(current, before, font)
            folder = out / label;folder.mkdir()
            def write(name, value): (folder / name).write_text(json.dumps(value, ensure_ascii=False), encoding='utf-8')
            write('before.json', before)
            preimage = json.loads((source / 'preimage.json').read_bytes());preimage['evaluationLabel'] = label;write('preimage.json', preimage)
            write('guard.json', json.loads((source / 'guard.json').read_bytes()))
            write('observations.json', {'sourcePhase': h.PHASE, 'observations': current})
            sample = source / next(iter(ordinary_rows(actual, before, font)))
            for name in expected:
                if method == ORDINARY: shutil.copyfile(source / name, folder / name)
                else: shutil.copyfile(sample, folder / name)
            def manifest(): write('manifest.json', [{'path': path.relative_to(root).as_posix(), 'bytes': len(path.read_bytes()), 'sha256': digest(path.read_bytes())} for path in folder.iterdir() if path.name != 'manifest.json'])
            manifest();assert verify_exports(label, font)['nativeAllPassed'] is True
            target = folder / next(iter(expected));saved = target.read_bytes();target.write_bytes(b'bad')
            refuses('original-png-hash-' + label, lambda: verify_exports(label, font));manifest()
            refuses('original-png-decode-' + label, lambda: verify_exports(label, font))
            target.write_bytes(saved);manifest()
            guard = json.loads((folder / 'guard.json').read_bytes());guard['checkedBeforeActivityClose'] = False;write('guard.json', guard);manifest()
            refuses('source-before-close-' + label, lambda: verify_exports(label, font))
        sources = future_sources();pins = {'files': [{'path': path, 'sha256': sha} for path, sha in {**sources, b.PRODUCTION_APK: '1' * 64, h.TEST_APK: '2' * 64}.items()]}
        assert len(validate_manifest(pins, sources, '1' * 64, '2' * 64)) == 302
        for name in ('missing', 'duplicate', 'editor', 'unrelated-source', 'app-hash'):
            changed = deepcopy(pins)
            if name == 'missing': changed['files'].pop()
            elif name == 'duplicate': changed['files'].append(deepcopy(changed['files'][0]))
            else:
                path = b.EDITORS if name == 'editor' else next(path for path in sources if path != b.EDITORS) if name == 'unrelated-source' else b.PRODUCTION_APK
                next(row for row in changed['files'] if row['path'] == path)['sha256'] = '3' * 64
            refuses('closed-302-' + name, lambda: validate_manifest(changed, sources, '1' * 64, '2' * 64))
        assert all(re.fullmatch('[a-z0-9-]{1,24}', label) for label in [*GOALS, *WALLETS])
        assert not ({*GOALS, *WALLETS} & {'f18-res-red01', 'f18-green-normal02', 'f18-green-large02',
            'f18-goal-green-normal01', 'f18-goal-green-large01', 'f18-res-green-normal01', 'f18-res-green-large01',
            'f18-ggw-before01', 'f18-ggw-ordinary-n01', 'f18-ggw-ordinary-l01', 'f18-ggw-res-n01', 'f18-ggw-final01', 'f18-ggw-res-l01'})
        refuses('foreign-label', lambda: bounded_run('foreign', [ORDINARY], b.REMOTE))
        refuses('foreign-method', lambda: bounded_run(next(iter(GOALS)), [AGGREGATE], b.REMOTE))
    runner_checks = []
    for selected, label, remote, budget in [(ORDINARY, next(iter(GOALS)), b.REMOTE, 600), (AGGREGATE, list(GOALS)[2], b.REMOTE, 600), (b.WALLET, WALLETS[0], None, 120)]:
        for cause in ('', '\nSuppressed: late cleanup', '\nCaused by: late failure', '\nTimeoutException: late deadline'):
            with fenced() as (root, out, stack):
                stack.enter_context(patch.object(q, 'bindings'));stack.enter_context(patch.object(q, 'offline', return_value={}))
                stack.enter_context(patch.object(b, 'require_inactive'));stack.enter_context(patch.object(q, 'export'))
                phase, method = selected.split('#');fields = f'INSTRUMENTATION_STATUS: class={q.package}{phase}\nINSTRUMENTATION_STATUS: test={method}\nINSTRUMENTATION_STATUS: numtests=1\n'
                log = fields + 'INSTRUMENTATION_STATUS_CODE: 1\n' + fields + 'INSTRUMENTATION_STATUS_CODE: 0\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n' + cause + '\n'
                process = Mock(pid=1234, wait=Mock(return_value=0))
                def spawn(command, stdout, stderr):
                    assert command[command.index('class') + 1] == q.package + selected
                    assert ('qaExpectedFontScale' in command) is (remote is not None)
                    if remote: assert command[command.index('qaExpectedFontScale') + 1] == b.FONTS[label]
                    stdout.write(log.encode());return process
                stack.enter_context(patch.object(subprocess, 'Popen', side_effect=spawn))
                def summarize(command, **kwargs):
                    assert kwargs['timeout'] == 30
                    with patch.object(sys, 'argv', command[2:]), redirect_stdout(io.StringIO()): runpy.run_path(str(real_ev.parents[2] / 'scripts/summarize_android.py'), run_name='__main__')
                    return Mock(returncode=0)
                stack.enter_context(patch.object(subprocess, 'run', side_effect=summarize))
                with redirect_stdout(io.StringIO()):
                    if cause: refuses('late-log-' + selected + cause.split(':')[0], lambda: bounded_run(label, [selected], remote))
                    else: assert bounded_run(label, [selected], remote)['all_passed'] is True
                process.wait.assert_called_once_with(timeout=budget);runner_checks.append((selected, budget, bool(cause)))
    with fenced() as (_, out, stack):
        stack.enter_context(patch.object(q, 'bindings'));stack.enter_context(patch.object(q, 'offline', return_value={}))
        stack.enter_context(patch.object(b, 'require_inactive'));stack.enter_context(patch.object(b, 'timeout_diagnostics'))
        export = stack.enter_context(patch.object(q, 'export'))
        primary = subprocess.TimeoutExpired('native', 600);process = types.SimpleNamespace(pid=1235, wait=Mock(side_effect=primary))
        stack.enter_context(patch.object(subprocess, 'Popen', return_value=process))
        try: bounded_run(next(iter(GOALS)), [ORDINARY], b.REMOTE)
        except subprocess.TimeoutExpired as error: assert error is primary
        else: raise AssertionError('Timeout admitted')
        process.wait.assert_called_once_with(timeout=600);export.assert_not_called()
        assert (out / (next(iter(GOALS)) + '.log')).is_file();b.TIMED_OUT.clear()
    for state in (AssertionError('active'), RuntimeError('unknown')):
        with fenced() as (_, _, stack):
            stack.enter_context(patch.object(b, 'require_inactive', side_effect=state))
            mutate = stack.enter_context(patch.object(q, 'mutate'));wallet = stack.enter_context(patch.object(q, 'wallet'))
            restored = b.restore({'system': {'font_scale': {'exists': True, 'value': '1.0'}}}, {}, {}, state)
            assert restored['restorationStatus'] == 'unverified_active_or_unknown_native_left_intact'
            mutate.assert_not_called();wallet.assert_not_called()
    for failure_stage in ('native', 'exports'):
        with fenced() as (_, _, stack):
            primary = RuntimeError('Primary ' + failure_stage + ' failure')
            stack.enter_context(patch(__name__ + '.validate_pins', return_value={}))
            stack.enter_context(patch(__name__ + '.bindings'))
            stack.enter_context(patch(__name__ + '.remote_namespaces'))
            stack.enter_context(patch.object(b, 'require_inactive'))
            before_os = {'wm': {'size': 'Physical size: 540x1200', 'density': 'Physical density: 210', 'user-rotation': 'free', 'fixed-to-user-rotation': 'default'},
                'system': {'font_scale': {'exists': True, 'value': '1.0'}},
                'secure': {key: {'value': '0' if key != 'enabled_accessibility_services' else ''} for key in ('enabled_accessibility_services', 'accessibility_enabled', 'touch_exploration_enabled')}}
            stack.enter_context(patch.object(q, 'snapshot', return_value=before_os))
            wallet = stack.enter_context(patch.object(q, 'wallet', return_value=json.loads(b.REFERENCE.read_bytes())))
            font = stack.enter_context(patch.object(b, 'change_font'))
            run = stack.enter_context(patch(__name__ + '.bounded_run', side_effect=primary if failure_stage == 'native' else None))
            stack.enter_context(patch(__name__ + '.verify_exports', side_effect=primary))
            recovery = stack.enter_context(patch.object(b, 'restore', return_value={'cleanupErrors': []}))
            try: main('0' * 64, '1' * 64)
            except RuntimeError as error: assert error is primary
            else: raise AssertionError('Native failure did not stop remaining journeys')
            run.assert_called_once();font.assert_called_once();wallet.assert_called_once();recovery.assert_called_once()
    optimized = subprocess.run([sys.executable, '-O', '-B', __file__, '--self-test'], capture_output=True, timeout=20)
    assert optimized.returncode != 0 and b'QA assertions require normal Python' in optimized.stderr and not optimized.stdout
    assert real_files == {path.relative_to(real_ev).as_posix() for path in real_ev.rglob('*') if path.is_file()}, 'Actual evidence file-set changed during selftest; preserve additions'
    assert reserved == {name for name in namespaces() if (real_ev / name).exists()}
    print(json.dumps({'selftest': 'pass', 'adbInvocations': 0, 'realEvidenceFileSetUnchanged': True,
        'everyLoadedHelperStoreFenced': True, 'serializedActualOrdinaryNativeFixtures': 2,
        'serializedAggregateSchemaFixturesNotNativeEvidence': 2, 'allFourExportFixturesDecodedAndHashed': True,
        'aggregateJournalsBorrowActualNativeDaoOrder': True, 'entryAndPostingOrderIndependentPositive': True,
        'alteredMissingExtraDuplicateJournalAndPostingNegatives': 7,
        'futureManifestPopulation': 302, 'negativeControls': checks, 'boundedRunnerControls': runner_checks,
        'timeoutPreservesPrimaryAndRawLogNoKill': True, 'activeUnknownRecoveryRefused': True,
        'nativeAndExportFailureStopFurtherJourneys': True,
        'optimizedRefusal': True, 'futureReceiptAndRuntimeAdmissionNotPerformed': True}))


if __name__ == '__main__':
    if sys.argv[1:] == ['--self-test']: selftest()
    else:
        assert len(sys.argv) == 4 and sys.argv[1] == '--run', 'Use --self-test or --run ROOT_BUILD08_RECEIPT_SHA PINS08_SHA'
        main(sys.argv[2], sys.argv[3])
