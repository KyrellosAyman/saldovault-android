"""Publish one immutable preparation receipt after fresh local-only readback."""
import sys
if sys.flags.optimize: raise SystemExit('QA assertions require normal Python')
sys.dont_write_bytecode = True
from pathlib import Path
from contextlib import ExitStack
from unittest.mock import patch
import importlib.util
import json
import subprocess

HOME = Path(__file__).parent
SOURCE = HOME.parent / 'compact-f19-baseline02.py'


def deny(*args, **kwargs): raise AssertionError('Publication permits no SDK/process call')


with ExitStack() as stack:
    for name in ('Popen', 'run', 'call', 'check_call', 'check_output', 'getoutput', 'getstatusoutput'): stack.enter_context(patch.object(subprocess, name, side_effect=deny))
    spec = importlib.util.spec_from_file_location('f19_publish_target', SOURCE);m = importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
    c = m.c;c.PIN_SHA, c.BUILD_SHA, c.SOURCE_SHA = m.PIN_SHA, m.BUILD_SHA, m.SOURCE_SHA
    assert len(c.validate_profile()['files']) == 305
    source_sha = c.digest(SOURCE.read_bytes())
    controls = json.loads((HOME / 'self-controls02.json').read_bytes());extra = json.loads((HOME / 'extra-controls01.json').read_bytes())
    assert controls['status'] == extra['status'] == 'pass'
    assert controls['controllerSha256'] == extra['controllerSha256'] == source_sha
    assert controls['realDeviceOrProcessCalls'] == extra['importAndHelpExternalCalls'] == 0
    assert len(controls['checks']) == 71 and len(controls['timeoutOrchestrations']) == 38
    assert len(extra['negativeChecks']) == 7
    raw_cases = {row['case']: row for row in controls['negativeOrchestrations'] if row['case'] in ('raw-bytes-before', 'raw-bytes-final')}
    assert set(raw_cases) == {'raw-bytes-before', 'raw-bytes-final'}
    for row in raw_cases.values():
        assert len(row['rawWalletDrift']) == 1 and row['rawWalletDrift'][0]['jsonEqual'] and row['rawWalletDrift'][0]['rawChanged']
        assert 'Full original raw wallet bytes differ' in row['error'] and not row['restoration']['walletExactlyRestored']
        assert row['restoration']['restorationStatus'] == 'failed_or_unverified'
    for row in controls['successfulOrchestrations']:
        assert row['realExclusiveCreations'] == 110 and row['fontWrites'] == ['1.0']
        assert len(row['namespacePlan']['successfulWriteOwners']) == 110
        assert row['nativeInvocations'] == ['wallet', 'launch', 'dump', 'tap', 'dump', 'dump', 'wallet']
        assert row['restoration']['restorationStatus'] == 'verified'
    assert (HOME / 'attempt01.stderr.log').read_bytes() == b'' and (HOME / 'extra-controls01.stderr.log').read_bytes() == b''
    assert (HOME / 'optimized-refusal.stdout.log').read_bytes() == b''
    assert (HOME / 'optimized-refusal.stderr.log').read_text(encoding='utf-8').strip() == 'QA assertions require normal Python'
    assert '--run-uuid' in (HOME / 'help.stdout.log').read_text(encoding='utf-8') and (HOME / 'help.stderr.log').read_bytes() == b''
    raw = SOURCE.read_bytes();archive = HOME / 'compact-f19-baseline02.py.txt'
    with archive.open('xb') as stream: stream.write(raw)
    assert archive.read_bytes() == raw
    files = [SOURCE, archive, Path(__file__), HOME / 'self_controls.py', HOME / 'extra_controls.py',
             HOME / 'self-controls02.json', HOME / 'extra-controls01.json', HOME / 'attempt01.stdout.log', HOME / 'attempt01.stderr.log',
             HOME / 'extra-controls01.stdout.log', HOME / 'extra-controls01.stderr.log',
             HOME / 'help.stdout.log', HOME / 'help.stderr.log', HOME / 'optimized-refusal.stdout.log', HOME / 'optimized-refusal.stderr.log',
             HOME / 'predecessor01/compact-f19-baseline01.py', HOME / 'predecessor01/self_controls.py', HOME / 'predecessor01/extra_controls.py',
             HOME / 'predecessor01/publish_receipt.py', HOME / 'predecessor01/receipt.json']
    manifest = [{'path': str(path), 'bytes': path.stat().st_size, 'sha256': c.digest(path.read_bytes())} for path in files]
    receipt = {'status': 'offline_preparation_passed_native_not_executed', 'controller': str(SOURCE), 'controllerSha256': source_sha,
        'library': str(m.LIBRARY), 'librarySha256': m.LIBRARY_SHA, 'sourcePinsSha256': m.SOURCE_SHA,
        'buildReceiptSha256': m.BUILD_SHA, 'pinsSha256': m.PIN_SHA, 'freshLocalBindingsMatched': 305, 'sourceBindings': 303,
        'successfulActualOrchestrationControls': 2, 'exclusiveRealFilesEach': 110, 'negativeChecks': 78, 'timeoutOrchestrations': 38,
        'sdkAndDeviceCalls': 0, 'hostExternalProcessCallsWithinControls': 0, 'nativeExecuted': False, 'installedDeviceClaim': False,
        'helpExitCode': 0, 'optimizedRefusalExitCode': 1,
        'sameValueOsWriteScope': 'Frozen restore attempts settings put system font_scale1.0 once, even without appearance variation. Both successful offline orchestrations observed that exact write.',
        'clientCustody': 'Wallet instrumentation, MainActivity launch, OS-routed tap and every uiautomator dump use tracked bounded Popen; no kill/terminate/replay. Pending/unknown clients fence later native/OS calls; completed UI clients with active target also refuse. First TimeoutExpired identity survives OSError/KeyboardInterrupt grace failure.',
        'expectedNativeScope': 'Only w0/w8 read-only wallet methods and actual-current More in EN/light/font1. One actual More navigation tap, no financial action/settings/privacy/destination editor. No F17 matrix or Budget/F18 selected tests.',
        'rawWalletGuard': 'Both initial and restoration wallet calls execute the frozen controller wallet function, then require the saved packet bytes equal the qualified7165-byte reference before returning. Actual-main JSON-equivalent newline drift atw0 refuses before UI; atw8 marks restoration failed and prevents a pass packet, with explicit raw-byte failure.',
        'rawWalletDriftControls': raw_cases,
        'nativeBaselinePending': 'Root fresh SPEC then QUALITY, exact-byte adoption, one owned native dispatch and independent original PNG/tree review remain required.',
        'fixtureScope': 'More labels are synthetic offline controls built in TempDir from retained native start-tree shape. Historical start PNG/window and read-only wallet log are explicitly calibration inputs; no synthetic result is native acceptance.',
        'failureRetention': 'All01 published bytes remain unchanged; exact01 mutable producer scripts and receipt were copied before02 edits. Original01 preparation failures and preimages remain in01. Any unexpected02 scenario failure preserves its full fenced tree.',
        'limits': 'No multiappearance, physical device, reader/acoustic, editor/empty/error/persistence, release or installed-APK execution acceptance.',
        'manifest': manifest, 'producerClosure': controls['producerClosure']}
    path = HOME / 'receipt.json'
    with path.open('xb') as stream: stream.write((json.dumps(receipt, ensure_ascii=False, indent=2) + '\n').encode('utf-8'))
    assert json.loads(path.read_bytes()) == receipt
    print(json.dumps({'receipt': str(path), 'receiptSha256': c.digest(path.read_bytes()), 'controllerSha256': source_sha, 'negativeChecks': 78, 'status': receipt['status']}))
