"""Bounded exact-original Compact Statistics qualification; coordinator owns execution."""
import sys
if sys.flags.optimize:
    raise SystemExit('QA assertions require normal Python')
sys.dont_write_bytecode = True

from pathlib import Path
import hashlib
import json
import re
import subprocess
import time
import types

ROOT = Path('D:/_Personal_Apps/SaldoVault/worktrees/compact-native-navigation')
EV = ROOT / 'docs/evidence/compact-native'
HELPER = Path('D:/_Personal_Apps/SaldoVault/artifacts/compact-f03-native03.py')
HELPER_SHA = '47c2bc7500b1cf68fdb03e11a812a41f6d1d4fe4449ab6500ee1804e7b7ab8d6'
REFERENCE = EV / 'f03-read-wallet-post10-wallet.json'
REFERENCE_SHA = 'f0712a1be3a9a441a73b9c99e76eda6eb1514fb9fb3a727604aab3688411a02a'
IDLE_ORIGINAL = EV / 'f03-statistics-controller-idle-activity13.txt'
IDLE_SHA = '554b126618d820bca48d57a3069315b8e4c76862fbcf5be42a0e6d258e7eea19'
ARCHIVE = EV / 'f03-statistics-native-controller13.py.txt'
PINFILE = EV / 'f03-statistics-integration-pins13.json'
METHOD = 'CompactStatisticsPhase#originalWalletStatisticsScopeSurvivesRecreationAndTabsInFourModes'
WALLET = 'LocalizationWalletPhase#captureCurrentWalletReadOnly'
LABELS = ['f03-stat-wpre13', 'f03-stat-normal13', 'f03-stat-wnorm13', 'f03-stat-large13', 'f03-stat-wlarge13', 'f03-stat-wpost13']
META = 'f03-statistics-native13'
PINS = None
TIMED_OUT = []
assert hashlib.sha256(HELPER.read_bytes()).hexdigest() == HELPER_SHA
q = types.ModuleType('compact_statistics_pinned_helpers13')
exec(compile(HELPER.read_bytes(), str(HELPER), 'exec'), q.__dict__)


def activity_state(raw):
    """Accept only the complete full-dump shape witnessed on this exact API36 AVD."""
    text = raw.decode('utf-8').replace('\r\n', '\n')
    header = 'ACTIVITY MANAGER RUNNING PROCESSES (dumpsys activity processes)\n'
    boundary = '\nACTIVITY MANAGER USERS (dumpsys activity users)\n'
    assert text.startswith('ACTIVITY MANAGER SETTINGS (dumpsys activity settings) activity_manager_constants:\n')
    assert text.count(header) == 1 and text.count(boundary) == 1
    start = text.index(header)
    end = text.index(boundary, start)
    section = text[start:end]
    for marker in ['  OOM levels:\n', '  Process OOM control (', '  UID states:\n',
                   '  Raw LRU list (dumpsys activity lru):\n', '  Process LRU list (sorted by oom_adj,',
                   '  mGlobalConfiguration: ', '  mForceBackgroundCheck=']:
        assert marker in section, ('Incomplete running-processes section', marker)
    assert re.search(r'(?m)^  mForceBackgroundCheck=(?:false|true)$', section)
    assert text.endswith('ACTIVITY MANAGER COMPONENT-ALIAS (dumpsys activity component-alias)\n  Enabled: false\n  Aliases:\n\n')
    records = [line.strip() for line in section.splitlines() if re.search(r'instrument', line, re.I)]
    contradictory = re.findall(r'(?mi)^.*(?:mActiveInstrumentation|ActiveInstrumentation\{|Active instrumentation:|mInstrumentation=).*$', text)
    return {'inactive': not records and not contradictory,
            'status': 'inactive_complete_observed_shape' if not records and not contradictory else 'instrumentation_record_present_refuse',
            'records': records, 'contradictoryRecords': contradictory,
            'activitySha256': hashlib.sha256(raw).hexdigest()}


def probe_activity(name):
    q.identity()
    raw = q.adb('shell', 'dumpsys', 'activity')
    path = q.ev / (name + '.txt')
    with path.open('xb') as stream:
        stream.write(raw)
    state = activity_state(raw)
    q.store(name + '.json', state)
    return state


def require_inactive(name):
    state = probe_activity(name)
    assert state['inactive'], ('Instrumentation active or unknown; no new native readback or font mutation', state)
    return state


def timeout_diagnostics(label, pid, budget, elapsed):
    record = {'hostAdbPid': pid, 'budgetSeconds': budget, 'elapsedSeconds': elapsed,
              'nativeStopped': False, 'cause': 'unresolved', 'activity': None, 'errors': []}
    for kind, command in [('activity', ('dumpsys', 'activity')), ('windows', ('dumpsys', 'window', 'windows'))]:
        try:
            q.identity()
            raw = q.adb('shell', *command)
            with (q.ev / (label + '-timeout-' + kind + '.txt')).open('xb') as stream:
                stream.write(raw)
            if kind == 'activity':
                record['activity'] = activity_state(raw)
        except BaseException as error:
            record['errors'].append({'diagnostic': kind, 'failure': repr(error)})
    q.store(label + '-timeout.json', record)
    return record


def bounded_run(label, selected, remote=None, flat=False, args=()):
    assert label in LABELS and re.fullmatch('[a-z0-9-]{1,24}', label)
    assert selected in ([METHOD], [WALLET]) and not flat and not args
    assert remote == ('files/qa-compact-statistics' if selected == [METHOD] else None)
    require_inactive(label + '-idle-before')
    q.bindings(PINS)
    admission = q.offline()
    log, summary = q.ev / (label + '.log'), q.ev / (label + '.json')
    assert not log.exists() and not summary.exists() and not (q.ev / label).exists()
    q.store(label + '-admission.json', admission)
    budget = 600 if selected == [METHOD] else 120
    command = q.prefix + ['shell', 'am', 'instrument', '-w', '-r', '-e', 'evaluationLabel', label,
                          '-e', 'class', q.package + selected[0],
                          'com.saldovault.app.test/com.saldovault.app.VaultTestRunner']
    started = time.monotonic()
    errors = []
    try:
        with log.open('xb') as stream:
            process = subprocess.Popen(command, stdout=stream, stderr=subprocess.STDOUT)
            try:
                code = process.wait(timeout=budget)
            except subprocess.TimeoutExpired as error:
                # Never terminate the adb client/native target or interrupt its preference restoration.
                TIMED_OUT.append(process)
                try:
                    timeout_diagnostics(label, process.pid, budget, time.monotonic() - started)
                except BaseException as diagnostic_error:
                    error.add_note('Timeout diagnostics could not finish: ' + repr(diagnostic_error))
                raise
        q.store(label + '-duration.json', {'budgetSeconds': budget, 'elapsedSeconds': time.monotonic() - started, 'returncode': code})
        require_inactive(label + '-idle-after')
        subprocess.run([sys.executable, 'scripts/summarize_android.py', str(log), '--output', str(summary)], cwd=ROOT, check=True, timeout=30)
        record = json.loads(summary.read_text(encoding='utf-8'))
        assert code == 0 and record['expected'] == 1 and record['completed_cases'] == 1 and record['all_passed'], record
        assert {case['test'] for case in record['cases']} == {q.package + selected[0]}, record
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
    print(label, 'PASS', 1, flush=True)


q.run = bounded_run  # q.wallet resolves this module-global invocation; its original unbounded runner cannot execute.


def namespaces():
    nested = set()
    for label in LABELS:
        assert len(label) <= 24
        nested.update(label + suffix for suffix in ['', '.log', '.json', '-admission.json', '-duration.json', '-wallet.json',
            '-idle-before.txt', '-idle-before.json', '-idle-after.txt', '-idle-after.json', '-idle-export.txt', '-idle-export.json', '-font-idle.txt', '-font-idle.json',
            '-timeout-activity.txt', '-timeout-windows.txt', '-timeout.json'])
    outer = {META + suffix for suffix in ['-environment-before.json', '-environment-restored.json', '-final-idle.txt', '-final-idle.json', '-profile-normal.json', '-profile-large.json']}
    assert not nested & outer
    return nested | outer


def verify_exports(label, font):
    folder = EV / label
    result = json.loads((folder / 'observations.json').read_text(encoding='utf-8'))
    assert result['fontScale'] == float(font) and result['modes'] == 4
    required = {mode + '-' + stage + '-amount-' + str(index) for mode in ['en-dark', 'en-light', 'ar-dark', 'ar-light']
                for stage in ['default', 'scoped', 'recreated', 'tab-return'] for index in range(3)}
    numbers = [row for row in result['observations'] if row.get('case') in required]
    assert len(numbers) == len(required) == 48 and {row['case'] for row in numbers} == required
    for row in numbers:
        assert row['full'] and row['complete'] and row['actual'] == row['expected']
        assert not row['didOverflowWidth'] and not row['didOverflowHeight'] and row['lineCount'] == 1
        assert (folder / (row['case'] + '.png')).is_file()
    for mode in ['en-dark', 'en-light', 'ar-dark', 'ar-light']:
        assert all((folder / (mode + '-' + stage + '.png')).is_file() for stage in ['before', 'after'])
    guard = json.loads((folder / 'guard.json').read_text(encoding='utf-8'))
    assert guard['rawRowsUnchanged'] and guard['beforeFingerprint'] == guard['after']['fingerprint'] == q.fingerprint


def main():
    global PINS
    assert Path(__file__).read_bytes() == ARCHIVE.read_bytes()
    assert hashlib.sha256(REFERENCE.read_bytes()).hexdigest() == REFERENCE_SHA
    assert hashlib.sha256(IDLE_ORIGINAL.read_bytes()).hexdigest() == IDLE_SHA
    assert activity_state(IDLE_ORIGINAL.read_bytes())['inactive']
    for name in namespaces():
        assert not (EV / name).exists(), ('Refuse reused evidence namespace', name)
    PINS = json.loads(PINFILE.read_text(encoding='utf-8'))
    assert 'app/src/androidTest/java/com/saldovault/app/CompactStatisticsPhase.kt' in {row['path'] for row in PINS['files']}
    q.bindings(PINS)
    before = q.snapshot()
    assert before['wm'] == {'size': 'Physical size: 540x1200', 'density': 'Physical density: 210', 'user-rotation': 'free', 'fixed-to-user-rotation': 'default'}, before
    assert before['system']['font_scale'] == {'exists': True, 'value': '1.0'}
    assert before['secure']['enabled_accessibility_services']['value'] in (None, '', 'null')
    assert before['secure']['accessibility_enabled']['value'] in (None, '0')
    q.store(META + '-environment-before.json', before)
    reference = json.loads(REFERENCE.read_text(encoding='utf-8'))
    original, primary, cleanup, after_wallet, after = None, None, [], None, None
    font_restoration_attempted = False
    try:
        original = q.wallet(LABELS[0])
        assert original == reference
        for font, suffix, label, wallet_label in [('1.0', 'normal', LABELS[1], LABELS[2]), ('2.0', 'large', LABELS[3], LABELS[4])]:
            require_inactive(label + '-font-idle')
            q.bindings(PINS)
            q.mutate('settings', 'put', 'system', 'font_scale', font)
            assert q.adb('shell', 'settings', 'get', 'system', 'font_scale').decode().strip() == font
            profile = q.snapshot()
            expected = json.loads(json.dumps(before));expected['system']['font_scale'] = {'exists': True, 'value': font}
            assert profile == expected
            q.store(META + '-profile-' + suffix + '.json', profile)
            q.run(label, [METHOD], 'files/qa-compact-statistics')
            verify_exports(label, font)
            assert q.wallet(wallet_label) == original
    except BaseException as error:
        primary = error
    finally:
        def attempt(name, action):
            try:
                return action()
            except BaseException as error:
                cleanup.append({'action': name, 'failure': repr(error)})
                return None
        released = attempt('prove instrumentation inactive before owned font restoration', lambda: require_inactive(META + '-final-idle'))
        if released is not None:
            font_restoration_attempted = True
            row = before['system']['font_scale']
            attempt('restore only original owned font row', lambda: q.mutate('settings', 'put', 'system', 'font_scale', row['value']) if row['exists'] else q.mutate('settings', 'delete', 'system', 'font_scale'))
            after_wallet = attempt('independent final full raw SQL wallet', lambda: q.wallet(LABELS[5]))
            if original is None or after_wallet != original or after_wallet != reference:
                cleanup.append({'action': 'full original wallet', 'failure': 'Unverified or different; no financial replay/restoration attempted'})
            attempt('final frozen source and installed APK bindings', lambda: q.bindings(PINS))
            after = attempt('exact full OS snapshot', q.snapshot)
            if after != before:
                cleanup.append({'action': 'exact full OS', 'failure': 'Before/after differs or readback failed'})
        restoration = {'before': before, 'after': after, 'matchesOriginal': None if after is None else before == after,
            'fontRestorationAttempted': font_restoration_attempted, 'walletExactlyRestored': None if after_wallet is None else original is not None and after_wallet == original == reference,
            'restorationStatus': 'unverified_active_or_unknown_native_left_intact' if released is None else 'verified' if not cleanup else 'failed_or_unverified',
            'nativeStopped': False, 'timedOutHostAdbPids': [p.pid for p in TIMED_OUT],
            'primaryFailure': repr(primary) if primary else None, 'cleanupErrors': cleanup}
        attempt('restoration receipt', lambda: q.store(META + '-environment-restored.json', restoration))
    if primary is not None:
        for error in cleanup:
            primary.add_note(str(error))
        raise primary
    assert not cleanup, cleanup


def selftest():
    from tempfile import TemporaryDirectory
    from unittest.mock import Mock, patch
    assert q.run is bounded_run
    raw = IDLE_ORIGINAL.read_bytes()
    assert hashlib.sha256(raw).hexdigest() == IDLE_SHA and activity_state(raw)['inactive']
    marker = b'  mForceBackgroundCheck=false'
    controls = [b'  Active instrumentation:\n    ActiveInstrumentation{abc com.saldovault.app.test/com.saldovault.app.VaultTestRunner finished=false}\n',
        b'  Active instrumentation:\n    ActiveInstrumentation{abc foreign.test/foreign.Runner finished=false}\n',
        b'  mActiveInstrumentation=ActiveInstrumentation{abc finished=true}\n']
    for control in controls:
        assert not activity_state(raw.replace(marker, control + marker))['inactive']
    for bad in [b'Unknown command: instrumentation\n', raw[:raw.index(marker)], raw[raw.index(b'ACTIVITY MANAGER RUNNING PROCESSES'):], raw.replace(b'  UID states:\r\n', b'')]:
        try:
            activity_state(bad)
        except (AssertionError, ValueError, UnicodeError):
            pass
        else:
            raise AssertionError('Unsupported/truncated activity dump admitted')
    reserved = namespaces()
    for label in LABELS:
        for stage in ['idle-before', 'idle-after', 'idle-export', 'font-idle']:
            assert {label + '-' + stage + suffix for suffix in ['.txt', '.json']} <= reserved
    assert {META + '-final-idle' + suffix for suffix in ['.txt', '.json']} <= reserved
    with TemporaryDirectory() as temp, patch(__name__ + '.EV', Path(temp)):
        folder = EV / LABELS[1];folder.mkdir()
        rows = [{'case': mode + '-' + stage + '-amount-' + str(index), 'full': True, 'complete': True,
                 'actual': 'synthetic text', 'expected': 'synthetic text', 'didOverflowWidth': False,
                 'didOverflowHeight': False, 'lineCount': 1}
                for mode in ['en-dark', 'en-light', 'ar-dark', 'ar-light']
                for stage in ['default', 'scoped', 'recreated', 'tab-return'] for index in range(3)]
        result = {'fontScale': 1.0, 'modes': 4, 'observations': rows}
        for row in rows:
            (folder / (row['case'] + '.png')).touch()
        for mode in ['en-dark', 'en-light', 'ar-dark', 'ar-light']:
            for stage in ['before', 'after']:
                (folder / (mode + '-' + stage + '.png')).touch()
        (folder / 'guard.json').write_text(json.dumps({'rawRowsUnchanged': True, 'beforeFingerprint': q.fingerprint, 'after': {'fingerprint': q.fingerprint}}), encoding='utf-8')
        for kind in ['complete', 'missing_number', 'wrong_font']:
            candidate = dict(result)
            if kind == 'missing_number':
                candidate['observations'] = rows[:-1]
            if kind == 'wrong_font':
                candidate['fontScale'] = 2.0
            (folder / 'observations.json').write_text(json.dumps(candidate), encoding='utf-8')
            try:
                verify_exports(LABELS[1], '1.0')
            except AssertionError:
                assert kind != 'complete'
            else:
                assert kind == 'complete'
    for selected, label, remote, budget in [([METHOD], LABELS[1], 'files/qa-compact-statistics', 600), ([WALLET], LABELS[0], None, 120)]:
        with TemporaryDirectory() as temp, patch.object(q, 'ev', Path(temp)), patch.object(q, 'bindings'), patch.object(q, 'offline', return_value={}), patch.object(q, 'export') as export, patch(__name__ + '.require_inactive'), patch(__name__ + '.timeout_diagnostics') as diagnostics, patch(__name__ + '.subprocess.Popen') as spawn:
            process = Mock(pid=12345);process.wait.side_effect = subprocess.TimeoutExpired('mock instrumentation', budget);spawn.return_value = process
            if selected == [WALLET]:
                diagnostics.side_effect = OSError('mock diagnostic failure')
            try:
                bounded_run(label, selected, remote)
            except subprocess.TimeoutExpired as error:
                if selected == [WALLET]:
                    assert any('Timeout diagnostics could not finish' in note for note in error.__notes__)
            else:
                raise AssertionError('Timeout lost')
            process.wait.assert_called_once_with(timeout=budget);process.kill.assert_not_called();process.terminate.assert_not_called();export.assert_not_called();diagnostics.assert_called_once()
            assert diagnostics.call_args.args[:3] == (label, 12345, budget) and diagnostics.call_args.args[3] >= 0
    TIMED_OUT.clear()
    optimized = subprocess.run([sys.executable, '-O', __file__, '--self-test'], capture_output=True, timeout=20)
    assert optimized.returncode != 0 and b'QA assertions require normal Python' in optimized.stderr and not optimized.stdout
    print(json.dumps({'selftest': 'pass', 'observedIdle': True, 'busyNegativeControls': 3, 'malformedNegativeControls': 4,
        'exportNegativeControls': 2, 'timeoutBudgets': [600, 120], 'timeoutTerminatesNative': False,
        'diagnosticFailurePreservesTimeout': True, 'optimizedRefusal': True, 'adbInvocations': 0}))


if __name__ == '__main__':
    assert sys.argv[1:] in ([], ['--self-test'])
    selftest() if sys.argv[1:] else main()
