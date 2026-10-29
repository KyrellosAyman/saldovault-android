"""Closed copied-history qualification; root owns native execution and review."""
import sys
if sys.flags.optimize:
    raise SystemExit('QA assertions require normal Python')
sys.dont_write_bytecode = True

from pathlib import Path
from datetime import datetime, timezone
from zoneinfo import ZoneInfo
import hashlib
import io
import json
import math
import os
import re
import subprocess
import types
import unicodedata

ROOT = Path('D:/_Personal_Apps/SaldoVault/worktrees/compact-native-navigation')
EV = ROOT / 'docs/evidence/compact-native'
HELPER = Path('D:/_Personal_Apps/SaldoVault/artifacts/compact-f18-followup04.py')
HELPER_SHA = 'c91417de06d13362d625d6b8dc135900abbd445f7418752b9721f668eb40d5ac'
ARCHIVE = EV / 'f18-history-controller02.py.txt'
PINFILE = EV / 'f18-integration-pins07.json'
PIN_SHA = 'e571fbb4e626d7f7e55b65432f77ecff2babe6901bdc166bdfbb8d6d536d17be'
SOURCE = EV / 'f18-source-pins07.json'
SOURCE_SHA = '91a3274dc2583a326207d80935fa0feac4c3481648452472c4ba49ecf615d35c'
METHOD = 'F18GoalsPhase#copiedExtremeNativeEgpHistoryHasWholeTextInFourModes'
PRODUCER_SHA = '73bf80f067593000b4f02786a17226622826f7e6f5121ef8ba9ef86390644528'
APP_SHA = 'b7c6221c49de9c9730e05756c787ba891935f6031692a99003ef580b047c3099'
TEST_APK = 'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'
TEST_SHA = 'bf58fd47bdf706f01713c35c9a638fd0c4bfb9ba1dc91651dc675cbe3ade4dc5'
META = 'f18-hist-ext-native02'
GOALS = {'f18-hist-ext-normal02': METHOD, 'f18-hist-ext-large02': METHOD}
WALLETS = ['f18-hew-before02', 'f18-hew-normal02', 'f18-hew-large02', 'f18-hew-spare02', 'f18-hew-final02']
MODES = ['en-dark', 'en-light', 'ar-dark', 'ar-light']
CASES = ['history-positive-max', 'history-negative-max']
IDENTITIES = [case + '-' + mode for mode in MODES for case in CASES]
PHASE = 'copied presentation, no persistence claim'
HISTORY_PHASE = 'copied history presentation; hypothetical OPENING replaces copied entries only; no persistence or full Statistics period/header claim'
SELECTION = 'Real section initializes native EGP from copied account; no selection activation, OS click, keyboard or reader acceptance'
CLOSE_LIMIT = 'ActivityScenario.close is synchronous and may block; the external controller must bound the invocation, with no fake cancellation claim.'
PINS = None


def digest(raw): return hashlib.sha256(raw).hexdigest()


raw = HELPER.read_bytes();assert digest(raw) == HELPER_SHA
f = types.ModuleType('f18_history_frozen_followup04');f.__file__ = str(HELPER)
exec(compile(raw, str(HELPER), 'exec'), f.__dict__)
b, q = f.b, f.q


def configure():
    b.ROOT, b.EV, q.root, q.ev, f.ROOT, f.EV = ROOT, EV, ROOT, EV, ROOT, EV
    b.GOALS, b.FONTS = GOALS, {label: '2.0' if 'large' in label else '1.0' for label in GOALS}
    b.WALLETS, b.LABELS, b.META = WALLETS, [*GOALS, *WALLETS], META
    f.namespaces = namespaces
    q.store, q.bindings, q.run = f.store, bindings, bounded_run


def namespaces():
    names = b.namespaces() | {META + '-packet.json'}
    for label in GOALS:
        names |= {label + '-diagnostic.json'}
        for stage in ('post-wallet', 'post-os'):
            names |= {label + '-' + stage + '-idle' + suffix for suffix in ('.txt', '.json')}
    return names


def validate_pins():
    assert Path(__file__).read_bytes() == ARCHIVE.read_bytes(), 'Controller differs from immutable archive'
    assert digest(PINFILE.read_bytes()) == PIN_SHA and digest(SOURCE.read_bytes()) == SOURCE_SHA
    pins = json.loads(PINFILE.read_bytes());source = json.loads(SOURCE.read_bytes())
    files = {row['path']: row['sha256'] for row in pins['files']}
    sources = {row['path']: row['sha256'] for row in source['files']}
    assert len(sources) == len(source['files']) == 300
    assert len(files) == len(pins['files']) == 302 and files == {**sources, b.PRODUCTION_APK: APP_SHA, TEST_APK: TEST_SHA}, 'Foreign frozen population'
    assert files[b.PRODUCER] == PRODUCER_SHA and files[b.EDITORS] == f.GREEN_EDITORS_SHA
    assert files['app/src/androidTest/java/com/saldovault/app/F18ColdGoalPhase01.kt'] == '393b4a3fef028bb0d61a4e56a67e0a4d97a08063739bf96d0fea94538cdb1a69'
    assert files['app/src/androidTest/java/com/saldovault/app/F18ReaderPhase01.kt'] == '1a5fcd990339690e2d39e69cd86189147dc9d1c8b4a78073aa0e08ca2eef0f30'
    for relative, sha in files.items():
        path = (ROOT / relative).resolve()
        assert path.is_relative_to(ROOT.resolve()) and path.is_file()
        assert re.fullmatch('[0-9a-f]{64}', sha) and digest(path.read_bytes()) == sha, ('Frozen input changed', relative)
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


def rect(value, compose=False, glyph=False):
    number = r'(-?\d+(?:\.\d+)?)'
    pattern = r'Rect\.fromLTRB\(' + ', '.join([number] * 4) + r'\)' if compose else r'\[' + number + ',' + number + r'\]\[' + number + ',' + number + r'\]'
    found = re.fullmatch(pattern, value);assert found, ('Malformed native rectangle', value)
    result = tuple(float(item) for item in found.groups())
    assert all(math.isfinite(item) for item in result)
    assert (result[2] >= result[0] if glyph else result[2] > result[0]) and result[3] > result[1]
    return result


def contains(outer, inner, tolerance=0):
    return outer[0] - tolerance <= inner[0] and outer[1] - tolerance <= inner[1] and inner[2] <= outer[2] + tolerance and inner[3] <= outer[3] + tolerance


def verify_paint(row, font):
    assert all(row[key] == float(font) for key in ('expectedFontScale', 'actualContextFontScale', 'actualActivityFontScale', 'actualPaintFontScale')), 'Wrong paint font'
    assert all(row[key] is True for key in ('complete', 'activityFocused', 'isPlaced', 'touchContained', 'touchClearOfIme', 'fullTextPaint')), 'Unsafe or clipped native text'
    assert row['activityImeVisible'] is False and row['ime'] == []
    assert type(row['windowId']) is int and row['windowId'] >= 0
    native, viewport, visual, touch = (rect(row[key]) for key in ('nativeWindow', 'viewport', 'visual', 'touch'))
    assert native == (0, 0, 540, 1200) and viewport == (0, 32, 540, 1168)
    assert contains(native, visual) and contains(viewport, visual) and contains(native, touch) and contains(viewport, touch), 'Native geometry escapes safe viewport'
    size = re.fullmatch(r'(\d+) x (\d+)', row['measuredSize']);assert size
    width, height = map(int, size.groups());assert width > 0 and height > 0
    root = rect(row['boundsInRoot'], True)
    assert abs(visual[2] - visual[0] - width) <= .2 and abs(visual[3] - visual[1] - height) <= .2
    assert root[2] - root[0] + .5 >= width and root[3] - root[1] + .5 >= height
    assert row['paintWidth'] == width and type(row['intrinsicWidth']) is int
    constraints = re.fullmatch(r'Constraints\(minWidth = (\d+), maxWidth = (\d+), minHeight = (\d+), maxHeight = (\d+|Infinity)\)', row['inputConstraints']);assert constraints
    minimum, maximum = map(int, constraints.groups()[:2])
    assert row['intrinsicWidth'] == min(max(math.ceil(row['resolvedMaxIntrinsicWidth']), minimum), maximum)
    assert width in (row['intrinsicWidth'], maximum)
    assert row['paintConstraints'] == f'Constraints(minWidth = 0, maxWidth = {width}, minHeight = {constraints[3]}, maxHeight = {constraints[4]})'
    assert type(row['softWrap']) is bool and type(row['rawDidOverflowWidth']) is bool and type(row['rawDidOverflowHeight']) is bool
    assert type(row['rawParagraphWidth']) in (int, float) and math.isfinite(row['rawParagraphWidth']) and row['rawParagraphWidth'] > 0
    assert row['didOverflowWidth'] is False and row['didOverflowHeight'] is False
    text = row['text'];assert isinstance(text, str) and text
    glyphs = row['glyphBounds']
    assert len(glyphs) == sum(not char.isspace() and unicodedata.category(char) != 'Cf' for char in text)
    for glyph in glyphs:
        assert contains((0, 0, width, height), rect(glyph, True, True), .55), 'Clipped glyph'
    lines = row['lines'];assert lines
    end = 0
    for line in lines:
        assert line['ellipsized'] is False and line['start'] == end
        assert type(line['end']) is int and type(line['visibleEnd']) is int and line['start'] <= line['visibleEnd'] <= line['end']
        assert contains((0, 0, width, height), (line['left'], line['top'], line['right'], line['bottom']), .5), 'Clipped line'
        assert line['right'] > line['left'] and line['bottom'] > line['top']
        end = line['end']
    length = len(text.encode('utf-16-le')) // 2
    assert end == lines[-1]['visibleEnd'] == length, 'Incomplete full text'


def expected_texts(identity):
    amount = '\u2066' + ('-' if 'negative-max' in identity else '') + '92233720368547758.07 EGP\u2069'
    arabic = '-ar-' in identity
    return ['أرصدة الإقفال اليومية' if arabic else 'Daily closing balances', '2026-10-20', amount,
            ('أول رصيد معلوم: ' if arabic else 'First known: ') + amount,
            ('آخر رصيد معلوم: ' if arabic else 'Last known: ') + amount]


def verify_fixture(row, before, font):
    identity = row['case'];assert identity in IDENTITIES
    assert all(row[key] == float(font) for key in ('expectedFontScale', 'actualContextFontScale', 'actualActivityFontScale'))
    assert row['sourcePhase'] == HISTORY_PHASE and row['selection'] == SELECTION
    assert row['financialMutation'] is False and row['appearanceMutation'] is False
    bank = next(account['id'] for account in before['accounts'] if account['name'] == 'Compact bank')
    minor = -(2**63 - 1) if 'negative-max' in identity else 2**63 - 1
    assert row['copiedAccountId'] == bank and row['copiedBankBalanceMinor'] == minor and row['actualOriginalBankBalanceMinor'] == 8750
    assert row['requestedFrom'] == row['requestedThrough'] == '2026-10-20' and row['nativeCurrency'] == 'EGP'
    zone = next((doc['payload'] for doc in before['documents'] if doc['id'] == 'setting:homeTimezone'), 'Africa/Cairo')
    assert row['homeZone'] == zone
    at = datetime(2026, 10, 20, 12, tzinfo=ZoneInfo(zone)).astimezone(timezone.utc)
    assert row['openingAt'] == row['domainAsOf'] == at.isoformat().replace('+00:00', 'Z')
    name = 'negative-max' if minor < 0 else 'positive-max'
    expected = {'id': 'f18-copied-history-' + name, 'key': 'f18-copied-history-' + name, 'kind': 'OPENING',
                'at': int(at.timestamp() * 1000), 'note': 'Hypothetical copied history only',
                'postings': [{'account': bank, 'minor': minor, 'currency': 'EGP'}, {'account': 'equity:EGP', 'minor': -minor, 'currency': 'EGP'}]}
    assert row['copiedEntries'] == [expected], 'Wrong copied balanced opening'
    assert row['expectedPoint'] == {'day': '2026-10-20', 'minor': minor, 'currency': 'EGP', 'complete': True, 'fxId': None}, 'Wrong or missing exact point'
    assert row['requiredTexts'] == expected_texts(identity)[1:]


def verify_rows(rows, before, font):
    fixtures = [row for row in rows if 'copiedEntries' in row]
    identities = [row['case'] for row in fixtures]
    assert identities == IDENTITIES
    assert all(set(row) == {'case', 'preparation'} and row['case'] in identities and row['preparation'] == 'Compose performScrollTo only; no activation/persistence claim' for row in rows if 'preparation' in row)
    paints = [row for row in rows if 'fullTextPaint' in row]
    assert len({row['case'] for row in paints}) == len(paints)
    expected_pngs = set()
    for fixture in fixtures:
        verify_fixture(fixture, before, font)
        identity = fixture['case'];texts = expected_texts(identity)
        counts = [row for row in rows if row.get('case') == identity and 'requiredText' in row]
        assert counts == [{'case': identity, 'requiredText': text, 'expectedCount': 1, 'actualCount': 1} for text in texts]
        current = [row for row in paints if row['case'].startswith(identity + '-text-')]
        assert current and [row['case'] for row in current] == [identity + '-text-' + str(index) for index in range(len(current))]
        for row in current: verify_paint(row, font)
        assert all([row['text'] for row in current].count(text) == 1 for text in texts), 'Required text missing from paint'
        assert not any(row['text'] in ('Rates missing', 'أسعار مفقودة') for row in current)
        expected_pngs.add(identity + '-before.png');expected_pngs.update(row['case'] + '.png' for row in current)
    assert len(rows) == len(fixtures) + sum('requiredText' in row for row in rows) + len(paints) + sum('preparation' in row for row in rows), 'Foreign observations'
    assert all(any(row['case'].startswith(identity + '-text-') for identity in identities) for row in paints)
    return expected_pngs


def bundle(label):
    folder = EV / label;assert folder.is_dir() and not folder.is_symlink()
    manifest = json.loads((folder / 'manifest.json').read_bytes())
    paths = list(folder.rglob('*'));assert all(not path.is_symlink() for path in paths)
    files = {path.relative_to(folder).as_posix(): path for path in paths if path.is_file() and path.name != 'manifest.json'}
    assert len(manifest) == len(files) == len({row['path'] for row in manifest})
    assert {(ROOT / row['path']).resolve() for row in manifest} == {path.resolve() for path in files.values()}
    for row in manifest:
        path = (ROOT / row['path']).resolve();assert path.is_relative_to(folder.resolve()) and path.is_file()
        raw = path.read_bytes();assert len(raw) == row['bytes'] and digest(raw) == row['sha256']
        if path.suffix == '.png':
            assert raw.startswith(b'\x89PNG\r\n\x1a\n')
            with q.Image.open(io.BytesIO(raw)) as image:
                assert image.format == 'PNG' and image.size == (540, 1200)
                image.load()
        else:
            assert path.suffix == '.json';json.loads(raw)
    return files


def verify_exports(label, font, failed=False):
    assert label in GOALS and font == b.FONTS[label]
    files = bundle(label)
    data = {name: json.loads(path.read_bytes()) for name, path in files.items() if name.endswith('.json')}
    before, preimage, guard = (data[name] for name in ('before.json', 'preimage.json', 'guard.json'))
    b.verify_raw(before)
    assert preimage['evaluationLabel'] == label and preimage['redContract'] is True
    assert all(preimage[key] == float(font) for key in ('fontScale', 'expectedFontScale', 'actualContextFontScale'))
    assert preimage['sourcePhase'] == PHASE and preimage['rawWallet'] == before and preimage['originalBankBalance'] == 8750
    assert preimage['appearanceMutation'] is False and preimage['financialMutation'] is False and preimage['activityCloseLimit'] == CLOSE_LIMIT
    assert guard['rawRowsUnchanged'] is True and guard['checkedBeforeActivityClose'] is True
    assert guard['beforeFingerprint'] == q.fingerprint and guard['after'] == before
    if failed:
        assert 'failure.json' in files and 'failure.png' in files and 'observations.json' not in files
        failure = data['failure.json'];assert isinstance(failure['failure'], str) and failure['failure']
        # Failed paint is never accepted; all original files were decoded and hashed above.
        return {'nativePassed': False, 'rawGuardVerifiedBeforeActivityClose': True, 'originalFilesValidated': len(files), 'failure': failure['failure']}
    assert 'failure.json' not in files and 'failure.png' not in files
    result = data['observations.json'];assert result['sourcePhase'] == PHASE
    pngs = verify_rows(result['observations'], before, font)
    assert set(files) == {'before.json', 'preimage.json', 'guard.json', 'observations.json', *pngs}
    return {'fontScale': float(font), 'modes': 4, 'copiedStates': 8, 'exactTextAssertions': 40,
            'nativePassed': True, 'fullTextPaintVerified': True, 'nativeGeometryVerified': True,
            'rawGuardVerifiedBeforeActivityClose': True, 'allOriginalPngsDecodedAndHashed': True,
            'persistenceQualified': False, 'readerQualified': False, 'pointerQualified': False}


def profile(before, font):
    expected = json.loads(json.dumps(before));expected['system']['font_scale'] = {'exists': True, 'value': font}
    return expected


def main(manifest_name, pin_sha):
    global PINS
    assert manifest_name == PINFILE.name and pin_sha == PIN_SHA, 'Use exact reviewed manifest and SHA'
    configure();PINS = validate_pins();b.PINS = PINS
    assert digest(b.REFERENCE.read_bytes()) == b.REFERENCE_SHA and digest(b.IDLE_ORIGINAL.read_bytes()) == b.IDLE_SHA
    assert b.activity_state(b.IDLE_ORIGINAL.read_bytes())['inactive']
    for name in namespaces(): assert not (EV / name).exists(), ('Refuse reused evidence namespace', name)
    b.require_inactive(META + '-admission-idle');bindings(PINS)
    before = q.snapshot()
    assert before['wm'] == {'size': 'Physical size: 540x1200', 'density': 'Physical density: 210', 'user-rotation': 'free', 'fixed-to-user-rotation': 'default'}
    assert before['system']['font_scale'] == {'exists': True, 'value': '1.0'}
    for key, values in [('enabled_accessibility_services', (None, '', 'null')), ('accessibility_enabled', (None, '0')), ('touch_exploration_enabled', (None, '0'))]: assert before['secure'][key]['value'] in values
    b.require_inactive(META + '-remote-idle')
    for label in GOALS: q.adb('shell', 'run-as', 'com.saldovault.app', 'test', '!', '-e', b.REMOTE + '/' + label)
    for label in WALLETS: q.adb('shell', 'run-as', 'com.saldovault.app', 'test', '!', '-e', 'files/qa-f02-' + label + '-wallet.json')
    f.store(META + '-environment-before.json', before)
    reference = json.loads(b.REFERENCE.read_bytes());original = None;primary = None;results = [];cleanup = []
    try:
        original = q.wallet(WALLETS[0]);assert original == reference
        for index, label in enumerate(GOALS):
            font = b.FONTS[label];attempt_error = None;ready = False
            try:
                b.change_font(label, font, before, 'large' if font == '2.0' else 'normal');ready = True
                q.run(label, [METHOD], b.REMOTE)
                results.append(verify_exports(label, font))
            except BaseException as error:
                attempt_error = error
                if primary is None: primary = error
                else: primary.add_note('Additional font failure: ' + repr(error))
                if (EV / label).is_dir():
                    try: f.store(label + '-diagnostic.json', verify_exports(label, font, failed=True))
                    except BaseException as diagnostic: error.add_note('Failed original export validation: ' + repr(diagnostic))
            # A failed font may only proceed after fresh complete inactivity and independent wallet/OS proof.
            b.require_inactive(label + '-post-wallet-idle')
            assert q.wallet(WALLETS[index + 1]) == original == reference
            b.require_inactive(label + '-post-os-idle')
            assert q.snapshot() == (profile(before, font) if ready else before)
            if isinstance(attempt_error, subprocess.TimeoutExpired): break
    except BaseException as error:
        if primary is None: primary = error
        elif error is not primary: primary.add_note('Progression refused: ' + repr(error))
    finally:
        restoration = b.restore(before, original, reference, primary);cleanup = restoration['cleanupErrors']
        try: f.store(META + '-environment-restored.json', restoration)
        except BaseException as error: cleanup.append({'action': 'restoration receipt', 'failure': repr(error)})
    if primary is not None:
        for error in cleanup: primary.add_note(str(error))
        raise primary
    assert not cleanup and len(results) == 2, cleanup
    f.store(META + '-packet.json', {'phase': 'unchanged copied extreme history baseline', 'nativeAllPassed': True,
        'results': results, 'restorationVerified': True, 'noLayoutChangeRequiredByThisProbe': True,
        'sourcePinsFile': PINFILE.name, 'sourcePinsSha256': PIN_SHA, 'productionApkSha256': APP_SHA,
        'controllerSha256': digest(Path(__file__).read_bytes()), 'frozenFollowupHelperSha256': HELPER_SHA,
        'persistenceQualified': False, 'readerQualified': False, 'pointerQualified': False})


def selftest():
    from contextlib import ExitStack, redirect_stdout
    from copy import deepcopy
    from tempfile import TemporaryDirectory
    from unittest.mock import Mock, patch
    import runpy
    def refuses(action):
        try: action()
        except (AssertionError, KeyError, ValueError, FileNotFoundError): return
        raise AssertionError('Negative control admitted')
    actual = json.loads((EV / 'f18-green-normal02/observations.json').read_bytes())
    before = json.loads((EV / 'f18-green-normal02/before.json').read_bytes())
    native_paints = [row for row in actual['observations'] if 'fullTextPaint' in row]
    for row in native_paints: verify_paint(row, '1.0')
    configure()
    original_names = {path.name for path in EV.iterdir() if path.name in namespaces()}
    original_files = {path.relative_to(EV).as_posix() for path in EV.rglob('*') if path.is_file()}
    inherited = subprocess.run([sys.executable, '-B', str(f.BASE_HELPER), '--self-test'], capture_output=True, timeout=60)
    assert inherited.returncode == 0, inherited.stderr.decode('utf-8')
    assert json.loads(inherited.stdout)['adbInvocations'] == 0
    negatives = 0
    with patch.object(q, 'adb', side_effect=AssertionError('Selftest attempted ADB')) as adb:
        configure()
        refuses(lambda: main('foreign.json', PIN_SHA))
        refuses(lambda: main(PINFILE.name, '0' * 64))
        bank = next(row['id'] for row in before['accounts'] if row['name'] == 'Compact bank')
        rows = []
        for identity in IDENTITIES:
            minor = -(2**63 - 1) if 'negative-max' in identity else 2**63 - 1
            name = 'negative-max' if minor < 0 else 'positive-max';texts = expected_texts(identity)
            rows.append({'case': identity, 'expectedFontScale': 1, 'actualContextFontScale': 1, 'actualActivityFontScale': 1,
                'sourcePhase': HISTORY_PHASE, 'selection': SELECTION, 'financialMutation': False, 'appearanceMutation': False,
                'copiedAccountId': bank, 'copiedBankBalanceMinor': minor, 'actualOriginalBankBalanceMinor': 8750,
                'requestedFrom': '2026-10-20', 'requestedThrough': '2026-10-20', 'nativeCurrency': 'EGP', 'homeZone': 'Africa/Cairo',
                'openingAt': '2026-10-20T09:00:00Z', 'domainAsOf': '2026-10-20T09:00:00Z',
                'copiedEntries': [{'id': 'f18-copied-history-' + name, 'key': 'f18-copied-history-' + name, 'kind': 'OPENING', 'at': 1792486800000,
                    'note': 'Hypothetical copied history only', 'postings': [{'account': bank, 'minor': minor, 'currency': 'EGP'}, {'account': 'equity:EGP', 'minor': -minor, 'currency': 'EGP'}]}],
                'expectedPoint': {'day': '2026-10-20', 'minor': minor, 'currency': 'EGP', 'complete': True, 'fxId': None}, 'requiredTexts': texts[1:]})
            rows.extend({'case': identity, 'requiredText': text, 'expectedCount': 1, 'actualCount': 1} for text in texts)
            for index, text in enumerate(texts):
                row = deepcopy(native_paints[0]);length = len(text.encode('utf-16-le')) // 2
                row.update(case=identity + '-text-' + str(index), text=text,
                    glyphBounds=['Rect.fromLTRB(0.0, 0.0, 12.0, 28.0)'] * sum(not char.isspace() and unicodedata.category(char) != 'Cf' for char in text),
                    lines=[{'start': 0, 'end': length, 'visibleEnd': length, 'ellipsized': False, 'left': 0, 'right': 12, 'top': 0, 'bottom': 28}])
                rows.append(row)
        rows = json.loads(json.dumps(rows, ensure_ascii=False))
        for font in ('1.0', '2.0'):
            for row in rows:
                for key in ('expectedFontScale', 'actualContextFontScale', 'actualActivityFontScale', 'actualPaintFontScale'):
                    if key in row: row[key] = float(font)
            assert len(verify_rows(rows, before, font)) == 48
        export_positives = 0
        for font, label in zip(('1.0', '2.0'), GOALS):
            with TemporaryDirectory() as temp, ExitStack() as stack:
                temporary = Path(temp);folder = temporary / label;folder.mkdir()
                stack.enter_context(patch.object(sys.modules[__name__], 'ROOT', temporary))
                stack.enter_context(patch.object(sys.modules[__name__], 'EV', temporary))
                serialized = deepcopy(rows)
                for row in serialized:
                    for key in ('expectedFontScale', 'actualContextFontScale', 'actualActivityFontScale', 'actualPaintFontScale'):
                        if key in row: row[key] = float(font)
                def write(name, value): (folder / name).write_bytes(json.dumps(value, ensure_ascii=False).encode())
                write('before.json', before)
                write('preimage.json', {'evaluationLabel': label, 'redContract': True, 'fontScale': float(font), 'expectedFontScale': float(font),
                    'actualContextFontScale': float(font), 'sourcePhase': PHASE, 'rawWallet': before, 'originalBankBalance': 8750,
                    'appearanceMutation': False, 'financialMutation': False, 'activityCloseLimit': CLOSE_LIMIT})
                write('guard.json', {'rawRowsUnchanged': True, 'checkedBeforeActivityClose': True, 'beforeFingerprint': q.fingerprint, 'after': before})
                write('observations.json', {'sourcePhase': PHASE, 'observations': serialized})
                png = io.BytesIO();q.Image.new('RGB', (540, 1200), 'white').save(png, format='PNG')
                for name in verify_rows(serialized, before, font): (folder / name).write_bytes(png.getvalue())
                def manifest():
                    write('manifest.json', [{'path': path.relative_to(temporary).as_posix(), 'bytes': len(path.read_bytes()), 'sha256': digest(path.read_bytes())}
                        for path in folder.iterdir() if path.name != 'manifest.json'])
                manifest();assert verify_exports(label, font)['nativePassed'] is True;export_positives += 1
                target = folder / (IDENTITIES[0] + '-before.png');saved = target.read_bytes()
                target.write_bytes(b'corrupt');refuses(lambda: verify_exports(label, font))
                manifest();refuses(lambda: verify_exports(label, font))
                target.write_bytes(saved);manifest()
                guard = json.loads((folder / 'guard.json').read_bytes());guard['checkedBeforeActivityClose'] = False
                write('guard.json', guard);manifest();refuses(lambda: verify_exports(label, font))
        for name in ('mode', 'font', 'point', 'opening', 'count', 'geometry', 'full', 'glyph', 'line', 'painttext'):
            changed = deepcopy(rows);paint = next(row for row in changed if 'fullTextPaint' in row)
            if name == 'mode': changed[0]['case'] = 'history-positive-max-en-other'
            elif name == 'font': paint['actualPaintFontScale'] = 1
            elif name == 'point': del changed[0]['expectedPoint']
            elif name == 'opening': changed[0]['copiedEntries'][0]['postings'][0]['minor'] -= 1
            elif name == 'count': next(row for row in changed if 'requiredText' in row)['actualCount'] = 0
            elif name == 'geometry': paint['visual'] = '[0.0,0.0][138.0,28.0]'
            elif name == 'full': paint['fullTextPaint'] = False
            elif name == 'glyph': paint['glyphBounds'][0] = 'Rect.fromLTRB(0.0, 0.0, 1000.0, 28.0)'
            elif name == 'line': paint['lines'][0]['visibleEnd'] -= 1
            elif name == 'painttext': paint['text'] = 'wrong text'
            refuses(lambda: verify_rows(changed, before, '2.0'));negatives += 1
        bad_wallet = deepcopy(before);bad_wallet['entries'][0]['rawPostings'][0]['id'] += '-changed'
        refuses(lambda: b.verify_raw(bad_wallet))
        for cause in ('Suppressed: late cleanup', 'Caused by: late cause', 'TimeoutException', 'clipped text'):
            refuses(lambda: f.require_clean_native_log('OK (1 test)\n' + cause))
        # Exercise the actual serializer/summarizer and closed bounded runner for both history and wallet.
        for label, selected, remote, font in [(next(iter(GOALS)), METHOD, b.REMOTE, '1.0'), (WALLETS[0], b.WALLET, None, None)]:
            for cause in ('', '\nSuppressed: late cleanup'):
                with TemporaryDirectory() as temp, ExitStack() as stack:
                    for module, key, value in [(b, 'EV', Path(temp)), (q, 'ev', Path(temp)), (f, 'EV', Path(temp)), (b.a.q, 'ev', Path(temp)), (sys.modules[__name__], 'EV', Path(temp))]: stack.enter_context(patch.object(module, key, value))
                    assert b.EV == q.ev == f.EV == b.a.q.ev == EV == Path(temp)
                    assert q.store.__globals__['EV'] == Path(temp)
                    stack.enter_context(patch.object(q, 'bindings'));stack.enter_context(patch.object(q, 'offline', return_value={}))
                    stack.enter_context(patch.object(b, 'require_inactive'));stack.enter_context(patch.object(q, 'export'))
                    phase, method = selected.split('#');fields = f'INSTRUMENTATION_STATUS: class={q.package}{phase}\nINSTRUMENTATION_STATUS: test={method}\nINSTRUMENTATION_STATUS: numtests=1\n'
                    log = fields + 'INSTRUMENTATION_STATUS_CODE: 1\n' + fields + 'INSTRUMENTATION_STATUS_CODE: 0\nINSTRUMENTATION_RESULT: stream=\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n' + cause + '\n'
                    def spawn(command, stdout, stderr):
                        assert command[command.index('class') + 1] == q.package + selected
                        assert ('qaExpectedFontScale' in command) is (font is not None)
                        if font: assert command[command.index('qaExpectedFontScale') + 1] == font
                        stdout.write(log.encode());return Mock(pid=12345, wait=Mock(return_value=0))
                    stack.enter_context(patch.object(b.subprocess, 'Popen', side_effect=spawn))
                    def summarize(command, **kwargs):
                        with patch.object(sys, 'argv', command[2:]), redirect_stdout(io.StringIO()): runpy.run_path(str(ROOT / 'scripts/summarize_android.py'), run_name='__main__')
                        return Mock(returncode=0)
                    stack.enter_context(patch.object(b.subprocess, 'run', side_effect=summarize))
                    with redirect_stdout(io.StringIO()):
                        if cause: refuses(lambda: bounded_run(label, [selected], remote))
                        else: assert bounded_run(label, [selected], remote)['all_passed'] is True
        with TemporaryDirectory() as temp, ExitStack() as stack:
            for module, key in [(b, 'EV'), (f, 'EV'), (q, 'ev'), (b.a.q, 'ev'), (sys.modules[__name__], 'EV')]: stack.enter_context(patch.object(module, key, Path(temp)))
            assert b.EV == q.ev == f.EV == b.a.q.ev == EV == Path(temp)
            stack.enter_context(patch.object(q, 'bindings'));stack.enter_context(patch.object(q, 'offline', return_value={}))
            stack.enter_context(patch.object(q, 'store'));stack.enter_context(patch.object(b, 'require_inactive'))
            stack.enter_context(patch.object(b, 'timeout_diagnostics'))
            export = stack.enter_context(patch.object(q, 'export'))
            process = Mock(pid=12346);process.wait.side_effect = subprocess.TimeoutExpired('native', 600)
            stack.enter_context(patch.object(b.subprocess, 'Popen', return_value=process))
            try: bounded_run(next(iter(GOALS)), [METHOD], b.REMOTE)
            except subprocess.TimeoutExpired: pass
            else: raise AssertionError('Timeout accepted')
            process.wait.assert_called_once_with(timeout=600);process.kill.assert_not_called();process.terminate.assert_not_called();export.assert_not_called()
        for selected, label, remote, args in [([f.GREEN], next(iter(GOALS)), b.REMOTE, ()), ([METHOD], WALLETS[0], None, ()), ([METHOD], next(iter(GOALS)), b.REMOTE, ('-e', 'qaExpectedFontScale', '2.0'))]: refuses(lambda: b.bounded_run(label, selected, remote, args=args))
        b.TIMED_OUT.clear();adb.assert_not_called()
    assert {path.name for path in EV.iterdir() if path.name in namespaces()} == original_names, 'Selftest changed reserved runtime namespace'
    assert {path.relative_to(EV).as_posix() for path in EV.rglob('*') if path.is_file()} == original_files, 'Selftest changed actual repository evidence file set'
    optimized = subprocess.run([sys.executable, '-O', '-B', __file__, '--self-test'], capture_output=True, timeout=20)
    assert optimized.returncode != 0 and b'QA assertions require normal Python' in optimized.stderr and not optimized.stdout
    print(json.dumps({'selftest': 'pass', 'adbInvocations': 0, 'actualRetainedNativePaintRecordsValidated': len(native_paints),
        'serializedHistorySchemaPositiveFonts': [1.0, 2.0], 'serializedExportBundlePositives': export_positives, 'exportHashDecodeGuardNegatives': 6, 'historySchemaNegatives': negatives,
        'changedRawPostingIdentityRefused': True, 'lateNativeCauseNegatives': 6,
        'actualSummarizerCleanPositives': 2, 'closedInvocationRefusals': 3,
        'nativeTimeoutPreservedWithoutKill': True, 'inheritedBaselineSelftests': True, 'optimizedRefusal': True,
        'allHelperStoresFencedToTemporaryDirectory': True, 'runtimeNamespaceUnchanged': True,
        'actualRepositoryEvidenceFileSetUnchanged': True, 'wrongManifestArgumentRefusals': 2,
        'historyNativeExecution': 'not_run', 'syntheticSchemaFixtureIsNotNativeHistoryEvidence': True}))


if __name__ == '__main__':
    if sys.argv[1:] == ['--self-test']: selftest()
    else:
        assert len(sys.argv) == 4 and sys.argv[1] == 'history', 'Use history MANIFEST_BASENAME MANIFEST_SHA256 or --self-test'
        main(sys.argv[2], sys.argv[3])
