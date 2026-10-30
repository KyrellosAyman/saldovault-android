"""Offline replay of the two retained history02 exports; no native entry point."""
import sys
if sys.flags.optimize:
    raise SystemExit('QA assertions require normal Python')
sys.dont_write_bytecode = True

from pathlib import Path
from copy import deepcopy
from unittest.mock import patch
import hashlib
import json
import os
import re
import subprocess
import types
import unicodedata

ROOT = Path('D:/_Personal_Apps/SaldoVault/worktrees/compact-native-navigation')
EV = ROOT / 'docs/evidence/compact-native'
HELPER = Path('D:/_Personal_Apps/SaldoVault/artifacts/compact-f18-history02.py')
HELPER_SHA = 'b2cda424b7f106e232f1df07f9fa88a98392e9500f1af7228c9f18067bb79b45'
ARCHIVE = EV / 'f18-history-controller03.py.txt'
DIAGNOSIS = EV / 'f18-history-glyph-review01.json'
DIAGNOSIS_SHA = 'a6379c9edc1bd83f6ba449d68f7bc15daf3a24ecd35ff68c1bfefaff9f8a5e99'
POSTFLIGHT = EV / 'f18-history-root-postflight07.json'
POSTFLIGHT_SHA = '2f5c1c572e8f50fbec9446fddae72232b99e25b52b654d61ef26a6a55c423045'
PIN_NAME = 'f18-integration-pins07.json'
PIN_SHA = 'e571fbb4e626d7f7e55b65432f77ecff2babe6901bdc166bdfbb8d6d536d17be'
BOUNDARY_CASES = ['history-' + sign + '-max-ar-' + theme + '-text-8'
                  for theme in ('dark', 'light') for sign in ('positive', 'negative')]
FORBIDDEN_ATTEMPTS = []
BOUNDARY_REPORTS = None


def digest(raw): return hashlib.sha256(raw).hexdigest()


def deny(*args, **kwargs):
    FORBIDDEN_ATTEMPTS.append('forbidden process/native/mutator call')
    raise RuntimeError('Offline history replay forbids subprocess, ADB, native actions and mutations')


def audit(event, args):
    if event in ('subprocess.Popen', 'os.system', 'os.posix_spawn', 'os.exec', 'os.spawn', 'os.startfile', 'os.startfile/2', 'os.kill', 'os.killpg', 'os.fork', 'os.forkpty'):
        deny()
    if event == 'open' and args[2] & (os.O_WRONLY | os.O_RDWR | os.O_CREAT | os.O_TRUNC | os.O_APPEND):
        deny()
    if event in ('os.remove', 'os.rename', 'os.mkdir', 'os.rmdir', 'os.link', 'os.symlink', 'os.truncate', 'os.chmod', 'os.chown', 'os.utime'):
        deny()


sys.addaudithook(audit)
for name in ('Popen', 'run', 'call', 'check_call', 'check_output', 'getoutput', 'getstatusoutput'):
    setattr(subprocess, name, deny)
for name in ('system', 'popen', 'startfile', 'execl', 'execle', 'execlp', 'execlpe', 'execv', 'execve', 'execvp', 'execvpe',
             'spawnl', 'spawnle', 'spawnlp', 'spawnlpe', 'spawnv', 'spawnve', 'spawnvp', 'spawnvpe', 'posix_spawn', 'posix_spawnp', 'kill', 'killpg', 'fork', 'forkpty'):
    if hasattr(os, name): setattr(os, name, deny)

raw = HELPER.read_bytes();assert digest(raw) == HELPER_SHA
h = types.ModuleType('f18_history_frozen02_offline03');h.__file__ = str(HELPER)
exec(compile(raw, str(HELPER), 'exec'), h.__dict__)
h.configure()
BASE_PAINT, BASE_RECT = h.verify_paint, h.rect
for module in (h, h.f, h.b, h.q, h.b.a, h.b.a.q):
    for name in ('adb', 'mutate', 'run', 'wallet', 'export', 'identity', 'bindings', 'snapshot', 'store', 'offline',
                 'bounded_run', 'probe_activity', 'require_inactive', 'timeout_diagnostics', 'change_font', 'restore', 'main', 'selftest', 'configure'):
        if hasattr(module, name): setattr(module, name, deny)


def endpoints(value):
    match = re.fullmatch(r'Rect\.fromLTRB\((-?\d+(?:\.\d+)?), (-?\d+(?:\.\d+)?), (-?\d+(?:\.\d+)?), (-?\d+(?:\.\d+)?)\)', value)
    assert match, 'Malformed glyph endpoints'
    return tuple(float(part) for part in match.groups())


def glyph_offsets(text):
    result = [];offset = 0
    for char in text:
        if not char.isspace() and unicodedata.category(char) != 'Cf': result.append((offset, char))
        offset += len(char.encode('utf-16-le')) // 2
    return result


def classify_boundary(row, font, index, box):
    assert row['case'] in BOUNDARY_CASES and font == '2.0', 'Uncalibrated inverted glyph context'
    identity = row['case'][:-7]
    assert row['text'] == h.expected_texts(identity)[2], 'Uncalibrated inverted glyph text'
    assert row['measuredSize'] == '292 x 126' and row['paintWidth'] == 292
    assert row['softWrap'] is True and row['fullTextPaint'] is True
    assert all(row[key] == 2 for key in ('expectedFontScale', 'actualContextFontScale', 'actualActivityFontScale', 'actualPaintFontScale'))
    offsets = glyph_offsets(row['text']);assert offsets[index] == (15, '7') and index == 14
    assert row['text'].startswith('\u2066') and row['text'].endswith('\u2069')
    left = 15 if 'negative' in row['case'] else 7
    assert box == (273, 0, left, 63), 'Uncalibrated caret endpoint pair'
    assert all(-.55 <= x <= 292.55 for x in (box[0], box[2])) and all(-.55 <= y <= 126.55 for y in (box[1], box[3]))
    assert box[3] > box[1]
    lines = row['lines'];assert len(lines) == 2
    first, second = lines
    assert first['start'] == 0 and first['end'] == first['visibleEnd'] == second['start'] == offsets[index][0] + 1 == 16
    assert first['ellipsized'] is False and second['ellipsized'] is False
    assert (first['left'], first['right'], first['top'], first['bottom']) == (left, 292, box[1], box[3])
    assert second['top'] == box[3] and second['bottom'] == 126
    previous = BASE_RECT(row['glyphBounds'][index - 1], True, True)
    assert previous[2] == box[0] and previous[1] == box[1] and previous[3] == box[3], 'Caret boundary not adjacent to preceding glyph'
    return {'case': row['case'], 'glyphArrayIndex': index, 'utf16Offset': 15,
            'returnedCaretEndpoints': list(box), 'paintSize': [292, 126], 'classification': 'calibrated LRI softwrap caret endpoint reversal'}


def verify_paint(row, font):
    allowed = {};records = []
    for index, value in enumerate(row['glyphBounds']):
        box = endpoints(value)
        if box[2] < box[0]:
            record = classify_boundary(row, font, index, box)
            assert value not in allowed and row['glyphBounds'].count(value) == 1
            allowed[value] = box;records.append(record)
    def checked_rect(value, compose=False, glyph=False):
        if compose and glyph and value in allowed: return allowed[value]
        return BASE_RECT(value, compose, glyph)
    # Keep raw caret endpoints, never their hull; all frozen checks still run on the unchanged row.
    verifier = types.FunctionType(BASE_PAINT.__code__, {**BASE_PAINT.__globals__, 'rect': checked_rect})
    verifier(row, font)
    if BOUNDARY_REPORTS is not None: BOUNDARY_REPORTS.extend(records)
    return records


h.verify_paint = verify_paint


def native_pass(label, selected):
    record = json.loads((EV / (label + '.json')).read_bytes())
    assert record['expected'] == record['completed_cases'] == record['passed'] == 1
    assert record['runner_completed'] is True and record['all_passed'] is True and record['failed'] == record['skipped'] == 0
    assert record['cases'] == [{'test': h.q.package + selected, 'status_code': 0, 'passed': True}]
    assert record['release_authorized'] is False
    log = (EV / (label + '.log')).read_text(encoding='utf-8')
    h.f.require_clean_native_log(log)
    assert re.findall(r'(?m)^INSTRUMENTATION_STATUS_CODE: (-?\d+)\s*$', log) == ['1', '0']
    assert re.findall(r'(?m)^INSTRUMENTATION_CODE: (-?\d+)\s*$', log) == ['-1']
    assert 'OK (1 test)' in log and not re.search(r'INSTRUMENTATION_(?:FAILED|ABORTED)|shortMsg=|Process crash', log)


def evidence_paths(diagnosis):
    paths = {Path(__file__), ARCHIVE, HELPER, h.ARCHIVE, DIAGNOSIS, POSTFLIGHT, h.PINFILE, h.SOURCE, h.b.REFERENCE,
             EV / 'f18-hist-ext-native02-environment-before.json', EV / 'f18-hist-ext-native02-environment-restored.json'}
    for row in diagnosis['pins']: paths.add(ROOT / row['path'])
    for label in h.GOALS:
        manifest = EV / label / 'manifest.json';paths.add(manifest)
        for row in json.loads(manifest.read_bytes()): paths.add(ROOT / row['path'])
    for label in [*h.GOALS, *(name for name in h.WALLETS if 'spare' not in name)]:
        paths |= {EV / (label + suffix) for suffix in ('.json', '.log')}
        if label not in h.GOALS: paths.add(EV / (label + '-wallet.json'))
    for key in ('installedAar', 'installedClasses'): paths.add(Path(diagnosis['composeEvidence'][key]['path']))
    return paths


def snapshot(paths):
    return {str(path): {'bytes': len(raw), 'sha256': digest(raw)} for path in sorted(paths) for raw in [path.read_bytes()]}


def replay(manifest_name, pin_sha):
    global BOUNDARY_REPORTS
    assert manifest_name == PIN_NAME and pin_sha == PIN_SHA, 'Only fixed reviewed history02 profile is supported'
    assert digest(DIAGNOSIS.read_bytes()) == DIAGNOSIS_SHA and digest(POSTFLIGHT.read_bytes()) == POSTFLIGHT_SHA
    assert Path(__file__).read_bytes() == ARCHIVE.read_bytes(), 'Offline validator differs from its frozen archive'
    diagnosis = json.loads(DIAGNOSIS.read_bytes());postflight = json.loads(POSTFLIGHT.read_bytes())
    assert diagnosis['composeEvidence']['version'] == '1.9.4'
    for row in diagnosis['pins']:
        raw = (ROOT / row['path']).read_bytes();assert len(raw) == row['bytes'] and digest(raw) == row['sha256']
    for key in ('installedAar', 'installedClasses'):
        row = diagnosis['composeEvidence'][key];assert digest(Path(row['path']).read_bytes()) == row['sha256']
    owned = evidence_paths(diagnosis);before = snapshot(owned)
    pins = h.validate_pins()
    assert len(pins['files']) == 302
    assert digest(h.b.REFERENCE.read_bytes()) == h.b.REFERENCE_SHA
    assert postflight['bothNativeMethodsPassed'] is True and postflight['historyPresentationAccepted'] is False
    assert postflight['hostPrimary'] == 'AssertionError()' and postflight['fourFullRawWalletReadbacksExact'] is True
    assert postflight['all302InstalledAndLocalBindingsMatch'] is True and postflight['originalOSRestored'] is True and postflight['nativeInactive']['inactive'] is True
    BOUNDARY_REPORTS = [];results = [];files = [];paint_count = 0;case_count = 0;glyph_count = 0
    for label in h.GOALS:
        font = h.b.FONTS[label];native_pass(label, h.METHOD)
        results.append(h.verify_exports(label, font))
        current = h.bundle(label);files.extend(current)
        observations = json.loads((EV / label / 'observations.json').read_bytes())['observations']
        paints = [row for row in observations if 'fullTextPaint' in row]
        paint_count += len(paints);case_count += sum('copiedEntries' in row for row in observations)
        glyph_count += sum(len(row['glyphBounds']) for row in paints)
    boundaries = BOUNDARY_REPORTS;BOUNDARY_REPORTS = None
    assert [row['case'] for row in boundaries] == BOUNDARY_CASES and len(boundaries) == 4
    assert (case_count, paint_count, sum(name.endswith('.png') for name in files), len(files), glyph_count) == (16, 144, 160, 168, 4280)
    calibrations = diagnosis['originalInspection']['images'];assert len(calibrations) == 4
    for row in calibrations:
        path = ROOT / row['path'];assert path in owned
        with h.q.Image.open(path) as image:
            image.load();assert image.size == (540, 1200)
            a, b = row['boundary7Region'], row['sameFrameOrdinary7Region']
            assert a == [310, 1042, 329, 1105] and b == ([158, 1042, 177, 1105] if 'negative' in path.name else [291, 1042, 310, 1105])
            boundary = [image.getpixel((x, y)) for y in range(a[1], a[3]) for x in range(a[0], a[2])]
            ordinary = [image.getpixel((x, y)) for y in range(b[1], b[3]) for x in range(b[0], b[2])]
            assert boundary == ordinary and len(boundary) == row['comparedPixels'] == 1197
            assert sum(pixel != boundary[0] for pixel in boundary) == row['boundaryNonBackgroundPixels'] == 162
    reference = json.loads(h.b.REFERENCE.read_bytes())
    for label in (name for name in h.WALLETS if 'spare' not in name):
        native_pass(label, h.b.WALLET)
        assert json.loads((EV / (label + '-wallet.json')).read_bytes()) == reference
    restoration = json.loads((EV / 'f18-hist-ext-native02-environment-restored.json').read_bytes())
    original_os = json.loads((EV / 'f18-hist-ext-native02-environment-before.json').read_bytes())
    assert restoration['before'] == restoration['after'] == original_os
    assert restoration['matchesOriginal'] is True and restoration['walletExactlyRestored'] is True and restoration['restorationStatus'] == 'verified'
    assert restoration['cleanupErrors'] == [] and restoration['timedOutHostAdbPids'] == [] and restoration['primaryFailure'] == 'AssertionError()'
    assert snapshot(owned) == before, 'An owned replay input changed during validation'
    assert not FORBIDDEN_ATTEMPTS
    return {'profile': 'revalidate-history02', 'offlineCandidateValidationPassed': True, 'nativeMethodsPreviouslyPassed': 2,
            'nativeFailureClaim': False, 'host02PrimaryPreserved': restoration['primaryFailure'], 'results': results,
            'counts': {'copiedCells': case_count, 'paintRecords': paint_count, 'glyphs': glyph_count, 'pngs': 160, 'files': len(files)},
            'calibratedBoundaryCases': boundaries, 'sameFramePixelExactCalibrations': 4, 'ownedReplayInputs': before,
            'priorRootPostflightSha256': POSTFLIGHT_SHA, 'historicalWalletAndOsRestorationVerified': True,
            'currentDeviceStateClaim': False, 'newNativeRuns': 0, 'adbCalls': 0, 'subprocessCalls': 0, 'mutations': 0,
            'sourceAndPhysicalApkPins07Rechecked': True, 'currentInstalledApkClaim': False,
            'adoption': 'Requires fresh specification review followed by fresh quality review; root owns acceptance.',
            'limits': 'Copied history presentation only; no persistence, full Statistics header, reader, pointer, physical-device or release qualification.'}


def selftest():
    def refuses(action, expected=(AssertionError, KeyError, ValueError, FileNotFoundError)):
        try: action()
        except expected: return
        raise AssertionError('Negative control admitted')
    positives = []
    for label in h.GOALS:
        rows = json.loads((EV / label / 'observations.json').read_bytes())['observations']
        for row in rows:
            if 'fullTextPaint' in row: positives.extend(verify_paint(row, h.b.FONTS[label]))
    assert len(positives) == 4
    rows = json.loads((EV / 'f18-hist-ext-large02/observations.json').read_bytes())['observations']
    original = next(row for row in rows if row.get('case') == BOUNDARY_CASES[0])
    controls = ['left-outside', 'right-negative', 'ordinary-outside', 'nonboundary', 'not-line-left', 'next-line', 'vertical', 'no-wrap', 'ellipsis', 'text', 'font', 'prior-glyph', 'context', 'viewport', 'overflow', 'incomplete-line']
    for name in controls:
        row = deepcopy(original)
        if name == 'left-outside': row['glyphBounds'][14] = 'Rect.fromLTRB(1000.0, 0.0, 7.0, 63.0)'
        elif name == 'right-negative': row['glyphBounds'][14] = 'Rect.fromLTRB(273.0, 0.0, -1.0, 63.0)'
        elif name == 'ordinary-outside': row['glyphBounds'][0] = 'Rect.fromLTRB(0.0, 0.0, 1000.0, 63.0)'
        elif name == 'nonboundary': row['glyphBounds'][13], row['glyphBounds'][14] = row['glyphBounds'][14], row['glyphBounds'][13]
        elif name == 'not-line-left': row['glyphBounds'][14] = 'Rect.fromLTRB(273.0, 0.0, 8.0, 63.0)'
        elif name == 'next-line': row['lines'][1]['start'] = 17
        elif name == 'vertical': row['glyphBounds'][14] = 'Rect.fromLTRB(273.0, 1.0, 7.0, 63.0)'
        elif name == 'no-wrap': row['softWrap'] = False
        elif name == 'ellipsis': row['lines'][0]['ellipsized'] = True
        elif name == 'text': row['text'] = row['text'].replace('9223', '8223')
        elif name == 'font': row['actualPaintFontScale'] = 1
        elif name == 'prior-glyph': row['glyphBounds'][13] = 'Rect.fromLTRB(254.0, 0.0, 272.0, 63.0)'
        elif name == 'context': row['case'] = row['case'].replace('-ar-', '-en-')
        elif name == 'viewport': row['viewport'] = '[0.0,32.0][540.0,1100.0]'
        elif name == 'overflow': row['didOverflowWidth'] = True
        elif name == 'incomplete-line': row['lines'][1]['visibleEnd'] -= 1
        refuses(lambda: verify_paint(row, '2.0'))
    unchanged_rect = original['glyphBounds'][14]
    refuses(lambda: BASE_RECT(unchanged_rect, True, True))
    assert endpoints(unchanged_rect) == (273, 0, 7, 63)
    for label in h.GOALS:
        for name in ('manifest.json', 'history-positive-max-en-dark-text-0.png'):
            missing = (EV / label / name).resolve();read = Path.read_bytes
            def missing_read(path):
                if path.resolve() == missing: raise FileNotFoundError(str(missing))
                return read(path)
            with patch.object(Path, 'read_bytes', missing_read): refuses(lambda: h.verify_exports(label, h.b.FONTS[label]))
    original_rows = deepcopy(rows);before = json.loads((EV / 'f18-hist-ext-large02/before.json').read_bytes())
    del original_rows[0]['expectedPoint'];refuses(lambda: h.verify_rows(original_rows, before, '2.0'))
    for action in (lambda: subprocess.run(['adb']), lambda: h.q.adb('devices'), lambda: h.q.mutate('settings'), lambda: h.q.wallet('unused'),
                   lambda: h.q.store('unused', {}), lambda: h.b.restore(None, None, None, None), lambda: os.system('unused'),
                   lambda: sys.audit('subprocess.Popen', 'unused', [], None, None),
                   lambda: sys.audit('open', 'unused', 'xb', os.O_CREAT | os.O_WRONLY),
                   lambda: os.kill(0, 0)):
        refuses(action, (RuntimeError,))
    forbidden = len(FORBIDDEN_ATTEMPTS);assert forbidden == 10;FORBIDDEN_ATTEMPTS.clear()
    refuses(lambda: replay('foreign.json', PIN_SHA));refuses(lambda: replay(PIN_NAME, '0' * 64))
    print(json.dumps({'selftest': 'pass', 'actualGlyphsChecked': 4280, 'calibratedBoundaryPositives': 4,
        'glyphContextOverflowLineRefusals': len(controls), 'ordinaryRectangleOrderingPreserved': True, 'missingOriginalRefusals': 4,
        'missingPointRefusal': True, 'forbiddenOperationRefusals': forbidden, 'wrongProfilePinsRefusals': 2,
        'subprocessCalls': 0, 'adbCalls': 0, 'mutations': 0, 'memoryOnlyControls': True, 'wholeEvidenceDirectoryStabilityRequired': False}))


if __name__ == '__main__':
    if sys.argv[1:] == ['--self-test']: selftest()
    else:
        assert len(sys.argv) == 4 and sys.argv[1] == 'revalidate-history02', 'Use revalidate-history02 MANIFEST_BASENAME MANIFEST_SHA256 or --self-test'
        print(json.dumps(replay(sys.argv[2], sys.argv[3]), ensure_ascii=False))
