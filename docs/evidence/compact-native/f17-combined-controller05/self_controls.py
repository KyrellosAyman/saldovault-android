"""Pure offline controls. No device, app, worktree, build or Git mutations."""
import sys
if sys.flags.optimize:
    raise SystemExit('QA assertions require normal Python')
sys.dont_write_bytecode = True
from pathlib import Path
from copy import deepcopy
from contextlib import ExitStack, redirect_stdout
from tempfile import TemporaryDirectory
from unittest.mock import Mock, patch
import hashlib
import importlib.util
import io
import json
import os
import re
import shutil
import subprocess
import types
import uuid

ART = Path('D:/_Personal_Apps/SaldoVault/artifacts')
CONTROLLER = ART / 'compact-f17-combined-native05.py'
REPORT = Path(sys.argv[1]) if len(sys.argv) == 2 else ART / 'f17-combined-controller05/self-controls.json'
CALLS = []
CHECKS = []


def deny(*args, **kwargs):
    CALLS.append('forbidden external action')
    raise RuntimeError('Offline control forbids all external process/device actions')


def refuses(name, action, expected=(AssertionError, KeyError, ValueError, FileNotFoundError, UnicodeError)):
    try: action()
    except expected: CHECKS.append(name);return
    raise AssertionError('Negative control admitted: ' + name)


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')


def main():
    with ExitStack() as blockers:
        for name in ('Popen', 'run', 'call', 'check_call', 'check_output', 'getoutput', 'getstatusoutput'):
            blockers.enter_context(patch.object(subprocess, name, side_effect=deny))
        for name in ('system', 'popen', 'startfile', 'kill', 'killpg', 'fork', 'forkpty', 'posix_spawn', 'posix_spawnp',
                     'execl', 'execle', 'execlp', 'execlpe', 'execv', 'execve', 'execvp', 'execvpe',
                     'spawnl', 'spawnle', 'spawnlp', 'spawnlpe', 'spawnv', 'spawnve', 'spawnvp', 'spawnvpe'):
            if hasattr(os, name): blockers.enter_context(patch.object(os, name, side_effect=deny))
        spec = importlib.util.spec_from_file_location('f17_combined_controls_target', CONTROLLER)
        c = importlib.util.module_from_spec(spec);sys.modules[spec.name] = c;spec.loader.exec_module(c)
        assert not CALLS, 'Import reached an external action'
        q_io = {name: getattr(c.q, name) for name in ('identity', 'mutate', 'snapshot', 'offline')}
        c.PIN_SHA = '9ea93a2b89319c02277d63628ae4ebd1f33f2d76af3b8c1ae793378f345ec837'
        c.BUILD_SHA = 'ed02879cbe6afce125346f809fa6365523d593300af04fb6996b7c8c9b19c559'
        actual_profile = c.validate_profile()
        assert len(actual_profile['files']) == 305
        actual_profile_record = {'pinsSha256': c.PIN_SHA, 'buildReceiptSha256': c.BUILD_SHA,
            'sourcePinsSha256': c.digest(c.SOURCE.read_bytes()), 'allLocalBindingsMatched': 305,
            'installedDeviceClaim': False, 'deviceCalls': 0}
        real_root, real_ev = c.ROOT, c.BASE_EV
        reference = c.b.REFERENCE.read_bytes();old_source = c.OLD_SOURCE.read_bytes()
        package = c.PACKAGE_RECEIPT.read_bytes();admission = c.ADMISSION.read_bytes()
        budget = (real_root / c.BUDGET_SOURCE).read_bytes()
        idle_raw = c.b.IDLE_ORIGINAL.read_bytes()
        real_writer_path = Path(__file__).with_name('real_writer_controls.py')
        real_writer_spec = importlib.util.spec_from_file_location('f17_combined_real_writer_controls05', real_writer_path)
        real_writer = importlib.util.module_from_spec(real_writer_spec);real_writer_spec.loader.exec_module(real_writer)
        real_writer_fixture, real_writer_pins = real_writer.fixture_inputs(c, real_root)
        real_writer_fixture['idle'] = idle_raw
        original_files = {str(path): c.digest(path.read_bytes()) for path in
            [CONTROLLER, c.OLD_SOURCE, c.PACKAGE_RECEIPT, c.ADMISSION, c.b.REFERENCE, *[ART / name for name in c.FROZEN]]}
        inputs = {}
        for font, suffix in [('1.0', 'normal02'), ('2.0', 'large02')]:
            for kind, historic in [('g', 'f18-goal-green-'), ('a', 'f18-res-green-'), ('h', 'f18-hist-ext-')]:
                source = real_ev / (historic + suffix)
                manifest = json.loads((source / 'manifest.json').read_bytes())
                assert all(c.digest((real_root / row['path']).read_bytes()) == row['sha256'] and
                           len((real_root / row['path']).read_bytes()) == row['bytes'] for row in manifest)
                inputs[(kind, font)] = {path.name: path.read_bytes() for path in source.iterdir() if path.is_file()}
        candidate_files = {relative: Path(candidate).read_bytes() for candidate, relative in json.loads(package)['candidate_map'].items()}
        candidate_files['app/src/main/java/com/saldovault/app/Ui.kt'] = (real_root / 'app/src/main/java/com/saldovault/app/Ui.kt').read_bytes()
        candidate_files[c.BUDGET_SOURCE] = budget
        with TemporaryDirectory(prefix='saldo-f17-combined-offline-') as temp, ExitStack() as fence:
            root = Path(temp);base = root / 'docs/evidence/compact-native';base.mkdir(parents=True)
            c.ROOT, c.BASE_EV = root, base
            c.configure(str(uuid.UUID('8c56a561-706c-45ea-b925-f2b02ee440a7')))
            c.EV.mkdir()
            for module in c.MODULES:
                for name in ('adb', 'identity', 'mutate', 'run', 'wallet', 'export', 'bindings', 'snapshot', 'offline',
                             'bounded_run', 'probe_activity', 'require_inactive', 'timeout_diagnostics', 'change_font', 'restore', 'main', 'selftest', 'configure'):
                    if hasattr(module, name): fence.enter_context(patch.object(module, name, side_effect=deny))
                for name in ('EV', 'ev'):
                    if hasattr(module, name): assert getattr(module, name) == c.EV
                for name in ('ROOT', 'root'):
                    if hasattr(module, name): assert getattr(module, name) == root
                if hasattr(module, 'store'):
                    assert module.store is c.store and module.store.__globals__['EV'] == c.EV
            c.b.REFERENCE = base / 'reference.json';c.b.REFERENCE.write_bytes(reference)
            c.OLD_SOURCE = base / 'old-source.json';c.OLD_SOURCE.write_bytes(old_source)
            c.PACKAGE_RECEIPT = base / 'package-receipt.json';c.PACKAGE_RECEIPT.write_bytes(package)
            c.ADMISSION = base / 'admission.json';c.ADMISSION.write_bytes(admission)
            c.SOURCE = base / 'f17-integration-source-pins12.json'
            c.BUILD = base / 'f17-integration-build12.json'
            c.PINS = base / 'f17-integration-pins12.json'
            c.OS_BEFORE = {'system': {'font_scale': {'exists': True, 'value': '1.0'}}, 'secure': {}, 'offline': {'ok': True}, 'permissions': {}}
            c.CURRENT_FONT = '1.0'
            source_paths = set(c.file_map(json.loads(old_source), 300)) | c.ADDITIONS
            sources = {}
            for relative in sorted(source_paths):
                path = root / relative;path.parent.mkdir(parents=True, exist_ok=True)
                raw = candidate_files.get(relative, ('offline synthetic ' + relative).encode('utf-8'))
                path.write_bytes(raw);sources[relative] = c.digest(raw)
            log_path = base / 'f17-integration-build12.log';log_path.write_bytes(b'offline synthetic completed build log')
            artifacts = []
            for relative in (c.APP_APK, c.TEST_APK):
                path = root / relative;path.parent.mkdir(parents=True, exist_ok=True);path.write_bytes(relative.encode())
                artifacts.append({'path': relative, 'sha256': c.digest(path.read_bytes()), 'bytes': path.stat().st_size})
            write(c.SOURCE, {'files': [{'path': path, 'sha256': sha} for path, sha in sources.items()]})
            c.SOURCE_SHA = c.digest(c.SOURCE.read_bytes())
            receipt = {'sourcePins': c.SOURCE.name, 'sourcePinsSha256': c.SOURCE_SHA, 'exitCode': 0,
                'all303SourceInputsMatch': True, 'tasks': c.TASKS, 'compilerExecutionStrategy': 'in-process',
                'nativeExecuted': False, 'jvmExecuted': True, 'lint': {'Warning': 21},
                'log': {'path': log_path.relative_to(root).as_posix(), 'sha256': c.digest(log_path.read_bytes())}, 'files': artifacts}
            pins = {'sourcePins': c.SOURCE.name, 'sourcePinsSha256': c.SOURCE_SHA,
                'files': [{'path': path, 'sha256': sha} for path, sha in {**sources, **{row['path']: row['sha256'] for row in artifacts}}.items()]}
            write(c.BUILD, receipt);write(c.PINS, pins)
            c.BUILD_SHA, c.PIN_SHA = c.digest(c.BUILD.read_bytes()), c.digest(c.PINS.read_bytes())
            assert c.validate_profile() == pins
            # Each mutation is proven different before asking the actual admission boundary to refuse it.
            for name in ('missing-source', 'duplicate-source', 'wrong-source-path', 'changed-source', 'changed-apk', 'pending-jvm', 'wrong-tasks', 'wrong-source-association', 'lint-error', 'foreign-build-log', 'wrong-package-source'):
                source_data = json.loads(c.SOURCE.read_bytes());new_receipt = deepcopy(receipt);new_pins = deepcopy(pins)
                original = (c.SOURCE.read_bytes(), c.BUILD.read_bytes(), c.PINS.read_bytes())
                changed_path = None;saved = None
                if name == 'missing-source': source_data['files'].pop()
                elif name == 'duplicate-source': source_data['files'].append(deepcopy(source_data['files'][0]))
                elif name == 'wrong-source-path': source_data['files'][0]['path'] += '-foreign'
                elif name in ('changed-source', 'changed-apk'):
                    changed_path = root / (next(iter(sources)) if name == 'changed-source' else c.APP_APK)
                    saved = changed_path.read_bytes();changed_path.write_bytes(saved + b' changed')
                    assert changed_path.read_bytes() != saved
                elif name == 'pending-jvm': new_receipt['jvmExecuted'] = False
                elif name == 'wrong-tasks': new_receipt['tasks'] = c.TASKS[:-1]
                elif name == 'wrong-source-association': new_receipt['sourcePinsSha256'] = '1' * 64
                elif name == 'lint-error': new_receipt['lint']['Error'] = 1
                elif name == 'foreign-build-log': new_receipt['log']['path'] = 'docs/evidence/compact-native/foreign.log'
                elif name == 'wrong-package-source': next(row for row in source_data['files'] if row['path'] == c.BUDGET_SOURCE)['sha256'] = '1' * 64
                write(c.SOURCE, source_data);write(c.BUILD, new_receipt);write(c.PINS, new_pins)
                if changed_path is None: assert (c.SOURCE.read_bytes(), c.BUILD.read_bytes(), c.PINS.read_bytes()) != original
                c.BUILD_SHA, c.PIN_SHA = c.digest(c.BUILD.read_bytes()), c.digest(c.PINS.read_bytes())
                refuses(name, c.validate_profile)
                c.SOURCE.write_bytes(original[0]);c.BUILD.write_bytes(original[1]);c.PINS.write_bytes(original[2])
                if changed_path is not None: changed_path.write_bytes(saved)
            c.BUILD_SHA, c.PIN_SHA = c.digest(c.BUILD.read_bytes()), c.digest(c.PINS.read_bytes())
            assert c.validate_profile() == pins
            assert c.a.activity_state(idle_raw)['inactive']
            marker = b'  mForceBackgroundCheck=false'
            changed = idle_raw.replace(marker, b'  mActiveInstrumentation=ActiveInstrumentation{abc finished=false}\n' + marker)
            assert changed != idle_raw and not c.a.activity_state(changed)['inactive']
            refuses('incomplete-native-state', lambda: c.a.activity_state(idle_raw[:100]))
            refuse_labels = {'wrong-budget-class': budget.decode('utf-8').replace('VaultRepository(db)', 'VaultApp.repository'),
                'budget-missing-cleanup': budget.decode('utf-8').replace('context.deleteDatabase(name)', 'Unit')}
            for name, mutated in refuse_labels.items():
                assert mutated != budget.decode('utf-8');refuses(name, lambda: c.audit_budget(mutated))
            exports = []
            for label, method in c.JOBS.items():
                if method not in (c.ORDINARY, c.AGGREGATE, c.HISTORY): continue
                kind = 'g' if method == c.ORDINARY else 'a' if method == c.AGGREGATE else 'h'
                raw_files = inputs[(kind, c.FONTS[label])]
                folder = c.EV / label;folder.mkdir()
                for name, raw in raw_files.items():
                    if name != 'manifest.json': (folder / name).write_bytes(raw)
                preimage = json.loads((folder / 'preimage.json').read_bytes());preimage['evaluationLabel'] = label;write(folder / 'preimage.json', preimage)
                def manifest():
                    write(folder / 'manifest.json', [{'path': path.relative_to(root).as_posix(), 'sha256': c.digest(path.read_bytes()), 'bytes': path.stat().st_size}
                        for path in folder.iterdir() if path.name != 'manifest.json'])
                manifest();result = c.verify_exports(label);exports.append(result)
                target = next(path for path in folder.iterdir() if path.suffix == '.png');saved = target.read_bytes()
                target.write_bytes(b'bad original PNG');assert target.read_bytes() != saved
                refuses('png-hash-' + kind + c.FONTS[label], lambda: c.verify_exports(label))
                manifest();refuses('png-decode-' + kind + c.FONTS[label], lambda: c.verify_exports(label))
                target.write_bytes(saved);manifest()
                observations = json.loads((folder / 'observations.json').read_bytes());mutated = deepcopy(observations)
                paint = next(row for row in mutated['observations'] if 'fullTextPaint' in row)
                paint['glyphBounds'][0] = 'Rect.fromLTRB(0.0, 0.0, 1000.0, 28.0)'
                assert mutated != observations;write(folder / 'observations.json', mutated);manifest()
                refuses('glyph-' + kind + c.FONTS[label], lambda: c.verify_exports(label))
                write(folder / 'observations.json', observations);manifest()
                guard = json.loads((folder / 'guard.json').read_bytes());mutated = deepcopy(guard);mutated['after']['entries'][0]['rawPostings'][0]['id'] += '-changed'
                assert mutated != guard;write(folder / 'guard.json', mutated);manifest()
                refuses('wallet-posting-id-' + kind + c.FONTS[label], lambda: c.verify_exports(label))
                write(folder / 'guard.json', guard);manifest();c.verify_exports(label)
            assert sum(row['producerCopiedCases'] for row in exports if row['label'] in c.g.GOALS) == 80
            assert sum(row['producerCopiedCases'] for row in exports if row['label'] in c.h.GOALS) == 16
            def native_log(methods):
                records = []
                for method in methods:
                    phase, name = method.split('#')
                    fields = f'INSTRUMENTATION_STATUS: class={c.q.package}{phase}\nINSTRUMENTATION_STATUS: test={name}\nINSTRUMENTATION_STATUS: numtests={len(methods)}\n'
                    records.append(fields + 'INSTRUMENTATION_STATUS_CODE: 1\n' + fields + 'INSTRUMENTATION_STATUS_CODE: 0\n')
                return (''.join(records) + f'OK ({len(methods)} test' + ('s' if len(methods) != 1 else '') + ')\nINSTRUMENTATION_CODE: -1\n').encode()
            native_positives = 0
            for methods in [[c.ORDINARY], [c.AGGREGATE], [c.HISTORY], [c.WALLET], ['BudgetPersistenceTest#' + method for method in c.BUDGET_METHODS]]:
                original = native_log(methods)
                for line_endings in [original, original.replace(b'\n', b'\r\n')]:
                    assert c.clean_native(line_endings, methods)['all_passed'];native_positives += 1
                for name, mutation in [('late-suppressed', original + b'Suppressed: late cleanup\n'), ('late-cause', original + b'Caused by: late fault\n'),
                    ('late-native-exception', original + b'java.lang.IllegalStateException: late\n'), ('runner-pending', original.replace(b'INSTRUMENTATION_CODE: -1\n', b'')),
                    ('wrong-method', original.replace(methods[0].split('#')[1].encode(), b'foreignMethod')), ('duplicate-result', original + original)]:
                    assert mutation != original;refuses(name + '-' + methods[0], lambda: c.clean_native(mutation, methods))
            c.store('run-profile.json', {'offline': True});assert (c.EV / 'run-profile.json').is_file()
            refuses('unreserved-store', lambda: c.store('foreign.json', {}))
            # Actual runner: Popen only replaced by a local producer that writes the full raw transcript.
            label = next(label for label, method in c.JOBS.items() if method == c.ORDINARY)
            def fresh_label(suffix):
                name = 'f17-control-' + suffix;c.JOBS[name] = c.ORDINARY;c.FONTS[name] = '1.0'
                c.RESERVED |= {name + suffix for suffix in ('.json', '.log', '-duration.json')};return name
            with patch.object(c, 'admit'), patch.object(c, 'inactive'), patch.object(c, 'export') as exporter:
                for suffix, late in [('green', b''), ('late', b'Suppressed: late cleanup\n')]:
                    label = fresh_label(suffix);process = Mock(pid=9911, wait=Mock(return_value=0))
                    raw = native_log([c.ORDINARY]) + late
                    def spawn(command, stdout, stderr): stdout.write(raw);return process
                    with patch.object(subprocess, 'Popen', side_effect=spawn):
                        if late: refuses('runner-late-cleanup', lambda: c.run(label))
                        else: assert c.run(label)['all_passed']
                    assert (c.EV / (label + '.log')).read_bytes() == raw
                    process.kill.assert_not_called();process.terminate.assert_not_called()
                label = fresh_label('timeout');primary = subprocess.TimeoutExpired('native', 600)
                process = Mock(pid=9912, wait=Mock(side_effect=[primary, subprocess.TimeoutExpired('native', 60)]))
                with patch.object(subprocess, 'Popen', return_value=process), patch.object(c, 'timeout_diagnostics', side_effect=OSError('diagnostic unavailable')):
                    try: c.run(label)
                    except subprocess.TimeoutExpired as error:
                        assert error is primary and 'diagnostic unavailable' in error.__notes__[0]
                    else: raise AssertionError('Native timeout admitted')
                assert [call.kwargs['timeout'] for call in process.wait.call_args_list] == [600, 60]
                process.kill.assert_not_called();process.terminate.assert_not_called()
                assert (c.EV / (label + '.log')).is_file()
                assert exporter.call_count == 2, 'Timeout must never export or start another native call'
            c.TIMED_OUT.clear()
            # The actual exporter retains an invalid raw original plus manifest before its parser refuses it.
            label = 'f17-export-raw-proof';c.RESERVED.add(label + '-remote-files.txt')
            remote = c.b.REMOTE + '/' + label
            def export_adb(*args):
                if args[-3:] == (remote, '-type', 'f'): return (remote + '/bad.png\n').encode()
                assert args[-2:] == ('cat', remote + '/bad.png');return b'raw invalid original PNG'
            with patch.object(c, 'inactive'), patch.object(c.q, 'adb', side_effect=export_adb):
                refuses('export-retains-raw-before-parse', lambda: c.export(label))
            assert (c.EV / label / 'bad.png').read_bytes() == b'raw invalid original PNG'
            assert json.loads((c.EV / label / 'manifest.json').read_bytes())[0]['sha256'] == c.digest(b'raw invalid original PNG')
            for cause in (AssertionError('native still active'), RuntimeError('native state unknown')):
                with patch.object(c, 'inactive', side_effect=cause), patch.object(c.q, 'mutate') as mutate, patch.object(c, 'wallet') as wallet:
                    # Fresh independent namespace keeps both refusal receipts.
                    saved_ev = c.EV;c.EV = root / ('recovery-' + type(cause).__name__);c.EV.mkdir()
                    result = c.restore({}, [], cause)
                    assert result['restorationStatus'] == 'unverified_active_or_unknown_native_left_intact'
                    mutate.assert_not_called();wallet.assert_not_called();c.EV = saved_ev
            # Changed full profile refuses before any font mutation.
            saved_ev = c.EV;c.EV = root / 'profile-negative';c.EV.mkdir()
            with patch.object(c, 'inactive'), patch.object(c, 'bindings'), patch.object(c.q, 'snapshot', return_value={'changed': True}), patch.object(c.q, 'mutate') as mutate:
                assert {'changed': True} != c.expected_os('1.0')
                refuses('changed-os-before-font', lambda: c.change_font(next(iter(c.FONTS)) + '-font', '2.0'))
                mutate.assert_not_called()
            c.EV = saved_ev
            # Execute the complete orchestration without leaving its fenced filesystem or calling native code.
            selected_calls = [];wallet_calls = [];font_calls = []
            def fake_wallet(label): wallet_calls.append(label);return json.loads(reference)
            def fake_run(label): selected_calls.append(c.JOBS[label]);return {'all_passed': True}
            def fake_exports(label):
                method = c.JOBS[label]
                return {'label': label, 'producerCopiedCases': 36 if method == c.ORDINARY else 4 if method == c.AGGREGATE else 8}
            os_profile = {'wm': {'size': 'Physical size: 540x1200', 'density': 'Physical density: 210', 'user-rotation': 'free', 'fixed-to-user-rotation': 'default'},
                'system': {'font_scale': {'exists': True, 'value': '1.0'}},
                'secure': {key: {'exists': True, 'value': '' if key == 'enabled_accessibility_services' else '0'} for key in
                    ('enabled_accessibility_services', 'accessibility_enabled', 'touch_exploration_enabled')}}
            args = types.SimpleNamespace(pins_sha256=c.PIN_SHA, build_receipt_sha256=c.BUILD_SHA,
                                         run_uuid='b98bcd8b-23fb-4f97-bef1-720ca5ddf6c6')
            with patch.object(c, 'identity'), patch.object(c, 'inactive'), patch.object(c, 'bindings'), patch.object(c, 'remote_preflight'), \
                 patch.object(c, 'validate_profile', return_value=pins), patch.object(c.q, 'snapshot', return_value=os_profile), \
                 patch.object(c, 'wallet', side_effect=fake_wallet), patch.object(c, 'budget_files', return_value=['databases/saldovault.db']), \
                 patch.object(c, 'run', side_effect=fake_run), patch.object(c, 'change_font', side_effect=lambda label, font: font_calls.append(font)), \
                 patch.object(c, 'verify_exports', side_effect=fake_exports), patch.object(c, 'admit', return_value=os_profile), \
                 patch.object(c.q, 'mutate'), redirect_stdout(io.StringIO()):
                c.main(args)
            assert len(selected_calls) == 7 and selected_calls.count(c.BUDGET) == 1
            assert all(selected_calls.count(method) == 2 for method in (c.ORDINARY, c.AGGREGATE, c.HISTORY))
            assert len(wallet_calls) == 9 and font_calls == ['1.0'] * 3 + ['2.0'] * 3
            packet = json.loads((c.EV / 'packet.json').read_bytes());assert packet['copiedGoalCases'] == 80 and packet['copiedHistoryCells'] == 16
            restored = json.loads((c.EV / 'environment-restored.json').read_bytes())
            assert restored['restorationStatus'] == 'verified' and restored['walletExactlyRestored'] and restored['databaseFileSetExactlyRestored']
            custody_path = Path(__file__).with_name('custody_controls.py')
            custody_spec = importlib.util.spec_from_file_location('f17_combined_custody_controls02', custody_path)
            custody = importlib.util.module_from_spec(custody_spec);custody_spec.loader.exec_module(custody)
            custody_report = custody.controls(c, root, reference)
            assert custody_report['status'] == 'pass'
            grace_path = Path(__file__).with_name('grace_controls.py')
            grace_spec = importlib.util.spec_from_file_location('f17_combined_grace_controls03', grace_path)
            grace = importlib.util.module_from_spec(grace_spec);grace_spec.loader.exec_module(grace)
            grace_report = grace.controls(c, root, reference)
            assert grace_report['status'] == 'pass'
            database_path = Path(__file__).with_name('database_controls.py')
            database_spec = importlib.util.spec_from_file_location('f17_combined_database_controls04', database_path)
            database = importlib.util.module_from_spec(database_spec);database_spec.loader.exec_module(database)
            database_report = database.controls(c, root, reference)
            assert database_report['status'] == 'pass'
            real_writer_report = real_writer.controls(c, root, reference, q_io, real_writer_fixture, real_writer_pins, inputs)
            assert real_writer_report['status'] == 'pass'
            assert not CALLS
        assert all(c.digest(Path(path).read_bytes()) == sha for path, sha in original_files.items())
        assert not CALLS
        report = {'status': 'pass', 'controllerSha256': c.digest(CONTROLLER.read_bytes()), 'offlineOnly': True,
            'deviceCalls': 0, 'externalProcessCalls': 0, 'worktreeMutations': 0,
            'allImportedModuleEvidenceRootsAndStoreGlobalsFenced': True, 'realEvidenceDirectorySnapshotUsed': False,
            'actualHistoricalProducerExportFixtures': 6, 'producerCopiedGoalCases': 80, 'producerCopiedHistoryCells': 16,
            'producerPaintRecords': sum(row['producerPaintRecords'] for row in exports), 'producerGlyphs': sum(row['producerGlyphs'] for row in exports),
            'nativeProtocolPositivesLfCrLf': native_positives, 'exactSourceInputs': 303, 'exactAllBindings': 305,
            'timeoutPreservesPrimaryRawClientNativeAndNaturalRollbackGrace': True,
            'activeAndUnknownRecoveryDoNotMutate': True, 'negativeControls': CHECKS,
            'hostClientCustodyControls': custody_report,
            'graceWaitPrimaryControls': grace_report,
            'mainDatabaseWitnessControls': database_report,
            'realWriterFullOrchestration': real_writer_report,
            'actualBuild12PureProfile': actual_profile_record,
            'sourceAndNativeRuntimeQualification': 'Actual root BUILD12 profile verified offline; no native/device execution. Root owns fresh SPEC then QUALITY and native dispatch.'}
        with REPORT.open('xb') as stream: stream.write((json.dumps(report, indent=2) + '\n').encode())
        print(json.dumps(report))


if __name__ == '__main__': main()
