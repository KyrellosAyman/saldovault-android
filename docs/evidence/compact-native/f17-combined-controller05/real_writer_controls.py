"""Full controller composition with real exclusive writers; only SDK/process I/O is virtual."""
import sys
if sys.flags.optimize: raise SystemExit('QA assertions require normal Python')
sys.dont_write_bytecode = True
from pathlib import Path
from contextlib import ExitStack, redirect_stdout
from tempfile import TemporaryDirectory
from unittest.mock import Mock, patch
from copy import deepcopy
from collections import Counter
import ast
import hashlib
import importlib.util
import io
import json
import subprocess
import types
import uuid

Q_IO = ('identity', 'mutate', 'snapshot', 'offline')
ACTUAL04 = 'f17-combined04-1115da31-b4a7-4c40-ba3a-9dc93a5578b6'


def fixture_inputs(c, real_root):
    ev = real_root / 'docs/evidence/compact-native'
    files = {'os': ev / ACTUAL04 / 'environment-before.json',
        'walletLog': ev / 'f18-ggw-before02.log',
        'budgetLog': real_root / 'docs/evidence/f17-budgets/persistence66.log',
        'goalLog': ev / 'f18-goal-green-normal02.log',
        'aggregateLog': ev / 'f18-res-green-normal02.log',
        'historyLog': ev / 'f18-hist-ext-normal02.log'}
    raw = {name: path.read_bytes() for name, path in files.items()}
    c.clean_native(raw['walletLog'], [c.WALLET])
    c.clean_native(raw['budgetLog'], ['BudgetPersistenceTest#' + name for name in c.BUDGET_METHODS])
    for key, method in [('goalLog', c.ORDINARY), ('aggregateLog', c.AGGREGATE), ('historyLog', c.HISTORY)]: c.clean_native(raw[key], [method])
    return raw, [{'path': str(path), 'bytes': len(raw[name]), 'sha256': c.digest(raw[name])} for name, path in files.items()]


def namespace_plan(c, payloads):
    tree = ast.parse(Path(c.__file__).read_text(encoding='utf-8'))
    run = next(node for node in tree.body if isinstance(node, ast.FunctionDef) and node.name == 'run')
    suffixes = [node.args[0].right.value for node in ast.walk(run) if isinstance(node, ast.Call) and isinstance(node.func, ast.Name)
        and node.func.id == 'admit' and isinstance(node.args[0], ast.BinOp)]
    assert len(suffixes) == 2 and '-before' in suffixes
    post = next(value for value in suffixes if value != '-before')
    rows = []
    def emit(path, owner): rows.append({'path': path, 'owner': owner})
    def inactive(name, owner):
        for suffix in ('.txt', '.json'): emit(name + suffix, owner)
    def admit(name, owner):
        inactive(name + '-idle', owner + ':inactive');emit(name + '-admission.json', owner + ':profile')
    def selected(label):
        admit(label + '-before', label + ':before')
        for suffix in ('.log', '-duration.json'): emit(label + suffix, label + ':native')
        inactive(label + '-after-idle', label + ':completed-inactive')
        emit(label + '.json', label + ':native-summary')
        admit(label + post, label + ':post-admission')
        if c.JOBS[label] in (c.ORDINARY, c.AGGREGATE, c.HISTORY):
            inactive(label + '-export-idle', label + ':export-inactive')
            emit(label + '-remote-files.txt', label + ':raw-remote-list')
            for name in payloads[label]: emit(label + '/' + name, label + ':original-export')
            emit(label + '/manifest.json', label + ':export-manifest')
    def wallet(label):
        selected(label);inactive(label + '-read-idle', label + ':wallet-read-inactive');emit(label + '-wallet.json', label + ':raw-wallet')
    def database(name):
        admit(name, name + ':admission');emit(name + '.txt', name + ':raw-files');emit(name + '.json', name + ':validated-files')
    emit('controller.py.txt', 'main:archive');inactive('admission-idle', 'main:initial-inactive')
    emit('environment-before.json', 'main:original-os');emit('run-profile.json', 'main:pinned-profile');admit('remote-preflight', 'main:preflight')
    wallets = [label for label in c.JOBS if c.JOBS[label] == c.WALLET]
    wallet(wallets[0]);database('budget-db-before')
    selected(next(label for label in c.JOBS if c.JOBS[label] == c.BUDGET));database('budget-db-after');wallet(wallets[1])
    for index, label in enumerate(c.FONTS):
        admit(label + '-font', label + ':font-admission');emit(label + '-font-profile.json', label + ':font-profile')
        selected(label);wallet(wallets[index + 2])
    inactive('final-idle', 'restore:inactive');admit('restore', 'restore:font-admission');wallet(wallets[8]);database('budget-db-final')
    admit('final-bindings', 'restore:bindings');admit('final-os', 'restore:os');emit('environment-restored.json', 'restore:receipt');emit('packet.json', 'main:pass-packet')
    duplicates = {path: [row['owner'] for row in rows if row['path'] == path] for path, count in Counter(row['path'] for row in rows).items() if count > 1}
    assert {row['path'] for row in rows if '/' not in row['path']} <= c.RESERVED
    diagnostics = [{'label': label, 'outputs': [label + suffix for suffix in ('-timeout-activity.txt', '-timeout-windows.txt', '-timeout.json')]} for label in c.JOBS]
    diagnostic_paths = {name for row in diagnostics for name in row['outputs']}
    assert diagnostic_paths <= c.RESERVED and len(diagnostic_paths) == 3 * len(c.JOBS)
    assert not diagnostic_paths & {row['path'] for row in rows}
    native = [*('files/qa-f02-' + label + '-wallet.json' for label in wallets),
              *(c.b.REMOTE + '/' + label for label in c.FONTS)]
    assert len(native) == len(set(native)) == 15
    native_files = [*native[:9], *(c.b.REMOTE + '/' + label + '/' + name for label in c.FONTS for name in payloads[label])]
    assert len(native_files) == len(set(native_files))
    return {'postAdmissionSuffix': post, 'successfulWriteOwners': rows, 'duplicateWriteOwners': duplicates,
        'timeoutDiagnosticNamespaces': diagnostics, 'declaredRootNamespaces': sorted(c.RESERVED),
        'nativePreflightResources': native, 'nativeOriginalFiles': native_files,
        'nativeFailurePayloads': [c.b.REMOTE + '/' + label + '/' + name for label in c.FONTS for name in ('failure.json', 'failure.png')]}


def controls(c, root, reference, q_io, fixture, fixture_pins, export_inputs, expect_bug=False):
    assert not c.timed_out_clients()
    args = types.SimpleNamespace(pins_sha256=c.digest(c.PINS.read_bytes()), build_receipt_sha256=c.digest(c.BUILD.read_bytes()), run_uuid=str(uuid.uuid4()))
    c.configure(args.run_uuid)
    assert c.EV.resolve().is_relative_to(root.resolve()) and not c.EV.exists()
    for module in c.MODULES:
        for name in ('EV', 'ev'):
            if hasattr(module, name): assert getattr(module, name) == c.EV
        for name in ('ROOT', 'root'):
            if hasattr(module, name): assert getattr(module, name) == root
        if hasattr(module, 'store'): assert module.store is c.store and module.store.__globals__['EV'] == c.EV
    original_os = json.loads(fixture['os']);observed_os = deepcopy(original_os)
    logs = {c.WALLET: fixture['walletLog'], c.BUDGET: fixture['budgetLog'], c.ORDINARY: fixture['goalLog'], c.AGGREGATE: fixture['aggregateLog'], c.HISTORY: fixture['historyLog']}
    payloads = {}
    for label in c.FONTS:
        method = c.JOBS[label];kind = 'g' if method == c.ORDINARY else 'a' if method == c.AGGREGATE else 'h'
        if not export_inputs:
            assert expect_bug;payloads[label] = {}
        else:
            payloads[label] = {name: raw for name, raw in export_inputs[(kind, c.FONTS[label])].items() if name != 'manifest.json'}
            value = json.loads(payloads[label]['preimage.json']);value['evaluationLabel'] = label
            payloads[label]['preimage.json'] = json.dumps(value, ensure_ascii=False).encode('utf-8')
    plan = namespace_plan(c, payloads)
    if expect_bug:
        assert len(plan['duplicateWriteOwners']) == 2 * len(c.JOBS)
    else: assert not plan['duplicateWriteOwners']
    native = {};sdk_calls = [];native_calls = [];preflight = [];wallet_pulls = [];font_writes = [];processes = [];write_events = []
    apk_sha = {row['path']: row['sha256'] for row in json.loads(c.PINS.read_bytes())['files'] if row['path'] in (c.APP_APK, c.TEST_APK)}
    installed = {'com.saldovault.app': ('/data/app/fake-app/base.apk', apk_sha[c.APP_APK]),
        'com.saldovault.app.test': ('/data/app/fake-test/base.apk', apk_sha[c.TEST_APK])}
    package = 'flags=[ DEBUGGABLE ]\n' + '\n'.join('android.permission.' + name + ': granted=false, flags=' + row['flags'] for name, row in original_os['permissions'].items())
    def adb(*command):
        sdk_calls.append(command)
        props = {'ro.boot.qemu.avd_name': c.q.avd, 'ro.hardware': 'ranchu', 'ro.build.version.sdk': '36', 'ro.product.cpu.abi': 'x86_64'}
        if command[:2] == ('shell', 'getprop') and len(command) == 3: return (props[command[2]] + '\n').encode()
        if command == ('shell', 'id'): return (original_os['uid'] + '\n').encode()
        if command == ('shell', 'dumpsys', 'package', 'com.saldovault.app'): return package.encode()
        if command[:3] == ('shell', 'pm', 'path'):
            return ('package:' + installed[command[3]][0] + '\n').encode()
        if command[:2] == ('shell', 'sha256sum'):
            sha = next(sha for path, sha in installed.values() if path == command[2]);return (sha + '  ' + command[2] + '\n').encode()
        if command == ('shell', 'dumpsys', 'activity'): return fixture['idle']
        if command[:2] == ('shell', 'wm'): return (observed_os['wm'][command[2]] + '\n').encode()
        if command[:3] == ('shell', 'settings', 'list'):
            namespace = command[3];rows = observed_os['offline']['global'] if namespace == 'global' else observed_os[namespace]
            return ''.join(name + '=' + row['value'] + '\n' for name, row in rows.items() if row['exists']).encode()
        if command == ('shell', 'dumpsys', 'connectivity'): return b'Active default network: none\n'
        if command[:5] == ('shell', 'settings', 'put', 'system', 'font_scale'):
            assert command[5] in ('1.0', '2.0');font_writes.append(command[5]);observed_os['system']['font_scale'] = {'exists': True, 'value': command[5]};return b''
        if command == ('exec-out', 'run-as', 'com.saldovault.app', 'find', 'databases', '-maxdepth', '1', '-type', 'f'):
            return b'databases/saldovault.db\ndatabases/saldovault.db-shm\ndatabases/saldovault.db-wal\n'
        if command[:6] == ('shell', 'run-as', 'com.saldovault.app', 'test', '!', '-e'):
            remote = command[6];assert remote in plan['nativePreflightResources'] and not any(path == remote or path.startswith(remote + '/') for path in native)
            preflight.append(remote);return b''
        if command[:4] == ('exec-out', 'run-as', 'com.saldovault.app', 'find'):
            remote = command[4];assert command[5:] == ('-type', 'f')
            matches = sorted(path for path in native if path.startswith(remote + '/'));assert matches
            return ('\n'.join(matches) + '\n').encode()
        if command[:4] == ('exec-out', 'run-as', 'com.saldovault.app', 'cat'):
            path = command[4];assert path in native
            if path.startswith('files/qa-f02-'): wallet_pulls.append(path)
            return native[path]
        raise AssertionError('Unexpected virtual SDK call: ' + repr(command))
    def spawn(command, stdout, stderr):
        assert command[:len(c.q.prefix)] == c.q.prefix and stderr == subprocess.STDOUT
        label = command[command.index('evaluationLabel') + 1];method = c.JOBS[label]
        assert command[command.index('class') + 1] == c.q.package + method
        assert ('qaExpectedFontScale' in command) is (method in (c.ORDINARY, c.AGGREGATE, c.HISTORY))
        if method in (c.ORDINARY, c.AGGREGATE, c.HISTORY): assert command[command.index('qaExpectedFontScale') + 1] == c.FONTS[label]
        native_calls.append({'label': label, 'selection': method})
        if method == c.WALLET:
            path = 'files/qa-f02-' + label + '-wallet.json';assert path not in native;native[path] = reference
        elif method in (c.ORDINARY, c.AGGREGATE, c.HISTORY):
            for name, raw in payloads[label].items():
                path = c.b.REMOTE + '/' + label + '/' + name;assert path not in native;native[path] = raw
        stdout.write(logs[method]);process = Mock(pid=55000 + len(native_calls), wait=Mock(return_value=0), poll=Mock(return_value=0));processes.append(process);return process
    original_open = Path.open
    def opened(path, mode='r', *args, **kwargs):
        if any(flag in mode for flag in 'wax+'):
            assert mode == 'xb', ('Every proof output must be a real exclusive creation', path, mode)
            assert path.resolve().is_relative_to(c.EV.resolve())
            event = {'path': path.relative_to(c.EV).as_posix(), 'mode': mode, 'created': False};write_events.append(event)
            try: stream = original_open(path, mode, *args, **kwargs)
            except FileExistsError: event['collision'] = True;raise
            event['created'] = True;return stream
        return original_open(path, mode, *args, **kwargs)
    caught = None
    with ExitStack() as stack:
        for name, function in q_io.items(): stack.enter_context(patch.object(c.q, name, function))
        stack.enter_context(patch.object(c.q, 'adb', side_effect=adb))
        stack.enter_context(patch.object(c.q.time, 'sleep', return_value=None))
        stack.enter_context(patch.object(subprocess, 'Popen', side_effect=spawn))
        stack.enter_context(patch.object(Path, 'open', opened))
        with redirect_stdout(io.StringIO()):
            try: c.main(args)
            except BaseException as error: caught = error
    assert len(preflight) == len(set(preflight)) == 15
    assert observed_os == original_os
    for row, process in zip(native_calls, processes):
        process.wait.assert_called_once_with(timeout=120 if row['selection'] == c.WALLET else 600)
        process.kill.assert_not_called();process.terminate.assert_not_called()
        assert (c.EV / (row['label'] + '.log')).read_bytes() == logs[row['selection']]
    files = {path.relative_to(c.EV).as_posix(): {'bytes': path.stat().st_size, 'sha256': c.digest(path.read_bytes())} for path in c.EV.rglob('*') if path.is_file()}
    created = [row['path'] for row in write_events if row['created']]
    assert len(created) == len(set(created)) == len(files) and set(created) == files.keys()
    restored = json.loads((c.EV / 'environment-restored.json').read_bytes())
    if expect_bug:
        assert isinstance(caught, FileExistsError) and caught.filename.endswith('-after-idle.txt')
        collisions = [row for row in write_events if row.get('collision')];assert len(collisions) == 2
        assert len(native_calls) == 2 and all(row['selection'] == c.WALLET for row in native_calls)
        assert not wallet_pulls and not (c.EV / 'packet.json').exists()
        assert font_writes == ['1.0'], 'Restore attempts a same-value font1.0 write even though no variation ran'
        assert restored['matchesOriginal'] and restored['primaryFailure'].startswith('FileExistsError') and restored['cleanupErrors']
    else:
        assert caught is None, repr(caught)
        assert len(native_calls) == 16 and sum(row['selection'] == c.WALLET for row in native_calls) == 9
        assert sum(row['selection'] == c.BUDGET for row in native_calls) == 1
        assert all(sum(row['selection'] == method for row in native_calls) == 2 for method in (c.ORDINARY, c.AGGREGATE, c.HISTORY))
        assert len(wallet_pulls) == 9 and len(native) == len(plan['nativeOriginalFiles'])
        assert set(native) == set(plan['nativeOriginalFiles'])
        assert set(files) == {row['path'] for row in plan['successfulWriteOwners']}
        assert len(write_events) == len(files) and not any(row.get('collision') for row in write_events)
        assert restored['restorationStatus'] == 'verified' and restored['matchesOriginal'] and restored['walletExactlyRestored'] and restored['databaseFileSetExactlyRestored']
        assert not restored['primaryFailure'] and not restored['cleanupErrors'] and not c.timed_out_clients()
        assert json.loads((c.EV / 'packet.json').read_bytes())['copiedGoalCases'] == 80
        probes = [(c.EV / (name + '.txt')).read_bytes() for name in ('budget-db-before', 'budget-db-after', 'budget-db-final')]
        assert probes[0] == probes[1] == probes[2] and b'databases/saldovault.db\n' in probes[0]
        assert font_writes == ['2.0', '1.0']
    return {'status': 'RED_exclusive_namespace_collision_reproduced' if expect_bug else 'pass',
        'actualFunctionsUnstubbed': ['main', 'run', 'wallet', 'admit', 'inactive', 'raw_store', 'store', 'restore', 'budget_files', 'change_font', 'export', 'verify_exports', 'validate_profile', 'bindings'],
        'qSnapshotOfflineAndIdentityAlsoActual': True, 'externalIOMocksOnly': ['SDK bytes', 'Popen successful process', 'offline-only settle sleeps'],
        'historicalFixturePins': fixture_pins, 'nativeInvocations': native_calls, 'virtualSdkCalls': len(sdk_calls),
        'walletRawPulls': len(wallet_pulls), 'fontWrites': font_writes, 'fullOsExactlyRestored': observed_os == original_os,
        'hostWriteEvents': write_events, 'realFiles': files, 'namespacePlan': plan,
        'completeRealExclusiveWrites': len(files), 'realDeviceOrProcessCalls': 0, 'allOutputsInsideTempDir': True,
        'nativeExecutionClaim': False, 'root04Context': 'Real04 produced w0/w8 wallet native passes before host collision; same-value font1.0 restoration write occurred; no selected Budget/F18 or font-variation case. Originals remain failed and unchanged.'}


if __name__ == '__main__':
    assert sys.argv[1:] == ['--red']
    art = Path('D:/_Personal_Apps/SaldoVault/artifacts');source = art / 'compact-f17-combined-native04.py'
    assert hashlib.sha256(source.read_bytes()).hexdigest() == '171db2bfc30bf07fdc32a27c54781109b6c08f447ec3c263774b063b9eac4dac'
    def deny(*args, **kwargs): raise RuntimeError('RED real-writer control forbids external process/native actions')
    with ExitStack() as blockers:
        for name in ('Popen', 'run', 'call', 'check_call', 'check_output', 'getoutput', 'getstatusoutput'): blockers.enter_context(patch.object(subprocess, name, side_effect=deny))
        spec = importlib.util.spec_from_file_location('f17_real_writer_red04', source);c = importlib.util.module_from_spec(spec);spec.loader.exec_module(c)
        c.__file__ = str(source);real_root = c.ROOT;reference = c.b.REFERENCE.read_bytes()
        q_io = {name: getattr(c.q, name) for name in Q_IO};fixture, pins = fixture_inputs(c, real_root);fixture['idle'] = c.b.IDLE_ORIGINAL.read_bytes()
        # Recreate exact root pinned inputs locally; reads are confined to the explicit305 manifest rows.
        source_raw = c.SOURCE.read_bytes();build_raw = c.BUILD.read_bytes();pins_raw = c.PINS.read_bytes();old_source = c.OLD_SOURCE.read_bytes();package = c.PACKAGE_RECEIPT.read_bytes();admission = c.ADMISSION.read_bytes()
        rows = json.loads(pins_raw)['files']
        with TemporaryDirectory(prefix='saldo-f17-real-writer-red-') as temp:
            root = Path(temp);c.ROOT = root;c.BASE_EV = root / 'docs/evidence/compact-native';c.BASE_EV.mkdir(parents=True)
            for row in rows:
                relative = row['path'];path = root / relative;path.parent.mkdir(parents=True, exist_ok=True)
                # Source bytes are actual; APK bytes need only be internally bound synthetic inputs.
                path.write_bytes((real_root / relative).read_bytes() if relative not in (c.APP_APK, c.TEST_APK) else relative.encode())
            source = c.BASE_EV / 'f17-integration-source-pins12.json';source.write_bytes(source_raw);c.SOURCE = source
            receipt = json.loads(build_raw)
            for row in receipt['files']:
                raw = (root / row['path']).read_bytes();row.update(sha256=c.digest(raw), bytes=len(raw))
            pin_data = json.loads(pins_raw)
            for row in pin_data['files']:
                if row['path'] in (c.APP_APK, c.TEST_APK): row['sha256'] = c.digest((root / row['path']).read_bytes())
            log = receipt['log'];path = root / log['path'];path.parent.mkdir(parents=True, exist_ok=True);path.write_bytes((real_root / log['path']).read_bytes())
            c.BUILD = c.BASE_EV / 'f17-integration-build12.json';c.BUILD.write_text(json.dumps(receipt), encoding='utf-8')
            c.PINS = c.BASE_EV / 'f17-integration-pins12.json';c.PINS.write_text(json.dumps(pin_data), encoding='utf-8')
            for name, raw in [('OLD_SOURCE', old_source), ('PACKAGE_RECEIPT', package), ('ADMISSION', admission)]:
                path = root / (name + '.json');path.write_bytes(raw);setattr(c, name, path)
            c.b.REFERENCE = root / 'reference.json';c.b.REFERENCE.write_bytes(reference)
            c.SOURCE_SHA = None
            result = controls(c, root, reference, q_io, fixture, pins, {}, expect_bug=True)
    output = art / 'f17-combined-controller05/red-real-writer-controller04.json'
    with output.open('xb') as stream: stream.write((json.dumps(result, indent=2) + '\n').encode())
    print(json.dumps({'status': result['status'], 'realFiles': result['completeRealExclusiveWrites'], 'nativeInvocations': len(result['nativeInvocations']), 'fontWrites': result['fontWrites']}))
