"""Fenced actual-orchestration controls. No real SDK, process, source or Git mutation."""
import sys
if sys.flags.optimize:
    raise SystemExit('QA assertions require normal Python')
sys.dont_write_bytecode = True
from pathlib import Path
from contextlib import ExitStack, redirect_stdout, contextmanager
from tempfile import TemporaryDirectory
from unittest.mock import Mock, patch
from copy import deepcopy
from collections import Counter
import hashlib
import importlib.util
import io
import json
import os
import re
import shutil
import subprocess
import traceback
import types
import uuid
import xml.etree.ElementTree as ET

ART = Path('D:/_Personal_Apps/SaldoVault/artifacts')
HOME = Path(__file__).parent
SOURCE = ART / 'compact-f19-baseline02.py'
CHECKS = []
FORBIDDEN = []


def deny(*args, **kwargs):
    FORBIDDEN.append(repr(args[:1]));raise RuntimeError('Offline controls forbid real process/SDK actions')


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes((json.dumps(value, ensure_ascii=False, indent=2) + '\n').encode('utf-8'))


def refuses(name, action, message=None):
    try: action()
    except (AssertionError, FileExistsError, ValueError, ET.ParseError) as error:
        if message: assert message in str(error), (name, repr(error), message)
        CHECKS.append({'name': name, 'failure': repr(error)});return error
    raise AssertionError('Negative control did not refuse: ' + name)


@contextmanager
def fenced_temp():
    with TemporaryDirectory(prefix='saldo-f19-offline-') as temp:
        try: yield temp
        except BaseException:
            target = HOME / ('failed-scenario-' + str(uuid.uuid4()))
            shutil.copytree(temp, target)
            (target / 'failure.txt').write_bytes(traceback.format_exc().encode('utf-8'))
            raise


def owners(m):
    rows = []
    def emit(path, owner): rows.append({'path': path, 'owner': owner})
    def idle(name, owner):
        for suffix in ('.txt', '.json'): emit(name + suffix, owner)
    def admit(name, owner): idle(name + '-idle', owner + ':idle');emit(name + '-admission.json', owner + ':profile')
    def wallet(label):
        admit(label + '-before', label + ':before')
        for suffix in ('.log', '-duration.json'): emit(label + suffix, label + ':native')
        idle(label + '-after-idle', label + ':after');emit(label + '.json', label + ':native-summary')
        admit(label + '-postcheck', label + ':post');idle(label + '-read-idle', label + ':read')
        emit(label + '-wallet.json', label + ':raw-wallet')
    def database(name):
        admit(name, name + ':admit');emit(name + '.txt', name + ':raw-list');emit(name + '.json', name + ':known-db')
    def capture(stage):
        for suffix in ('-window-before.txt', '-window-after.txt', '-dump.txt', '.xml', '.png', '-capture.json'): emit(stage + suffix, stage + ':capture')
        idle(stage + '-dump-command-idle', stage + ':dump-inactivity')
        for suffix in ('.log', '-duration.json'): emit(stage + '-dump' + suffix, stage + ':automation-client')
    for name in ('controller.py.txt', 'library.py.txt'): emit(name, 'main:exact-producer')
    idle('admission-idle', 'main:initial-inactivity')
    for name in ('environment-before.json', 'source-identity.json'): emit(name, 'main:preimage')
    admit('remote-preflight', 'main:preflight')
    wallet(next(label for label in m.c.JOBS if label.endswith('-w0')));database('budget-db-before')
    admit('ui-launch', 'ui:launch-admit')
    for name in ('package.txt', 'resolve.txt', 'launch.log', 'launch-duration.json', 'launch.txt'): emit(name, 'ui:launch')
    idle('launch-command-idle', 'ui:launch-inactivity')
    capture('before-input');admit('ui-tap', 'ui:tap-admit')
    for name in ('tap.txt', 'tap.log', 'tap-duration.json'): emit(name, 'ui:tap')
    idle('tap-command-idle', 'ui:tap-inactivity')
    capture('more-0');capture('more-1');emit('baseline.json', 'ui:baseline')
    idle('final-idle', 'restore:inactivity');admit('restore', 'restore:font-admit')
    wallet(next(label for label in m.c.JOBS if label.endswith('-w8')));database('budget-db-final')
    admit('final-bindings', 'restore:exact-bindings');admit('final-os', 'restore:exact-os')
    for name in ('environment-restored.json', 'packet.json', 'output-readback.json'): emit(name, 'main:result')
    count = Counter(row['path'] for row in rows)
    assert all(count == 1 for count in count.values()), 'Duplicate logical output owner'
    assert set(count) <= m.c.RESERVED
    native = ['files/qa-f02-' + label + '-wallet.json' for label in m.c.JOBS]
    native += ['/data/local/tmp/f19-baseline02-' + m.RUN_UUID + '-' + stage + '.xml' for stage in m.STAGES]
    assert len(native) == len(set(native))
    retries = [{'path': stage + suffix, 'owner': stage + ':bounded-settle-capture'} for stage in m.STAGES[3:]
               for suffix in ('-window-before.txt', '-window-after.txt', '-dump.txt', '.xml', '.png', '-capture.json',
                              '-dump.log', '-dump-duration.json', '-dump-command-idle.txt', '-dump-command-idle.json')]
    diagnostics = {label: [label + suffix for suffix in ('-timeout-activity.txt', '-timeout-windows.txt', '-timeout.json')]
                   for label in [*m.c.JOBS, 'launch', 'tap', *(stage + '-dump' for stage in m.STAGES)]}
    potential = [*(row['path'] for row in rows), *(row['path'] for row in retries), *(path for values in diagnostics.values() for path in values)]
    assert len(potential) == len(set(potential)) and set(potential) == m.c.RESERVED
    return {'successfulWriteOwners': rows, 'nativeResources': native, 'boundedRetryOwners': retries, 'timeoutOnly': diagnostics}


def setup_fixture(m, root, originals):
    c = m.c
    previous_root = c.ROOT
    c.ROOT = root;c.BASE_EV = root / 'docs/evidence/compact-native';c.BASE_EV.mkdir(parents=True)
    for relative, raw in originals['inputs'].items():
        dest = root / relative;dest.parent.mkdir(parents=True, exist_ok=True);dest.write_bytes(raw)
    for name in ('SOURCE', 'OLD_SOURCE', 'PACKAGE_RECEIPT', 'ADMISSION'):
        path = c.BASE_EV / (name + '.json' if name != 'SOURCE' else 'f17-integration-source-pins12.json')
        path.write_bytes(originals[name]);setattr(c, name, path)
    c.b.REFERENCE = c.BASE_EV / 'reference.json';c.b.REFERENCE.write_bytes(originals['reference'])
    build = json.loads(originals['BUILD']);pins = json.loads(originals['PINS'])
    for row in build['files']:
        raw = (root / row['path']).read_bytes();row.update(sha256=c.digest(raw), bytes=len(raw))
    for row in pins['files']:
        if row['path'] in (c.APP_APK, c.TEST_APK): row['sha256'] = c.digest((root / row['path']).read_bytes())
    c.BUILD = c.BASE_EV / 'f17-integration-build12.json';write(c.BUILD, build)
    c.PINS = c.BASE_EV / 'f17-integration-pins12.json';write(c.PINS, pins)
    m.PIN_SHA = c.digest(c.PINS.read_bytes());m.BUILD_SHA = c.digest(c.BUILD.read_bytes())
    m.SOURCE_SHA = c.digest(c.SOURCE.read_bytes())
    c.PIN_SHA, c.BUILD_SHA, c.SOURCE_SHA = m.PIN_SHA, m.BUILD_SHA, m.SOURCE_SHA
    # Imported helpers contain other dormant path constants: fence those as well.
    for module in c.MODULES:
        for name, value in list(vars(module).items()):
            if isinstance(value, Path):
                for old_root in (originals['root'], previous_root):
                    if value.is_relative_to(old_root): setattr(module, name, root / value.relative_to(old_root));break
    c.b.REFERENCE = c.BASE_EV / 'reference.json'
    c.TIMED_OUT.clear()
    for module in c.MODULES:
        if hasattr(module, 'TIMED_OUT'): module.TIMED_OUT.clear()
    assert len(c.validate_profile()['files']) == 305


def synthetic_more(m, start):
    tree = ET.fromstring(start)
    scroll = next(n for n in tree.iter('node') if n.get('class') == 'android.widget.ScrollView')
    scroll.clear();scroll.attrib.update({'class': 'android.widget.ScrollView', 'package': m.PACKAGE, 'enabled': 'true', 'bounds': '[0,106][540,1063]'})
    for group, rows in m.GROUPS:
        for label in [group, *rows]: ET.SubElement(scroll, 'node', {'text': label, 'package': m.PACKAGE, 'enabled': 'true', 'bounds': '[21,120][519,160]'})
    return ET.tostring(tree, encoding='utf-8', xml_declaration=True)


def scenario(m, originals, case='positive', newline='LF', timeout=None, host_state=None, secondary=OSError):
    with fenced_temp() as temp:
        root = Path(temp);setup_fixture(m, root, originals);c = m.c
        args = types.SimpleNamespace(run_uuid=str(uuid.uuid4()));m.configure(args.run_uuid);plan = owners(m)
        assert not c.EV.exists()
        for module in c.MODULES:
            for name in ('EV', 'ev'):
                if hasattr(module, name): assert getattr(module, name) == c.EV
            for name in ('ROOT', 'root'):
                if hasattr(module, name): assert getattr(module, name) == root
            if hasattr(module, 'store'): assert module.store is c.store and module.store.__globals__['EV'] == c.EV
            assert not any(isinstance(value, Path) and value.is_relative_to(originals['root']) for value in vars(module).values()), module.__name__
        os_before = deepcopy(originals['os']);observed = deepcopy(os_before)
        native = {};events = [];calls = [];processes = [];writes = [];preflight = [];font_writes = [];ui = {'tapped': False}
        changed = [];raw_drift = [];first = subprocess.TimeoutExpired('exact-original-first', 120 if timeout == 'wallet' else 40)
        more_raw = synthetic_more(m, originals['tree'])
        def protocol(raw):
            return raw.replace(b'\r\n', b'\n').replace(b'\n', b'\r\n') if newline == 'CRLF' else raw.replace(b'\r\n', b'\n')
        native_window = protocol(originals['window']);start = protocol(originals['tree']);more = protocol(more_raw)
        apk_sha = {row['path']: row['sha256'] for row in json.loads(c.PINS.read_bytes())['files'] if row['path'] in (c.APP_APK, c.TEST_APK)}
        installed = {'com.saldovault.app': ('/data/app/fake-app/base.apk', apk_sha[c.APP_APK]), 'com.saldovault.app.test': ('/data/app/fake-test/base.apk', apk_sha[c.TEST_APK])}
        package = ('flags=[ DEBUGGABLE ]\nuserId=10236\n' + '\n'.join('android.permission.' + name + ': granted=false, flags=' + row['flags'] for name, row in os_before['permissions'].items())).encode()
        def adb(*command):
            calls.append(command)
            props = {'ro.boot.qemu.avd_name': c.q.avd, 'ro.hardware': 'ranchu', 'ro.build.version.sdk': '36', 'ro.product.cpu.abi': 'x86_64'}
            if command[:2] == ('shell', 'getprop'): return (props[command[2]] + '\n').encode()
            if command == ('shell', 'id'): return (os_before['uid'] + '\n').encode()
            if command == ('shell', 'dumpsys', 'package', m.PACKAGE): return package
            if command[:3] == ('shell', 'pm', 'path'): return ('package:' + installed[command[3]][0] + '\n').encode()
            if command[:2] == ('shell', 'sha256sum'):
                sha = next(sha for path, sha in installed.values() if path == command[2])
                if case == 'installed-drift': changed.append('installed');sha = '0' * 64
                return (sha + '  ' + command[2] + '\n').encode()
            if command == ('shell', 'dumpsys', 'activity'):
                raw = originals['idle']
                if case == 'active-target' or (case == 'active-after-ui-timeout' and 'timeout-injected' in changed): raw = raw.replace(b'  mForceBackgroundCheck=false', b'  mActiveInstrumentation=ActiveInstrumentation{fixture}\n  mForceBackgroundCheck=false');changed.append('active')
                if case == 'truncated-target': raw = raw[:-50];changed.append('truncated')
                return protocol(raw)
            if command[:2] == ('shell', 'wm'): return (observed['wm'][command[2]] + '\n').encode()
            if command[:3] == ('shell', 'settings', 'list'):
                rows = observed['offline']['global'] if command[3] == 'global' else observed[command[3]]
                return ''.join(name + '=' + row['value'] + '\n' for name, row in rows.items() if row['exists']).encode()
            if command == ('shell', 'dumpsys', 'connectivity'): return b'Active default network: none\n'
            if command[:5] == ('shell', 'settings', 'put', 'system', 'font_scale'):
                assert command[5] == '1.0';font_writes.append(command[5]);observed['system']['font_scale'] = {'exists': True, 'value': command[5]};return b''
            if command == ('exec-out', 'run-as', m.PACKAGE, 'find', 'databases', '-maxdepth', '1', '-type', 'f'):
                if case == 'missing-main-db': changed.append('db');return b'databases/saldovault.db-wal\n'
                return b'databases/saldovault.db\ndatabases/saldovault.db-wal\ndatabases/saldovault.db-shm\n'
            if command[:6] == ('shell', 'run-as', m.PACKAGE, 'test', '!', '-e'):
                assert command[6] not in native;preflight.append(command[6]);return b''
            if command[:4] == ('exec-out', 'run-as', m.PACKAGE, 'cat'): return native[command[4]]
            if command[:5] == ('shell', 'cmd', 'package', 'resolve-activity', '--brief'): return (m.COMPONENT + '\n').encode()
            if command == ('shell', 'dumpsys', 'window'):
                raw = native_window
                if case == 'stale-window' and (c.EV / 'before-input.xml').exists(): raw = raw.replace(b'mHasSurface=true isReadyForDisplay()=true', b'mHasSurface=false isReadyForDisplay()=false');changed.append('stale')
                return raw
            if command[:4] == ('shell', 'test', '!', '-e'): assert command[4] not in native;return b''
            if command[:2] == ('exec-out', 'cat'): return native[command[2]]
            if command == ('exec-out', 'screencap', '-p'): return originals['png']
            raise AssertionError('Unexpected virtual SDK command: ' + repr(command))
        def spawn(command, stdout, stderr):
            assert command[:len(c.q.prefix)] == c.q.prefix and stderr == subprocess.STDOUT
            assert all(type(row['returncode']) is int for row in c.require_clients_completed())
            wallet = 'instrument' in command
            if wallet:
                label = command[command.index('evaluationLabel') + 1]
                assert c.JOBS[label] == c.WALLET and command[command.index('class') + 1] == c.q.package + c.WALLET
                path = 'files/qa-f02-' + label + '-wallet.json';assert path not in native
                raw = originals['reference']
                if case == 'wallet-drift': raw = raw.replace(b'09d83781', b'19d83781');assert raw != originals['reference'];changed.append('wallet')
                if (case == 'raw-bytes-before' and label.endswith('-w0')) or (case == 'raw-bytes-final' and label.endswith('-w8')):
                    raw += b'\n'
                    assert raw != originals['reference'] and json.loads(raw) == json.loads(originals['reference'])
                    changed.append(case);raw_drift.append({'label': label, 'referenceBytes': len(originals['reference']), 'changedBytes': len(raw), 'jsonEqual': True, 'rawChanged': True})
                native[path] = raw;stdout.write(protocol(originals['log']));kind = 'wallet'
            elif command[-5:] == ['am', 'start', '-W', '-n', m.COMPONENT]: stdout.write(protocol(b'Status: ok\nActivity: com.saldovault.app/.MainActivity\n'));kind = 'launch'
            elif command[-3:-1] == ['uiautomator', 'dump']:
                remote = command[-1];assert remote not in native;native[remote] = more if ui['tapped'] else start
                stdout.write(('UI hierchary dumped to: ' + remote + '\n').encode());kind = 'dump'
            else:
                assert command[-4:-2] == ['input', 'tap'] and command[-2:] == ['472', '1115'];ui['tapped'] = True;kind = 'tap'
            events.append(kind)
            process = Mock(pid=55000 + len(events), wait=Mock(return_value=0), poll=Mock(return_value=0));processes.append(process)
            if timeout == kind and not any(row == 'timeout-injected' for row in changed):
                changed.append('timeout-injected');process.wait.side_effect = [first, secondary('secondary-grace-failure')]
                process.poll = Mock(side_effect=OSError('unknown poll')) if host_state == 'unknown' else Mock(return_value=host_state)
            return process
        original_open = Path.open
        def opened(path, mode='r', *args, **kwargs):
            if any(flag in mode for flag in 'wax+'):
                assert mode == 'xb' and path.resolve().is_relative_to(c.EV.resolve()), ('Unfenced/nonexclusive write', path, mode)
                writes.append(path.relative_to(c.EV).as_posix())
            return original_open(path, mode, *args, **kwargs)
        if case == 'local-drift':
            path = root / 'app/src/main/java/com/saldovault/app/DesignSystem.kt';raw = path.read_bytes();path.write_bytes(raw + b'\n// drift\n');assert path.read_bytes() != raw;changed.append('local')
        if case in ('pending-host', 'unknown-host'):
            process = Mock(pid=88700, poll=Mock(side_effect=OSError('unknown poll')) if case == 'unknown-host' else Mock(return_value=None))
            c.TIMED_OUT.append(process);changed.append(case)
        error = None
        with ExitStack() as stack:
            stack.enter_context(patch.object(c.q, 'adb', side_effect=adb))
            stack.enter_context(patch.object(subprocess, 'Popen', side_effect=spawn))
            stack.enter_context(patch.object(c.time, 'sleep', return_value=None))
            stack.enter_context(patch.object(Path, 'open', opened))
            with redirect_stdout(io.StringIO()):
                try: m.main(args)
                except BaseException as caught: error = caught
        files = {path.relative_to(c.EV).as_posix(): {'bytes': path.stat().st_size, 'sha256': c.digest(path.read_bytes())} for path in c.EV.rglob('*') if path.is_file()} if c.EV.exists() else {}
        assert len(writes) == len(set(writes)) == len(files) and set(writes) == set(files), 'Actual writer collision or undeclared file'
        assert observed == os_before
        for process in processes: process.kill.assert_not_called();process.terminate.assert_not_called()
        restoration = json.loads((c.EV / 'environment-restored.json').read_bytes()) if 'environment-restored.json' in files else None
        if case == 'positive' and timeout is None:
            assert error is None, repr(error)
            assert events == ['wallet', 'launch', 'dump', 'tap', 'dump', 'dump', 'wallet'] and font_writes == ['1.0']
            assert len(preflight) == 2 and set(files) == {row['path'] for row in plan['successfulWriteOwners']}
            assert restoration['restorationStatus'] == 'verified' and restoration['walletExactlyRestored'] and restoration['databaseFileSetExactlyRestored']
            assert len([p for p in native if p.startswith('files/qa-f02-')]) == 2
            readback = json.loads((c.EV / 'output-readback.json').read_bytes())
            assert {row['path']: {'bytes': row['bytes'], 'sha256': row['sha256']} for row in readback['files']} == {name: value for name, value in files.items() if name != 'output-readback.json'}
            assert json.loads((c.EV / 'packet.json').read_bytes())['readOnlyWalletInvocations'] == 2
            original = (c.EV / 'controller.py.txt').read_bytes()
            refuses('actual-exclusive-writer-collision:' + newline, lambda: c.raw_store('controller.py.txt', b'collision'))
            assert (c.EV / 'controller.py.txt').read_bytes() == original
        else:
            assert error is not None and changed, (case, repr(error), changed)
            assert 'packet.json' not in files
            if timeout:
                assert error is first and any('Natural rollback grace wait failed' in note for note in first.__notes__)
                assert all(process.kill.call_count == process.terminate.call_count == 0 for process in processes)
                if host_state in (None, 'unknown'):
                    expected = {'wallet': 1, 'launch': 2, 'dump': 3, 'tap': 4}
                    assert not font_writes and len(events) == expected[timeout]
                    assert restoration['restorationStatus'] == 'unverified_pending_or_unknown_host_client_left_intact'
                else:
                    assert restoration['primaryFailure'] == repr(first)
                    if case == 'active-after-ui-timeout':
                        assert restoration['restorationStatus'] == 'unverified_active_or_unknown_native_left_intact' and not font_writes and events[-1] == timeout
                    elif timeout != 'wallet': assert restoration['restorationStatus'] == 'verified' and events[-1] == 'wallet'
            if case in ('pending-host', 'unknown-host'): assert not events and not font_writes
            if case in ('active-target', 'truncated-target', 'local-drift', 'installed-drift'): assert not events and not font_writes
            if case == 'missing-main-db': assert 'Opened main database missing' in str(error)
            if case == 'wallet-drift': assert 'Full original raw wallet differs' in str(error)
            if case in ('raw-bytes-before', 'raw-bytes-final'):
                assert len(raw_drift) == 1 and 'Full original raw wallet bytes differ' in str(error)
                assert not restoration['walletExactlyRestored'] and restoration['restorationStatus'] == 'failed_or_unverified'
                if case == 'raw-bytes-before': assert events == ['wallet', 'wallet'] and 'baseline.json' not in files
                else:
                    assert events == ['wallet', 'launch', 'dump', 'tap', 'dump', 'dump', 'wallet'] and 'baseline.json' in files
                    assert any('Full original raw wallet bytes differ' in row['failure'] for row in restoration['cleanupErrors'])
            if case == 'stale-window': assert 'Stale native window' in str(error) and 'tap' not in events
            CHECKS.append({'name': case + (':' + str(timeout) + ':' + str(host_state) + ':' + secondary.__name__ if timeout else ''), 'failure': repr(error), 'intendedMutationObserved': changed})
        return {'case': case, 'newline': newline, 'timeout': timeout, 'hostState': host_state, 'secondary': secondary.__name__ if timeout else None,
            'error': repr(error) if error else None, 'nativeInvocations': events, 'fontWrites': font_writes,
            'realExclusiveCreations': len(files), 'sdkCalls': len(calls), 'files': files if case == 'positive' and not timeout else None,
            'namespacePlan': plan if case == 'positive' and not timeout else None, 'restoration': restoration,
            'rawWalletDrift': raw_drift, 'realNativeExecution': False}


def main():
    with ExitStack() as blockers:
        for name in ('Popen', 'run', 'call', 'check_call', 'check_output', 'getoutput', 'getstatusoutput'): blockers.enter_context(patch.object(subprocess, name, side_effect=deny))
        for name in ('system', 'popen', 'startfile', 'kill', 'killpg', 'fork', 'forkpty', 'posix_spawn', 'posix_spawnp', 'execv', 'execve', 'spawnv', 'spawnve'):
            if hasattr(os, name): blockers.enter_context(patch.object(os, name, side_effect=deny))
        spec = importlib.util.spec_from_file_location('f19_controls_target02', SOURCE);m = importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
        c = m.c;real_root = c.ROOT;c.PIN_SHA, c.BUILD_SHA, c.SOURCE_SHA = m.PIN_SHA, m.BUILD_SHA, m.SOURCE_SHA
        assert len(c.validate_profile()['files']) == 305
        originals = {'root': real_root, 'reference': c.b.REFERENCE.read_bytes(), 'idle': c.b.IDLE_ORIGINAL.read_bytes(),
            'os': json.loads((c.BASE_EV / 'f17-combined04-1115da31-b4a7-4c40-ba3a-9dc93a5578b6/environment-before.json').read_bytes()),
            'tree': (c.BASE_EV / 'f03-gui07/start.xml').read_bytes(), 'window': (c.BASE_EV / 'f03-gui07/start-window.txt').read_bytes(),
            'png': (c.BASE_EV / 'f03-gui07/start.png').read_bytes(), 'log': (c.BASE_EV / 'f18-ggw-before02.log').read_bytes()}
        for name in ('SOURCE', 'BUILD', 'PINS', 'OLD_SOURCE', 'PACKAGE_RECEIPT', 'ADMISSION'): originals[name] = getattr(c, name).read_bytes()
        originals['inputs'] = {row['path']: (real_root / row['path']).read_bytes() if row['path'] not in (c.APP_APK, c.TEST_APK) else row['path'].encode()
                               for row in json.loads(originals['PINS'])['files']}
        build = json.loads(originals['BUILD']);originals['inputs'][build['log']['path']] = (real_root / build['log']['path']).read_bytes()
        c.clean_native(originals['log'], [c.WALLET]);assert not FORBIDDEN
        closure = {str(path): path.read_bytes() for path in [SOURCE, Path(__file__), m.LIBRARY, *[ART / name for name in c.FROZEN],
                   *[Path(module.__file__) for module in c.MODULES if getattr(module, '__file__', None)]]}
        archive = HOME / ('producer-preimage-' + str(uuid.uuid4()));archive.mkdir()
        manifest = []
        for index, (name, raw) in enumerate(closure.items()):
            dest = archive / (str(index).zfill(2) + '-' + Path(name).name);dest.write_bytes(raw)
            assert dest.read_bytes() == raw;manifest.append({'source': name, 'path': dest.name, 'bytes': len(raw), 'sha256': c.digest(raw)})
        write(archive / 'manifest.json', manifest)
        assert m.more_target(originals['tree'])['bounds'] == [405, 1063, 540, 1168]
        assert m.window(originals['window'], 10236)['uid'] == 10236
        for newline in ('LF', 'CRLF'):
            raw = originals['window'].replace(b'\r\n', b'\n');raw = raw if newline == 'LF' else raw.replace(b'\n', b'\r\n')
            assert m.window(raw, 10236)['uid'] == 10236
            for name, old, new in [('wrong-focus', b'mCurrentFocus=Window{3cdad45 u0 com.saldovault.app/', b'mCurrentFocus=Window{3cdad45 u0 evil.app/'),
                                   ('wrong-package', b'package=com.saldovault.app ', b'package=evil.app '),
                                   ('wrong-uid', b'mOwnerUid=10236 ', b'mOwnerUid=10237 '), ('ime', b'mImeShowing=false', b'mImeShowing=true')]:
                mutated = raw.replace(old, new);assert mutated != raw
                refuses(name + ':' + newline, lambda value=mutated: m.window(value, 10236))
            tree = ET.fromstring(originals['tree']);parents = {child: parent for parent in tree.iter() for child in parent}
            leaf = next(n for n in tree.iter('node') if n.get('text') == 'More');target = parents[parents[leaf]]
            assert target.get('clickable') == 'true'
            for name, change in [('wrong-tree-package', lambda n: n.set('package', 'evil.app')), ('disabled', lambda n: n.set('enabled', 'false')),
                                 ('hidden', lambda n: n.set('visible-to-user', 'false')), ('offscreen', lambda n: n.set('bounds', '[405,1150][540,1230]')),
                                 ('undersized', lambda n: n.set('bounds', '[405,1100][450,1150]'))]:
                copied = deepcopy(tree);p = {child: parent for parent in copied.iter() for child in parent};l = next(n for n in copied.iter('node') if n.get('text') == 'More');n = p[p[l]]
                before = ET.tostring(copied);change(n);mutated = ET.tostring(copied);assert before != mutated
                refuses(name + ':' + newline, lambda value=mutated: m.more_target(value))
            copied = deepcopy(tree);copied.append(deepcopy(target));mutated = ET.tostring(copied);assert mutated != originals['tree']
            refuses('ambiguous-more:' + newline, lambda: m.more_target(mutated))
        successful = [scenario(m, originals, newline=newline) for newline in ('LF', 'CRLF')]
        negatives = [scenario(m, originals, case) for case in ('stale-window', 'missing-main-db', 'wallet-drift', 'local-drift', 'installed-drift', 'pending-host', 'unknown-host', 'active-target', 'truncated-target', 'raw-bytes-before', 'raw-bytes-final')]
        timeouts = [scenario(m, originals, timeout=kind, host_state=state, secondary=secondary)
                    for kind in ('wallet', 'launch', 'tap', 'dump') for state in (None, 'unknown', 0, 3) for secondary in (OSError, KeyboardInterrupt)]
        timeouts += [scenario(m, originals, case='active-after-ui-timeout', timeout=kind, host_state=state)
                     for kind in ('launch', 'tap', 'dump') for state in (0, 3)]
        for name, raw in closure.items(): assert Path(name).read_bytes() == raw, 'Producer changed during controls'
        assert not FORBIDDEN
        result = {'status': 'pass', 'controllerSha256': c.digest(SOURCE.read_bytes()), 'realDeviceOrProcessCalls': 0,
            'localRealBindings': 305, 'sourceBindings': 303, 'nativeAcceptance': False,
            'actualFunctionsUnstubbed': ['main', 'configure', 'actual_more', 'capture', 'mutation', 'c.run', 'c.wallet', 'c.admit', 'c.inactive', 'c.raw_store', 'c.store', 'c.restore', 'c.budget_files', 'c.validate_profile', 'c.bindings', 'q.identity', 'q.snapshot', 'q.offline', 'q.mutate'],
            'mockedBoundariesOnly': ['q.adb SDK bytes', 'subprocess.Popen owned process', 'time.sleep'], 'checks': CHECKS,
            'successfulOrchestrations': successful, 'negativeOrchestrations': negatives, 'timeoutOrchestrations': timeouts,
            'producerClosure': manifest, 'sourceAndAllInputsUnchanged': True}
        with (HOME / 'self-controls02.json').open('xb') as stream: stream.write((json.dumps(result, ensure_ascii=False, indent=2) + '\n').encode('utf-8'))
        print(json.dumps({'status': 'pass', 'negativeChecks': len(CHECKS), 'successfulOrchestrations': len(successful), 'timeoutOrchestrations': len(timeouts), 'realExclusiveWritesEach': [row['realExclusiveCreations'] for row in successful], 'nativeCalls': 0}))


if __name__ == '__main__': main()
