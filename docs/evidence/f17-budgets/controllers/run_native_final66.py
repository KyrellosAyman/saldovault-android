import hashlib
import io
import json
import pathlib
import subprocess
import sys
import tarfile

if sys.flags.optimize:
    raise SystemExit('Assertions are required')
ROOT = pathlib.Path('B:/')
OUT = ROOT / 'docs/evidence/f17-budgets'
ADB = [str(pathlib.Path.home() / 'AppData/Local/Android/Sdk/platform-tools/adb.exe'), '-P', '5094', '-s', 'emulator-18840']
PKG = 'com.saldovault.app'

def adb(*args, timeout=30):
    assert subprocess.check_output(ADB + ['shell', 'getprop', 'ro.boot.qemu.avd_name'], timeout=15).strip() == b'SaldoVault_Budgets_API36_20261029'
    return subprocess.check_output(ADB + list(args), timeout=timeout)

def export(label):
    raw = adb('exec-out', 'run-as', PKG, 'tar', '-cf', '-', f'files/qa-budgets/{label}', timeout=60)
    files = []
    with tarfile.open(fileobj=io.BytesIO(raw)) as archive:
        for item in archive:
            if not item.isfile():
                continue
            path = pathlib.PurePosixPath(item.name)
            assert path.parts[:3] == ('files', 'qa-budgets', label) and '..' not in path.parts
            data = archive.extractfile(item).read()
            if path.suffix == '.png':
                assert data.startswith(b'\x89PNG\r\n\x1a\n')
            destination = OUT / 'originals' / pathlib.Path(*path.parts[2:])
            destination.parent.mkdir(parents=True, exist_ok=True)
            if destination.exists():
                assert destination.read_bytes() == data
            else:
                destination.write_bytes(data)
            files.append({'path': str(destination.relative_to(ROOT)).replace('\\', '/'), 'bytes': len(data), 'sha256': hashlib.sha256(data).hexdigest()})
    (OUT / f'originals-{label}-manifest.json').write_text(json.dumps(files, indent=2) + '\n', encoding='utf-8')
    wallets = list((OUT / 'originals' / label).rglob('wallet.json'))
    assert wallets and all(json.loads(p.read_text(encoding='utf-8'))['fullWalletRestored'] for p in wallets)

def run(label, target, capture=True):
    log = OUT / f'{label}.log'
    assert not log.exists()
    with log.open('wb') as stream:
        # A timeout leaves native ownership unresolved; do not reconfigure or replay it.
        assert adb('shell', 'getprop', 'ro.boot.qemu.avd_name').strip() == b'SaldoVault_Budgets_API36_20261029'
        subprocess.run(ADB + ['shell', 'am', 'instrument', '-w', '-r', '-e', 'evaluationLabel', label, '-e', 'class', PKG + '.' + target, PKG + '.test/' + PKG + '.VaultTestRunner'], stdout=stream, stderr=subprocess.STDOUT, check=True, timeout=600)
    assert 'INSTRUMENTATION_CODE:' in log.read_text(encoding='utf-8', errors='replace')
    summary = OUT / f'{label}-summary.json'
    subprocess.run([sys.executable, 'scripts/summarize_android.py', str(log), '--output', str(summary)], cwd=ROOT, check=True)
    if capture:
        export(label)
    assert json.loads(summary.read_text(encoding='utf-8'))['all_passed'], label
    print(label + ' passed', flush=True)

assert adb('shell', 'settings', 'get', 'secure', 'accessibility_enabled').strip() == b'0'
assert adb('shell', 'settings', 'get', 'secure', 'show_ime_with_hard_keyboard').strip() == b'0'
label, target, font, size, capture = sys.argv[1:]
assert label.replace('-', '').isalnum() and len(label) <= 32
assert target in ['BudgetUiPhase', 'BudgetUiPhase#overviewGraphAndMatchingEntriesInFourModes', 'BudgetPersistenceTest', 'LocalizationWalletPhase#captureCurrentWalletReadOnly', 'PersonalScreensTest#budgetGraphUsesScopedHistoricalEuroSpendingAndShowsOverspend']
assert font in ['1.0', '1.4', '2.0'] and size in ['480x1000', '1000x600'] and capture in ['yes', 'no']
adb('shell', 'settings', 'put', 'system', 'font_scale', font)
adb('shell', 'wm', 'size', size)
adb('shell', 'settings', 'put', 'secure', 'show_ime_with_hard_keyboard', '1')
run(label, target, capture == 'yes')
adb('shell', 'settings', 'put', 'secure', 'show_ime_with_hard_keyboard', '0')
adb('shell', 'settings', 'put', 'system', 'font_scale', '1.0')
adb('shell', 'wm', 'size', '480x1000')
