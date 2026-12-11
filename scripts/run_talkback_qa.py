"""Run the explicit TalkBack test on the synthetic debug AVD with real evdev keys."""
import argparse
import json
import os
import pathlib
import re
import struct
import subprocess
import sys
import time
import uuid
import zlib
from datetime import date, datetime
from decimal import Decimal
from zoneinfo import ZoneInfo

if sys.flags.optimize:
    raise SystemExit("Run without -O: QA assertions are required")

ADB = pathlib.Path.home() / "AppData/Local/Android/Sdk/platform-tools/adb.exe"
SERIAL = "emulator-18556"
AVD = "SaldoVault_QA_API36"
PACKAGE = "com.saldovault.app"
DEVICE = "/dev/input/event13"
ADB_ENV = None
KEYS = {21: 105, 22: 106, 66: 28}
METHODS = {
    "recurring": "recurringPaymentsScheduleAndHistoryUseActualTalkBackKeyboardInFourModes",
    "budgets": "budgetsSummarySourceAndBackUseActualTalkBackKeyboardInFourModes",
    "accessibility-statistics": "statisticsBodyAndFiltersUseActualReaderInFourModes",
    "settings": "talkBackKeyboardFindsAndActivatesNamedSwitchInFourModes",
    "credit": "creditAllocationPreviewAndCancelUseActualTalkBackKeyboardInFourModes",
    "accounts": "talkBackKeyboardOpensAccountRenameAndCancelsInFourModes",
    "first-launch": "firstLaunchChoicesUseTalkBackKeyboardInFourModes",
    "languages": "mixedRecordsAmountsAndChartUseActualTalkBackOrder",
    "categories": "categorySearchDisclosureAndCancelUseActualTalkBackKeyboardInFourModes",
    "compact": "compactCaptureControlsUseActualTalkBackKeyboardInFourModes",
    "compact-privacy": "compactPrivacyControlsUseActualTalkBackKeyboardInFourModes",
    "compact-rates": "compactRatesRoutesAndCopiedQuotesUseActualTalkBackKeyboardInFourModes",
    "accessibility-rates": "ratesBodyAndBackUseActualReaderInFourModes",
    "fx": "fxReportingCurrencyAndBackUseActualTalkBackKeyboardInFourModes",
    "accessibility": "allMainPagesHaveNamedKeyboardRoutesInFourModes",
    "accessibility-focus": "moreBackRestoresReaderFocusInFourModes",
    "accessibility-dialogs": "nestedDialogReaderFocusReturnsInFourModes",
    "accessibility-secondary-dialogs": "secondaryDialogReaderFocusReturnsInFourModes",
}
COMPACT_PHASES = ("compact", "compact-privacy", "compact-rates")


def phase_binding(phase, avd, serial, owned_server):
    compact = phase in COMPACT_PHASES or phase == "accessibility-statistics" and avd == "SaldoVault_CompactEntry_API36"
    if compact != (avd == "SaldoVault_CompactEntry_API36"):
        raise ValueError("CompactEntry is reserved for compact reader phases")
    if compact and serial != "emulator-18710" and not (owned_server and loopback_endpoint(serial)):
        raise ValueError("Compact reader phases require emulator-18710 or an owned loopback endpoint")


def compact_original_names(phase):
    if phase == "compact-rates":
        return [f"{language}-{theme}-{stage}" for language in ("en", "ar") for theme in ("dark", "light")
                for stage in ("actual-missing", "actual-currency", "copied-fresh", "copied-stale", "copied-fallback")]
    suffix = "before-hide" if phase == "compact-privacy" else "save"
    return [f"{language}-{theme}-{suffix}" for language in ("en", "ar") for theme in ("dark", "light")]


def privacy_results_valid(result):
    fields = ("readerEnabled", "headerCheckableAndNamed", "hiddenTreeMasked", "hiddenFlagSecure",
              "addGateReachedByKeyboard", "gateClosedByKeyboard", "addFocusRestored", "speakReachedByKeyboard",
              "startReadWithoutActivation", "stopReadWithoutActivation", "rawVoiceWidgetsAbsent",
              "shownAgainByKeyboard", "financialAndUnownedRowsUnchanged")
    return (isinstance(result, list) and len(result) == 4 and all(isinstance(r, dict) for r in result)
            and {(r.get("language"), r.get("theme")) for r in result} == {
                (language, theme) for language in ("en", "ar") for theme in ("dark", "light")}
            and all(all(r.get(field) is True for field in fields)
                    and all(isinstance(r.get(field), dict) for field in ("hiddenCheckedState", "startState", "stopState"))
                    and r.get("hiddenCheckedState", {}).get("checkable") is True
                    and r.get("hiddenCheckedState", {}).get("checked") is True
                    and r.get("startState", {}).get("enabled") is True
                    and r.get("stopState", {}).get("enabled") is False
                    and type(r.get("focusMoves")) is int and r["focusMoves"] > 0 for r in result))


def rates_results_valid(result, font):
    if type(font) not in (int, float) or font not in (1, 2) or not isinstance(result, list) or len(result) != 4:
        return False
    if any(not isinstance(row, dict) for row in result) or {(r.get("language"), r.get("theme")) for r in result} != {
            (language, theme) for language in ("en", "ar") for theme in ("dark", "light")}:
        return False
    def currency(value):
        return isinstance(value, dict) and all(value.get(k) is True for k in (
            "optionsRead", "egpSelected", "closedByKeyboard", "originFocusRestored"))
    def button(value, enabled):
        if not isinstance(value, dict) or value.get("enabled") is not enabled or value.get("visible") is not True:
            return False
        def role(node):
            return (isinstance(node, dict) and (node.get("class") == "android.widget.Button" or
                    isinstance(node.get("children"), list) and any(role(child) for child in node["children"])))
        return role(value)
    for row in result:
        if (type(row.get("fontScale")) not in (int, float) or row["fontScale"] != font or
                row.get("readerEnabled") is not True or row.get("financialAndUnownedRowsUnchanged") is not True or
                type(row.get("focusMoves")) is not int or row["focusMoves"] <= 0 or
                type(row.get("droppedEvents")) is not int or row["droppedEvents"] != 0 or
                not isinstance(row.get("modeFingerprint"), str) or re.fullmatch(r"[0-9a-f]{64}", row["modeFingerprint"]) is None):
            return False
        route = row.get("actualRoute")
        if (not isinstance(route, dict) or route.get("systemBackTested") is not False or
                not currency(route.get("currency")) or not all(route.get(k) is True for k in (
                "accountsEntry", "missingSnapshotRead", "refreshReadWithoutActivation", "accountsToolbarBack", "moreEntry", "moreToolbarBack"))):
            return False
        quotes = row.get("copiedQuotes")
        if (not isinstance(quotes, list) or len(quotes) != 3 or any(not isinstance(q, dict) for q in quotes) or
                {q.get("kind") for q in quotes} != {"fresh", "stale", "fallback"}):
            return False
        for quote in quotes:
            if (not currency(quote.get("currency")) or not all(quote.get(k) is True for k in (
                    "captionsRead", "mainCurrencyRead", "providerCorrect", "effectiveAndSavedRead", "staleStateCorrect", "attributionCorrect", "refreshReadWithoutActivation"))):
                return False
            if quote["kind"] == "fresh":
                if not button(quote.get("busyDisabledState"), False) or not button(quote.get("reenabledState"), True):
                    return False
            elif quote.get("busyDisabledState") is not None or quote.get("reenabledState") is not None:
                return False
    return True


def rates_kernel_valid(kernel, events, run_id):
    if not isinstance(events, list) or not events:
        return False
    expected = []
    names = {21: "KEY_LEFT", 22: "KEY_RIGHT", 66: "KEY_ENTER"}
    for sequence, event in enumerate(events, 1):
        if (not isinstance(event, dict) or event.get("runId") != run_id or type(event.get("sequence")) is not int or
                event["sequence"] != sequence or type(event.get("key")) is not int or event["key"] not in names or
                type(event.get("control", False)) is not bool or event.get("control", False) and event["key"] != 21):
            return False
        pressed = (["KEY_LEFTCTRL"] if event.get("control", False) else []) + ["KEY_LEFTALT", names[event["key"]]]
        for key, direction in [(key, "DOWN") for key in pressed] + [(key, "UP") for key in reversed(pressed)]:
            expected += [("EV_KEY", key, direction), ("EV_SYN", "SYN_REPORT", "00000000")]
    actual = []
    for line in kernel.splitlines():
        if not line.strip():
            continue
        match = re.fullmatch(r"\[\s*[0-9]+\.[0-9]+\]\s+(EV_KEY|EV_SYN)\s+(\S+)\s+(\S+)\s*", line)
        if match is None:
            return False
        actual.append(match.groups())
    return actual == expected


def rates_trace_valid(trace, native, requests):
    if (not isinstance(trace, list) or not trace or not isinstance(native, dict) or
            native.get("dropped") != 0 or type(native.get("dropped")) is not int or not isinstance(native.get("events"), list)):
        return False
    focus_sequences = {e.get("sequence") for e in native["events"] if isinstance(e, dict) and e.get("type") == 32768 and e.get("source")}
    for entry in trace:
        if not isinstance(entry, dict) or type(entry.get("sequence")) is not int or not 1 <= entry["sequence"] <= len(requests):
            return False
        w = entry.get("window")
        if (not isinstance(w, dict) or not all(w.get(k) is True for k in ("complete", "imeClear", "nativeFocused", "nativeActive")) or
                w.get("package") != PACKAGE or type(w.get("dialogScoped")) is not bool or w.get("flagSecure") is not False or
                w.get("sequence") != entry["sequence"] or w.get("stage") != entry.get("stage") or not isinstance(entry.get("stage"), str) or
                not isinstance(entry.get("focus"), dict) or entry["focus"].get("visible") is not True):
            return False
        if w.get("dialogScoped") is True:
            if w.get("nativeDialogContentMatches") is not True:
                return False
        elif w.get("activityFocused") is not True:
            return False
        if entry.get("kind") == "advance" and entry["sequence"] not in focus_sequences:
            return False
    return any(entry.get("kind") == "advance" for entry in trace)


def verify_identity(identity):
    if identity.strip() != AVD.encode():
        raise RuntimeError("Refusing an unverified debug QA emulator")


verify_boot_identity = verify_identity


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


def verify_compact_statistics_reader(result, preimage, guard, font, run_id):
    fingerprint = "09d83781d4e1f6adbee8f4099d2ab38f10b44848034a791e75dc1f2a7bb37a4d"
    assert type(font) in (int, float) and font in (1, 2)
    assert preimage["phase"] == "accessibility-statistics" and preimage["qaFixture"] == "compact"
    assert preimage["runId"] == run_id and preimage["fingerprint"] == fingerprint
    assert preimage["dontSuppressAccessibilityServices"] is True and any(service.startswith("com.google.android.marvin.talkback/") for service in preimage["readerServices"])
    assert type(preimage["fontScale"]) in (int, float) and preimage["fontScale"] == font
    assert guard.get("runId") == run_id, "Compact Statistics guard run identity mismatch"
    assert restoration_verified(guard, preimage, run_id) and guard["qaFixture"] == "compact" and guard["rawRowsUnchanged"] is True
    raw = preimage["rawWallet"]
    assert raw == guard["rawWallet"] and raw["fingerprint"] == fingerprint
    assert len(raw["accounts"]) == 34 and len(raw["entries"]) == 2 and len(raw["documents"]) == 14
    assert len({row["id"] for row in raw["accounts"]}) == 34 and len({row["id"] for row in raw["documents"]}) == 14
    banks = [row for row in raw["accounts"] if row["type"] in ("ASSET", "LIABILITY")]
    assert len(banks) == 1
    bank = banks[0]
    assert bank["name"] == "Compact bank" and bank["currency"] == "EGP" and bank["type"] == "ASSET" and bank["archived"] is False
    accounts = {row["id"]: row for row in raw["accounts"]}
    assert accounts["equity:EGP"]["type"] == "EQUITY" and accounts["food:EGP"]["type"] == "EXPENSE"
    assert accounts["equity:EGP"]["currency"] == accounts["food:EGP"]["currency"] == "EGP"
    entries = {row["journal"]["kind"]: row for row in raw["entries"]}
    assert set(entries) == {"OPENING", "EXPENSE"}
    posting_ids = set()
    for kind, expected in (("OPENING", {(bank["id"], 10000, None), ("equity:EGP", -10000, None)}),
                           ("EXPENSE", {(bank["id"], -1250, None), ("food:EGP", 1250, "food:EGP")})):
        entry = entries[kind]
        assert len(entry["postings"]) == 2
        for row in entry["postings"]:
            assert type(row["signedMinor"]) is int and row["currency"] == "EGP" and row["entryId"] == entry["journal"]["id"]
            assert isinstance(row["id"], str) and row["id"] and row["id"] not in posting_ids
            posting_ids.add(row["id"])
        assert {(row["accountId"], row["signedMinor"], row["categoryId"]) for row in entry["postings"]} == expected
        assert {(row["account"], row["minor"], row.get("category")) for row in entry["journal"]["postings"]} == expected
    assert sum(row["signedMinor"] for entry in raw["entries"] for row in entry["postings"] if row["accountId"] == bank["id"]) == 8750
    documents = {row["id"]: row for row in raw["documents"]}
    assert all(documents.get("setting:" + key, {}).get("payload", default) == expected
               for key, default, expected in (("currency", "EGP", "EGP"), ("appLock", "false", "false"), ("privacyScreen", "true", "false"), ("hideAmounts", "false", "false")))
    assert {row["key"] for row in preimage["rows"]} == {"language", "theme"} and len(preimage["rows"]) == 2
    for row in preimage["rows"]:
        assert row["row"] == documents.get("setting:" + row["key"])
    scope = preimage["statisticsScope"]
    assert scope["homeZone"] == documents.get("setting:homeTimezone", {}).get("payload", "Africa/Cairo")
    through = date.fromisoformat(scope["through"])
    assert scope["from"] == through.replace(day=1).isoformat()
    expense_at = entries["EXPENSE"]["journal"]["at"]
    assert type(expense_at) is int
    expense_day = datetime.fromtimestamp(expense_at // 1000, ZoneInfo(scope["homeZone"])).date()
    assert scope["expenseDate"] == expense_day.isoformat() and date.fromisoformat(scope["from"]) <= expense_day <= through
    assert scope["currency"] == "EGP" and all(type(scope[key]) is int and scope[key] == value
           for key, value in (("incomeMinor", 0), ("expenseMinor", 1250), ("netMinor", -1250)))
    assert len(result) == 4 and {(r["language"], r["theme"]) for r in result} == {(language, theme) for language in ("en", "ar") for theme in ("dark", "light")}
    amounts = [f"{Decimal(minor).scaleb(-2).normalize():f} EGP" for minor in (0, 1250, -1250)]
    for mode in result:
        assert type(mode["fontScale"]) in (int, float) and mode["fontScale"] == font and mode["qaFixture"] == "compact"
        assert mode["statisticsScope"] == scope and mode["financialAndUnownedRowsUnchanged"] is True
        assert mode["keyboardRoutes"] == 1 and not mode["pages"] and not mode["dialogs"] and not mode["secondaryDialogs"] and len(mode["primaryPages"]) == 1
        page = mode["primaryPages"][0]
        assert page["page"] == "Statistics" and all(page[field] is True for field in ("selectedTabObserved", "filterKeyboardRoundtrip", "defaultDateFieldsObserved", "freshActivityPerMode"))
        labels = ("الدخل", "المصروفات بعد الاستردادات", "الدخل ناقص المصروفات") if mode["language"] == "ar" else ("Income", "Expenses after refunds", "Income less expenses")
        heading = "المصروفات حسب الفئة" if mode["language"] == "ar" else "Spending by category"
        trace = [re.sub("[\u2066-\u2069]", "", node["content"]) for node in page["readerTrace"]]
        trace = trace[:next(i for i, node in enumerate(trace) if node.strip() == heading)]
        for label, amount in zip(labels, amounts):
            assert any(label in node and re.search(r"(?<![\d.\-])" + re.escape(amount) + r"(?![\d.])", node) for node in trace), (mode["language"], mode["theme"], label, amount)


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


def verify_device(hardware, uid, input_name, package):
    if hardware.strip() not in (b"ranchu", b"goldfish") or b"uid=0(root)" not in uid:
        raise RuntimeError("Root only the dedicated synthetic emulator first")
    if input_name.strip() != b"qwerty2" or b"DEBUGGABLE" not in package:
        raise RuntimeError("Refusing an unverified input device or non-debug app")


def device_event(device):
    match = re.fullmatch(r"/dev/input/(event[0-9]+)", device)
    if match is None:
        raise ValueError("Use an explicit /dev/input/eventN device")
    return match[1]


def loopback_endpoint(serial):
    match = re.fullmatch(r"127\.0\.0\.1:([0-9]+)", serial)
    return match is not None and 1024 <= int(match[1]) <= 65535


def server_environment(port):
    environment = adb_environment(port)
    return environment if port is not None or "ADB_SERVER_SOCKET" in environment else None


def validate_png(raw):
    if len(raw)<45 or raw[:16] != b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR":
        raise ValueError(f"Refusing non-PNG original: {len(raw)} bytes, prefix={raw[:32]!r}")
    width,height=struct.unpack(">II",raw[16:24])
    if not width or not height or zlib.crc32(raw[12:29]) != int.from_bytes(raw[29:33],"big") or not raw.endswith(b"\x00\x00\x00\x00IEND\xaeB\x60\x82"):
        raise ValueError("Refusing original with invalid IHDR or incomplete PNG ending")


def guard_boot_identity():
    # Only identity reads may retry; never replay the following operation.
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
    began=stage_started=time.monotonic();stage="identity";identity_ms=None
    try:
        guard_boot_identity()
        identity_ms=round((time.monotonic()-stage_started)*1000)
        stage="command";stage_started=time.monotonic()
        result = subprocess.run([str(ADB), "-s", SERIAL, *args], input=data,
                                capture_output=True, timeout=30, env=ADB_ENV)
        if missing_ok and result.returncode and b"No such file" in result.stderr + result.stdout:
            return b""
        if (missing_ok and result.returncode == 0 and len(args) == 5
                and args[:4] == ("exec-out", "run-as", PACKAGE, "cat") and not result.stderr
                and result.stdout.rstrip(b"\r\n") == f"cat: {args[4]}: No such file or directory".encode("utf-8")):
            # exec-out can omit the remote exit status; confirm absence through shell.
            try:
                adb("shell", "run-as", PACKAGE, "ls", args[4])
            except subprocess.CalledProcessError as error:
                if (error.returncode == 1 and (error.stdout + error.stderr).rstrip(b"\r\n")
                        == f"ls: {args[4]}: No such file or directory".encode("utf-8")):
                    return b""
                raise
        result.check_returncode()
        return result.stdout
    except (subprocess.CalledProcessError,subprocess.TimeoutExpired) as error:
        def output(value):
            return (value.decode("utf-8",errors="replace") if isinstance(value,bytes) else str(value or ""))[:4000]
        now=time.monotonic()
        error.add_note(json.dumps({"stage":stage,"elapsedMs":round((now-stage_started)*1000),"totalElapsedMs":round((now-began)*1000),
            "identityElapsedMs":identity_ms,"stdout":output(error.stdout),"stderr":output(error.stderr),"serial":SERIAL,
            "adbServerSocket":(ADB_ENV or os.environ).get("ADB_SERVER_SOCKET","default")},ensure_ascii=False))
        raise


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
    adb("shell", "sendevent", DEVICE, "1", str(code), str(value))
    adb("shell", "sendevent", DEVICE, "0", "0", "0")


def attempt(errors, label, operation):
    try:
        return operation()
    except Exception as error:
        errors.append(f"{label}: {type(error).__name__}: {error}; notes={getattr(error,'__notes__',[])}")


def shortcut_script(code, control=False):
    if type(code) is not int or code not in KEYS.values() or type(control) is not bool or control and code not in (105, 106):
        raise ValueError("Invalid fixed evdev shortcut")
    device_event(DEVICE)
    releases = [code, 56] + ([29] if control else [])
    lines = ["release() {", "  primary_status=$?", "  trap - EXIT HUP INT TERM", "  release_failed=0"]
    for released in releases:
        lines.append(f"  sendevent {DEVICE} 1 {released} 0 && sendevent {DEVICE} 0 0 0 || {{ echo 'release failed: key{released}' >&2; release_failed=1; }}")
    lines += ["  if [ \"$primary_status\" -ne 0 ]; then exit \"$primary_status\"; fi", "  exit \"$release_failed\"", "}",
              "trap release EXIT", "trap 'exit 129' HUP", "trap 'exit 130' INT", "trap 'exit 143' TERM"]
    for pressed in ([29] if control else []) + [56, code]:
        lines.append(f"sendevent {DEVICE} 1 {pressed} 1 && sendevent {DEVICE} 0 0 0 || exit $?")
    lines.append("exit 0")
    return ("\n".join(lines) + "\n").encode("ascii")


def export_failure_image(run_id, output_dir):
    name = f"qa03-{run_id}-failure.png"
    remote = f"files/{name}"
    command = [str(ADB), "-s", SERIAL, "shell", "-T", "run-as", PACKAGE, "ls", "-ld", remote]
    guard_boot_identity()
    try:
        probe = subprocess.run(command, capture_output=True, timeout=30, env=ADB_ENV)
    except subprocess.TimeoutExpired as error:
        (output_dir / "failure-image-probe.json").write_text(json.dumps({"command": command, "serverSocket": (ADB_ENV or {}).get("ADB_SERVER_SOCKET"), "exitCode": None,
            "timedOut": True, "stdoutHex": (error.stdout or b"").hex(), "stderrHex": (error.stderr or b"").hex()}, indent=2) + "\n", encoding="utf-8")
        raise
    (output_dir / "failure-image-probe.json").write_text(json.dumps({"command": command, "serverSocket": (ADB_ENV or {}).get("ADB_SERVER_SOCKET"), "exitCode": probe.returncode,
        "stdoutHex": probe.stdout.hex(), "stderrHex": probe.stderr.hex()}, indent=2) + "\n", encoding="utf-8")
    missing = f"ls: {remote}: No such file or directory".encode()
    if probe.returncode == 1 and (probe.stdout + probe.stderr).rstrip(b"\r\n") == missing:
        return False
    try:
        probe.check_returncode()
    except subprocess.CalledProcessError as error:
        error.add_note((probe.stdout + probe.stderr).decode("utf-8", errors="backslashreplace"))
        raise
    fields = probe.stdout.split()
    if probe.stderr or len(probe.stdout.splitlines()) != 1 or len(fields) < 8 or fields[-1] != remote.encode() or not re.fullmatch(br"-[rwxstST-]{9}", fields[0]):
        raise ValueError("Failure screenshot probe did not identify the exact regular file")
    raw = adb("exec-out", "run-as", PACKAGE, "cat", remote)
    # Preserve the original even when transfer validation fails.
    (output_dir / name).write_bytes(raw)
    if not raw.startswith(b"\x89PNG\r\n\x1a\n"):
        raise ValueError("Failure screenshot is not a PNG")
    position, kinds = 8, []
    while position + 12 <= len(raw):
        size, kind = struct.unpack(">I4s", raw[position:position + 8])
        end = position + size + 12
        if end > len(raw) or zlib.crc32(raw[position + 4:end - 4]) != struct.unpack(">I", raw[end - 4:end])[0]:
            raise ValueError("Failure screenshot has an incomplete or corrupt PNG chunk")
        kinds.append(kind)
        if len(kinds) == 1 and (kind != b"IHDR" or size != 13 or min(struct.unpack(">II", raw[position + 8:position + 16])) == 0):
            raise ValueError("Failure screenshot has an invalid PNG header")
        position = end
        if kind == b"IEND":
            if size or position != len(raw) or b"IDAT" not in kinds:
                raise ValueError("Failure screenshot has an invalid PNG end")
            return True
    raise ValueError("Failure screenshot PNG end is missing")


def validate_focused_observation(row, require_expected=False):
    assert isinstance(row, dict) and isinstance(row.get("native"), str) and row["native"]
    nodes = row.get("focusedSubtree")
    assert row.get("subtreeComplete") is True and isinstance(nodes, list) and 1 <= len(nodes) <= 128
    fields = ("text", "description", "hint", "state", "error")
    content = []
    for index, node in enumerate(nodes):
        assert isinstance(node, dict) and node.get("window") == row["window"]
        parent, depth = node.get("parent"), node.get("depth")
        assert type(parent) is int and type(depth) is int and 0 <= depth <= 16
        assert (parent == -1 and depth == 0) if index == 0 else (0 <= parent < index and depth == nodes[parent]["depth"] + 1)
        for field in fields:
            value = node.get(field)
            assert value is None or isinstance(value, str)
            if value is not None:
                content.append(value)
    assert sum(len(value.encode("utf-16-le")) // 2 for value in content) <= 65536
    for field in fields + ("class", "role", "window", "bounds", "enabled", "clickable", "editable", "checkable", "checked", "selected"):
        assert row.get(field) == nodes[0].get(field)
    expected = row.get("expectedContent")
    assert isinstance(expected, list) and (expected or not require_expected)
    assert all(isinstance(value, str) and value and value in content for value in expected)


def validate_recurring_observations(row):
    observations = row["observations"]
    assert observations
    for observation in observations:
        validate_focused_observation(observation, require_expected=True)
    ar = row["language"] == "ar"
    pairs = [("المبلغ المسدد من القسط · EGP" if ar else "Actual installment paid · EGP", "75.00"),
             ("الفائدة الفعلية · EGP" if ar else "Actual interest · EGP", "0"),
             ("الرسوم الفعلية · EGP" if ar else "Actual fees · EGP", "0")]
    for pair in pairs:
        assert any(item.get("editable") is True and all(value in item["expectedContent"] for value in pair) for item in observations)
    required = ["سداد جزئي · متأخر" if ar else "Partially paid · overdue",
                ("المتبقي: " if ar else "Remaining: ") + "\u206675 EGP\u2069",
                ("إجمالي النقد المسدد: " if ar else "Total cash paid: ") + "\u206675 EGP\u2069",
                "مطابقة مصروف بنكي" if ar else "Match a bank expense",
                "خيارات الجدول المتقدمة" if ar else "Advanced schedule", "موسع" if ar else "Expanded",
                "سبب التصحيح" if ar else "Correction reason",
                "اكتب سبب التصحيح، حتى ٥٠٠ حرف." if ar else "Enter a correction reason, up to 500 characters."]
    assert all(any(value in item["expectedContent"] for item in observations) for value in required)
    separate = "هذه معاملة أخرى مستقلة" if ar else "This was a separate payment"
    pause = "تجهيز الاستحقاقات القادمة" if ar else "Prepare future occurrences"
    expected = [(separate, False), (separate, True), (separate, False),
                ("الاثنين" if ar else "Monday", True), ("الأربعاء" if ar else "Wednesday", True),
                (pause, True), (pause, False), (pause, True)]
    switches = [item for item in observations if "switchProof" in item]
    assert len(switches) == len(expected), "Missing switch state observations"
    for item, (label, checked) in zip(switches, expected):
        proof = item["switchProof"]; nodes = item["focusedSubtree"]; parent = nodes[0]
        assert proof["label"] == label and proof["checked"] is checked and item["expectedContent"] == [label]
        assert parent["package"] == PACKAGE and all(parent[key] is True for key in ("visible", "accessibilityFocused", "enabled", "clickable", "checkable"))
        assert parent["editable"] is False and parent["checked"] is checked
        assert all(item[key] == parent[key] for key in ("package", "visible", "accessibilityFocused"))
        rectangle = [int(value) for value in parent["bounds"].split()]
        assert len(rectangle) == 4 and rectangle[0] < rectangle[2] and rectangle[1] < rectangle[3]
        if parent["class"] == "android.widget.Switch":
            kind, index = "native-class", 0
        else:
            assert parent["class"] == "android.view.View"
            proxies = [i for i, node in enumerate(nodes[1:], 1) if node.get("role") == "Switch"]
            assert len(proxies) == 1, "Switch needs exactly one native role proxy"
            index = proxies[0]; proxy = nodes[index]
            assert proxy["parent"] == 0 and proxy["depth"] == 1 and proxy["window"] == parent["window"] and proxy["bounds"] == parent["bounds"]
            assert proxy["package"] == PACKAGE and proxy["class"] == "android.view.View" and proxy["visible"] is True and proxy["enabled"] is True
            assert all(proxy[key] is False for key in ("clickable", "checkable", "editable", "checked"))
            assert not any(node["parent"] == index for node in nodes[1:]), "Switch role proxy is not a leaf"
            kind = "direct-role-proxy"
        assert proof["kind"] == kind and type(proof["proxyIndex"]) is int and proof["proxyIndex"] == index


def shortcut(code, control=False):
    script = shortcut_script(code, control)
    primary, errors = None, []
    try:
        # One checked transaction bounds host round trips; never replay uncertain delivery.
        adb("shell", "-T", "sh", data=script)
    except BaseException as error:
        primary = error
    finally:
        if primary is not None:
            attempt(errors, "emergency release shortcut", lambda: key(code, 0))
            attempt(errors, "emergency release Alt", lambda: key(56, 0))
            if control:
                attempt(errors, "emergency release Ctrl", lambda: key(29, 0))
    if primary is not None:
        if errors:
            primary.add_note("; ".join(errors))
        raise primary
    if errors:
        raise RuntimeError("; ".join(errors))


def finish_instrumentation(process, errors):
    if process is None:
        return {"forcedStopFallback": False, "restorationStatus": "not_started"}
    result = {"forcedStopFallback": False, "restorationStatus": "awaiting_native_guard"}
    if process.poll() is None:
        try:
            # Native key-ack timeout is45s; retain the incoming60s natural-finally budget.
            process.wait(timeout=60)
        except subprocess.TimeoutExpired:
            result.update(forcedStopFallback=True, restorationStatus="unverified_forced_stop")
            errors.append("Native rollback deadline expired; forced stop cannot prove restoration")
            attempt(errors, "stop selected QA app after restoration deadline",
                    lambda: adb("shell", "am", "force-stop", PACKAGE))
            attempt(errors, "terminate owned adb", process.terminate)
    attempt(errors, "wait owned adb", lambda: process.wait(timeout=10))
    return result


def restoration_verified(guard, preimage, run_id):
    return (isinstance(guard, dict) and isinstance(preimage, dict)
            and preimage.get("runId") == run_id and guard.get("walletUnchanged") is True
            and isinstance(guard.get("before"), str)
            and re.fullmatch(r"[0-9a-f]{64}", guard["before"]) is not None
            and guard["before"] == guard.get("after") == preimage.get("fingerprint"))


def finish_recurring_instrumentation(process, errors):
    returncode = process.poll()
    if returncode is not None:
        if type(returncode) is not int:
            raise RuntimeError("Recurring host completion is unknown; outer recovery required")
        return False
    try:
        returncode = process.wait(timeout=60)
    except subprocess.TimeoutExpired:
        errors.append("Recurring native phase pending after bounded wait; retain durable checkpoint and offline state for outer AM/exact-wallet recovery; no stop requested")
        return True
    if type(returncode) is not int:
        raise RuntimeError("Recurring host completion is unknown; outer recovery required")
    return False


def main():
    global SERIAL, AVD, DEVICE, ADB_ENV
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output-dir", type=pathlib.Path)
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--serial")
    parser.add_argument("--avd", choices=[AVD, "SaldoVault_Credit_API36", "SaldoVault_Accounts_API36", "SaldoVault_FirstLaunch_API36", "SaldoVault_Languages_API36", "SaldoVault_CompactEntry_API36", "SaldoVault_Categories_API36", "SaldoVault_Accessibility_API36", "SaldoVault_FX_API36_20261028", "SaldoVault_Budgets_API36_20261029", "SaldoVault_UX01_Audit_API36", "SaldoVault_Recurring_API36"])
    parser.add_argument("--phase", choices=METHODS, default="settings")
    parser.add_argument("--device", default=DEVICE)
    parser.add_argument("--adb-server-port",type=int,help="Existing owned loopback server; caller owns its startup/connect/cleanup")
    args = parser.parse_args()
    SERIAL = args.serial if args.serial is not None else ("emulator-18710" if args.phase in COMPACT_PHASES else "emulator-18820" if args.phase == "recurring" else "emulator-18586" if args.phase == "accounts" else SERIAL)
    AVD = args.avd if args.avd is not None else ("SaldoVault_CompactEntry_API36" if args.phase in COMPACT_PHASES else "SaldoVault_Recurring_API36" if args.phase == "recurring" else "SaldoVault_Accounts_API36" if args.phase == "accounts" else AVD)
    DEVICE = args.device
    try:
        event = device_event(DEVICE)
        ADB_ENV = server_environment(args.adb_server_port)
        phase_binding(args.phase, AVD, SERIAL, args.adb_server_port is not None)
    except ValueError as error:
        parser.error(str(error))
    if args.adb_server_port is not None:
        if not loopback_endpoint(SERIAL):
            parser.error("An owned server requires an explicit127.0.0.1:ADB_PORT emulator endpoint")
    elif not SERIAL.startswith("emulator-") or not SERIAL[9:].isdigit():
        parser.error("Use an explicit emulator serial; loopback endpoints require --adb-server-port")
    compact_statistics = args.phase == "accessibility-statistics" and AVD == "SaldoVault_CompactEntry_API36"
    if args.self_test:
        assert METHODS["categories"] == "categorySearchDisclosureAndCancelUseActualTalkBackKeyboardInFourModes"
        assert set(METHODS) == {"settings", "credit", "accounts", "first-launch", "languages", "categories", "recurring", *COMPACT_PHASES, 'budgets', 'accessibility-rates', 'accessibility-statistics', 'fx', 'accessibility', 'accessibility-focus', 'accessibility-dialogs', 'accessibility-secondary-dialogs'}
        assert METHODS["accessibility-statistics"] == "statisticsBodyAndFiltersUseActualReaderInFourModes"
        phase_binding("categories", "SaldoVault_Categories_API36", "emulator-18640", False)
        assert request_key({"runId": "r", "sequence": 1, "key": 22}, "r", 0) == 106
        assert request_key({"runId": "r", "sequence": 2, "key": 66}, "r", 1) == 28
        assert request_key({"runId": "r", "sequence": 3, "key": 21}, "r", 2) == 105
        assert request_key({"runId": "r", "sequence": 3, "key": 21, "control": True}, "r", 2) == 105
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
        assert device_event("/dev/input/event13") == "event13"
        for invalid in ("/dev/input/event13;id", "event13", "/dev/input/event-1", "/dev/input/event13/../event0"):
            try:
                device_event(invalid)
            except ValueError:
                pass
            else:
                raise AssertionError("Invalid device accepted")
        verify_identity(AVD.encode() + b"\n")
        for invalid in (b"", b"Other", AVD.encode() + b"-other", AVD.encode() + b"\nOK"):
            try:
                verify_identity(invalid)
            except RuntimeError:
                pass
            else:
                raise AssertionError("Invalid AVD identity accepted")
        for failure in (subprocess.TimeoutExpired(["identity"],15), subprocess.CalledProcessError(1,["identity"])):
            with patch(__name__ + ".subprocess.run", side_effect=failure) as blocked:
                try:
                    adb("shell", "id")
                except type(failure):
                    pass
                else:
                    raise AssertionError("Failed identity permitted a device operation")
                assert blocked.call_count == (2 if isinstance(failure, subprocess.TimeoutExpired) else 1)
                assert all(call.args[0][-2:] == ["getprop", "ro.boot.qemu.avd_name"] for call in blocked.call_args_list)
        assert server_environment(None) is None
        original_environment=os.environ.copy();private_environment=server_environment(5043)
        assert private_environment["ADB_SERVER_SOCKET"] == "tcp:127.0.0.1:5043" and os.environ == original_environment
        assert loopback_endpoint("127.0.0.1:18711")
        assert not any(loopback_endpoint(value) for value in ("192.168.0.1:18711","127.0.0.1:0","127.0.0.1:65536","127.0.0.1:18711;id"))
        for invalid in (0,5037,65536):
            try:
                server_environment(invalid)
            except ValueError:
                pass
            else:
                raise AssertionError("Unowned/global server port accepted")
        command=[str(ADB),"-s",SERIAL,"shell","sendevent",DEVICE,"0","0","0"]
        failed=subprocess.CompletedProcess(command,1,b"partial stdout",b"retained device error")
        with patch(__name__+".subprocess.run",side_effect=[subprocess.CompletedProcess([],0,AVD.encode()),failed]), patch(__name__+".time.monotonic",side_effect=[10,10.1,10.2,31.6]):
            try:
                adb("shell","sendevent",DEVICE,"0","0","0")
            except subprocess.CalledProcessError as error:
                assert error.cmd==command and error.returncode==1 and error.stdout==b"partial stdout" and error.stderr==b"retained device error"
                note=json.loads(error.__notes__[-1]);assert note["stderr"]=="retained device error" and note["stdout"]=="partial stdout" and note["elapsedMs"]==21400
            else:
                raise AssertionError("Command failure was hidden")
        timeout=subprocess.TimeoutExpired(command,30,output=b"partial",stderr=b"transport interrupted")
        with patch(__name__+".subprocess.run",side_effect=[subprocess.CompletedProcess([],0,AVD.encode()),timeout]):
            try:
                adb("shell","probe")
            except subprocess.TimeoutExpired as error:
                assert error is timeout and "transport interrupted" in error.__notes__[-1]
            else:
                raise AssertionError("Timeout was replaced or hidden")
        with patch(__name__+".subprocess.run",side_effect=[subprocess.CompletedProcess([],0,AVD.encode()),subprocess.CompletedProcess([],1,b"cat: missing: No such file or directory",b"")]) as missing:
            assert adb("exec-out","run-as",PACKAGE,"cat","missing",missing_ok=True)==b""
            assert all(call.kwargs["env"] is ADB_ENV for call in missing.call_args_list)
        with patch(__name__+".subprocess.run",side_effect=[subprocess.CompletedProcess([],0,AVD.encode()),subprocess.CompletedProcess([],0,b"No such file",b"")]):
            assert adb("exec-out","run-as",PACKAGE,"cat","present",missing_ok=True)==b"No such file"
        diagnostic = b"cat: missing: No such file or directory\n"
        for probe, expected in ((subprocess.CompletedProcess([],1,b"ls: missing: No such file or directory\n",b""),b""),
                                (subprocess.CompletedProcess([],0,b"missing\n",b""),diagnostic),
                                (subprocess.CompletedProcess([],0,b"",b""),diagnostic)):
            with patch(__name__+".subprocess.run",side_effect=[subprocess.CompletedProcess([],0,AVD.encode()),subprocess.CompletedProcess([],0,diagnostic,b""),subprocess.CompletedProcess([],0,AVD.encode()),probe]) as checked:
                assert adb("exec-out","run-as",PACKAGE,"cat","missing",missing_ok=True)==expected
                assert checked.call_args_list[-1].args[0][-5:]==["shell","run-as",PACKAGE,"ls","missing"]
        with patch(__name__+".subprocess.run",side_effect=[subprocess.CompletedProcess([],0,AVD.encode()),subprocess.CompletedProcess([],0,diagnostic,b""),subprocess.CompletedProcess([],0,AVD.encode()),subprocess.CompletedProcess([],1,b"",b"Permission denied")]):
            try:
                adb("exec-out","run-as",PACKAGE,"cat","missing",missing_ok=True)
            except subprocess.CalledProcessError as error:
                assert error.stderr==b"Permission denied"
            else:
                raise AssertionError("Optional-file probe hid a permission failure")
        def chunk(kind,data):
            return struct.pack(">I",len(data))+kind+data+struct.pack(">I",zlib.crc32(kind+data))
        png=b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",1,1,8,6,0,0,0))+chunk(b"IDAT",zlib.compress(b"\x00\x00\x00\x00\xff"))+chunk(b"IEND",b"")
        validate_png(png)
        for invalid in (b"cat: missing: No such file",png[:24],png[:-12],png[:29]+b"bad!"+png[33:]):
            try:
                validate_png(invalid)
            except ValueError:
                pass
            else:
                raise AssertionError("Invalid PNG original accepted")
        process=Mock();process.poll.return_value=None
        with patch(__name__ + ".adb") as stop:
            errors=[];completion=finish_instrumentation(process,errors)
            assert not errors and not completion["forcedStopFallback"] and not stop.called and not process.terminate.called
            assert process.wait.call_args_list[0].kwargs == {"timeout":60}
        process=Mock();process.poll.return_value=None;process.wait.side_effect=[subprocess.TimeoutExpired(["instrumentation"],45),0]
        with patch(__name__ + ".adb") as stop:
            errors=[];completion=finish_instrumentation(process,errors)
            assert completion == {"forcedStopFallback":True,"restorationStatus":"unverified_forced_stop"}
            assert len(errors) == 1 and "cannot prove restoration" in errors[0] and process.terminate.called
            stop.assert_called_once_with("shell","am","force-stop",PACKAGE)
        process=Mock();process.poll.return_value=0
        with patch(__name__ + ".adb") as stop:
            errors=[];assert not finish_instrumentation(process,errors)["forcedStopFallback"]
            assert process.wait.call_args.kwargs == {"timeout":10} and not stop.called
        with patch(__name__ + ".adb") as stop:
            errors=[];assert finish_instrumentation(None,errors)["restorationStatus"] == "not_started" and not stop.called
        process=Mock();process.poll.return_value=None;process.wait.side_effect=[subprocess.TimeoutExpired(["instrumentation"],45),0]
        with patch(__name__ + ".adb", side_effect=OSError("scoped stop unavailable")):
            errors=[];completion=finish_instrumentation(process,errors)
            assert completion["forcedStopFallback"] and completion["restorationStatus"] == "unverified_forced_stop"
            assert len(errors)==2 and "cannot prove restoration" in errors[0] and "scoped stop unavailable" in errors[1] and process.terminate.called
        preimage = {"runId":"r", "fingerprint":"a"*64}
        guard = {"walletUnchanged":True, "before":"a"*64, "after":"a"*64}
        assert restoration_verified(guard, preimage, "r")
        assert not restoration_verified(guard, preimage, "old")
        for invalid in ({"walletUnchanged":True}, dict(guard, after="b"*64), dict(guard, walletUnchanged="true")):
            assert not restoration_verified(invalid, preimage, "r")
        for code,control in ((28,False),(105,False),(106,False),(105,True)):
            with patch(__name__+".adb") as batch, patch(__name__+".key") as emergency:
                shortcut(code,control)
                batch.assert_called_once_with("shell","-T","sh",data=shortcut_script(code,control));assert not emergency.called
                release,body=batch.call_args.kwargs["data"].decode("ascii").split("trap release EXIT\n",1)
                pattern=rf"sendevent {re.escape(DEVICE)} 1 ([0-9]+) ([01]) && sendevent {re.escape(DEVICE)} 0 0 0"
                assert [(int(c),int(v)) for c,v in re.findall(pattern,body)] == ([(29,1)] if control else [])+[(56,1),(code,1)]
                assert [(int(c),int(v)) for c,v in re.findall(pattern,release)] == [(code,0),(56,0)]+([(29,0)] if control else [])
                assert body.count("|| exit $?")==2+int(control) and "primary_status=$?" in release and 'exit "$primary_status"' in release
                assert all(f"trap 'exit {status}' {signal}" in body for status,signal in ((129,"HUP"),(130,"INT"),(143,"TERM")))
        for code,control in ((28,True),(1,False),(True,False),("106",False),(106,1)):
            with patch(__name__+".adb") as blocked,patch(__name__+".key") as emergency:
                try:
                    shortcut(code,control)
                except ValueError:
                    pass
                else:
                    raise AssertionError("Invalid fixed hardware shortcut accepted")
                assert not blocked.called and not emergency.called
        for code,control in ((106,False),(105,True),(106,True)):
            calls=[];primary_error=subprocess.CalledProcessError(1,["owned-batch"],output=b"partial",stderr=b"write failed")
            primary_error.add_note("retained primary diagnostics")
            def failing_release(released,value):
                calls.append((released,value));assert value==0
                if released!=56:
                    raise OSError("secondary release failure")
            with patch(__name__+".adb",side_effect=primary_error) as batch,patch(__name__+".key",failing_release):
                try:
                    shortcut(code,control)
                except subprocess.CalledProcessError as error:
                    assert error is primary_error and error.stdout==b"partial" and error.stderr==b"write failed"
                    assert error.__notes__[0]=="retained primary diagnostics" and "secondary release failure" in error.__notes__[-1]
                else:
                    raise AssertionError("Primary hardware failure was replaced")
                assert batch.call_count==1
            assert calls==[(code,0),(56,0)]+([(29,0)] if control else [])
        for phase in COMPACT_PHASES:
            phase_binding(phase,"SaldoVault_CompactEntry_API36","emulator-18710",False)
            phase_binding(phase,"SaldoVault_CompactEntry_API36","127.0.0.1:18711",True)
            assert len(compact_original_names(phase)) == (20 if phase == "compact-rates" else 4)
        phase_binding("settings","SaldoVault_QA_API36","emulator-18556",False)
        phase_binding("accessibility-statistics","SaldoVault_CompactEntry_API36","emulator-18710",False)
        phase_binding("accessibility-statistics","SaldoVault_CompactEntry_API36","127.0.0.1:18711",True)
        phase_binding("accessibility-statistics","SaldoVault_UX01_Audit_API36","emulator-18800",False)
        for phase,avd,serial,owned in (("compact-privacy","SaldoVault_QA_API36","emulator-18710",False),
                ("settings","SaldoVault_CompactEntry_API36","emulator-18710",False),
                ("accessibility-statistics","SaldoVault_CompactEntry_API36","emulator-18556",False),
                ("accessibility-statistics","SaldoVault_CompactEntry_API36","127.0.0.1:18711",False),
                ("accessibility-statistics","SaldoVault_CompactEntry_API36","remote:18711",True),
                ("compact-privacy","SaldoVault_CompactEntry_API36","emulator-18556",False),
                ("compact-privacy","SaldoVault_CompactEntry_API36","127.0.0.1:18711",False),
                ("compact-privacy","SaldoVault_CompactEntry_API36","remote:18711",True)):
            try:
                phase_binding(phase,avd,serial,owned)
            except ValueError:
                pass
            else:
                raise AssertionError("Unowned compact phase binding accepted")
        assert compact_original_names("compact-privacy") == [f"{language}-{theme}-before-hide" for language in ("en","ar") for theme in ("dark","light")]
        assert compact_original_names("compact") == [f"{language}-{theme}-save" for language in ("en","ar") for theme in ("dark","light")]
        privacy=[dict(language=language,theme=theme,readerEnabled=True,headerCheckableAndNamed=True,hiddenTreeMasked=True,
            hiddenFlagSecure=True,addGateReachedByKeyboard=True,gateClosedByKeyboard=True,addFocusRestored=True,
            speakReachedByKeyboard=True,startReadWithoutActivation=True,stopReadWithoutActivation=True,rawVoiceWidgetsAbsent=True,
            shownAgainByKeyboard=True,financialAndUnownedRowsUnchanged=True,focusMoves=1,
            hiddenCheckedState={"checkable":True,"checked":True},startState={"enabled":True},stopState={"enabled":False})
            for language in ("en","ar") for theme in ("dark","light")]
        assert privacy_results_valid(privacy)
        assert not privacy_results_valid(privacy[:3]) and not privacy_results_valid([None]*4)
        for field,value in (("saveReachedWithoutActivation",True),("hiddenTreeMasked",False),("stopState",{"enabled":True}),
                ("hiddenCheckedState",{"checkable":True,"checked":False}),("startState",None),("focusMoves",True)):
            invalid=[dict(r) for r in privacy]
            if field=="saveReachedWithoutActivation":
                invalid[0].pop("startReadWithoutActivation")
            invalid[0][field]=value
            assert not privacy_results_valid(invalid)
        # Incoming F02 controls, exercised against the merged atomic delivery and rollback grace.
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
                    raise AssertionError("Failed identity query permitted an operation")
                assert blocked.call_count == (2 if isinstance(failure, subprocess.TimeoutExpired) else 1)
                assert all(call.args[0][-2:] == ["getprop", "ro.boot.qemu.avd_name"] for call in blocked.call_args_list)
        with patch(__name__ + ".subprocess.run", side_effect=[subprocess.TimeoutExpired(["identity"], 15),
                subprocess.CompletedProcess([], 0, AVD.encode()), subprocess.CompletedProcess([], 0, b"probe")]) as recovered:
            assert adb("shell", "id") == b"probe" and recovered.call_count == 3
        with patch(__name__ + ".subprocess.run", return_value=subprocess.CompletedProcess([], 0, b"Other_AVD")) as blocked:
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
        process=Mock();process.poll.return_value=None
        with patch(__name__ + ".adb") as stop:
            errors=[];finish_instrumentation(process,errors)
            assert not errors and not stop.called and not process.terminate.called
            assert process.wait.call_args_list[0].kwargs == {"timeout": 60}
        process=Mock();process.poll.return_value=None
        process.wait.side_effect=[subprocess.TimeoutExpired(["instrumentation"],45),0]
        with patch(__name__ + ".adb") as stop:
            errors=[];finish_instrumentation(process,errors)
            assert len(errors) == 1 and "cannot prove restoration" in errors[0] and process.terminate.called
            stop.assert_called_once_with("shell","am","force-stop",PACKAGE)
        process = Mock(); process.poll.return_value = None
        errors = []
        with patch(__name__ + ".adb") as transport:
            finish_instrumentation(process, errors)
            transport.assert_not_called()
        assert process.wait.call_args_list[0].kwargs == {"timeout": 60}
        assert process.wait.call_args_list[-1].kwargs == {"timeout": 10}
        assert not errors
        process = Mock(); process.poll.return_value = None
        process.wait.side_effect = [subprocess.TimeoutExpired("native", 45), 0]
        with patch(__name__ + ".adb") as transport:
            finish_instrumentation(process, errors)
            transport.assert_called_once_with("shell", "am", "force-stop", PACKAGE)
        process.terminate.assert_called_once()
        assert len(errors) == 1 and "cannot prove restoration" in errors[0]
        calls = []
        def failing_key(code, value):
            calls.append((code, value))
            if value:
                raise ValueError("primary down failure")
            if code != 56:
                raise OSError("secondary release failure")
        with patch(__name__ + ".key", failing_key), patch(__name__ + ".adb", side_effect=ValueError("primary down failure")):
            try:
                shortcut(106)
            except ValueError as error:
                assert str(error) == "primary down failure"
                assert "secondary release failure" in error.__notes__[0]
            else:
                raise AssertionError("Primary failure lost")
        assert calls == [(106, 0), (56, 0)]
        calls.clear()
        with patch(__name__ + ".key", failing_key), patch(__name__ + ".adb", side_effect=ValueError("primary down failure")):
            try:
                shortcut(105, control=True)
            except ValueError as error:
                assert str(error) == "primary down failure"
                assert "secondary release failure" in error.__notes__[0]
            else:
                raise AssertionError("Ctrl shortcut primary failure lost")
        assert calls == [(105, 0), (56, 0), (29, 0)]
        assert METHODS["languages"] == "mixedRecordsAmountsAndChartUseActualTalkBackOrder"
        # New phase only: all preceding eight-phase controls are retained.
        import copy
        assert len(METHODS) == 18 and len(set(METHODS.values())) == 18
        assert compact_original_names("compact-rates") == [f"{language}-{theme}-{stage}" for language in ("en","ar") for theme in ("dark","light") for stage in ("actual-missing","actual-currency","copied-fresh","copied-stale","copied-fallback")]
        phase_binding("compact-rates", "SaldoVault_CompactEntry_API36", "emulator-18710", False)
        for avd,serial,owned in (("SaldoVault_QA_API36","emulator-18710",False),("SaldoVault_CompactEntry_API36","emulator-18556",False),("SaldoVault_CompactEntry_API36","127.0.0.1:18711",False)):
            try:
                phase_binding("compact-rates",avd,serial,owned)
            except ValueError:
                pass
            else:
                raise AssertionError("Unowned rates phase accepted")
        currency=dict(optionsRead=True,egpSelected=True,closedByKeyboard=True,originFocusRestored=True)
        disabled=dict(enabled=False,visible=True,children=[{"class":"android.widget.Button"}])
        enabled=dict(enabled=True,visible=True,children=[{"class":"android.widget.Button"}])
        quotes=[dict(kind=kind,currency=currency,captionsRead=True,mainCurrencyRead=True,providerCorrect=True,effectiveAndSavedRead=True,staleStateCorrect=True,attributionCorrect=True,refreshReadWithoutActivation=True,busyDisabledState=disabled if kind=="fresh" else None,reenabledState=enabled if kind=="fresh" else None) for kind in ("fresh","stale","fallback")]
        route=dict(accountsEntry=True,missingSnapshotRead=True,currency=currency,refreshReadWithoutActivation=True,accountsToolbarBack=True,moreEntry=True,moreToolbarBack=True,systemBackTested=False)
        rates=[dict(language=language,theme=theme,fontScale=1,readerEnabled=True,actualRoute=route,copiedQuotes=quotes,financialAndUnownedRowsUnchanged=True,modeFingerprint="0"*64,focusMoves=10,droppedEvents=0) for language in ("en","ar") for theme in ("dark","light")]
        assert rates_results_valid(rates,1)
        large=copy.deepcopy(rates)
        for row in large:
            row["fontScale"]=2
        assert rates_results_valid(large,2) and not rates_results_valid(large,1)
        for mutate in (lambda r:r.pop(),lambda r:r[0].update(fontScale=True),lambda r:r[0].update(focusMoves=True),lambda r:r[0].update(droppedEvents=1),lambda r:r[0]["actualRoute"].update(moreToolbarBack=False),lambda r:r[0]["actualRoute"]["currency"].update(originFocusRestored=False),lambda r:r[0]["copiedQuotes"].pop(),lambda r:r[0]["copiedQuotes"][0].update(effectiveAndSavedRead=False),lambda r:r[0]["copiedQuotes"][0]["busyDisabledState"].update(enabled=True),lambda r:r[0].update(financialAndUnownedRowsUnchanged=False)):
            invalid=copy.deepcopy(rates);mutate(invalid);assert not rates_results_valid(invalid,1)
        requests=[dict(runId="r",sequence=i+1,key=key,control=control) for i,(key,control) in enumerate(((21,True),(22,False),(66,False)))]
        lines=[]
        for request in requests:
            pressed=(["KEY_LEFTCTRL"] if request["control"] else [])+["KEY_LEFTALT",{21:"KEY_LEFT",22:"KEY_RIGHT",66:"KEY_ENTER"}[request["key"]]]
            for key_name,direction in [(k,"DOWN") for k in pressed]+[(k,"UP") for k in reversed(pressed)]:
                lines += [f"[ 1.000001] EV_KEY {key_name} {direction}","[ 1.000001] EV_SYN SYN_REPORT 00000000"]
        kernel="\n".join(lines)
        assert rates_kernel_valid(kernel,requests,"r")
        reordered=kernel.replace("KEY_RIGHT","KEY_SWAP").replace("KEY_ENTER","KEY_RIGHT").replace("KEY_SWAP","KEY_ENTER")
        assert sorted(reordered.splitlines())==sorted(kernel.splitlines())
        assert not rates_kernel_valid(reordered,requests,"r"), "Same-count reordered shortcuts accepted"
        for invalid in (kernel.replace("KEY_RIGHT DOWN","KEY_ENTER DOWN"),kernel.replace("EV_SYN SYN_REPORT 00000000","EV_SYN SYN_DROPPED 00000000",1),kernel+"\n[ 1.0] EV_KEY KEY_ENTER DOWN",kernel.replace("KEY_ENTER UP","KEY_ENTER DOWN"),"\n".join(lines[1:])):
            assert not rates_kernel_valid(invalid,requests,"r")
        assert not rates_kernel_valid(kernel,requests,"old")
        native={"dropped":0,"events":[{"type":32768,"source":"actual-native-node","sequence":2}]}
        trace=[{"kind":"advance","stage":"en-dark-copied-fresh","sequence":2,"focus":{"visible":True},"window":{"sequence":2,"stage":"en-dark-copied-fresh","complete":True,"imeClear":True,"nativeFocused":True,"nativeActive":True,"package":PACKAGE,"dialogScoped":False,"activityFocused":True,"flagSecure":False}}]
        assert rates_trace_valid(trace,native,requests)
        for field,value in (("nativeActive",False),("complete",False),("activityFocused",False),("package","other"),("flagSecure",True),("sequence",1),("stage","wrong"),("dialogScoped",None)):
            invalid=copy.deepcopy(trace);invalid[0]["window"][field]=value;assert not rates_trace_valid(invalid,native,requests)
        assert not rates_trace_valid(trace,{"dropped":0,"events":[]},requests)
        invalid=copy.deepcopy(trace);invalid[0]["window"].update(dialogScoped=True,activityFocused=False,nativeDialogContentMatches=True);assert rates_trace_valid(invalid,native,requests)
        invalid[0]["window"]["nativeDialogContentMatches"]=False;assert not rates_trace_valid(invalid,native,requests)
        assert "key" not in main.__code__.co_cellvars + main.__code__.co_varnames, "Self-test bindings shadow the runtime key-release helper"
        assert METHODS["fx"] == "fxReportingCurrencyAndBackUseActualTalkBackKeyboardInFourModes"
        assert {k for k in METHODS if k.startswith("accessibility")} == {"accessibility", "accessibility-focus", "accessibility-rates", "accessibility-statistics", "accessibility-dialogs", "accessibility-secondary-dialogs"}
        for already_finished in (True, False):
            native = Mock();native.poll.return_value = 0 if already_finished else None;native.wait.return_value = 0
            errors = []
            with patch(__name__ + ".adb") as transport:
                assert finish_recurring_instrumentation(native, errors) is False
                transport.assert_not_called()
            assert not errors
            native.terminate.assert_not_called()
            if already_finished:
                native.wait.assert_not_called()
            else:
                native.wait.assert_called_once_with(timeout=60)
        import ast
        import hashlib
        source = pathlib.Path(__file__).read_text(encoding="utf-8")
        legacy = next(node for node in ast.parse(source).body if isinstance(node, ast.FunctionDef) and node.name == "finish_instrumentation")
        assert hashlib.sha256(ast.get_source_segment(source, legacy).encode()).hexdigest() == "cbef7dc5b6575d6867e0a9b156b53fddfcf5b6e6aef14f87ba43680373a51c4d"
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
            assert transport.call_args.args[2] == "sh"
            script=transport.call_args.kwargs["data"].decode("ascii")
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
        import tempfile
        def chunk(kind, payload):
            return struct.pack(">I", len(payload)) + kind + payload + struct.pack(">I", zlib.crc32(kind + payload))
        png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 1, 1, 8, 6, 0, 0, 0))
               + chunk(b"IDAT", zlib.compress(b"\0\0\0\0\xff")) + chunk(b"IEND", b""))
        with tempfile.TemporaryDirectory() as folder, patch(__name__ + ".guard_boot_identity") as boot_guard:
            destination = pathlib.Path(folder)
            remote = "files/qa03-probe-failure.png"
            listing = f"-rw------- 1 u0_a123 u0_a123 123 2026-10-29 12:00 {remote}\n".encode()
            present = subprocess.CompletedProcess([], 0, listing, b"")
            missing = f"ls: {remote}: No such file or directory\n".encode()
            ambiguous = f"cat: {remote}: No such file or directory\n".encode()
            with patch(__name__ + ".subprocess.run", return_value=present) as probe, patch(__name__ + ".adb", return_value=png) as read:
                assert export_failure_image("probe", destination)
                assert (destination / "qa03-probe-failure.png").read_bytes() == png
                boot_guard.assert_called_once()
                assert probe.call_args.args[0] == [str(ADB), "-s", SERIAL, "shell", "-T", "run-as", PACKAGE, "ls", "-ld", remote]
                assert probe.call_args.kwargs["env"] is ADB_ENV
                read.assert_called_once_with("exec-out", "run-as", PACKAGE, "cat", remote)
            for stdout, stderr in ((missing, b""), (b"", missing), (b"", missing.replace(b"\n", b"\r\n"))):
                with patch(__name__ + ".subprocess.run", return_value=subprocess.CompletedProcess([], 1, stdout, stderr)), patch(__name__ + ".adb", return_value=ambiguous) as read:
                    assert not export_failure_image("probe", destination)
                    read.assert_not_called()
                    proof = json.loads((destination / "failure-image-probe.json").read_text(encoding="utf-8"))
                    assert proof["exitCode"] == 1 and bytes.fromhex(proof["stdoutHex"]) == stdout and bytes.fromhex(proof["stderrHex"]) == stderr
            for malformed in (b"", ambiguous, b"not an image", png[:-1], png[:20] + b"broken" + png[26:]):
                with patch(__name__ + ".subprocess.run", return_value=present), patch(__name__ + ".adb", return_value=malformed):
                    try:
                        export_failure_image("probe", destination)
                    except ValueError:
                        assert (destination / "qa03-probe-failure.png").read_bytes() == malformed
                        proof = json.loads((destination / "failure-image-probe.json").read_text(encoding="utf-8"))
                        assert proof["exitCode"] == 0 and bytes.fromhex(proof["stdoutHex"]) == listing and not proof["stderrHex"]
                    else:
                        raise AssertionError("Malformed failure PNG accepted")
            for status, stdout, stderr in ((1, b"", b"Permission denied\n"), (2, b"", missing), (127, b"", b"unknown status\n"),
                                           (1, b"", missing.replace(b"qa03-probe", b"qa03-other")), (1, b" ", missing)):
                with patch(__name__ + ".subprocess.run", return_value=subprocess.CompletedProcess([], status, stdout, stderr)), patch(__name__ + ".adb") as read:
                    try:
                        export_failure_image("probe", destination)
                    except subprocess.CalledProcessError as error:
                        assert error.returncode == status and error.stdout == stdout and error.stderr == stderr
                        assert error.__notes__ == [(stdout + stderr).decode("utf-8", errors="backslashreplace")]
                        proof = json.loads((destination / "failure-image-probe.json").read_text(encoding="utf-8"))
                        assert proof["exitCode"] == status and bytes.fromhex(proof["stdoutHex"]) == stdout and bytes.fromhex(proof["stderrHex"]) == stderr
                        read.assert_not_called()
                    else:
                        raise AssertionError("Unproven file absence accepted")
            for unknown in (b"", listing.replace(b"-rw-------", b"drwx------"), listing.replace(b"-rw-------", b"lrwx------"), listing.replace(remote.encode(), b"files/other.png")):
                with patch(__name__ + ".subprocess.run", return_value=subprocess.CompletedProcess([], 0, unknown, b"")), patch(__name__ + ".adb") as read:
                    try:
                        export_failure_image("probe", destination)
                    except ValueError:
                        read.assert_not_called()
                    else:
                        raise AssertionError("Unknown or non-regular file probe accepted")
            with patch(__name__ + ".subprocess.run", side_effect=subprocess.TimeoutExpired("probe", 30, output=b"partial", stderr=b"timeout")), patch(__name__ + ".adb") as read:
                try:
                    export_failure_image("probe", destination)
                except subprocess.TimeoutExpired:
                    proof = json.loads((destination / "failure-image-probe.json").read_text(encoding="utf-8"))
                    assert proof["timedOut"] and proof["exitCode"] is None and bytes.fromhex(proof["stdoutHex"]) == b"partial"
                    read.assert_not_called()
                else:
                    raise AssertionError("Probe timeout swallowed")
            with patch(__name__ + ".guard_boot_identity", side_effect=RuntimeError("wrong AVD")), patch(__name__ + ".subprocess.run") as probe:
                try:
                    export_failure_image("probe", destination)
                except RuntimeError:
                    probe.assert_not_called()
                else:
                    raise AssertionError("Probe bypassed the boot identity guard")
        assert "key" not in main.__code__.co_varnames and "key" not in main.__code__.co_cellvars
        import copy
        def focused(values):
            root = {"text": None, "description": None, "hint": None, "state": None, "error": None,
                    "class": "android.widget.EditText", "role": None, "window": 7, "bounds": "0 0 200 60",
                    "enabled": True, "clickable": True, "editable": True, "checkable": False,
                    "checked": False, "selected": False, "parent": -1, "depth": 0}
            children = [dict(root, parent=0, depth=1, text=value, editable=False) for value in values]
            return dict(root, native="focused-root-identity", focusedSubtree=[root, *children],
                        subtreeComplete=True, expectedContent=list(values))
        retained = focused(["Actual installment paid · EGP", "75.00"])
        validate_focused_observation(retained, True)
        controls = []
        for field, value in (("focusedSubtree", []), ("subtreeComplete", False), ("expectedContent", ["75"]),
                             ("expectedContent", ["75.01"]), ("window", 8)):
            malformed = copy.deepcopy(retained);malformed[field] = value;controls.append(malformed)
        outside = copy.deepcopy(retained);outside["focusedSubtree"].pop();outside["wholePageText"] = "75.00";controls.append(outside)
        foreign = copy.deepcopy(retained);foreign["focusedSubtree"][1]["window"] = 8;controls.append(foreign)
        oversized = focused([str(value) for value in range(128)]);controls.append(oversized)
        for malformed in controls:
            try:
                validate_focused_observation(malformed, True)
            except AssertionError:
                pass
            else:
                raise AssertionError("Incomplete, foreign or non-exact focused evidence accepted")
        for language in ("en", "ar"):
            ar = language == "ar"
            values = [("المبلغ المسدد من القسط · EGP" if ar else "Actual installment paid · EGP", "75.00"),
                      ("الفائدة الفعلية · EGP" if ar else "Actual interest · EGP", "0"),
                      ("الرسوم الفعلية · EGP" if ar else "Actual fees · EGP", "0")]
            values += [(value,) for value in ["سداد جزئي · متأخر" if ar else "Partially paid · overdue",
                       ("المتبقي: " if ar else "Remaining: ") + "\u206675 EGP\u2069",
                       ("إجمالي النقد المسدد: " if ar else "Total cash paid: ") + "\u206675 EGP\u2069",
                       "مطابقة مصروف بنكي" if ar else "Match a bank expense",
                       "خيارات الجدول المتقدمة" if ar else "Advanced schedule", "موسع" if ar else "Expanded",
                       "سبب التصحيح" if ar else "Correction reason",
                       "اكتب سبب التصحيح، حتى ٥٠٠ حرف." if ar else "Enter a correction reason, up to 500 characters."]]
            proof = {"language": language, "observations": [focused(value) for value in values]}
            separate = "هذه معاملة أخرى مستقلة" if ar else "This was a separate payment"
            pause = "تجهيز الاستحقاقات القادمة" if ar else "Prepare future occurrences"
            for label, checked in [(separate, False), (separate, True), (separate, False),
                                   ("الاثنين" if ar else "Monday", True), ("الأربعاء" if ar else "Wednesday", True),
                                   (pause, True), (pause, False), (pause, True)]:
                switch = focused([label]); node = switch["focusedSubtree"][0]
                node.update({"text": label, "class": "android.widget.Switch", "editable": False, "checkable": True,
                             "checked": checked, "package": PACKAGE, "visible": True, "accessibilityFocused": True})
                switch.update(node); switch["focusedSubtree"] = [node]
                switch["switchProof"] = {"kind": "native-class", "proxyIndex": 0, "label": label, "checked": checked}
                proof["observations"].append(switch)
            validate_recurring_observations(proof)
            wrong_role = copy.deepcopy(proof)
            wrong_role["observations"][0]["editable"] = False
            wrong_role["observations"][0]["focusedSubtree"][0]["editable"] = False
            try:
                validate_recurring_observations(wrong_role)
            except AssertionError:
                pass
            else:
                raise AssertionError("Field label and amount on a non-editable focus target accepted")
            proof["observations"][0] = focused([values[0][0]])
            proof["observations"].append(focused(["75.00"]))
            try:
                validate_recurring_observations(proof)
            except AssertionError:
                pass
            else:
                raise AssertionError("Field label and amount from different focus targets accepted")
        original_read_text = pathlib.Path.read_text
        saved_transport = SERIAL, AVD, ADB_ENV
        try:
            for discovery_failure in ("io", "shape", "json", "filename"):
                with tempfile.TemporaryDirectory() as folder:
                    output = pathlib.Path(folder) / "evidence"
                    reader_failure = RuntimeError("PRIMARY host transport failure")
                    def failed_request(*arguments, **options):
                        if arguments == ("shell", "settings", "get", "system", "font_scale"):
                            return b"1.0\n"
                        if arguments[-1:] == ("files/qa03-key-request.json",):
                            raise reader_failure
                        if arguments[-1:] == ("files/qa03-probe-result.json",):
                            return b'{"unexpected":"object"}' if discovery_failure == "shape" else b'[{"focusImage":"../foreign.png"}]' if discovery_failure == "filename" else b'[]'
                        return b""
                    def failed_discovery(path, *arguments, **options):
                        if discovery_failure == "io" and path.name == "result.json":
                            raise OSError("SECONDARY cleanup read failure")
                        if discovery_failure == "json" and path.name == "result.json":
                            return "{"
                        return original_read_text(path, *arguments, **options)
                    owned_process = Mock();owned_process.poll.return_value = None;owned_process.wait.return_value = 0
                    with patch.object(sys, "argv", ["reader-self-test", "--phase", "recurring", "--output-dir", str(output)]), \
                            patch(__name__ + ".adb", side_effect=failed_request), patch(__name__ + ".guard_boot_identity"), \
                            patch(__name__ + ".verify_device"), patch(__name__ + ".finish_instrumentation"), patch(__name__ + ".key"), \
                            patch(__name__ + ".subprocess.Popen", return_value=owned_process), patch(__name__ + ".uuid.uuid4", return_value="probe"), \
                            patch.object(pathlib.Path, "read_text", failed_discovery), patch(__name__ + ".export_failure_image", return_value=False) as optional_export:
                        try:
                            main()
                        except BaseException as error:
                            assert error is reader_failure, f"Primary reader failure was replaced by {type(error).__name__}: {error}"
                            assert any("discover focus images" in note for note in error.__notes__)
                        else:
                            raise AssertionError("Reader transport failure disappeared")
                        optional_export.assert_called_once_with("probe", output)
                    receipt = json.loads(original_read_text(output / "controller.json", encoding="utf-8"))
                    assert receipt["primaryFailure"] == str(reader_failure)
                    assert any("discover focus images" in message for message in receipt["cleanupFailures"])
                    expected_failure = {"io": "OSError: SECONDARY cleanup read failure", "shape": "AssertionError: Invalid screenshot discovery list",
                                        "json": "JSONDecodeError:", "filename": "AssertionError: Invalid focus image filename"}[discovery_failure]
                    assert any(expected_failure in message for message in receipt["cleanupFailures"])
                    assert (output / "keyboard.json").exists()
            with tempfile.TemporaryDirectory() as folder:
                output = pathlib.Path(folder) / "pending"
                reader_failure = RuntimeError("PRIMARY recurring request failure")
                reader_failure.add_note("Original recurring transport detail")
                native_started = False
                stops = []
                def pending_request(*arguments, **options):
                    nonlocal native_started
                    if arguments == ("shell", "settings", "get", "system", "font_scale"):
                        return b"1.0\n"
                    if arguments[-1:] == ("files/qa03-key-request.json",):
                        native_started = True
                        raise reader_failure
                    if native_started and arguments[:3] == ("shell", "am", "force-stop"):
                        stops.append(arguments)
                    return b""
                native_process = Mock();native_process.poll.return_value = None
                native_process.wait.side_effect = [subprocess.TimeoutExpired("native", 60), 0]
                key_trace = Mock();key_trace.poll.return_value = None;key_trace.wait.return_value = 0
                with patch.object(sys, "argv", ["reader-self-test", "--phase", "recurring", "--output-dir", str(output)]), \
                        patch(__name__ + ".adb", side_effect=pending_request), patch(__name__ + ".guard_boot_identity"), \
                        patch(__name__ + ".verify_device"), patch(__name__ + ".key"), \
                        patch(__name__ + ".subprocess.Popen", side_effect=[key_trace, native_process]), \
                        patch(__name__ + ".uuid.uuid4", return_value="probe"), patch(__name__ + ".export_failure_image", return_value=False):
                    try:
                        main()
                    except BaseException as error:
                        assert error is reader_failure
                    else:
                        raise AssertionError("Recurring primary failure disappeared")
                assert not stops, "Pending recurring native phase was force-stopped"
                native_process.terminate.assert_not_called()
                native_process.wait.assert_called_once_with(timeout=60)
                receipt = json.loads(original_read_text(output / "controller.json", encoding="utf-8"))
                assert receipt["primaryFailure"] == str(reader_failure) and receipt["nativePhasePending"] is True
                assert receipt["nativePhaseStopRequested"] is False
                assert receipt["primaryNotes"] == ["Original recurring transport detail"]
                assert reader_failure.__notes__[0] == "Original recurring transport detail"
                assert any("pending" in message.lower() for message in receipt["cleanupFailures"])
                assert any("pending" in note.lower() for note in reader_failure.__notes__)
        finally:
            SERIAL, AVD, ADB_ENV = saved_transport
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
        except AssertionError as failure:assert failure.args[0]==('en','dark','Income','0 EGP')
        else:raise AssertionError("Statistics reader substituted a later income row for the summary")
        raw = {"fingerprint":"09d83781d4e1f6adbee8f4099d2ab38f10b44848034a791e75dc1f2a7bb37a4d",
               "accounts":[dict(id="bank",name="Compact bank",type="ASSET",currency="EGP",archived=False),
                           dict(id="equity:EGP",name="Opening equity",type="EQUITY",currency="EGP",archived=False),
                           dict(id="food:EGP",name="Food",type="EXPENSE",currency="EGP",archived=False)] +
                          [dict(id=f"system:{i}",name="System",type="EXPENSE",currency="EGP",archived=False) for i in range(31)],
               "documents":[dict(id="setting:privacyScreen",kind="setting",payload="false",updatedAt=1)] +
                           [dict(id=f"category:{i}",kind="category",payload="{}",updatedAt=1) for i in range(13)], "entries":[]}
        for index,(kind,postings) in enumerate((("OPENING",(("bank",10000,None),("equity:EGP",-10000,None))),
                                               ("EXPENSE",(("bank",-1250,None),("food:EGP",1250,"food:EGP"))))):
            raw["entries"].append({"journal":{"id":kind,"kind":kind,"at":1793160000000,
                "postings":[dict(account=account,minor=minor,currency="EGP",category=category) for account,minor,category in postings]},
                "postings":[dict(id=f"{kind}:{i}",entryId=kind,accountId=account,signedMinor=minor,currency="EGP",categoryId=category)
                            for i,(account,minor,category) in enumerate(postings)]})
        expense_day = datetime.fromtimestamp(raw["entries"][1]["journal"]["at"]//1000,ZoneInfo("Africa/Cairo")).date()
        scope = dict(homeZone="Africa/Cairo",from_=expense_day.replace(day=1).isoformat(),through=expense_day.isoformat(),
                     expenseDate=expense_day.isoformat(),incomeMinor=0,expenseMinor=1250,netMinor=-1250,currency="EGP")
        scope["from"]=scope.pop("from_")
        preimage = dict(runId="r",phase="accessibility-statistics",qaFixture="compact",fingerprint=raw["fingerprint"],fontScale=1,
                        rawWallet=raw,statisticsScope=scope,rows=[dict(key=key_name,row=None) for key_name in ("language","theme")],
                        dontSuppressAccessibilityServices=True,readerServices=["com.google.android.marvin.talkback/OfficialReader"])
        guard = dict(runId="r",qaFixture="compact",before=raw["fingerprint"],after=raw["fingerprint"],rawRowsUnchanged=True,walletUnchanged=True,rawWallet=raw)
        compact_reader = copy.deepcopy(reader)
        for mode in compact_reader:
            mode.update(qaFixture="compact",fontScale=1,statisticsScope=scope,financialAndUnownedRowsUnchanged=True,secondaryDialogs=[])
            page=mode["primaryPages"][0];page.update(defaultDateFieldsObserved=True,freshActivityPerMode=True)
            for node in page["readerTrace"]:node["content"]=node["content"].replace("35 EGP","12.5 EGP")
        sample=dict(result=compact_reader,preimage=preimage,guard=guard,font=1,run_id="r")
        verify_compact_statistics_reader(**sample)
        for foreign_run in (None,"another-run"):
            invalid=copy.deepcopy(sample)
            if foreign_run is None:invalid["guard"].pop("runId")
            else:invalid["guard"]["runId"]=foreign_run
            try:verify_compact_statistics_reader(**invalid)
            except AssertionError as failure:assert failure.args==("Compact Statistics guard run identity mismatch",)
            else:raise AssertionError("Compact Statistics accepted a missing or foreign guard run identity")
        large=copy.deepcopy(sample);large["font"]=large["preimage"]["fontScale"]=2
        for mode in large["result"]:mode["fontScale"]=2
        verify_compact_statistics_reader(**large)
        for mutate in (lambda s:s.update(font=True),lambda s:s.update(font=1.5),lambda s:s.update(run_id="other"),
                       lambda s:s["preimage"].update(qaFixture="survey"),lambda s:s["preimage"]["rawWallet"]["accounts"].pop(),
                       lambda s:s["preimage"]["rawWallet"]["entries"][1]["postings"][0].update(signedMinor=-1251),
                       lambda s:s["preimage"]["rawWallet"]["entries"][1]["postings"][0].update(id=1),
                       lambda s:s["preimage"]["statisticsScope"].update(through=expense_day.replace(day=1).isoformat(),expenseDate="2000-01-01"),
                       lambda s:s["preimage"]["statisticsScope"].update(expenseMinor=3500),
                       lambda s:s["guard"].update(rawRowsUnchanged=False),lambda s:s["guard"].update(after="0"*64),
                       lambda s:s["result"][0].update(fontScale=2),lambda s:s["result"][0].update(financialAndUnownedRowsUnchanged=False),
                       lambda s:s["result"][0]["primaryPages"][0].update(defaultDateFieldsObserved=False),
                       lambda s:s["result"][0]["primaryPages"][0].update(freshActivityPerMode=False)):
            invalid=copy.deepcopy(sample);mutate(invalid)
            try:verify_compact_statistics_reader(**invalid)
            except AssertionError:pass
            else:raise AssertionError("Compact Statistics accepted invalid fixture, date, restoration or font evidence")
        for mutation,expected in (("missing",("en","dark","Income","0 EGP")),
                                  ("sign",("en","dark","Expenses after refunds","12.5 EGP")),
                                  ("later",("en","dark","Income","0 EGP"))):
            invalid=copy.deepcopy(sample);rows=invalid["result"][0]["primaryPages"][0]["readerTrace"]
            if mutation=="missing":rows.pop(0)
            elif mutation=="sign":rows[1]["content"]="Expenses after refunds\n-12.5 EGP"
            else:rows.append(rows.pop(0))
            try:verify_compact_statistics_reader(**invalid)
            except AssertionError as failure:assert failure.args[0]==expected
            else:raise AssertionError("Compact Statistics accepted missing, wrong-sign or later-trend summary")
        print("Keyboard request, recurring and Statistics reader checks passed")
        return
    if args.output_dir is None:
        parser.error("--output-dir is required")
    hardware = adb("shell", "getprop", "ro.hardware")
    uid = adb("shell", "id")
    input_name = adb("shell", "cat", f"/sys/class/input/{event}/device/name")
    package = adb("shell", "dumpsys", "package", PACKAGE)
    verify_device(hardware, uid, input_name, package)
    reader_font = None
    if args.phase in COMPACT_PHASES or compact_statistics or args.phase == "recurring":
        reader_font = float(adb("shell", "settings", "get", "system", "font_scale").decode().strip())
        if reader_font not in (1, 2):
            raise ValueError("Compact reader requires actual system font 1.0 or 2.0")
    # Aggregate phase headroom is separate from the native 45s acknowledgement guard.
    limit = 720 if args.phase == "budgets" else 3600 if args.phase in ("accessibility", "recurring") else 1800 if args.phase in ("compact-rates", "accessibility-secondary-dialogs") else 480 if args.phase in ("credit", "first-launch", "languages", "categories", "accessibility-focus", "accessibility-dialogs", "accessibility-rates", "accessibility-statistics", *COMPACT_PHASES) else 300
    args.output_dir.mkdir(parents=True, exist_ok=False)
    (args.output_dir / "identity.json").write_text(json.dumps({"serial": SERIAL, "avd": AVD,
        "serverSocket": (ADB_ENV or os.environ).get("ADB_SERVER_SOCKET"), "phase": args.phase, "limitSeconds": limit, "hardware": hardware.decode().strip(),
        "root": True, "debugApp": True, "inputDevice": DEVICE, "inputName": input_name.decode().strip(),
        "perCommandGuard": "ro.boot.qemu.avd_name exact equality; no operation retries"}, indent=2) + "\n", encoding="utf-8")
    if args.phase in COMPACT_PHASES or compact_statistics or args.phase == "recurring":
        (args.output_dir / "font.json").write_text(json.dumps({"fontScale": reader_font}) + "\n", encoding="utf-8")
    run_id = str(uuid.uuid4())
    events = []
    previous = 0
    pending_request = None
    primary = None
    cleanup_errors = []
    completion = {"forcedStopFallback": False, "restorationStatus": "awaiting_native_guard"}
    recurring_pending = False
    adb("shell", "am", "force-stop", PACKAGE)
    trace = process = None
    kernel_name = "kernel-keys.log" if args.phase in ("languages", "categories", "fx", "budgets", "recurring") or args.phase.startswith("accessibility") else "kernel-events.txt"
    with (args.output_dir / "instrumentation.txt").open("wb") as log, (args.output_dir / kernel_name).open("wb") as kernel:
        try:
            guard_boot_identity()
            trace = subprocess.Popen([str(ADB), "-s", SERIAL, "shell", "getevent", "-lt", DEVICE], stdout=kernel, stderr=subprocess.STDOUT,env=ADB_ENV)
            guard_boot_identity()
            process = subprocess.Popen([str(ADB), "-s", SERIAL, "shell", "am", "instrument", "-w", "-r",
                                        "-e", "qaRunId", run_id, *(("-e", "qaFixture", "compact") if compact_statistics else ()), "-e", "class",
                                        PACKAGE + (".RecurringTalkBackPhase#" if args.phase == "recurring" else ".TalkBackKeyboardPhase#") + METHODS[args.phase], PACKAGE + ".test/" + PACKAGE + ".VaultTestRunner"],
                                       stdout=log, stderr=subprocess.STDOUT,env=ADB_ENV)
            deadline = time.monotonic() + limit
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
                if code is None:
                    time.sleep(.1)
                    continue
                pending_request=request
                shortcut(code, request.get("control", False))
                adb("shell", "-T", "run-as", PACKAGE, "tee", "files/qa03-key-ack.json",
                    data=json.dumps(request).encode())
                previous = request["sequence"]
                events.append(request)
                pending_request=None
        except BaseException as error:
            primary = error
        finally:
            def cleanup_attempt(errors, label, operation):
                nonlocal primary
                if args.phase != "recurring":
                    return attempt(errors, label, operation)
                try:
                    return operation()
                except BaseException as error:
                    errors.append(f"{label}: {type(error).__name__}: {error}; notes={getattr(error, '__notes__', [])}")
                    if primary is None:
                        primary = error
            recurring_pending = args.phase == "recurring"
            for code in (28, 105, 106, 56, 29):
                cleanup_attempt(cleanup_errors, f"release {code}", lambda: key(code, 0))
            if args.phase == "recurring":
                recurring_pending = cleanup_attempt(cleanup_errors, "finish recurring instrumentation", lambda: finish_recurring_instrumentation(process, cleanup_errors)) is not False
            else:
                completion = finish_instrumentation(process, cleanup_errors)
            if trace is not None:
                if args.phase == "recurring":
                    if cleanup_attempt(cleanup_errors, "poll owned kernel trace", lambda: trace.poll() is None) is True:
                        cleanup_attempt(cleanup_errors, "terminate owned kernel trace", trace.terminate)
                elif trace.poll() is None:
                    cleanup_attempt(cleanup_errors, "terminate owned kernel trace", trace.terminate)
                cleanup_attempt(cleanup_errors, "wait owned kernel trace", lambda: trace.wait(timeout=10))
            cleanup_attempt(cleanup_errors, "write keyboard", lambda:
                (args.output_dir / "keyboard.json").write_text(json.dumps({"runId": run_id,
                    "device": DEVICE, "events": events}, indent=2) + "\n", encoding="utf-8"))
            preimage = None
            for suffix in ("result", "focus", "failure", "focus-timeout", "preimage", "guard", "events", "wallet", "search-directions", "statistics"):
                raw = cleanup_attempt(cleanup_errors, f"read {suffix}", lambda: adb("exec-out", "run-as", PACKAGE,
                    "cat", f"files/qa03-{run_id}-{suffix}.json", missing_ok=True))
                if not raw:
                    continue
                try:
                    result = json.loads(raw)
                except (ValueError, UnicodeDecodeError):
                    continue
                cleanup_attempt(cleanup_errors, f"write {suffix}", lambda:
                    (args.output_dir / (suffix + ".json")).write_text(json.dumps(result, indent=2,
                        ensure_ascii=False) + "\n", encoding="utf-8"))
                if suffix == "preimage":
                    preimage = result
                if suffix == "guard" and (args.phase in COMPACT_PHASES or compact_statistics) and not completion["forcedStopFallback"]:
                    completion["restorationStatus"] = "verified_native_guard" if restoration_verified(result,preimage,run_id) else "unverified_native_guard"
            if args.phase in COMPACT_PHASES:
                originals = args.output_dir / "originals"
                cleanup_attempt(cleanup_errors, "create originals folder", lambda: originals.mkdir(exist_ok=False))
                for name in compact_original_names(args.phase) + ["failure"]:
                    raw = cleanup_attempt(cleanup_errors, f"read original {name}", lambda: adb("exec-out", "run-as", PACKAGE,
                        "cat", f"files/qa-compact-talkback/{run_id}/{name}.png", missing_ok=True))
                    if raw:
                        try:
                            validate_png(raw)
                        except ValueError as error:
                            cleanup_errors.append(f"original {name}: {error}")
                            cleanup_attempt(cleanup_errors,f"retain invalid original {name}",lambda: (originals / f"{name}.invalid.bin").write_bytes(raw))
                        else:
                            cleanup_attempt(cleanup_errors, f"write original {name}", lambda: (originals / f"{name}.png").write_bytes(raw))
            if args.phase == "compact-privacy":
                trees = args.output_dir / "trees"
                cleanup_attempt(cleanup_errors, "create native privacy tree folder", lambda: trees.mkdir(exist_ok=False))
                for name in [f"{language}-{theme}-{stage}" for language in ("en","ar") for theme in ("dark","light") for stage in ("home","add-gate","voice")]:
                    raw = cleanup_attempt(cleanup_errors, f"read native tree {name}", lambda: adb("exec-out", "run-as", PACKAGE,
                        "cat", f"files/qa-compact-talkback/{run_id}/{name}-tree.json", missing_ok=True))
                    if raw:
                        cleanup_attempt(cleanup_errors, f"retain native tree {name}", lambda: (trees / f"{name}.json").write_bytes(raw))
            if args.phase == "compact-rates":
                trees = args.output_dir / "trees"
                cleanup_attempt(cleanup_errors, "create native rates tree folder", lambda: trees.mkdir(exist_ok=False))
                for name in compact_original_names(args.phase):
                    raw = cleanup_attempt(cleanup_errors, f"read rates tree {name}", lambda: adb("exec-out", "run-as", PACKAGE,
                        "cat", f"files/qa-compact-talkback/{run_id}/{name}-tree.json", missing_ok=True))
                    if raw:
                        cleanup_attempt(cleanup_errors, f"retain rates tree {name}", lambda: (trees / f"{name}.json").write_bytes(raw))
            def discover_focus_images():
                found = set()
                for artifact in ("result.json", "focus.json"):
                    path = args.output_dir / artifact
                    if not path.exists():
                        continue
                    rows = json.loads(path.read_text(encoding="utf-8"))
                    assert isinstance(rows, list), f"Invalid screenshot discovery list: {artifact}"
                    for item in rows:
                        assert isinstance(item, dict), f"Invalid screenshot discovery row: {artifact}"
                        pages = item.get("pages", [item])
                        assert isinstance(pages, list), f"Invalid screenshot discovery pages: {artifact}"
                        for page in pages:
                            assert isinstance(page, dict), f"Invalid screenshot discovery page: {artifact}"
                            if "focusImage" in page:
                                name = page["focusImage"]
                                assert isinstance(name, str) and pathlib.PurePath(name).name == name and name.startswith(f"qa03-{run_id}-focus-") and name.endswith(".png"), "Invalid focus image filename"
                                found.add(name)
                return found
            screenshots=cleanup_attempt(cleanup_errors, "discover focus images", discover_focus_images) or set()
            for name in sorted(screenshots):
                raw=cleanup_attempt(cleanup_errors,"read focus image",lambda:adb("exec-out","run-as",PACKAGE,"cat",f"files/{name}"))
                if raw is not None:
                    try:
                        validate_png(raw)
                    except ValueError as error:
                        cleanup_errors.append(f"focus image {name}: {error}")
                        cleanup_attempt(cleanup_errors, "retain invalid focus image", lambda: (args.output_dir / f"{name}.invalid.bin").write_bytes(raw))
                    else:
                        cleanup_attempt(cleanup_errors,"write focus image",lambda:(args.output_dir/name).write_bytes(raw))
            if args.phase == "recurring":
                cleanup_attempt(cleanup_errors, "export failure image", lambda: export_failure_image(run_id, args.output_dir))
            cleanup_attempt(cleanup_errors, "write controller", lambda:
                (args.output_dir / "controller.json").write_text(json.dumps({
                    "primaryFailure": str(primary) if primary else None,
                    "primaryNotes": getattr(primary, "__notes__", []), "cleanupFailures": cleanup_errors,
                    "pendingRequest":pending_request,"previousAcknowledgedSequence":previous,"serial":SERIAL,"phase":args.phase,
                    "adbServerSocket":(ADB_ENV or os.environ).get("ADB_SERVER_SOCKET","default"),"serverLifecycleOwnedByController":False,
                    **completion,
                    **({"nativePhasePending": recurring_pending, "nativePhaseStopRequested": False,
                        "completionPolicy": "Outer supported-AM and exact-wallet recovery required before any stop or network restoration"} if args.phase == "recurring" else {})
                }, indent=2) + "\n", encoding="utf-8"))
    if primary is not None:
        if args.phase == "recurring" and cleanup_errors:
            primary.add_note("Cleanup failures: " + "; ".join(cleanup_errors))
        raise primary
    if cleanup_errors:
        raise RuntimeError("Cleanup failed: " + "; ".join(cleanup_errors))
    content = (args.output_dir / "instrumentation.txt").read_text(encoding="utf-8")
    assert "OK (1 test)" in content, "TalkBack runner did not complete successfully"
    assert not completion["forcedStopFallback"], "Forced-stop restoration remains unverified"
    result = json.loads((args.output_dir / "result.json").read_text(encoding="utf-8"))
    assert {(r["language"], r["theme"]) for r in result} == {
        (language, theme) for language in ("en", "ar") for theme in ("dark", "light")}
    if args.phase in COMPACT_PHASES or compact_statistics:
        preimage = json.loads((args.output_dir / "preimage.json").read_text(encoding="utf-8"))
        assert type(preimage.get("fontScale")) in (int, float) and preimage["fontScale"] == reader_font
        assert len(result) == 4 and all(type(row.get("fontScale")) in (int, float) and row["fontScale"] == reader_font for row in result)
        assert json.loads((args.output_dir / "events.json").read_text(encoding="utf-8"))["dropped"] == 0
    if args.phase == "recurring":
        assert not recurring_pending, "Recurring native phase still pending; outer recovery required"
        assert all(type(row.get("fontScale")) in (int, float) and row["fontScale"] == reader_font for row in result)
        checks = ("paymentFieldsRead", "bankMatchRead", "separatePaymentToggled", "paymentCancelFocusReturned",
                  "originalZoneRead", "advancedExpandedAndCollapsed", "selectedWeekdayRolesRead", "editCancelFocusReturned",
                  "pauseResumePreservedLatestDocument", "emptyCorrectionErrorRead", "correctionCancelFocusReturned", "financialRowsUnchanged")
        assert len(result) == 4 and all(all(row.get(check) is True for check in checks) and row["observations"] for row in result)
        for row in result:
            validate_recurring_observations(row)
        wallet = json.loads((args.output_dir / "wallet.json").read_text(encoding="utf-8"))
        assert wallet["exactWalletRestored"] and wallet["before"] == wallet["after"]
        focus = json.loads((args.output_dir / "focus.json").read_text(encoding="utf-8"))
        assert focus and all(row["movedFromPrevious"] for row in focus)
        for row in focus:
            validate_focused_observation(row)
        assert len(screenshots) == 4 and all((args.output_dir/name).read_bytes().startswith(b"\x89PNG\r\n\x1a\n") for name in screenshots)
        kernel = (args.output_dir / "kernel-keys.log").read_text(encoding="utf-8").splitlines()
        for android, native in ((21, "KEY_LEFT"), (22, "KEY_RIGHT"), (66, "KEY_ENTER")):
            assert sum(native in line.split() and "DOWN" in line.split() for line in kernel) == sum(event["key"] == android for event in events)
        print("TalkBack recurring payment, schedule and correction cancellation passed in all four modes")
        return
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
            if compact_statistics:
                assert completion["restorationStatus"] == "verified_native_guard", "Authentic Statistics wallet restoration missing"
                verify_compact_statistics_reader(result, preimage, guard, reader_font, run_id)
            else:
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
        kernel = (args.output_dir / "kernel-keys.log").read_text(encoding="utf-8")
        if compact_statistics:
            assert rates_kernel_valid(kernel, events, run_id), "Ordered Statistics hardware/kernel sequence mismatch"
        kernel_lines = [line.split() for line in kernel.splitlines()]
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
    if args.phase == "compact-rates":
        assert completion["restorationStatus"] == "verified_native_guard", "Authentic rates wallet restoration missing"
        assert rates_results_valid(result, reader_font), "Rates reader matrix or named control evidence incomplete"
        guard = json.loads((args.output_dir / "guard.json").read_text(encoding="utf-8"))
        assert guard.get("runId") == run_id and guard.get("rawRowsUnchanged") is True
        assert isinstance(preimage.get("rawWallet"), dict) and isinstance(guard.get("rawWallet"), dict)
        assert guard["rawWallet"] == preimage["rawWallet"], "Exact full raw wallet differs"
        assert guard["before"] == "09d83781d4e1f6adbee8f4099d2ab38f10b44848034a791e75dc1f2a7bb37a4d"
        native = json.loads((args.output_dir / "events.json").read_text(encoding="utf-8"))
        focus_trace = json.loads((args.output_dir / "focus.json").read_text(encoding="utf-8"))
        assert rates_trace_valid(focus_trace, native, events), "Native focus/window evidence incomplete"
        kernel = (args.output_dir / "kernel-events.txt").read_text(encoding="utf-8")
        assert rates_kernel_valid(kernel, events, run_id), "Ordered hardware/kernel sequence mismatch"
        for name in compact_original_names(args.phase):
            validate_png((args.output_dir / "originals" / f"{name}.png").read_bytes())
            tree = json.loads((args.output_dir / "trees" / f"{name}.json").read_text(encoding="utf-8"))
            assert tree.get("runId") == run_id and tree.get("name") == name and tree.get("fontScale") == reader_font
            w = tree.get("window", {})
            assert w.get("complete") is True and w.get("imeClear") is True and w.get("flagSecure") is False
            assert w.get("nativeActive") is True and w.get("nativeFocused") is True and w.get("package") == PACKAGE
            assert tree.get("tree") and tree.get("focused")
        print("Rates reader actual routes and copied quote presentation passed four modes at the recorded font; no rates fetched or currency selected")
        return
    if args.phase == "compact-privacy":
        assert completion["restorationStatus"] == "verified_native_guard", "Authentic wallet restoration was not verified"
        assert privacy_results_valid(result), "Privacy reader controls or state evidence was incomplete"
        guard = json.loads((args.output_dir / "guard.json").read_text(encoding="utf-8"))
        assert guard.get("rawRowsUnchanged") is True, "Exact original raw rows were not restored"
        for name in compact_original_names(args.phase):
            validate_png((args.output_dir / "originals" / f"{name}.png").read_bytes())
        for name in [f"{language}-{theme}-{stage}" for language in ("en","ar") for theme in ("dark","light") for stage in ("home","add-gate","voice")]:
            tree = json.loads((args.output_dir / "trees" / f"{name}.json").read_text(encoding="utf-8"))
            assert tree.get("flagSecure") is True and tree.get("nodes"), "Hidden native tree/secure receipt missing"
            assert all(node.get("editable") is False for node in tree["nodes"]), "Editable financial/source widget in hidden native tree"
        kernel = (args.output_dir / "kernel-events.txt").read_text(encoding="utf-8")
        assert "KEY_LEFTALT" in kernel and "KEY_ENTER" in kernel and "EV_KEY" in kernel, "Real kernel key trace is missing"
        print("TalkBack privacy toggle, masked trees, Add gate cancellation/focus and unactivated voice controls passed in four modes; exact wallet restored")
        return
    if args.phase == "compact":
        assert completion["restorationStatus"] == "verified_native_guard", "Authentic wallet restoration was not verified"
        assert len(result) == 4 and all(r["readerEnabled"] and r["titleRead"] and r["namedFieldRead"]
            and r["autoFocusedInput"]["inputFocused"] and r["saveReachedWithoutActivation"] and r["cancelActivatedByKeyboard"]
            and r["originFocusRestored"] and r["walletUnchanged"] and r["focusMoves"] > 0 for r in result)
        for language in ("en","ar"):
            for theme in ("dark","light"):
                validate_png((args.output_dir / "originals" / f"{language}-{theme}-save.png").read_bytes())
        kernel = (args.output_dir / "kernel-events.txt").read_text(encoding="utf-8")
        assert "KEY_LEFTALT" in kernel and "KEY_ENTER" in kernel and "EV_KEY" in kernel, "Real kernel key trace is missing"
        print("TalkBack compact capture named controls, Save traversal, Cancel and origin focus passed in four modes; exact wallet restored")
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
