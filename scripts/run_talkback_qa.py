"""Run the explicit TalkBack test on the synthetic debug AVD with real evdev keys."""
import argparse
import json
import os
import pathlib
import re
import subprocess
import sys
import time
import uuid

if sys.flags.optimize:
    raise SystemExit("Run without -O: QA assertions are required")

ADB = pathlib.Path.home() / "AppData/Local/Android/Sdk/platform-tools/adb.exe"
SERIAL = "emulator-18556"
AVD = "SaldoVault_QA_API36"
PACKAGE = "com.saldovault.app"
DEVICE = "/dev/input/event13"
KEYS = {21: 105, 22: 106, 66: 28}
METHODS = {
    "budgets": "budgetsSummarySourceAndBackUseActualTalkBackKeyboardInFourModes",
    "accessibility-rates": "ratesBodyAndBackUseActualReaderInFourModes",
    "accessibility-statistics": "statisticsBodyAndFiltersUseActualReaderInFourModes",
    "fx": "fxReportingCurrencyAndBackUseActualTalkBackKeyboardInFourModes",
    "categories": "categorySearchDisclosureAndCancelUseActualTalkBackKeyboardInFourModes",
    "languages": "mixedRecordsAmountsAndChartUseActualTalkBackOrder",
    "settings": "talkBackKeyboardFindsAndActivatesNamedSwitchInFourModes",
    "credit": "creditAllocationPreviewAndCancelUseActualTalkBackKeyboardInFourModes",
    "accounts": "talkBackKeyboardOpensAccountRenameAndCancelsInFourModes",
    "first-launch": "firstLaunchChoicesUseTalkBackKeyboardInFourModes",
    "accessibility": "allMainPagesHaveNamedKeyboardRoutesInFourModes",
    "accessibility-focus": "moreBackRestoresReaderFocusInFourModes",
    "accessibility-dialogs": "nestedDialogReaderFocusReturnsInFourModes",
    "accessibility-secondary-dialogs": "secondaryDialogReaderFocusReturnsInFourModes",
}
ADB_ENV = None


def verify_statistics_reader(result):
    assert len(result)==4 and {(r["language"],r["theme"]) for r in result}=={(language,theme) for language in ("en","ar") for theme in ("dark","light")}
    for mode in result:
        assert mode["keyboardRoutes"]==1 and not mode["pages"] and not mode["dialogs"] and len(mode["primaryPages"])==1
        page=mode["primaryPages"][0]
        assert page["page"]=="Statistics" and page["selectedTabObserved"] and page["filterKeyboardRoundtrip"]
        labels=("الدخل","المصروفات بعد الاستردادات","الدخل ناقص المصروفات") if mode["language"]=="ar" else ("Income","Expenses after refunds","Income less expenses")
        trace=[re.sub("[\u2066-\u2069]","",node["content"]) for node in page["readerTrace"]]
        heading="المصروفات حسب الفئة" if mode["language"]=="ar" else "Spending by category"
        trace=trace[:next(i for i,node in enumerate(trace) if node.strip()==heading)]
        for label,amount in zip(labels,("0 EGP","35 EGP","-35 EGP")):
            assert any(label in node and re.search(r"(?<![\d.\-])"+re.escape(amount)+r"(?![\d.])",node) for node in trace), (mode["language"],mode["theme"],label,amount)


def qa_serial(serial):
    return (re.fullmatch(r"emulator-[0-9]+", serial) is not None
            or re.fullmatch(r"127\.0\.0\.1:[0-9]+", serial) is not None
            and 1024 <= int(serial.rsplit(":", 1)[1]) <= 65535)


def adb_environment(port):
    environment = os.environ.copy()
    if port is not None:
        if not 1024 <= port <= 65535 or port == 5037:
            raise ValueError("Use an owned non-default localhost ADB server port")
        environment["ADB_SERVER_SOCKET"] = f"tcp:127.0.0.1:{port}"
    socket = environment.get("ADB_SERVER_SOCKET")
    if socket is not None:
        if not socket.startswith("tcp:127.0.0.1:") or not qa_serial(socket[4:]) or socket == "tcp:127.0.0.1:5037":
            raise ValueError("Refusing a remote or default inherited ADB server socket")
    return environment


def verify_boot_identity(identity):
    if identity.strip() != AVD.encode():
        raise RuntimeError("Refusing an unverified debug QA emulator")


def verify_device(hardware, uid, input_name, package):
    if hardware.strip() not in (b"ranchu", b"goldfish") or b"uid=0(root)" not in uid:
        raise RuntimeError("Root only the dedicated synthetic emulator first")
    if input_name.strip() != b"qwerty2" or b"DEBUGGABLE" not in package:
        raise RuntimeError("Refusing an unverified input device or non-debug app")


def guard_boot_identity():
    for retry in range(2):
        try:
            identity = subprocess.run([str(ADB), "-s", SERIAL, "shell", "getprop", "ro.boot.qemu.avd_name"],
                                      capture_output=True, check=True, timeout=15, env=ADB_ENV).stdout
            break
        except subprocess.TimeoutExpired:
            if retry:
                raise
    verify_boot_identity(identity)


def adb(*args, data=None, missing_ok=False):
    guard_boot_identity()
    result = subprocess.run([str(ADB), "-s", SERIAL, *args], input=data,
                            capture_output=True, timeout=30, env=ADB_ENV)
    if missing_ok and result.returncode and b"No such file" in result.stderr + result.stdout:
        return b""
    try:
        result.check_returncode()
    except subprocess.CalledProcessError as error:
        error.add_note((result.stderr + result.stdout).decode("utf-8", errors="replace").strip()[:2000])
        raise
    return result.stdout


def request_key(request, run_id, previous):
    if request.get("runId") != run_id:
        return None
    sequence = request["sequence"]
    if sequence == previous:
        return None
    if type(sequence) is not int or sequence != previous + 1 or request["key"] not in KEYS:
        raise ValueError("Invalid keyboard request")
    control = request.get("control", False)
    if type(control) is not bool or control and request["key"] not in (21, 22):
        raise ValueError("Invalid keyboard modifier")
    return KEYS[request["key"]]


def key(code, value):
    adb("shell", f"sendevent {DEVICE} 1 {code} {value} && sendevent {DEVICE} 0 0 0")


def attempt(errors, label, operation):
    try:
        return operation()
    except Exception as error:
        errors.append(f"{label}: {type(error).__name__}: {error}; {getattr(error, '__notes__', [])}")


def shortcut(code, control=False):
    if type(code) is not int or code not in KEYS.values() or type(control) is not bool or control and code not in (105, 106):
        raise ValueError("Invalid hardware shortcut")
    downs = ([(29, 1)] if control else []) + [(56, 1), (code, 1)]
    releases = [(code, 0), (56, 0)] + ([(29, 0)] if control else [])
    script = "set -eu\nsend() { sendevent " + DEVICE + " 1 \"$1\" \"$2\" && sendevent " + DEVICE + " 0 0 0; }\n"
    script += "finish() { result=$?; trap - 0 1 2 15; released=0;\n"
    script += "\n".join(f"send {keycode} {value} || released=$?" for keycode, value in releases)
    script += '\nif [ "$result" -eq 0 ]; then result=$released; fi; exit "$result"; }\n'
    script += "trap finish 0\ntrap 'exit 129' 1\ntrap 'exit 130' 2\ntrap 'exit 143' 15\n"
    script += "\n".join(f"send {keycode} {value}" for keycode, value in downs) + "\nsleep 0.05\n"
    primary, errors = None, []
    try:
        adb("shell", "-T", script)
    except BaseException as error:
        primary = error
        # An uncertain transaction may be released again, but its DOWN is never replayed.
        for keycode, value in releases:
            attempt(errors, f"emergency release {keycode}", lambda keycode=keycode: key(keycode, 0))
    if primary is not None:
        if errors:
            primary.add_note("; ".join(errors))
        raise primary
    if errors:
        raise RuntimeError("; ".join(errors))


def finish_instrumentation(process, errors):
    if process.poll() is not None:
        return
    try:
        process.wait(timeout=60)
    except subprocess.TimeoutExpired:
        errors.append("Native rollback deadline expired; forced stop cannot prove restoration")
        attempt(errors, "stop QA app after rollback deadline", lambda: adb("shell", "am", "force-stop", PACKAGE))
        attempt(errors, "terminate owned adb", process.terminate)
        attempt(errors, "wait owned adb", lambda: process.wait(timeout=10))


def main():
    global SERIAL, AVD, ADB_ENV
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output-dir", type=pathlib.Path)
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--serial")
    parser.add_argument("--adb-server-port", type=int, help="Already-started owned localhost server; never starts or stops a server")
    parser.add_argument("--avd", choices=[AVD, "SaldoVault_Credit_API36", "SaldoVault_Accounts_API36", "SaldoVault_FirstLaunch_API36", "SaldoVault_Languages_API36", "SaldoVault_Accessibility_API36", "SaldoVault_Categories_API36", "SaldoVault_FX_API36_20261028", "SaldoVault_Budgets_API36_20261029", "SaldoVault_UX01_Audit_API36"])
    parser.add_argument("--phase", choices=METHODS, default="settings")
    args = parser.parse_args()
    SERIAL = args.serial if args.serial is not None else ("emulator-18586" if args.phase == "accounts" else SERIAL)
    AVD = args.avd if args.avd is not None else ("SaldoVault_Accounts_API36" if args.phase == "accounts" else AVD)
    if not qa_serial(SERIAL):
        parser.error("Use an explicit emulator serial or owned 127.0.0.1 endpoint")
    try:
        ADB_ENV = adb_environment(args.adb_server_port)
    except ValueError as error:
        parser.error(str(error))
    if SERIAL.startswith("127.0.0.1:") and not ADB_ENV.get("ADB_SERVER_SOCKET"):
        parser.error("Loopback emulator transport requires an explicit owned --adb-server-port")
    if args.self_test:
        assert all(qa_serial(s) for s in ("emulator-18640", "127.0.0.1:18641"))
        assert not any(qa_serial(s) for s in ("device", "emulator-", "emulator-١٢٣", "192.168.0.1:5555", "localhost:5555", "127.0.0.1:0", "127.0.0.1:65536", "127.0.0.1:18641;id"))
        for wrong in (b"", b"Other_AVD", AVD.lower().encode(), b"prefix-" + AVD.encode(), AVD.encode() + b"-other", AVD.encode() + b"\nother"):
            try:
                verify_boot_identity(wrong)
            except RuntimeError:
                pass
            else:
                raise AssertionError("Wrong boot identity accepted")
        verify_boot_identity(AVD.encode() + b"\r\n")
        valid = [b"ranchu", b"uid=0(root)", b"qwerty2", b"DEBUGGABLE"]
        verify_device(*valid)
        for index, wrong in enumerate((b"physical", b"uid=2000(shell)", b"other-keyboard", b"release")):
            values = valid.copy();values[index] = wrong
            try:
                verify_device(*values)
            except RuntimeError:
                pass
            else:
                raise AssertionError("Wrong emulator/root/input/app identity accepted")
        assert request_key({"runId": "r", "sequence": 1, "key": 22}, "r", 0) == 106
        assert request_key({"runId": "r", "sequence": 2, "key": 66}, "r", 1) == 28
        assert request_key({"runId": "r", "sequence": 3, "key": 21}, "r", 2) == 105
        assert request_key({"runId": "r", "sequence": 3, "key": 21, "control": True}, "r", 2) == 105
        assert request_key({"runId": "r", "sequence": 1, "key": 22, "control": True}, "r", 0) == 106
        try:
            request_key({"runId": "r", "sequence": 1, "key": 66, "control": True}, "r", 0)
        except ValueError:
            pass
        else:
            raise AssertionError("Ctrl+Enter is outside the keyboard allowlist")
        for modifier in ("yes", 1, None):
            try:
                request_key({"runId": "r", "sequence": 1, "key": 21, "control": modifier}, "r", 0)
            except ValueError:
                pass
            else:
                raise AssertionError("Invalid modifier accepted")
        assert request_key({"runId": "old"}, "r", 0) is None
        assert request_key({"runId": "r", "sequence": 1}, "r", 1) is None
        for seq, code in [(3, 22), (1, 3), (True, 22)]:
            try:
                request_key({"runId": "r", "sequence": seq, "key": code}, "r", 0)
            except ValueError:
                pass
            else:
                raise AssertionError("Invalid request accepted")
        errors, visited = [], []
        attempt(errors, "first", lambda: (_ for _ in ()).throw(ValueError("probe")))
        attempt(errors, "next", lambda: visited.append("next"))
        assert len(errors) == 1 and visited == ["next"]
        from unittest.mock import patch, Mock
        with patch.dict(os.environ, {}, clear=True):
            assert adb_environment(5046)["ADB_SERVER_SOCKET"] == "tcp:127.0.0.1:5046"
            assert "ADB_SERVER_SOCKET" not in os.environ
            for port in (0, 5037, 65536):
                try:
                    adb_environment(port)
                except ValueError:
                    pass
                else:
                    raise AssertionError("Unowned/default ADB server port accepted")
        for socket in ("tcp:192.168.0.1:5046", "tcp:127.0.0.1:5037", "tcp:emulator-18640", "tcp:127.0.0.1:5046;id"):
            with patch.dict(os.environ, {"ADB_SERVER_SOCKET": socket}):
                try:
                    adb_environment(None)
                except ValueError:
                    pass
                else:
                    raise AssertionError("Remote or malformed ADB server accepted")
        for failure in (subprocess.CalledProcessError(1, ["identity"]), subprocess.TimeoutExpired(["identity"], 15)):
            with patch(__name__ + ".subprocess.run", side_effect=failure) as blocked:
                try:
                    adb("shell", "id")
                except type(failure):
                    pass
                else:
                    raise AssertionError("Failed boot guard permitted an operation")
                assert blocked.call_count == (2 if isinstance(failure, subprocess.TimeoutExpired) else 1)
                assert all(call.args[0][-2:] == ["getprop", "ro.boot.qemu.avd_name"] for call in blocked.call_args_list)
        with patch(__name__ + ".subprocess.run", side_effect=[subprocess.TimeoutExpired(["identity"],15),subprocess.CompletedProcess([],0,AVD.encode()),subprocess.CompletedProcess([],0,b"probe")]) as recovered:
            assert adb("shell", "id") == b"probe" and recovered.call_count == 3
            assert all(call.kwargs["env"] is ADB_ENV for call in recovered.call_args_list)
        with patch(__name__ + ".subprocess.run", return_value=subprocess.CompletedProcess([],0,b"other-avd")) as blocked:
            try:
                adb("shell", "sendevent", DEVICE, "1", "106", "1")
            except RuntimeError:
                pass
            else:
                raise AssertionError("Wrong identity permitted a key write")
            assert blocked.call_count == 1
        mutation = [str(ADB), "-s", SERIAL, "shell", "sendevent", DEVICE, "1", "106", "1"]
        with patch(__name__ + ".subprocess.run", side_effect=[subprocess.CompletedProcess([], 0, AVD.encode()),
                subprocess.TimeoutExpired(mutation, 30)]) as failed:
            try:
                adb("shell", "sendevent", DEVICE, "1", "106", "1")
            except subprocess.TimeoutExpired:
                pass
            else:
                raise AssertionError("Key write timeout was swallowed")
            assert failed.call_count == 2 and failed.call_args.args[0] == mutation
        with patch(__name__ + ".subprocess.run", side_effect=[subprocess.CompletedProcess([],0,AVD.encode()),subprocess.CompletedProcess([],0,b"probe")]) as routed:
            assert adb("shell", "id") == b"probe"
            assert all(call.kwargs["env"] is ADB_ENV for call in routed.call_args_list)
            assert all(call.args[0][1:3] == ["-s", SERIAL] for call in routed.call_args_list)
        process = Mock(); process.poll.return_value = None
        errors = []
        with patch(__name__ + ".adb") as transport:
            finish_instrumentation(process, errors)
            transport.assert_not_called()
        process.wait.assert_called_once_with(timeout=60)
        assert not errors
        process = Mock(); process.poll.return_value = None
        process.wait.side_effect = [subprocess.TimeoutExpired("native", 60), 0]
        with patch(__name__ + ".adb") as transport:
            finish_instrumentation(process, errors)
            transport.assert_called_once_with("shell", "am", "force-stop", PACKAGE)
        process.terminate.assert_called_once()
        assert len(errors) == 1 and "cannot prove restoration" in errors[0]
        calls=[]
        def failing_release(code,value):
            calls.append((code,value))
            if code!=56:raise OSError("secondary release failure")
        with patch(__name__ + ".adb",side_effect=ValueError("primary transaction failure")),patch(__name__ + ".key",failing_release):
            try:shortcut(106,control=True)
            except ValueError as error:
                assert str(error)=="primary transaction failure" and "secondary release failure" in error.__notes__[0]
            else:raise AssertionError("Primary failure lost")
        assert calls==[(106,0),(56,0),(29,0)]
        for code,control in [(-1,False),(28,True),(105,"yes")]:
            with patch(__name__ + ".adb") as transport:
                try:shortcut(code,control)
                except ValueError:pass
                else:raise AssertionError("Invalid hardware shortcut accepted")
                transport.assert_not_called()
        import shutil
        shell=str(pathlib.Path("C:/Program Files/Git/bin/bash.exe")) if os.name=="nt" else shutil.which("sh")
        assert shell and pathlib.Path(shell).is_file(), "Installed POSIX shell is required for the mock transaction self-check"
        for code,control in [(28,False),(105,True),(106,True)]:
            with patch(__name__ + ".adb") as transport:
                shortcut(code,control)
            assert transport.call_count==1 and transport.call_args.args[:2]==("shell","-T")
            script=transport.call_args.args[2]
            prefix='sendevent() { printf "%s\\n" "$*"; }\n'
            native=subprocess.run([shell,"-c",prefix+script],capture_output=True,text=True,timeout=10)
            assert native.returncode==0,native.stderr
            actual=[tuple(map(int,line.split()[2:])) for line in native.stdout.splitlines() if line.split()[1]=="1"]
            expected=([(29,1)] if control else [])+[(56,1),(code,1),(code,0),(56,0)]+([(29,0)] if control else [])
            assert actual==expected,(actual,expected)
            failure='sendevent() { printf "%s\\n" "$*"; if [ "$2" = 1 ] && [ "$3" = '+str(code)+' ]; then if [ "$4" = 1 ]; then return 7; else return 9; fi; fi; }\n'
            native=subprocess.run([shell,"-c",failure+script],capture_output=True,text=True,timeout=10)
            assert native.returncode==7,native.stderr
            actual=[tuple(map(int,line.split()[2:])) for line in native.stdout.splitlines() if line.split()[1]=="1"]
            assert actual==expected,(actual,expected)
        reader=[]
        for language in ("en","ar"):
            labels=("الدخل","المصروفات بعد الاستردادات","الدخل ناقص المصروفات") if language=="ar" else ("Income","Expenses after refunds","Income less expenses")
            for theme in ("dark","light"):
                reader.append({"language":language,"theme":theme,"keyboardRoutes":1,"pages":[],"dialogs":[],"primaryPages":[{"page":"Statistics","selectedTabObserved":True,"filterKeyboardRoundtrip":True,"readerTrace":[{"content":label+"\n\u2066"+amount+"\u2069"}for label,amount in zip(labels,("0 EGP","35 EGP","-35 EGP"))]+[{"content":"المصروفات حسب الفئة" if language=="ar" else "Spending by category"}]}]})
        verify_statistics_reader(reader)
        invalid=json.loads(json.dumps(reader));invalid[0]["primaryPages"][0]["readerTrace"]=[{"content":name}for name in ("Statistics","Records","Statistics","Accounts","More","Spending by category")]
        try:verify_statistics_reader(invalid)
        except AssertionError as failure:assert failure.args[0]==('en','dark','Income','0 EGP')
        else:raise AssertionError("Statistics reader accepted missing summary content")
        invalid=json.loads(json.dumps(reader));invalid[0]["primaryPages"][0]["readerTrace"][1]["content"]="Expenses after refunds\n-35 EGP"
        try:verify_statistics_reader(invalid)
        except AssertionError as failure:assert failure.args[0]==('en','dark','Expenses after refunds','35 EGP')
        else:raise AssertionError("Statistics reader accepted the wrong expense sign")
        invalid=json.loads(json.dumps(reader));rows=invalid[0]["primaryPages"][0]["readerTrace"];rows.append(rows.pop(0))
        try:verify_statistics_reader(invalid)
        except AssertionError:pass
        else:raise AssertionError("Statistics reader substituted a later income row for the summary")
        print("Keyboard request and Statistics reader checks passed")
        return
    if args.output_dir is None:
        parser.error("--output-dir is required")
    hardware = adb("shell", "getprop", "ro.hardware")
    uid = adb("shell", "id")
    input_name = adb("shell", "cat", "/sys/class/input/event13/device/name")
    package = adb("shell", "dumpsys", "package", PACKAGE)
    verify_device(hardware, uid, input_name, package)
    # Shared-host evdev latency is measured separately from each native 45s acknowledgement guard.
    limit = 720 if args.phase == "budgets" else 3600 if args.phase == "accessibility" else 1800 if args.phase == "accessibility-secondary-dialogs" else 480 if args.phase in ("credit", "first-launch", "languages", "categories", "accessibility-focus", "accessibility-dialogs", "accessibility-rates", "accessibility-statistics") else 300
    args.output_dir.mkdir(parents=True, exist_ok=False)
    (args.output_dir / "identity.json").write_text(json.dumps({"serial": SERIAL, "avd": AVD,
        "serverSocket": ADB_ENV.get("ADB_SERVER_SOCKET"), "phase": args.phase, "limitSeconds": limit, "hardware": hardware.decode().strip(),
        "root": True, "debugApp": True, "inputDevice": DEVICE, "inputName": input_name.decode().strip(),
        "perCommandGuard": "ro.boot.qemu.avd_name exact equality; no operation retries"}, indent=2) + "\n", encoding="utf-8")
    run_id = str(uuid.uuid4())
    events = []
    previous = 0
    primary = None
    cleanup_errors = []
    adb("shell", "am", "force-stop", PACKAGE)
    with (args.output_dir / "instrumentation.txt").open("wb") as log, (args.output_dir / "kernel-keys.log").open("wb") as kernel:
        guard_boot_identity()
        process = subprocess.Popen([str(ADB), "-s", SERIAL, "shell", "am", "instrument", "-w", "-r",
                                    "-e", "qaRunId", run_id, "-e", "class",
                                    PACKAGE + ".TalkBackKeyboardPhase#" + METHODS[args.phase], PACKAGE + ".test/" + PACKAGE + ".VaultTestRunner"],
                                   stdout=log, stderr=subprocess.STDOUT, env=ADB_ENV)
        trace = None
        deadline = time.monotonic() + limit
        trace = None
        try:
            trace = subprocess.Popen([str(ADB), "-s", SERIAL, "shell", "getevent", "-lt", DEVICE], stdout=kernel, stderr=subprocess.STDOUT, env=ADB_ENV)
            while process.poll() is None:
                if trace.poll() is not None:
                    raise RuntimeError("Kernel input trace stopped before the reader phase completed")
                if time.monotonic() > deadline:
                    raise TimeoutError(f"TalkBack phase exceeded{limit} seconds")
                try:
                    raw = adb("exec-out", "run-as", PACKAGE, "cat", "files/qa03-key-request.json", missing_ok=True)
                except subprocess.CalledProcessError:
                    if process.poll() is not None:
                        break
                    raise
                try:
                    request = json.loads(raw)
                except (ValueError, UnicodeDecodeError):
                    time.sleep(.1)
                    continue
                code = request_key(request, run_id, previous)
                if process.poll() is not None:
                    break
                if code is None:
                    time.sleep(.1)
                    continue
                shortcut(code, request.get("control", False))
                adb("shell", "-T", "run-as", PACKAGE, "tee", "files/qa03-key-ack.json",
                    data=json.dumps(request).encode())
                previous = request["sequence"]
                events.append(request)
        except BaseException as error:
            primary = error
        finally:
            for code in (28, 105, 106, 56, 29):
                attempt(cleanup_errors, f"release {code}", lambda: key(code, 0))
            attempt(cleanup_errors,"finish instrumentation",lambda:finish_instrumentation(process,cleanup_errors))
            if trace is not None:
                attempt(cleanup_errors, "stop owned key trace", trace.terminate)
                attempt(cleanup_errors, "wait owned key trace", lambda: trace.wait(timeout=10))
            attempt(cleanup_errors, "write keyboard", lambda:
                (args.output_dir / "keyboard.json").write_text(json.dumps({"runId": run_id,
                    "device": DEVICE, "events": events}, indent=2) + "\n", encoding="utf-8"))
            for suffix in ("result", "focus", "failure", "focus-timeout", "events", "preimage", "guard", "wallet", "search-directions", "statistics"):
                raw = attempt(cleanup_errors, f"read {suffix}", lambda: adb("exec-out", "run-as", PACKAGE,
                    "cat", f"files/qa03-{run_id}-{suffix}.json", missing_ok=True))
                if not raw:
                    continue
                try:
                    result = json.loads(raw)
                except (ValueError, UnicodeDecodeError):
                    continue
                attempt(cleanup_errors, f"write {suffix}", lambda:
                    (args.output_dir / (suffix + ".json")).write_text(json.dumps(result, indent=2,
                        ensure_ascii=False) + "\n", encoding="utf-8"))
            screenshots=set()
            for name in ("result.json","focus.json"):
                path=args.output_dir/name
                if not path.exists():
                    continue
                for item in json.loads(path.read_text(encoding="utf-8")):
                    for page in item.get("pages",[item]):
                        if "focusImage" in page:
                            screenshots.add(page["focusImage"])
            for name in sorted(screenshots):
                assert pathlib.PurePath(name).name==name and name.startswith(f"qa03-{run_id}-focus-") and name.endswith(".png")
                raw=attempt(cleanup_errors,"read focus image",lambda:adb("exec-out","run-as",PACKAGE,"cat",f"files/{name}"))
                if raw is not None:
                    attempt(cleanup_errors,"write focus image",lambda:(args.output_dir/name).write_bytes(raw))
            attempt(cleanup_errors, "write controller", lambda:
                (args.output_dir / "controller.json").write_text(json.dumps({
                    "primaryFailure": str(primary) if primary else None,
                    "primaryNotes": getattr(primary, "__notes__", []), "cleanupFailures": cleanup_errors
                }, indent=2) + "\n", encoding="utf-8"))
    if primary is not None:
        raise primary
    if cleanup_errors:
        raise RuntimeError("Cleanup failed: " + "; ".join(cleanup_errors))
    content = (args.output_dir / "instrumentation.txt").read_text(encoding="utf-8")
    assert "OK (1 test)" in content, "TalkBack runner did not complete successfully"
    result = json.loads((args.output_dir / "result.json").read_text(encoding="utf-8"))
    assert {(r["language"], r["theme"]) for r in result} == {
        (language, theme) for language in ("en", "ar") for theme in ("dark", "light")}
    if args.phase.startswith("accessibility"):
        assert len(screenshots)=={"accessibility-statistics":0,"accessibility-rates":4,"accessibility":44,"accessibility-focus":8,"accessibility-dialogs":0,"accessibility-secondary-dialogs":0}[args.phase]
        assert all((args.output_dir/name).read_bytes().startswith(b"\x89PNG\r\n\x1a\n") for name in screenshots)
        guard=json.loads((args.output_dir / "guard.json").read_text(encoding="utf-8"))
        assert guard["before"] == guard["after"] and guard["walletUnchanged"]
        assert json.loads((args.output_dir / "events.json").read_text(encoding="utf-8"))["dropped"] == 0
        routes={"accessibility-statistics":1,"accessibility-rates":1,"accessibility":15,"accessibility-focus":2,"accessibility-dialogs":0,"accessibility-secondary-dialogs":0}[args.phase]
        pages={"accessibility-statistics":0,"accessibility-rates":1,"accessibility":11,"accessibility-focus":2,"accessibility-dialogs":0,"accessibility-secondary-dialogs":0}[args.phase]
        assert len(result) == 4 and all(r["keyboardRoutes"] == routes
                                      and len(r["pages"]) == pages
                                      and all(p["focusReturnedToOpener"] for p in r["pages"]) for r in result)
        if args.phase=="accessibility-rates":
            assert all(not r["primaryPages"] and not r["dialogs"] and all(p["page"]=="Currencies & rates" and len(p["readerTrace"])>3 for p in r["pages"]) for r in result)
        if args.phase=="accessibility-statistics":
            verify_statistics_reader(result)
        if args.phase=="accessibility":
            assert all(len(r["primaryPages"])==4 and {p["page"] for p in r["primaryPages"]}=={
                "Records","Statistics","Accounts","More"} and all(len(p["readerTrace"])>3
                    for p in r["pages"]+r["primaryPages"]) and all(p["selectedTabObserved"] for p in r["primaryPages"]) for r in result)
        if args.phase in ("accessibility","accessibility-dialogs"):
            assert all(len(r["dialogs"])==1 and all(d["selectedRadioRoleAndState"] and d["nestedFocusReturned"]
                and d["cancelFocusReturned"] and d["stableLabel"] and d["stateBefore"]=="EGP" and d["stateAfter"]=="EUR"
                for d in r["dialogs"]) for r in result)
        if args.phase=="accessibility-secondary-dialogs":
            assert all(len(r["secondaryDialogs"])==3 and {d["surface"] for d in r["secondaryDialogs"]}=={
                "Budget month","Category emoji","Account payment method"} and all(d["radioStateVerified"] and d["nestedFocusReturned"]
                    and d["parentFocusReturned"] for d in r["secondaryDialogs"])
                and all(d["cancelFocusReturned"] for d in r["secondaryDialogs"]
                    if d["surface"] in ("Category emoji","Account payment method")) for r in result)
        kernel_lines = [line.split() for line in (args.output_dir / "kernel-keys.log").read_text(encoding="utf-8").splitlines()]
        for android, linux in [(21, "KEY_LEFT"), (22, "KEY_RIGHT"), (66, "KEY_ENTER")]:
            assert sum(linux in line and "DOWN" in line for line in kernel_lines) == sum(e["key"] == android for e in events)
        assert sum("KEY_LEFTALT" in line and "DOWN" in line for line in kernel_lines) == len(events)
        assert sum("KEY_LEFTALT" in line and "UP" in line for line in kernel_lines) >= len(events)
        assert sum("KEY_LEFTCTRL" in line and "DOWN" in line for line in kernel_lines) == sum(e.get("control", False) for e in events)
        print("TalkBack Statistics body and filter keyboard checks passed in all four modes" if args.phase=="accessibility-statistics" else "TalkBack secondary-dialog focus return passed in all four modes" if args.phase=="accessibility-secondary-dialogs" else "TalkBack nested-dialog focus return passed in all four modes" if args.phase=="accessibility-dialogs" else "TalkBack More-link focus return passed in all four modes" if args.phase == "accessibility-focus"
              else "TalkBack keyboard main-page routes passed in all four modes")
        return
    if args.phase == "budgets":
        assert len(result) == 4 and all(r["summaryBeforeConfiguration"] and r["sourceOpenedAndFocusReturned"]
            and r["overviewFocusReturned"] and r["monthRadioAndFocusReturned"] and r["dailySourceAndFocusReturned"] and r["sourceRecreatedAfterReload"] and r["openerFocusReturned"] and r["lastItemShortcutToDone"]
            and r["focusMoves"] > 0 for r in result)
        assert all(n.get("role") and n.get("native") and (not n["clickable"] or n["enabled"]) for r in result for n in r["focusTrace"])
        wallet = json.loads((args.output_dir / "wallet.json").read_text(encoding="utf-8"))
        assert wallet["walletUnchanged"] and wallet["before"] == wallet["after"]
        kernel = (args.output_dir / "kernel-keys.log").read_text(encoding="utf-8")
        names={21:"KEY_LEFT",22:"KEY_RIGHT",66:"KEY_ENTER"}
        actual=[tuple(line.split()[-2:]) for line in kernel.splitlines() if "EV_KEY" in line.split()]
        expected=[]
        for event in events:
            name=names[event["key"]]
            expected+=([("KEY_LEFTCTRL","DOWN")] if event.get("control",False) else [])+[("KEY_LEFTALT","DOWN"),(name,"DOWN"),(name,"UP"),("KEY_LEFTALT","UP")]+([("KEY_LEFTCTRL","UP")] if event.get("control",False) else [])
        assert actual[:len(expected)]==expected,"Kernel shortcut/modifier order differs from acknowledged requests"
        assert all(direction=="UP" for name,direction in actual[len(expected):])
        (args.output_dir/"kernel-verification.json").write_text(json.dumps({"acknowledgedShortcuts":len(events),"exactOrderedKeyAndModifierEvents":len(expected),"emergencyUpOnlyTail":len(actual)-len(expected),"lastItemShortcuts":sum(e["key"]==22 and e.get("control",False) for e in events)},indent=2)+"\n",encoding="utf-8")
        assert len(screenshots) == 4 and all((args.output_dir/name).read_bytes().startswith(b"\x89PNG\r\n\x1a\n") for name in screenshots)
        print("TalkBack budget summary, source and focus return passed in four modes")
        return
    if args.phase == "fx":
        assert len(result) == 4 and all(r["reportingCurrencyChosenByKeyboard"] and r["backByKeyboard"] and r["financialRowsUnchanged"] and r["focusMoves"] > 0 and all(n["movedFromPrevious"] for n in r["focusTrace"]) for r in result)
        kernel = (args.output_dir / "kernel-keys.log").read_text(encoding="utf-8")
        assert sum("KEY_RIGHT" in line.split() and "DOWN" in line.split() for line in kernel.splitlines()) == sum(e["key"] == 22 for e in events)
        print("TalkBack FX currency choice and Back passed in all four modes")
        return
    if args.phase == "categories":
        assert len(result) == 4 and all(r["searchRead"] and r["archiveToggled"] and r["detailsRead"]
                                      and r["nativeIconChosen"] and r["emojiChosen"]
                                      and r["cancelledByKeyboard"] and r["focusReturned"] and r["focusTrace"]
                                      and all(n["movedFromPrevious"] for n in r["focusTrace"]) for r in result)
        wallet = json.loads((args.output_dir / "wallet.json").read_text(encoding="utf-8"))
        assert wallet["exactWalletRestored"] and wallet["before"] == wallet["after"]
        print("TalkBack category search, disclosure and keyboard cancellation passed in all four modes")
        return
    if args.phase == "languages":
        assert len(result) == 4 and all(r["mixedRecordAndSixSignedAmountsRead"] and r["dateFieldValueRead"] and r["chartOrderRead"] and r["walletUnchanged"] and r["focusMoves"] > 0 for r in result)
        focus = json.loads((args.output_dir / "focus.json").read_text(encoding="utf-8"))
        assert focus and all(row["movedFromPrevious"] for row in focus)
        kernel = (args.output_dir / "kernel-keys.log").read_text(encoding="utf-8")
        assert sum("KEY_RIGHT" in line.split() and "DOWN" in line.split() for line in kernel.splitlines()) == sum(e["key"] == 22 for e in events)
        print("TalkBack mixed records, six signed amounts, canonical date field and chart order passed in four modes")
        return
    if args.phase == "first-launch":
        assert len(result) == 4 and all(r["choicesToggledAndSkipped"] and r["settingsGuidanceRead"] and r["focusMoves"] > 0 for r in result)
        print("TalkBack first-launch choices, keyboard skip and Settings guidance passed in all four modes")
        return
    if args.phase == "accounts":
        assert len(result) == 4 and all(r["keyboardOpenedRenameAndCancelled"] and r["focusMoves"] > 0
                                      and all(n["movedFromPrevious"] for n in r["focusTrace"]) for r in result)
        print("TalkBack account rename keyboard phase passed in all four modes")
        return
    if args.phase == "credit":
        assert len(result) == 4 and all(r["previewReadByKeyboard"] and r["confirmEnabledAndNamed"]
                                      and r["focusReturnedToCard"] and r["cancelActivatedByKeyboard"]
                                      and r["renameCancelledByKeyboard"] and r["renameFieldReadByKeyboard"]
                                      and r["walletUnchanged"] and r["focusMoves"] > 0 for r in result)
        print("TalkBack credit preview and keyboard cancellation passed in all four modes")
        return
    assert len(result) == 4 and all(r["keyboardEnabledThenDisabled"] and r["focusMoves"] > 0
                                  and all(n["movedFromPrevious"] for n in r["focusTrace"])
                                  and any(n["namedSwitch"] for n in r["focusTrace"]) for r in result)
    print("TalkBack named-switch keyboard phase passed in all four modes")


if __name__ == "__main__":
    main()
