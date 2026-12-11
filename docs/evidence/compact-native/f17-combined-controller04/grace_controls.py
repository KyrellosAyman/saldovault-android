"""Preserve the first timeout across an unexpected natural-grace wait failure."""
import sys
if sys.flags.optimize: raise SystemExit('QA assertions require normal Python')
sys.dont_write_bytecode = True
from pathlib import Path
from contextlib import ExitStack, redirect_stdout
from tempfile import TemporaryDirectory
from unittest.mock import Mock, patch
from copy import deepcopy
import hashlib
import importlib.util
import io
import json
import subprocess
import types
import uuid


def controls(c, root, reference, expect_bug=False):
    checks = [];red = []
    before = {'wm': {'size': 'Physical size: 540x1200', 'density': 'Physical density: 210', 'user-rotation': 'free', 'fixed-to-user-rotation': 'default'},
        'system': {'font_scale': {'exists': True, 'value': '1.0'}},
        'secure': {key: {'exists': True, 'value': '' if key == 'enabled_accessibility_services' else '0'} for key in
            ('enabled_accessibility_services', 'accessibility_enabled', 'touch_exploration_enabled')}}
    tracked = [c.TIMED_OUT] + [module.TIMED_OUT for module in c.MODULES if hasattr(module, 'TIMED_OUT')]
    assert all(not clients for clients in tracked)
    def clear():
        for clients in tracked: clients.clear()
    def place(tag):
        c.EV = root / tag;c.EV.mkdir()
        for module in c.MODULES:
            for name in ('EV', 'ev'):
                if hasattr(module, name): setattr(module, name, c.EV)
        assert all(module.store.__globals__['EV'] == c.EV for module in c.MODULES if hasattr(module, 'store'))
    cases = [(OSError, None)] if expect_bug else [(kind, state) for kind in (OSError, KeyboardInterrupt) for state in (None, 'unknown', 0, 3)]
    for kind, state in cases:
        for stage in ('run', 'main'):
            clear();first = subprocess.TimeoutExpired('original selected native', 600)
            secondary = kind('unexpected natural grace wait failure')
            expected_grace_timeout = subprocess.TimeoutExpired('native', 60)
            assert type(secondary) is not type(expected_grace_timeout) and repr(secondary) != repr(expected_grace_timeout)
            process = Mock(pid=44303, poll=Mock(side_effect=OSError('poll completion unavailable')) if state == 'unknown' else Mock(return_value=state))
            process.wait.side_effect = [first, secondary]
            c.OS_BEFORE = deepcopy(before);c.CURRENT_FONT = '1.0'
            raw = b'original raw partial native stdout retained before grace failure\r\n'
            def spawn(command, stdout, stderr): stdout.write(raw);return process
            captured = None
            if stage == 'run':
                place('grace-' + kind.__name__ + '-' + str(state) + '-run')
                label = 'f17c03-grace-run';c.JOBS[label] = c.ORDINARY;c.FONTS[label] = '1.0'
                c.RESERVED |= {label + suffix for suffix in ('.log', '.json', '-duration.json')}
                with patch.object(c, 'admit', return_value=before), patch.object(c, 'inactive', return_value={'inactive': True}), \
                     patch.object(c, 'timeout_diagnostics'), patch.object(subprocess, 'Popen', side_effect=spawn) as popen, patch.object(c, 'export') as export:
                    try: c.run(label)
                    except BaseException as error: captured = error
                    assert popen.call_count == 1
                    if expect_bug: assert export.call_count == 1
                    else: export.assert_not_called()
                assert (c.EV / (label + '.log')).read_bytes() == raw
            else:
                args = types.SimpleNamespace(pins_sha256='1' * 64, build_receipt_sha256='2' * 64, run_uuid=str(uuid.uuid4()))
                with patch.object(c, 'identity'), patch.object(c, 'inactive', return_value={'inactive': True}), patch.object(c, 'bindings'), \
                     patch.object(c, 'validate_profile', return_value={'files': [None] * 305}), patch.object(c, 'remote_preflight'), \
                     patch.object(c, 'admit', return_value=before), patch.object(c.q, 'snapshot', return_value=before), \
                     patch.object(c, 'wallet', return_value=json.loads(reference)) as wallet, patch.object(c, 'budget_files', return_value=['databases/saldovault.db']), \
                     patch.object(c, 'timeout_diagnostics'), patch.object(c.q, 'mutate') as mutate, \
                     patch.object(subprocess, 'Popen', side_effect=spawn) as popen, redirect_stdout(io.StringIO()):
                    try: c.main(args)
                    except BaseException as error: captured = error
                    popen.assert_called_once()
                    if state in (None, 'unknown'):
                        mutate.assert_not_called();assert wallet.call_count == 1
                    else:
                        mutate.assert_called_once();assert wallet.call_count == 2
                assert not (c.EV / 'packet.json').exists()
                record = json.loads((c.EV / 'environment-restored.json').read_bytes())
                assert record['restorationStatus'] == ('unverified_pending_or_unknown_host_client_left_intact' if state in (None, 'unknown') else 'verified')
                assert list(c.EV.glob('*.log')) and list(c.EV.glob('*.log'))[0].read_bytes() == raw
                assert record['primaryFailure'] == repr(secondary if expect_bug else first)
            assert [call.kwargs['timeout'] for call in process.wait.call_args_list] == [600, 60]
            if expect_bug:
                assert captured is secondary and captured is not first and captured.__context__ is first
                red.append({'stage': stage, 'caughtType': type(captured).__name__, 'originalTimeoutIsPrimary': False,
                    'originalTimeoutOnlyContext': captured.__context__ is first, 'hostPending': process.poll() is None,
                    'primaryFailure': repr(captured), 'rawStdoutRetained': True, 'noPacket': not (c.EV / 'packet.json').exists()})
            else:
                assert captured is first, (kind.__name__, state, stage, type(captured).__name__)
                assert any(note == 'Natural rollback grace wait failed: ' + repr(secondary) for note in captured.__notes__)
                if state in (None, 'unknown'):
                    try: c.require_clients_completed()
                    except AssertionError: pass
                    else: raise AssertionError('Pending/unknown client custody admitted after grace error')
                else: assert c.require_clients_completed() == [{'pid': 44303, 'returncode': state}]
                checks.append(stage + '-' + kind.__name__ + '-poll-' + str(state))
            process.kill.assert_not_called();process.terminate.assert_not_called()
    clear()
    return {'status': 'RED_grace_masking_reproduced' if expect_bug else 'pass', 'controls': checks, 'red': red,
        'sameOriginalTimeoutObjectRequired': not expect_bug, 'unexpectedExceptionAndBaseExceptionCovered': not expect_bug,
        'actualRunAndFullMain': True, 'noKillTerminateOrPassingPacket': True, 'rawStdoutRetained': True}


if __name__ == '__main__':
    assert sys.argv[1:] == ['--red']
    art = Path('D:/_Personal_Apps/SaldoVault/artifacts');source = art / 'compact-f17-combined-native02.py'
    assert hashlib.sha256(source.read_bytes()).hexdigest() == 'bdcd6756478e0a70d809ad87fe65f383a54170bb7d2c1f192be7cff747a1be04'
    def deny(*args, **kwargs): raise RuntimeError('RED controls forbid external actions')
    with ExitStack() as blockers:
        for name in ('Popen', 'run', 'call', 'check_call', 'check_output', 'getoutput', 'getstatusoutput'): blockers.enter_context(patch.object(subprocess, name, side_effect=deny))
        spec = importlib.util.spec_from_file_location('f17_grace_red02', source);c = importlib.util.module_from_spec(spec);spec.loader.exec_module(c)
        reference = c.b.REFERENCE.read_bytes();source_raw = c.SOURCE.read_bytes()
        with TemporaryDirectory(prefix='saldo-f17-grace-red-') as temp:
            root = Path(temp);c.ROOT = root;c.BASE_EV = root / 'base';c.BASE_EV.mkdir();c.configure(str(uuid.uuid4()))
            c.SOURCE = root / 'source.json';c.SOURCE.write_bytes(source_raw)
            for module in c.MODULES:
                for name in ('adb', 'identity', 'mutate', 'run', 'wallet', 'export', 'bindings', 'snapshot', 'offline', 'main'):
                    if hasattr(module, name): blockers.enter_context(patch.object(module, name, side_effect=deny))
            result = controls(c, root, reference, expect_bug=True)
    dest = art / 'f17-combined-controller04/red-grace-controller02.json'
    with dest.open('xb') as stream: stream.write((json.dumps(result, indent=2) + '\n').encode())
    print(json.dumps(result))
