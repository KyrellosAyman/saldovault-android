"""Known opened main database witness through actual probes, admission and main cleanup."""
import sys
if sys.flags.optimize: raise SystemExit('QA assertions require normal Python')
sys.dont_write_bytecode = True
from pathlib import Path
from contextlib import ExitStack, redirect_stdout
from tempfile import TemporaryDirectory
from unittest.mock import patch
from copy import deepcopy
import hashlib
import importlib.util
import io
import json
import subprocess
import types
import uuid

MAIN = 'databases/saldovault.db'
FIND = ('exec-out', 'run-as', 'com.saldovault.app', 'find', 'databases', '-maxdepth', '1', '-type', 'f')
POSITIVE = (MAIN + '\n').encode()
MISSING = {'empty': b'', 'missing-main': b'databases/foreign.db\ndatabases/saldovault.db-wal\n',
    'foreign-only': b'databases/foreign.db\n', 'sidecar-only': b'databases/saldovault.db-wal\ndatabases/saldovault.db-shm\n'}


def controls(c, root, reference, expect_bug=False):
    checks = [];red = []
    assert not c.timed_out_clients()
    before = {'wm': {'size': 'Physical size: 540x1200', 'density': 'Physical density: 210', 'user-rotation': 'free', 'fixed-to-user-rotation': 'default'},
        'system': {'font_scale': {'exists': True, 'value': '1.0'}},
        'secure': {key: {'exists': True, 'value': '' if key == 'enabled_accessibility_services' else '0'} for key in
            ('enabled_accessibility_services', 'accessibility_enabled', 'touch_exploration_enabled')}}
    def place(tag):
        c.EV = root / tag;c.EV.mkdir()
        for module in c.MODULES:
            for name in ('EV', 'ev'):
                if hasattr(module, name): setattr(module, name, c.EV)
        assert all(module.store.__globals__['EV'] == c.EV for module in c.MODULES if hasattr(module, 'store'))
    direct = {**{name: (raw, 'missing') for name, raw in MISSING.items()},
        'duplicate-main': (POSITIVE + POSITIVE, 'path'),
        'private-budget-db': (POSITIVE + b'databases/budget-00000000-1111-4222-8333-444444444444.db\n', 'budget'),
        'private-budget-wal': (POSITIVE + b'databases/budget-00000000-1111-4222-8333-444444444444.db-wal\n', 'budget'),
        'private-budget-shm': (POSITIVE + b'databases/budget-00000000-1111-4222-8333-444444444444.db-shm\n', 'budget'),
        'traversal': (b'databases/../saldovault.db\n', 'path'), 'absolute-path': (b'/data/data/com.saldovault.app/databases/saldovault.db\n', 'path'),
        'malformed-utf8': (b'\xff', 'utf8')}
    if expect_bug: direct = {name: (raw, 'missing') for name, raw in MISSING.items()}
    positives = {'known-main-lf': POSITIVE, 'known-main-crlf': POSITIVE.replace(b'\n', b'\r\n'),
        'known-main-with-sidecars': POSITIVE + b'databases/saldovault.db-shm\ndatabases/saldovault.db-wal\n'}
    for name, raw in positives.items():
        place('db-positive-' + name);label = 'db-positive';c.RESERVED |= {label + '.txt', label + '.json'}
        with patch.object(c, 'admit'), patch.object(c.q, 'adb', side_effect=lambda *args: raw if args == FIND else (_ for _ in ()).throw(AssertionError(args))):
            actual = c.budget_files(label)
        assert actual == sorted(raw.decode('utf-8').splitlines()) and MAIN in actual
        assert (c.EV / (label + '.txt')).read_bytes() == raw
        record = json.loads((c.EV / (label + '.json')).read_bytes());assert record['files'] == actual and record['noBudgetDbOrSidecars']
        checks.append('direct-' + name)
    for name, (raw, reason) in direct.items():
        assert raw != POSITIVE, 'Unchanged negative fixture'
        place('db-negative-' + name);label = 'db-negative';c.RESERVED |= {label + '.txt', label + '.json'}
        caught = None;actual = None
        with patch.object(c, 'admit'), patch.object(c.q, 'adb', side_effect=lambda *args: raw if args == FIND else (_ for _ in ()).throw(AssertionError(args))):
            try: actual = c.budget_files(label)
            except (AssertionError, UnicodeError) as error: caught = error
        assert (c.EV / (label + '.txt')).read_bytes() == raw
        if expect_bug:
            assert caught is None and MAIN not in actual
            assert json.loads((c.EV / (label + '.json')).read_bytes())['noBudgetDbOrSidecars']
            red.append({'probe': name, 'acceptedFiles': actual, 'claimedNoBudgetDbOrSidecars': True})
        else:
            assert caught is not None, 'Missing database refusal: ' + name
            if reason == 'missing': assert str(caught) == 'Opened main database missing from database file-set'
            elif reason == 'budget': assert str(caught) == 'Isolated budget database or sidecar remains'
            elif reason == 'utf8': assert isinstance(caught, UnicodeDecodeError)
            else: assert isinstance(caught, AssertionError) and not str(caught)
            assert not (c.EV / (label + '.json')).exists();checks.append('direct-refuses-' + name)
    scenarios = [('known-main-all-three', [POSITIVE] * 3, True),
        ('known-main-crlf-all-three', [positives['known-main-crlf']] * 3, True),
        ('known-main-sidecars-all-three', [positives['known-main-with-sidecars']] * 3, True)]
    scenarios += [(name, [raw] * 3, False) for name, raw in MISSING.items()]
    scenarios += [('changed-after-file-set', [POSITIVE, POSITIVE + b'databases/foreign.db\n', POSITIVE], False)]
    if expect_bug: scenarios = [('empty', [b''] * 3, True)]
    for name, raws, passed in scenarios:
        if not passed: assert raws != [POSITIVE] * 3, 'Unchanged main negative fixture'
        observed_os = deepcopy(before);selected = [];wallets = [];find_reads = []
        args = types.SimpleNamespace(pins_sha256='1' * 64, build_receipt_sha256='2' * 64, run_uuid=str(uuid.uuid4()))
        def adb(*command):
            assert command == FIND, command
            assert len(find_reads) < 3
            raw = raws[len(find_reads)];find_reads.append(raw);return raw
        def mutate(*command):
            assert command[:4] == ('settings', 'put', 'system', 'font_scale') and command[4] in ('1.0', '2.0')
            observed_os['system']['font_scale'] = {'exists': True, 'value': command[4]}
        def run(label): selected.append(c.JOBS[label]);return {'all_passed': True}
        def wallet(label): wallets.append(label);return json.loads(reference)
        def exports(label):
            method = c.JOBS[label]
            return {'label': label, 'producerCopiedCases': 36 if method == c.ORDINARY else 4 if method == c.AGGREGATE else 8}
        caught = None
        with patch.object(c, 'identity'), patch.object(c, 'inactive', return_value={'inactive': True}), patch.object(c, 'bindings'), \
             patch.object(c, 'validate_profile', return_value={'files': [None] * 305}), patch.object(c, 'remote_preflight'), \
             patch.object(c.q, 'snapshot', side_effect=lambda: deepcopy(observed_os)), patch.object(c.q, 'adb', side_effect=adb), \
             patch.object(c.q, 'mutate', side_effect=mutate), patch.object(c, 'run', side_effect=run), \
             patch.object(c, 'wallet', side_effect=wallet), patch.object(c, 'verify_exports', side_effect=exports), \
             patch.object(c, 'admit', wraps=c.admit) as admission, patch.object(c, 'budget_files', wraps=c.budget_files) as probes, redirect_stdout(io.StringIO()):
            try: c.main(args)
            except AssertionError as error: caught = error
        record = json.loads((c.EV / 'environment-restored.json').read_bytes())
        probe_names = [call.args[0] for call in probes.call_args_list]
        if passed:
            assert caught is None and len(selected) == 7 and len(wallets) == 9
            assert probe_names == ['budget-db-before', 'budget-db-after', 'budget-db-final'] and find_reads == raws
            assert all(sum(call.args == (probe,) for call in admission.call_args_list) == 1 for probe in probe_names)
            packet = json.loads((c.EV / 'packet.json').read_bytes());assert packet['walletAndOsVerified']
            assert record['databaseFileSetExactlyRestored'] and record['restorationStatus'] == 'verified'
            values = [json.loads((c.EV / (probe + '.json')).read_bytes())['files'] for probe in probe_names]
            assert values[0] == values[1] == values[2] == sorted(raws[0].decode('utf-8').splitlines())
            if expect_bug:
                assert values == [[], [], []]
                red.append({'fullMain': name, 'consumedAllThreeActualProbes': True, 'actualAdmissionCalls': admission.call_count,
                    'files': values, 'databaseFileSetExactlyRestored': True, 'restorationStatus': record['restorationStatus'], 'passingPacket': True})
            else: assert MAIN in values[0];checks.append('actual-main-admit-probes-restore-' + name)
        else:
            assert caught is not None and not (c.EV / 'packet.json').exists()
            if name == 'changed-after-file-set':
                assert probe_names == ['budget-db-before', 'budget-db-after', 'budget-db-final'] and find_reads == raws
                assert len(selected) == 1
            else:
                assert str(caught) == 'Opened main database missing from database file-set'
                assert probe_names == ['budget-db-before', 'budget-db-final'] and len(find_reads) == 2
                assert not selected and not record['databaseFileSetExactlyRestored'] and record['restorationStatus'] == 'failed_or_unverified'
            checks.append('actual-main-refuses-' + name)
        for probe, raw in zip(probe_names, find_reads): assert (c.EV / (probe + '.txt')).read_bytes() == raw
    return {'status': 'RED_missing_database_witness_reproduced' if expect_bug else 'pass', 'controls': checks, 'red': red,
        'actualBudgetFilesMainAdmissionAndRestore': True, 'allThreePositiveProbesConsumedAndExactlyEqual': True,
        'lfAndCrlfMainWitnessPositives': True, 'rawRetainedBeforeDecodeAndRefusal': True}


if __name__ == '__main__':
    assert sys.argv[1:] == ['--red']
    art = Path('D:/_Personal_Apps/SaldoVault/artifacts');source = art / 'compact-f17-combined-native03.py'
    assert hashlib.sha256(source.read_bytes()).hexdigest() == '417ace90ad7751c9ce38ce33c05e510a711dc6c0bbbf52cc79f6d59d6aac7be1'
    def deny(*args, **kwargs): raise RuntimeError('RED database controls forbid external actions')
    with ExitStack() as blockers:
        for name in ('Popen', 'run', 'call', 'check_call', 'check_output', 'getoutput', 'getstatusoutput'): blockers.enter_context(patch.object(subprocess, name, side_effect=deny))
        spec = importlib.util.spec_from_file_location('f17_database_red03', source);c = importlib.util.module_from_spec(spec);spec.loader.exec_module(c)
        reference = c.b.REFERENCE.read_bytes();source_raw = c.SOURCE.read_bytes()
        with TemporaryDirectory(prefix='saldo-f17-database-red-') as temp:
            root = Path(temp);c.ROOT = root;c.BASE_EV = root / 'base';c.BASE_EV.mkdir();c.configure(str(uuid.uuid4()))
            c.SOURCE = root / 'source.json';c.SOURCE.write_bytes(source_raw)
            c.b.REFERENCE = root / 'wallet-reference.json';c.b.REFERENCE.write_bytes(reference)
            for module in c.MODULES:
                for name in ('adb', 'identity', 'mutate', 'run', 'wallet', 'export', 'bindings', 'snapshot', 'offline', 'main'):
                    if hasattr(module, name): blockers.enter_context(patch.object(module, name, side_effect=deny))
            result = controls(c, root, reference, expect_bug=True)
    dest = art / 'f17-combined-controller05/red-database-controller03.json'
    with dest.open('xb') as stream: stream.write((json.dumps(result, indent=2) + '\n').encode())
    print(json.dumps(result))
