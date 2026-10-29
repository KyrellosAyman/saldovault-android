"""Controller01 RED reproduction and controller02 host-custody regression controls."""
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
    checks = []
    before = {'wm': {'size': 'Physical size: 540x1200', 'density': 'Physical density: 210', 'user-rotation': 'free', 'fixed-to-user-rotation': 'default'},
        'system': {'font_scale': {'exists': True, 'value': '1.0'}},
        'secure': {key: {'exists': True, 'value': '' if key == 'enabled_accessibility_services' else '0'} for key in
            ('enabled_accessibility_services', 'accessibility_enabled', 'touch_exploration_enabled')}}
    c.OS_BEFORE = deepcopy(before);c.CURRENT_FONT = '2.0'
    timed_lists = [c.TIMED_OUT] + [module.TIMED_OUT for module in c.MODULES if hasattr(module, 'TIMED_OUT')]
    assert all(not clients for clients in timed_lists)
    def clear():
        for clients in timed_lists: clients.clear()
    def place(tag):
        c.EV = root / tag;c.EV.mkdir()
        for module in c.MODULES:
            for name in ('EV', 'ev'):
                if hasattr(module, name): setattr(module, name, c.EV)
        assert all(module.store.__globals__['EV'] == c.EV for module in c.MODULES if hasattr(module, 'store'))
    def label(tag):
        result = 'f17b-custody-' + tag;c.JOBS[result] = c.ORDINARY;c.FONTS[result] = '2.0'
        c.RESERVED |= {result + suffix for suffix in ('.log', '.json', '-duration.json')}
        return result
    def refusal(name, action):
        try: action()
        except AssertionError as error:
            assert 'Timed-out host client' in str(error), (name, str(error));checks.append(name);return
        raise AssertionError('Host custody refusal missing: ' + name)
    pending = Mock(pid=33333, poll=Mock(return_value=None))
    primary = subprocess.TimeoutExpired('native', 600)
    pending.wait.side_effect = [primary, subprocess.TimeoutExpired('native', 60)]
    place('custody-run-pending');selected = label('pending')
    with patch.object(c, 'admit', return_value=before), patch.object(c, 'inactive', return_value={'inactive': True}), \
         patch.object(c, 'timeout_diagnostics'), patch.object(subprocess, 'Popen', return_value=pending), patch.object(c, 'export') as export:
        try: c.run(selected)
        except subprocess.TimeoutExpired as error: assert error is primary
        else: raise AssertionError('Expected actual600+60 timeout')
        export.assert_not_called()
    assert [call.kwargs['timeout'] for call in pending.wait.call_args_list] == [600, 60]
    assert c.TIMED_OUT == [pending] and pending.poll() is None and (c.EV / (selected + '.log')).is_file()
    with patch.object(c, 'inactive', return_value={'inactive': True}), patch.object(c, 'admit', return_value=before), \
         patch.object(c, 'wallet', return_value=json.loads(reference)) as wallet, patch.object(c, 'budget_files', return_value=['databases/saldovault.db']), \
         patch.object(c.q, 'snapshot', return_value=before), patch.object(c.q, 'mutate') as mutate:
        restored = c.restore(json.loads(reference), ['databases/saldovault.db'], primary)
        observed = {'hostPending': pending.poll() is None, 'fontMutations': mutate.call_count, 'walletCalls': wallet.call_count, 'restoration': restored}
        if expect_bug:
            assert observed['hostPending'] and mutate.call_count == wallet.call_count == 1
            assert restored['restorationStatus'] == 'verified' and not restored['cleanupErrors']
            pending.kill.assert_not_called();pending.terminate.assert_not_called();clear()
            return {'status': 'RED_defect_reproduced', 'observed': observed}
        mutate.assert_not_called();wallet.assert_not_called()
        assert restored['restorationStatus'] == 'unverified_pending_or_unknown_host_client_left_intact'
        assert restored['primaryFailure'] == repr(primary) and restored['cleanupErrors']
        assert not restored['fontRestorationAttempted'];checks.append('600+60pending-inactive-target-fences-restoration')
    assert restored['timedOutHostAdbPids'] == [33333]
    refusal('pending-common-admission', lambda: c.admit('custody-common'))
    with patch.object(c, 'admit', return_value=before), patch.object(subprocess, 'Popen') as spawn, patch.object(c.q, 'mutate') as mutate:
        refusal('pending-before-dispatch', lambda: c.run(label('pre')))
        refusal('pending-before-font', lambda: c.change_font('custody-font', '1.0'))
        spawn.assert_not_called();mutate.assert_not_called()
    clear()
    poll_error = Mock(pid=33334, poll=Mock(side_effect=OSError('completion unavailable')))
    assert poll_error is not pending and poll_error.poll.side_effect is not None
    c.TIMED_OUT.append(poll_error)
    with patch.object(c, 'admit', return_value=before), patch.object(subprocess, 'Popen') as spawn, patch.object(c.q, 'mutate') as mutate:
        refusal('poll-error-before-dispatch', lambda: c.run(label('poll')))
        refusal('poll-error-before-font', lambda: c.change_font('custody-font', '1.0'))
        spawn.assert_not_called();mutate.assert_not_called()
    place('custody-poll-error-restore')
    with patch.object(c, 'inactive', return_value={'inactive': True}), patch.object(c.q, 'mutate') as mutate, patch.object(c, 'wallet') as wallet:
        restored = c.restore(json.loads(reference), ['databases/saldovault.db'], primary)
        assert restored['restorationStatus'] == 'unverified_pending_or_unknown_host_client_left_intact'
        assert restored['primaryFailure'] == repr(primary) and not restored['hostClientsCompleted']
        mutate.assert_not_called();wallet.assert_not_called();checks.append('poll-error-fences-restoration')
    clear()
    place('custody-pending-after-admission');selected = label('race');c.JOBS[selected] = c.BUDGET
    with patch.object(c, 'admit', side_effect=lambda name: c.TIMED_OUT.append(pending)), patch.object(subprocess, 'Popen') as spawn:
        refusal('pending-after-admission-before-Popen', lambda: c.run(selected));spawn.assert_not_called()
    clear()
    inherited = next(module for module in c.MODULES if hasattr(module, 'TIMED_OUT'))
    inherited.TIMED_OUT.append(pending)
    assert not c.TIMED_OUT and inherited.TIMED_OUT == [pending]
    refusal('inherited-helper-pending-client', c.require_clients_completed);clear()
    for code in (0, 3):
        complete = Mock(pid=33400 + code, poll=Mock(return_value=code));c.TIMED_OUT.append(complete)
        assert complete.poll() != pending.poll()
        place('custody-completed-active-' + str(code));c.CURRENT_FONT = '2.0'
        with patch.object(c, 'inactive', side_effect=AssertionError('native active despite completed host')), patch.object(c.q, 'mutate') as mutate, patch.object(c, 'wallet') as wallet:
            restored = c.restore(json.loads(reference), ['databases/saldovault.db'], primary)
            assert restored['restorationStatus'] == 'unverified_active_or_unknown_native_left_intact'
            assert restored['hostClientsCompleted'] is True
            mutate.assert_not_called();wallet.assert_not_called();checks.append('completed' + str(code) + '-still-requires-fresh-inactive')
        place('custody-completed-inactive-' + str(code));c.CURRENT_FONT = '2.0'
        with patch.object(c, 'inactive', return_value={'inactive': True}) as idle, patch.object(c, 'admit', return_value=before), \
             patch.object(c, 'wallet', return_value=json.loads(reference)) as wallet, patch.object(c, 'budget_files', return_value=['databases/saldovault.db']), \
             patch.object(c.q, 'snapshot', return_value=before), patch.object(c.q, 'mutate') as mutate:
            restored = c.restore(json.loads(reference), ['databases/saldovault.db'], primary)
            assert restored['restorationStatus'] == 'verified' and restored['primaryFailure'] == repr(primary)
            assert restored['hostClientsCompleted'] is True and restored['timedOutHostClients'][0]['returncode'] == code
            idle.assert_called();mutate.assert_called_once();wallet.assert_called_once()
            complete.kill.assert_not_called();complete.terminate.assert_not_called();checks.append('completed' + str(code) + '-inactive-restores-keeps-primary')
        clear()
    # Complete actual main -> actual run timeout -> actual restore; no later matrix cell may dispatch.
    for code in (None, 0, 3):
        clear();process = Mock(pid=33500 + (code or 0), poll=Mock(return_value=code))
        timeout = subprocess.TimeoutExpired('selected budget native', 600)
        process.wait.side_effect = [timeout, subprocess.TimeoutExpired('native', 60)] if code is None else [timeout, code]
        args = types.SimpleNamespace(pins_sha256='1' * 64, build_receipt_sha256='2' * 64, run_uuid=str(uuid.uuid4()))
        with patch.object(c, 'identity'), patch.object(c, 'inactive', return_value={'inactive': True}), patch.object(c, 'bindings'), \
             patch.object(c, 'validate_profile', return_value={'files': [None] * 305}), patch.object(c, 'remote_preflight'), \
             patch.object(c, 'admit', return_value=before), patch.object(c.q, 'snapshot', return_value=before), \
             patch.object(c, 'wallet', return_value=json.loads(reference)) as wallet, patch.object(c, 'budget_files', return_value=['databases/saldovault.db']), \
             patch.object(c, 'timeout_diagnostics'), patch.object(c.q, 'mutate') as mutate, \
             patch.object(subprocess, 'Popen', return_value=process) as spawn, redirect_stdout(io.StringIO()):
            try: c.main(args)
            except subprocess.TimeoutExpired as error: assert error is timeout
            else: raise AssertionError('Timeout primary erased by main')
            spawn.assert_called_once()
            if code is None:
                mutate.assert_not_called();assert wallet.call_count == 1
            else:
                mutate.assert_called_once();assert wallet.call_count == 2
        record = json.loads((c.EV / 'environment-restored.json').read_bytes())
        assert record['primaryFailure'] == repr(timeout) and not (c.EV / 'packet.json').exists()
        assert record['restorationStatus'] == ('unverified_pending_or_unknown_host_client_left_intact' if code is None else 'verified')
        process.kill.assert_not_called();process.terminate.assert_not_called();checks.append('full-main-timeout-primary-preserved-' + str(code))
    clear();pending.kill.assert_not_called();pending.terminate.assert_not_called();poll_error.kill.assert_not_called();poll_error.terminate.assert_not_called()
    return {'status': 'pass', 'controls': checks, 'actualRun600Plus60AndRestore': True, 'fullMainPendingCompleted0Completed3': True,
            'noKillOrTerminate': True, 'pendingOrUnknownHostFencesEvenInactiveTarget': True}


if __name__ == '__main__':
    assert sys.argv[1:] == ['--red']
    art = Path('D:/_Personal_Apps/SaldoVault/artifacts')
    source = art / 'compact-f17-combined-native01.py'
    assert hashlib.sha256(source.read_bytes()).hexdigest() == 'b10012f9d62508f6b852eb96768654e85e13b69db857dfd6c756df4bab9e643a'
    def deny(*args, **kwargs): raise RuntimeError('RED control forbids external actions')
    with ExitStack() as stack:
        for name in ('Popen', 'run', 'call', 'check_call', 'check_output', 'getoutput', 'getstatusoutput'): stack.enter_context(patch.object(subprocess, name, side_effect=deny))
        spec = importlib.util.spec_from_file_location('f17_custody_red01', source);c = importlib.util.module_from_spec(spec);spec.loader.exec_module(c)
        reference = c.b.REFERENCE.read_bytes()
        with TemporaryDirectory(prefix='saldo-f17-custody-red-') as temp:
            root = Path(temp);c.ROOT = root;c.BASE_EV = root / 'base';c.BASE_EV.mkdir();c.configure(str(uuid.uuid4()))
            for module in c.MODULES:
                for name in ('adb', 'identity', 'mutate', 'run', 'wallet', 'export', 'bindings', 'snapshot', 'offline', 'main'):
                    if hasattr(module, name): stack.enter_context(patch.object(module, name, side_effect=deny))
            result = controls(c, root, reference, expect_bug=True)
    dest = art / 'f17-combined-controller05/red-controller01.json'
    with dest.open('xb') as stream: stream.write((json.dumps(result, indent=2) + '\n').encode())
    print(json.dumps(result))
