"""Closed BUILD12 integration matrix. Root owns adoption, build, install and dispatch."""
import sys
if sys.flags.optimize:
    raise SystemExit('QA assertions require normal Python')
sys.dont_write_bytecode = True

from pathlib import Path
from copy import deepcopy
import argparse
import ast
import hashlib
import io
import json
import os
import re
import subprocess
import time
import types
import uuid

ART = Path('D:/_Personal_Apps/SaldoVault/artifacts')
ROOT = Path('D:/_Personal_Apps/SaldoVault/worktrees/compact-native-navigation')
BASE_EV = ROOT / 'docs/evidence/compact-native'
EV = None
SOURCE = BASE_EV / 'f17-integration-source-pins12.json'
BUILD = BASE_EV / 'f17-integration-build12.json'
PINS = BASE_EV / 'f17-integration-pins12.json'
OLD_SOURCE = BASE_EV / 'f18-source-pins11.json'
OLD_SOURCE_SHA = 'cece6f125f09dcdb3a9cb41ab4c0afb1e7dbe99d62498c9b9bb4831210f9ac54'
PACKAGE_RECEIPT = ART / 'f17-merge-source01/receipt.json'
PACKAGE_SHA = '206e4766cf84e22fc78fd489103084217b6c5480bcb87c524423ea0251742b3c'
ADMISSION = ART / 'f17-combined-native-admission01.json'
ADMISSION_SHA = 'f2df11b3d2302c12d9c4a98f1ea0d0c365789374b284c50d1564f3a311298d1e'
APP_APK = 'app/build/outputs/apk/debug/app-x86_64-debug.apk'
TEST_APK = 'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'
BUDGET_SOURCE = 'app/src/androidTest/java/com/saldovault/app/BudgetPersistenceTest.kt'
BUDGET_SHA = 'dd5f6fe3b429f3d529fd811419e0964d220acf6822109790829ac3ad32106823'
ADDITIONS = {'.maestro/f17-budget-source.yaml', BUDGET_SOURCE,
             'app/src/androidTest/java/com/saldovault/app/BudgetUiPhase.kt'}
TASKS = [':app:assembleDebug', ':app:assembleDebugAndroidTest', ':app:lintDebug', ':core:test', ':app:testDebugUnitTest']
BUDGET_METHODS = ['scopedHistoryUsesOriginalQuoteThroughRefundsAndRollover',
    'allAccountCategoryAndMonthScopesReconcileExactExpensePostings',
    'missingRateStopsCarryUntilResetAndNeverBecomesACompleteZero',
    'negativeAndZeroSpendingRetainExactAllowanceAndArchiveHistory',
    'nextPeriodTargetSurvivesEncryptedReopenAndCannotChangeScope']
FROZEN = {
    'compact-f18-goal-green02.py': 'd7473bb74df5cdfdba3ff6be3d02177986f89ab2edd0275f61fbbe248a157538',
    'compact-f18-history03.py': 'cf9ea6d1fac3acfc775d6efba427a7531d4fd5d3e94a88921c14909394325565',
    'compact-f18-history02.py': 'b2cda424b7f106e232f1df07f9fa88a98392e9500f1af7228c9f18067bb79b45',
    'compact-f18-followup04.py': 'c91417de06d13362d625d6b8dc135900abbd445f7418752b9721f668eb40d5ac',
    'compact-f18-baseline02.py': '3aea348cccc4211062a237ba12de52ed084944e42e41bfdd86958cd7c838e020',
    'compact-statistics-native13.py': '27ca2184799dc2720fc84b03b3c721e9d5b21ca115bd9c6aab1b49a4af7008b2',
    'compact-f03-native03.py': '47c2bc7500b1cf68fdb03e11a812a41f6d1d4fe4449ab6500ee1804e7b7ab8d6'}
PIN_SHA = BUILD_SHA = SOURCE_SHA = None
JOBS = {}
FONTS = {}
OS_BEFORE = None
CURRENT_FONT = '1.0'
TIMED_OUT = []
RESERVED = set()


def digest(raw): return hashlib.sha256(raw).hexdigest()


for name, sha in FROZEN.items():
    assert digest((ART / name).read_bytes()) == sha, ('Frozen helper changed', name)
g = types.ModuleType('f17_frozen_goal_green02')
g.__file__ = str(ART / 'compact-f18-goal-green02.py')
exec(compile(Path(g.__file__).read_bytes(), g.__file__, 'exec'), g.__dict__)
h, f, b, q, a = g.h, g.f, g.b, g.q, g.b.a
ORIGINAL_BINDINGS = f.original_bindings
HISTORY = h.METHOD
ORDINARY, AGGREGATE = g.ORDINARY, g.AGGREGATE
WALLET = b.WALLET
BUDGET = 'BudgetPersistenceTest'

# Reuse only these pure calibrated functions; history03's process-global offline audit is not imported.
cal = types.ModuleType('f17_pure_history03')
cal.__dict__.update(h=h, BASE_PAINT=h.verify_paint, BASE_RECT=h.rect,
    BOUNDARY_CASES=['history-' + sign + '-max-ar-' + theme + '-text-8'
                    for theme in ('dark', 'light') for sign in ('positive', 'negative')],
    BOUNDARY_REPORTS=None, re=re, unicodedata=__import__('unicodedata'), types=types)
tree = ast.parse((ART / 'compact-f18-history03.py').read_text(encoding='utf-8'))
pure = {'endpoints', 'glyph_offsets', 'classify_boundary', 'verify_paint'}
nodes = [node for node in tree.body if isinstance(node, ast.FunctionDef) and node.name in pure]
assert {node.name for node in nodes} == pure
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(ART / 'compact-f18-history03.py'), 'exec'), cal.__dict__)
h.verify_paint = cal.verify_paint
MODULES = (g, h, f, b, q, a, a.q)


def file_map(data, count):
    rows = data['files']
    result = {row['path']: row['sha256'] for row in rows}
    assert len(rows) == len(result) == count, ('Unexpected exact pin population', count, len(rows), len(result))
    assert all(type(path) is str and path and '\\' not in path and not Path(path).is_absolute()
               and '..' not in Path(path).parts and re.fullmatch('[0-9a-f]{64}', sha) for path, sha in result.items())
    return result


def checked_file(relative):
    path = ROOT / relative
    assert not path.is_symlink() and path.resolve().is_relative_to(ROOT.resolve()) and path.is_file(), relative
    return path


def validate_profile():
    assert all(re.fullmatch('[0-9a-f]{64}', value or '') for value in (PIN_SHA, BUILD_SHA))
    assert digest(OLD_SOURCE.read_bytes()) == OLD_SOURCE_SHA
    old = file_map(json.loads(OLD_SOURCE.read_bytes()), 300)
    assert not ADDITIONS & old.keys()
    assert digest(PACKAGE_RECEIPT.read_bytes()) == PACKAGE_SHA and digest(ADMISSION.read_bytes()) == ADMISSION_SHA
    package = json.loads(PACKAGE_RECEIPT.read_bytes())
    assert digest(BUILD.read_bytes()) == BUILD_SHA and digest(PINS.read_bytes()) == PIN_SHA
    receipt, pins = json.loads(BUILD.read_bytes()), json.loads(PINS.read_bytes())
    source_sha = digest(SOURCE.read_bytes())
    assert receipt['sourcePins'] == pins['sourcePins'] == SOURCE.name
    assert receipt['sourcePinsSha256'] == pins['sourcePinsSha256'] == source_sha
    if SOURCE_SHA is not None: assert source_sha == SOURCE_SHA, 'Source manifest changed after admission'
    sources = file_map(json.loads(SOURCE.read_bytes()), 303)
    assert sources.keys() == old.keys() | ADDITIONS, 'Root source count/path set differs; refuse without broadening'
    expected = {relative: package['candidate_sha256'][Path(candidate).name]
                for candidate, relative in package['candidate_map'].items()}
    expected['app/src/main/java/com/saldovault/app/Ui.kt'] = package['files']['app/src/main/java/com/saldovault/app/Ui.kt']['working_sha256']
    expected[BUDGET_SOURCE] = BUDGET_SHA
    assert all(sources[path] == sha for path, sha in expected.items()), 'Reviewed merge candidate differs'
    assert receipt['exitCode'] == 0 and receipt['all303SourceInputsMatch'] is True
    assert receipt['tasks'] == TASKS and receipt['compilerExecutionStrategy'] == 'in-process'
    assert receipt['nativeExecuted'] is False and receipt['jvmExecuted'] is True
    lint = receipt['lint']
    assert isinstance(lint, dict) and all(key in ('Warning', 'Information', 'Error', 'Fatal') and type(value) is int and value >= 0 for key, value in lint.items())
    assert not lint.get('Error', 0) and not lint.get('Fatal', 0)
    log = receipt['log'];assert set(log) == {'path', 'sha256'}
    assert log['path'] == 'docs/evidence/compact-native/f17-integration-build12.log'
    assert digest(checked_file(log['path']).read_bytes()) == log['sha256']
    artifacts = file_map(receipt, 2);assert artifacts.keys() == {APP_APK, TEST_APK}
    files = file_map(pins, 305)
    assert files == {**sources, **artifacts}, 'Receipt/APK/source association differs'
    for row in receipt['files']:
        assert type(row['bytes']) is int and row['bytes'] > 0 and checked_file(row['path']).stat().st_size == row['bytes']
    for relative, sha in files.items():
        assert digest(checked_file(relative).read_bytes()) == sha, ('Frozen source/APK changed', relative)
    audit_budget(checked_file(BUDGET_SOURCE).read_text(encoding='utf-8'))
    return pins


def audit_budget(text):
    assert re.findall(r'@Test\s+fun\s+(\w+)\(', text) == BUDGET_METHODS
    assert 'VaultApp' not in text and 'UUID.randomUUID()' in text
    assert 'private val name="budget-${UUID.randomUUID()}.db"' in text
    assert '@After fun cleanup(){if(::db.isInitialized)db.close();context.deleteDatabase(name)}' in text


def store(name, data):
    assert name in RESERVED and Path(name).name == name and EV is not None, ('Unreserved output', name)
    raw_store(name, (json.dumps(data, ensure_ascii=False, indent=2) + '\n').encode('utf-8'))


def raw_store(name, raw):
    assert name in RESERVED and Path(name).name == name and EV is not None, ('Unreserved output', name)
    with (EV / name).open('xb') as stream:
        stream.write(raw);stream.flush();os.fsync(stream.fileno())


def identity():
    q.identity()
    assert q.prefix[1:] == ['-P', '5071', '-s', '127.0.0.1:18711'] and q.avd == 'SaldoVault_CompactEntry_API36'
    assert q.adb('shell', 'getprop', 'ro.hardware').strip() == b'ranchu'


def bindings():
    pins = validate_profile()
    identity()
    ORIGINAL_BINDINGS(pins)
    return pins


def inactive(name):
    identity()
    raw = q.adb('shell', 'dumpsys', 'activity')
    raw_store(name + '.txt', raw)
    try: state = a.activity_state(raw)
    except BaseException as error:
        store(name + '.json', {'inactive': False, 'status': 'unknown_refuse', 'failure': repr(error), 'sha256': digest(raw)})
        raise
    store(name + '.json', state)
    assert state['inactive'], 'Active or unknown native work; no new invocation or font mutation'
    return state


def expected_os(font):
    result = deepcopy(OS_BEFORE)
    result['system']['font_scale'] = {'exists': True, 'value': font}
    return result


def timed_out_clients():
    clients = []
    for tracked in [TIMED_OUT, *(getattr(module, 'TIMED_OUT', []) for module in MODULES)]:
        for process in tracked:
            if not any(process is previous for previous in clients): clients.append(process)
    return clients


def require_clients_completed():
    records = []
    for process in timed_out_clients():
        try: code = process.poll()
        except BaseException as error:
            raise AssertionError('Timed-out host client completion unknown; leave client/native intact') from error
        assert type(code) is int, 'Timed-out host client pending or completion unknown; leave client/native intact'
        records.append({'pid': process.pid, 'returncode': code})
    return records


def admit(name):
    require_clients_completed()
    inactive(name + '-idle')
    bindings()
    observed = q.snapshot()
    assert observed == expected_os(CURRENT_FONT), 'Full OS/permissions/offline profile changed'
    store(name + '-admission.json', observed)
    return observed


def change_font(name, font):
    global CURRENT_FONT
    assert font in ('1.0', '2.0')
    admit(name)
    if font != CURRENT_FONT:
        require_clients_completed()
        q.mutate('settings', 'put', 'system', 'font_scale', font)
    observed = q.snapshot()
    assert observed == expected_os(font), 'Full profile differs after font mutation'
    CURRENT_FONT = font
    store(name + '-profile.json', observed)


def clean_native(raw, methods):
    text = raw.decode('utf-8').replace('\r\n', '\n')
    f.require_clean_native_log(text)
    assert not re.search(r'INSTRUMENTATION_(?:FAILED|ABORTED)|shortMsg=|Process crash|FATAL EXCEPTION|(?:\w+\.)*\w*(?:Exception|Error)\b|FAILURES!!!', text), 'Native failure, including late teardown'
    expected = {q.package + method for method in methods}
    fields, starts, ends, codes = {}, [], [], []
    for line in text.splitlines():
        if line.startswith('INSTRUMENTATION_STATUS: '):
            key, sep, value = line[len('INSTRUMENTATION_STATUS: '):].partition('=')
            if sep:
                assert key not in fields, 'Duplicate status field'
                fields[key] = value
        elif line.startswith('INSTRUMENTATION_STATUS_CODE: '):
            code = int(line.split(': ', 1)[1]);codes.append(code)
            assert int(fields['numtests']) == len(expected)
            case = fields['class'] + '#' + fields['test'];assert case in expected
            assert code in (1, 0)
            (starts if code == 1 else ends).append(case);fields = {}
    assert not fields and len(starts) == len(ends) == len(expected)
    assert set(starts) == set(ends) == expected and len(set(starts)) == len(starts)
    assert starts == ends and codes == [code for _ in methods for code in (1, 0)]
    assert re.findall(r'(?m)^INSTRUMENTATION_CODE: (-?\d+)\s*$', text) == ['-1']
    assert len(re.findall(r'(?m)^OK \(' + str(len(expected)) + r' tests?\)\s*$', text)) == 1
    return {'expected': len(expected), 'completed_cases': len(ends), 'all_passed': True,
            'cases': ends, 'runner_completed': True, 'release_authorized': False}


def budget_files(name):
    admit(name)
    raw = q.adb('exec-out', 'run-as', 'com.saldovault.app', 'find', 'databases', '-maxdepth', '1', '-type', 'f')
    raw_store(name + '.txt', raw)
    files = raw.decode('utf-8').splitlines()
    assert len(files) == len(set(files)) and all(re.fullmatch(r'databases/[A-Za-z0-9_.-]+', path) for path in files)
    assert 'databases/saldovault.db' in files, 'Opened main database missing from database file-set'
    assert not any(Path(path).name.startswith('budget-') for path in files), 'Isolated budget database or sidecar remains'
    store(name + '.json', {'files': sorted(files), 'noBudgetDbOrSidecars': True})
    return sorted(files)


def export(label):
    inactive(label + '-export-idle')
    folder = EV / label;folder.mkdir()
    remote = b.REMOTE + '/' + label
    raw = q.adb('exec-out', 'run-as', 'com.saldovault.app', 'find', remote, '-type', 'f')
    raw_store(label + '-remote-files.txt', raw)
    names = raw.decode('utf-8').splitlines();assert names and len(set(names)) == len(names)
    manifest = []
    for name in names:
        assert name.startswith(remote + '/')
        relative = name[len(remote) + 1:]
        assert re.fullmatch(r'[a-zA-Z0-9_-]+\.(json|png)', relative), 'Unexpected original export path'
        data = q.adb('exec-out', 'run-as', 'com.saldovault.app', 'cat', name)
        dest = folder / relative
        with dest.open('xb') as stream: stream.write(data);stream.flush();os.fsync(stream.fileno())
        manifest.append({'path': dest.relative_to(ROOT).as_posix(), 'bytes': len(data), 'sha256': digest(data)})
    with (folder / 'manifest.json').open('xb') as stream:
        stream.write((json.dumps(manifest, indent=2) + '\n').encode('utf-8'));stream.flush();os.fsync(stream.fileno())
    return h.bundle(label)


def timeout_diagnostics(label, process, budget):
    errors = []
    for kind, command in [('activity', ('dumpsys', 'activity')), ('windows', ('dumpsys', 'window', 'windows'))]:
        try:
            identity();raw_store(label + '-timeout-' + kind + '.txt', q.adb('shell', *command))
        except BaseException as error: errors.append({'diagnostic': kind, 'failure': repr(error)})
    store(label + '-timeout.json', {'hostAdbPid': process.pid, 'budgetSeconds': budget,
        'nativeStopped': False, 'naturalRollbackGraceSeconds': 60, 'errors': errors})


def run(label):
    require_clients_completed()
    selected = JOBS[label]
    methods = ['BudgetPersistenceTest#' + method for method in BUDGET_METHODS] if selected == BUDGET else [selected]
    admit(label + '-before')
    budget = 600 if selected != WALLET else 120
    command = q.prefix + ['shell', 'am', 'instrument', '-w', '-r', '-e', 'evaluationLabel', label]
    if selected in (ORDINARY, AGGREGATE, HISTORY): command += ['-e', 'qaExpectedFontScale', FONTS[label]]
    command += ['-e', 'class', q.package + selected, 'com.saldovault.app.test/com.saldovault.app.VaultTestRunner']
    start = time.monotonic();primary = None;record = None
    try:
        with (EV / (label + '.log')).open('xb') as stream:
            require_clients_completed()
            process = subprocess.Popen(command, stdout=stream, stderr=subprocess.STDOUT)
            try: code = process.wait(timeout=budget)
            except subprocess.TimeoutExpired as error:
                TIMED_OUT.append(process)
                try: timeout_diagnostics(label, process, budget)
                except BaseException as secondary: error.add_note('Timeout diagnostics failed: ' + repr(secondary))
                # Leave the exact native/client process intact while its finally can finish naturally.
                try: process.wait(timeout=60)
                except subprocess.TimeoutExpired: pass
                except BaseException as secondary:
                    error.add_note('Natural rollback grace wait failed: ' + repr(secondary))
                raise
        store(label + '-duration.json', {'returncode': code, 'elapsedSeconds': time.monotonic() - start, 'budgetSeconds': budget})
        inactive(label + '-after-idle')
        raw = (EV / (label + '.log')).read_bytes()
        assert code == 0
        record = clean_native(raw, methods);store(label + '.json', record)
        admit(label + '-postcheck')
    except BaseException as error: primary = error
    if selected in (ORDINARY, AGGREGATE, HISTORY) and not isinstance(primary, subprocess.TimeoutExpired):
        try: export(label)
        except BaseException as secondary:
            if primary is None: primary = secondary
            else: primary.add_note('Export failure: ' + repr(secondary))
    if primary is not None: raise primary
    return record


def wallet(label):
    assert JOBS[label] == WALLET
    run(label)
    inactive(label + '-read-idle')
    raw = q.adb('exec-out', 'run-as', 'com.saldovault.app', 'cat', 'files/qa-f02-' + label + '-wallet.json')
    raw_store(label + '-wallet.json', raw)
    value = json.loads(raw)
    assert value == json.loads(b.REFERENCE.read_bytes()), 'Full original raw wallet differs; never replay financial data'
    return value


def verify_exports(label):
    font = FONTS[label]
    if JOBS[label] == HISTORY: result = h.verify_exports(label, font)
    else: result = g.verify_exports(label, font)
    rows = json.loads((EV / label / 'observations.json').read_bytes())['observations']
    count = sum(('copiedEntries' in row) if JOBS[label] == HISTORY else ('copiedGoals' in row) for row in rows)
    assert count == (36 if JOBS[label] == ORDINARY else 4 if JOBS[label] == AGGREGATE else 8)
    result['producerCopiedCases'] = count
    result['producerPaintRecords'] = sum('fullTextPaint' in row for row in rows)
    result['producerGlyphs'] = sum(len(row['glyphBounds']) for row in rows if 'fullTextPaint' in row)
    result['label'] = label
    return result


def configure(run_id):
    global EV, JOBS, FONTS, RESERVED
    assert str(uuid.UUID(run_id)) == run_id
    EV = BASE_EV / ('f17-combined05-' + run_id)
    token = 'f17c05-' + uuid.UUID(run_id).hex[:12]
    JOBS = {token + '-bp': BUDGET}
    FONTS = {}
    for font, suffix in [('1.0', 'n'), ('2.0', 'l')]:
        for kind, method in [('g', ORDINARY), ('a', AGGREGATE), ('h', HISTORY)]:
            label = token + '-' + kind + suffix;JOBS[label] = method;FONTS[label] = font
    for index in range(9): JOBS[token + '-w' + str(index)] = WALLET
    RESERVED = {'controller.py.txt', 'environment-before.json', 'environment-restored.json', 'packet.json', 'run-profile.json'}
    prefixes = {'admission', 'remote-preflight', 'final', 'restore', 'final-bindings', 'final-os', 'budget-db-before', 'budget-db-after', 'budget-db-final'}
    prefixes |= {label + '-' + stage for label in JOBS for stage in ('before', 'postcheck', 'font')}
    for prefix in prefixes:
        RESERVED |= {prefix + suffix for suffix in ('-idle.txt', '-idle.json', '-admission.json', '-profile.json', '.txt', '.json')}
    for label in JOBS:
        assert re.fullmatch('[a-z0-9-]{1,24}', label)
        RESERVED |= {label + suffix for suffix in ('.log', '.json', '-duration.json', '-wallet.json', '-after-idle.txt', '-after-idle.json',
            '-read-idle.txt', '-read-idle.json', '-export-idle.txt', '-export-idle.json', '-remote-files.txt', '-timeout-activity.txt', '-timeout-windows.txt', '-timeout.json')}
    for module in MODULES:
        if hasattr(module, 'EV'): module.EV = EV
        if hasattr(module, 'ev'): module.ev = EV
        if hasattr(module, 'ROOT'): module.ROOT = ROOT
        if hasattr(module, 'root'): module.root = ROOT
        if hasattr(module, 'store'): module.store = store
    g.GOALS = {label: method for label, method in JOBS.items() if method in (ORDINARY, AGGREGATE)}
    h.GOALS = {label: method for label, method in JOBS.items() if method == HISTORY}
    b.FONTS = FONTS


def remote_preflight():
    admit('remote-preflight')
    for label, method in JOBS.items():
        if method in (ORDINARY, AGGREGATE, HISTORY): remote = b.REMOTE + '/' + label
        elif method == WALLET: remote = 'files/qa-f02-' + label + '-wallet.json'
        else: continue
        q.adb('shell', 'run-as', 'com.saldovault.app', 'test', '!', '-e', remote)


def restore(original, database_before, primary):
    errors = [];after = final_wallet = database_after = None;released = None;restoration_attempted = False
    def attempt(name, action):
        try: return action()
        except BaseException as error:
            errors.append({'action': name, 'failure': repr(error)});return None
    clients = attempt('prove every timed-out host client completed naturally', require_clients_completed)
    if clients is not None:
        released = attempt('prove complete native inactivity', lambda: inactive('final-idle'))
    if released is not None:
        admitted = attempt('admit original owned font restoration', lambda: admit('restore'))
        if admitted is not None:
            restoration_attempted = True
            def font_restore():
                global CURRENT_FONT
                row = OS_BEFORE['system']['font_scale']
                require_clients_completed()
                q.mutate('settings', 'put', 'system', 'font_scale', row['value']) if row['exists'] else q.mutate('settings', 'delete', 'system', 'font_scale')
                CURRENT_FONT = row['value'] if row['exists'] else None
            attempt('restore original font only', font_restore)
        final_label = next(label for label in JOBS if label.endswith('-w8'))
        final_wallet = attempt('final independent full raw wallet', lambda: wallet(final_label))
        if original is None or final_wallet != original: errors.append({'action': 'original wallet', 'failure': 'Unverified or changed; no replay attempted'})
        database_after = attempt('final isolated database file-set', lambda: budget_files('budget-db-final'))
        if database_before is None or database_after != database_before: errors.append({'action': 'isolated budget database file-set', 'failure': 'Before/after differs or unavailable'})
        attempt('final source and actual installed APK freeze', lambda: admit('final-bindings'))
        def final_os():
            admit('final-os');return q.snapshot()
        after = attempt('exact original full OS', final_os)
        if after != OS_BEFORE: errors.append({'action': 'original OS', 'failure': 'Before/after differs or unavailable'})
    result = {'before': OS_BEFORE, 'after': after, 'matchesOriginal': after == OS_BEFORE,
        'fontRestorationAttempted': restoration_attempted,
        'walletExactlyRestored': original is not None and final_wallet == original,
        'databaseFileSetExactlyRestored': database_before is not None and database_after == database_before,
        'restorationStatus': 'unverified_pending_or_unknown_host_client_left_intact' if clients is None else 'unverified_active_or_unknown_native_left_intact' if released is None else 'failed_or_unverified' if errors else 'verified',
        'nativeStopped': False, 'timedOutHostAdbPids': [process.pid for process in timed_out_clients()],
        'hostClientsCompleted': clients is not None, 'timedOutHostClients': clients,
        'primaryFailure': repr(primary) if primary else None, 'cleanupErrors': errors}
    store('environment-restored.json', result)
    return result


def main(args):
    global PIN_SHA, BUILD_SHA, SOURCE_SHA, OS_BEFORE, CURRENT_FONT
    PIN_SHA, BUILD_SHA = args.pins_sha256, args.build_receipt_sha256
    configure(args.run_uuid)
    assert not EV.exists(), 'Fresh full UUID host namespace required'
    pins = validate_profile();SOURCE_SHA = digest(SOURCE.read_bytes())
    assert digest(b.REFERENCE.read_bytes()) == b.REFERENCE_SHA
    assert len(b.REFERENCE.read_bytes()) == 7165
    EV.mkdir()
    raw_store('controller.py.txt', Path(__file__).read_bytes())
    identity();inactive('admission-idle');bindings()
    OS_BEFORE = q.snapshot();CURRENT_FONT = '1.0'
    assert OS_BEFORE['wm'] == {'size': 'Physical size: 540x1200', 'density': 'Physical density: 210', 'user-rotation': 'free', 'fixed-to-user-rotation': 'default'}
    assert OS_BEFORE['system']['font_scale'] == {'exists': True, 'value': '1.0'}
    for key, values in [('enabled_accessibility_services', (None, '', 'null')), ('accessibility_enabled', (None, '0')), ('touch_exploration_enabled', (None, '0'))]:
        assert OS_BEFORE['secure'][key]['value'] in values
    store('environment-before.json', OS_BEFORE)
    store('run-profile.json', {'runUUID': args.run_uuid, 'sourcePinsSha256': SOURCE_SHA, 'pinsSha256': PIN_SHA,
        'buildReceiptSha256': BUILD_SHA, 'controllerSha256': digest(Path(__file__).read_bytes()), 'frozenHelpers': FROZEN, 'jobs': JOBS, 'fonts': FONTS,
        'sourceBindings': 303, 'totalBindings': len(pins['files']), 'admissionSha256': ADMISSION_SHA})
    primary = None;original = database_before = None;results = []
    try:
        remote_preflight()
        wallets = [label for label in JOBS if JOBS[label] == WALLET]
        original = wallet(wallets[0])
        database_before = budget_files('budget-db-before')
        run(next(label for label, method in JOBS.items() if method == BUDGET))
        assert budget_files('budget-db-after') == database_before
        assert wallet(wallets[1]) == original
        for index, label in enumerate(FONTS):
            change_font(label + '-font', FONTS[label])
            run(label);results.append(verify_exports(label))
            assert wallet(wallets[index + 2]) == original
        assert sum(row['producerCopiedCases'] for row in results if row.get('label') in g.GOALS) == 80
        assert sum(row['producerCopiedCases'] for row in results if row.get('label') not in g.GOALS) == 16
    except BaseException as error: primary = error
    try: restored = restore(original, database_before, primary)
    except BaseException as secondary:
        if primary is None: raise
        primary.add_note('Restoration receipt/cleanup failure: ' + repr(secondary))
        raise primary
    if primary is not None:
        for error in restored['cleanupErrors']: primary.add_note(str(error))
        raise primary
    assert not restored['cleanupErrors'] and restored['restorationStatus'] == 'verified'
    assert not timed_out_clients()
    store('packet.json', {'results': results, 'isolatedBudgetMethodsPassed': 5, 'copiedGoalCases': 80, 'copiedHistoryCells': 16,
        'walletAndOsVerified': True, 'sourceBindings': 303, 'totalBindings': 305,
        'limits': 'Copied goals/history and isolated encrypted budget persistence only; no combined budget UI, actual reader, pointer, physical-device or release claim.'})
    print(json.dumps({'status': 'passed', 'evidence': str(EV), 'scope': 'BUILD12 combined minimum only'}))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--pins-sha256', required=True)
    parser.add_argument('--build-receipt-sha256', required=True)
    parser.add_argument('--run-uuid', required=True)
    main(parser.parse_args())
