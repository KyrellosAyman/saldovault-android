"""Bounded native QA on the dedicated synthetic Evidence emulator."""
import hashlib
import json
import pathlib
import subprocess
import sys

if sys.flags.optimize:
    raise SystemExit("QA assertions require normal Python")

ROOT = pathlib.Path(__file__).resolve().parents[3]
OUT = pathlib.Path(__file__).parent
ADB = pathlib.Path("C:/Users/User/AppData/Local/Android/Sdk/platform-tools/adb.exe")
SERIAL = "emulator-18608"
PACKAGE = "com.saldovault.app"


def adb(*args, timeout=30):
    identity = subprocess.run([ADB, "-s", SERIAL, "emu", "avd", "name"], capture_output=True,
                              check=True, timeout=15).stdout.splitlines()
    assert b"SaldoVault_Evidence_API36" in identity, identity
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, check=True,
                          timeout=timeout).stdout


if __name__ == "__main__":
    action, label = sys.argv[1:3]
    assert label.replace("-", "").isalnum() and len(label) <= 24
    if action == "install":
        files = ["app/build/outputs/apk/debug/app-x86_64-debug.apk",
                 "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"]
        receipt = {}
        for name in files:
            path = ROOT / name
            receipt[name] = {"sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
                             "bytes": path.stat().st_size}
            print(adb("install", "-r", str(path), timeout=180).decode())
        (OUT / f"pins-{label}.json").write_text(json.dumps(receipt, indent=2), encoding="utf-8")
    elif action == "test":
        methods = sys.argv[3]
        evaluation = sys.argv[4] if len(sys.argv) > 4 else label
        assert evaluation.replace("-", "").isalnum() and len(evaluation) <= 24
        log = OUT / f"{label}.log"
        assert not log.exists()
        adb("shell", "getprop", "sys.boot_completed")
        with log.open("xb") as output:
            subprocess.run([ADB, "-s", SERIAL, "shell", "am", "instrument", "-w", "-r",
                            "-e", "evaluationLabel", evaluation, "-e", "class", methods,
                            PACKAGE + ".test/" + PACKAGE + ".VaultTestRunner"],
                           stdout=output, stderr=subprocess.STDOUT, check=True, timeout=900)
        result = log.read_bytes()
        print(result.decode("utf-8", errors="replace")[-5500:])
        subprocess.run([sys.executable, str(ROOT / "scripts/summarize_android.py"), str(log),
                        "--output", str(OUT / f"{label}.json")], check=True)
        assert b"FAILURES!!!" not in result and b"OK (" in result, "Native test did not pass"
        summary = json.loads((OUT / f"{label}.json").read_text(encoding="utf-8"))
        assert summary["runner_completed"] and summary["completed_cases"] == summary["expected"]
        assert summary["failed"] == summary["skipped"] == 0
        selected = methods.split(",")
        if all("#" in method for method in selected):
            assert {case["test"] for case in summary["cases"]} == set(selected)
    elif action == "pull":
        summary = json.loads((OUT / f"{label}.json").read_text(encoding="utf-8"))
        assert summary["runner_completed"], "Collect final evidence only after runner completion"
        destination = OUT / label
        import io
        import tarfile
        raw = adb("exec-out", "run-as", PACKAGE, "tar", "-cf", "-", "files/qa-evidence/" + label)
        with tarfile.open(fileobj=io.BytesIO(raw)) as archive:
            members = archive.getmembers()
            assert all((destination / member.name).resolve().is_relative_to(destination.resolve())
                       and (member.isfile() or member.isdir()) for member in members)
            files = [(destination / member.name, archive.extractfile(member).read())
                     for member in members if member.isfile()]
            assert all(not path.exists() or path.read_bytes() == data for path, data in files)
            for path, data in files:
                path.parent.mkdir(parents=True, exist_ok=True)
                if not path.exists():
                    path.write_bytes(data)
        print(destination)
    else:
        raise ValueError(action)
