"""Exclusive Maestro 2.3.0 read-only recurring qualification. No device access with --self-check.

The existing journey producer owns fixture preparation and rollback. This coordinator
does not build/install, grant permissions, clear state, kill processes, rebind7001,
retry input, or initiate a payment. Execution requires the exclusive18820/7001 baton.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import socket
import struct
import subprocess
import sys
import time
import traceback
import xml.etree.ElementTree as ET
import zlib

if sys.flags.optimize:
    raise SystemExit("Run without -O: Maestro ownership guards must remain enabled")

import recurring_journey as journey

ROOT = journey.ROOT
EVIDENCE = ROOT / "docs/evidence/f16-recurring"
FLOW = ROOT / ".maestro/f16-recurring-readonly.yaml"
CLI = Path("C:/Users/User/.maestro")
JAVA = Path("D:/_Personal_Apps/SaldoVault/toolchains/jdk-17.0.20.1+1/bin/java.exe")
BASELINE = "6ec307854a40d4320d594e6fb772d2dd2690054ea7f0ac548f4492400cd027d2"
RAW = "15c97c5324d2439172de792e8536de9344846c366da9f6a63d57c9b0962c6d75"
MODES = [("en", "1.0", "dark"), ("ar", "1.0", "light"), ("ar", "2.0", "dark"), ("en", "2.0", "light")]
SECURE = ["default_input_method", "enabled_input_methods", "show_ime_with_hard_keyboard", "enabled_accessibility_services", "accessibility_enabled"]
PORT_QUERY = r"""$ErrorActionPreference='Stop'
[Console]::OutputEncoding=[System.Text.UTF8Encoding]::new($false)
$all=@(Get-CimInstance Win32_Process -Filter "Name = 'java.exe' OR Name = 'javaw.exe'")
if(@($all | Where-Object {-not $_.CommandLine}).Count){throw 'Cannot identify an existing Java process'}
$java=@($all | Where-Object {$_.CommandLine -match '(?i)(maestro\.cli\.AppKt|[\\/]\.maestro[\\/]|maestro-cli)'} | ForEach-Object {[pscustomobject]@{pid=[int]$_.ProcessId;commandSha256=([BitConverter]::ToString([Security.Cryptography.SHA256]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes($_.CommandLine)))).Replace('-','').ToLowerInvariant();executable=$_.ExecutablePath;created=$_.CreationDate.ToString('o')}})
$endpoints=@(Get-CimInstance -Namespace root/StandardCimv2 -ClassName MSFT_NetTCPConnection -Filter "LocalPort = 7001" -ErrorAction Stop | ForEach-Object {[pscustomobject]@{pid=[int]$_.OwningProcess;port=[int]$_.LocalPort;address=$_.LocalAddress;remotePort=[int]$_.RemotePort;remoteAddress=$_.RemoteAddress;observedState=[int]$_.State}})
ConvertTo-Json -Depth 5 -Compress -InputObject ([pscustomobject]@{java=$java;boundEndpoints=$endpoints})
"""


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def exclusive(snapshot, owner=None):
    assert isinstance(snapshot, dict) and set(snapshot) == {"java", "boundEndpoints"}
    assert isinstance(snapshot["java"], list) and isinstance(snapshot["boundEndpoints"], list)
    for row in snapshot["java"]:
        assert type(row["pid"]) is int and row["pid"] > 0 and re.fullmatch(r"[a-f0-9]{64}", row["commandSha256"]) and row["executable"] and row["created"]
        assert owner is not None and row["pid"] == owner, "Another Maestro Java process exists"
    bound = []
    for row in snapshot["boundEndpoints"]:
        assert row["port"] == 7001 and type(row["pid"]) is int and row["pid"] >= 0 and row["address"]
        assert type(row["remotePort"]) is int and 0 <= row["remotePort"] <= 65535 and row["remoteAddress"]
        assert type(row["observedState"]) is int, "Missing raw provider state observation"
        if row["remotePort"] != 0:
            assert row["pid"] == 0 or (owner is not None and row["pid"] == owner), "Foreign live connected endpoint uses port7001"
            continue  # Connected/TIME_WAIT rows are retained, never used as bound-endpoint proof.
        assert row["remoteAddress"] in ("0.0.0.0", "::"), "Unknown zero-remote-port endpoint"
        assert row["pid"] > 0 and owner is not None and row["pid"] == owner, "Port7001 bound endpoint is not exclusively owned"
        bound.append(row)
    if bound:
        assert len(snapshot["java"]) == 1 and snapshot["java"][0]["pid"] == owner, "Bound endpoint lacks the observed owned Java identity"
    return bool(bound)


def exclusive_free_bind():
    assert os.name == "nt" and hasattr(socket, "SO_EXCLUSIVEADDRUSE"), "Require calibrated Windows exclusive binding"
    owned = [];proof = [];primary = None
    try:
        for name, family, address in (("ipv4", socket.AF_INET, "0.0.0.0"), ("ipv6", socket.AF_INET6, "::")):
            endpoint = socket.socket(family, socket.SOCK_STREAM);owned.append(endpoint)
            endpoint.setsockopt(socket.SOL_SOCKET, socket.SO_EXCLUSIVEADDRUSE, 1)
            if family == socket.AF_INET6:
                endpoint.setsockopt(socket.IPPROTO_IPV6, socket.IPV6_V6ONLY, 1)
            endpoint.bind((address, 7001))
            assert endpoint.getsockname()[1] == 7001
            proof.append({"family": name, "address": address, "port": 7001, "exclusive": True, "listenCalled": False})
    except BaseException as error:
        primary = error
    finally:
        for endpoint in reversed(owned):
            try:
                endpoint.close()
            except BaseException as cleanup:
                if primary is None:primary = cleanup
                else:primary.add_note("Owned exclusive-bind socket close failed: " + repr(cleanup))
    if primary is not None:
        raise primary
    return {"families": proof, "allOwnedSocketsClosed": True}


def validate_driver_selection(folder):
    logs = sorted((folder / "debug").rglob("maestro.log"));selected = [];originals = {}
    for path in logs:
        raw = path.read_bytes();originals[path.relative_to(folder).as_posix()] = hashlib.sha256(raw).hexdigest()
        for line in raw.decode("utf8").splitlines():
            if "TestCommand.runShardSuite:" in line and "Selected device" in line:
                match = re.fullmatch(r".*TestCommand\.runShardSuite: \[shard (\d+)\] Selected device (\S+) using port (\d+) with execution plan .+", line)
                assert match is not None, "Unrecognized selected-device/port log"
                selected.append({"shard": match[1], "device": match[2], "port": match[3], "line": line})
    assert len(selected) == 1 and (selected[0]["shard"], selected[0]["device"], selected[0]["port"]) == ("1", "emulator-18820", "7001"), "Driver selection differs or is ambiguous"
    return {"selected": selected[0], "logSha256": originals}


def validate_png(raw):
    assert raw.startswith(b"\x89PNG\r\n\x1a\n")
    position = 8;types = []
    while position + 12 <= len(raw):
        size, kind = struct.unpack(">I4s", raw[position:position + 8]);end = position + size + 12
        assert end <= len(raw) and zlib.crc32(raw[position + 4:end - 4]) == struct.unpack(">I", raw[end - 4:end])[0]
        if not types:
            assert kind == b"IHDR" and size == 13 and struct.unpack(">II", raw[position + 8:position + 16]) == (480, 1000), "Maestro/device frame differs"
        types.append(kind);position = end
        if kind == b"IEND":
            assert size == 0 and position == len(raw) and b"IDAT" in types
            return
    raise AssertionError("Incomplete PNG original")


def validate_junit(raw):
    root = ET.fromstring(raw)
    cases = list(root.iter("testcase"))
    assert len(cases) == 1 and (cases[0].get("status") or cases[0].findtext("status")) == "SUCCESS", "Maestro JUnit did not report one SUCCESS"
    assert not any(list(root.iter(tag)) for tag in ("failure", "error", "skipped"))
    for suite in root.iter("testsuite"):
        assert all(int(suite.get(key, "0")) == 0 for key in ("failures", "errors", "skipped", "disabled"))
        assert suite.get("tests", "1") == "1"


def validate_flow(text):
    body = text.split("\n---\n", 1)[1]
    actions = [line.strip() for line in body.splitlines() if line.strip().startswith("- ")]
    assert actions[0] == "- assertVisible: ${FIXTURE_NAME}", "Unique fixture assertion must precede every action"
    assert [line for line in actions if line.startswith("- tapOn:")] == ["- tapOn: ${NEW}", "- tapOn: ${SAVE}", "- tapOn: ${ADVANCED}", "- tapOn: ${CANCEL}"]
    assert all(re.match(r"- (?:assertVisible|takeScreenshot|tapOn|scrollUntilVisible):", line) for line in actions), "Flow contains another operation"
    assert not re.search(r"(?:launchApp|setPermissions|clearState|inputText|eraseText|runFlow|evalScript):", text)


def selected_modes(names):
    choices = {language + "-" + font[0] + "-" + theme: (language, font, theme) for language, font, theme in MODES}
    if names is None:
        return list(MODES)
    assert type(names) is list and names and all(type(name) is str and name in choices for name in names), "Require fixed qualified mode names"
    assert len(names) == len(set(names)), "Duplicate mode requested"
    return [choices[name] for name in names]


def write_mode_flow(path, values):
    assert set(values) == {"FIXTURE_NAME", "ARTIFACT_DIR", "NEW", "SAVE", "NAME_ERROR", "ADVANCED", "EVERY", "CANCEL"}
    assert all(type(value) is str and value and "\0" not in value for value in values.values())
    original = FLOW.read_bytes()
    separator = b"\r\n---\r\n" if b"\r\n---\r\n" in original else b"\n---\n"
    header, body = original.split(separator)
    assert header.decode("utf8").splitlines() == ["appId: com.saldovault.app", "name: Inspect recurring disclosure and cancel an invalid draft"]
    newline = separator.split(b"---")[0]
    env = "env:" + "".join("\n  " + key + ": " + json.dumps(value, ensure_ascii=False) for key, value in values.items())
    rendered = header + newline + env.encode("utf8").replace(b"\n", newline) + separator + body
    validate_flow(rendered.decode("utf8").replace("\r\n", "\n"))
    with path.open("xb") as output:
        output.write(rendered)
    assert path.read_bytes().split(separator)[1] == body
    return path


class Run:
    def __init__(self, label, java, modes=None):
        self.modes = selected_modes(modes)
        self.label = label;self.java = java
        options = argparse.Namespace(run="maestro-f16-" + label, restore_only=False,
            app_apk=ROOT / "app/build/outputs/apk/debug/app-x86_64-debug.apk",
            test_apk=ROOT / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk")
        self.device = journey.Device(options);self.folder = self.device.folder
        self.pending = None;self.pins = {};self.before = None;self.permissions = None;self.installed = None
        self.secure_before = None;self.offline = False;self.fixture = None;self.fixture_closed = False
        self.uid = None;self.jars = None
        self.host_restored = False;self.errors = [];self.results = [];self.observation = 0

    def write(self, name, data):
        (self.folder / name).write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf8")

    def host(self):
        self.observation += 1
        try:
            result = subprocess.run(["powershell.exe", "-NoProfile", "-NonInteractive", "-Command", PORT_QUERY], capture_output=True, timeout=20)
        except subprocess.TimeoutExpired as primary:
            try:
                self.write(f"host-ownership-{self.observation:04d}-failed.json", {"type": "TimeoutExpired", "budgetSeconds": 20,
                    "stdoutHex": (primary.output or b"").hex(), "stderrHex": (primary.stderr or b"").hex()})
            except BaseException as diagnostic:
                primary.add_note("Ownership diagnostic write failed: " + repr(diagnostic))
            raise
        try:
            result.check_returncode()
            data = json.loads(result.stdout.decode("utf-8-sig"))
            self.write(f"host-ownership-{self.observation:04d}.json", data)
            return data
        except BaseException as primary:
            try:
                self.write(f"host-ownership-{self.observation:04d}-failed.json", {"exitCode": result.returncode,
                    "stdoutHex": result.stdout.hex(), "stderrHex": result.stderr.hex()})
            except BaseException as diagnostic:
                primary.add_note("Ownership diagnostic write failed: " + repr(diagnostic))
            raise

    def idle(self):
        assert self.pending is None, "Owned process completion remains uncertain"
        self.device.identity()
        dump = self.device.shell("dumpsys", "activity").decode().replace("\r\n", "\n")
        self.device.record("maestro-native-instrumentation-observation", dump=dump)
        assert not journey.target_instrumentation(dump, self.device.uid), "Native target instrumentation remains active"

    def unchanged(self):
        assert self.jars is None or sorted(str(path) for path in (CLI / "lib").glob("*.jar")) == self.jars, "Installed classpath jar inventory changed"
        assert all(sha(Path(path)) == digest for path, digest in self.pins.items()), "Pinned source/runtime/APK/flow changed"
        assert self.device.installed_pins() == self.installed

    def secure(self):
        return {key: self.device.shell("settings", "get", "secure", key).decode().strip() for key in SECURE}

    def child(self, label, language, font, theme, restore):
        self.idle();exclusive(self.host());self.unchanged()
        command = [sys.executable, "-B", str(EVIDENCE / "recurring_journey.py"), "--execute", "--run", label,
            "--capture-only", "--restore-only" if restore else "--prepare-only", "--language", language,
            "--theme", theme, "--font-scale", font, "--expected-fingerprint", BASELINE]
        stem = label + ("-restore" if restore else "-prepare")
        with (self.folder / (stem + ".stdout.log")).open("xb") as out, (self.folder / (stem + ".stderr.log")).open("xb") as err:
            process = subprocess.Popen(command, cwd=ROOT, stdout=out, stderr=err)
            self.pending = {"kind": "native-fixture-producer", "pid": process.pid, "command": command}
            try:
                code = process.wait(timeout=600)
            except subprocess.TimeoutExpired as primary:
                # Native and host child may still be completing rollback; never kill or replay it.
                try:
                    self.write(stem + "-timeout.json", {"pending": self.pending, "budgetSeconds": 600,
                        "stdoutBytes": (self.folder / (stem + ".stdout.log")).stat().st_size,
                        "stderrBytes": (self.folder / (stem + ".stderr.log")).stat().st_size})
                except BaseException as diagnostic:
                    primary.add_note("Timeout receipt write failed: " + repr(diagnostic))
                raise
            self.pending = None
        self.idle();self.unchanged()
        assert code == 0, f"Fixture producer {stem} exited{code}"
        receipts = sorted((EVIDENCE / label).glob("host-result-*.json"))
        receipt = json.loads(receipts[-1].read_bytes())
        assert not receipt["phaseStillRunning"]
        if restore:
            assert receipt["passed"] and receipt["hostSettingsRestored"] and not receipt["fixtureIntentionallyOpen"]
        else:
            assert receipt["fixtureIntentionallyOpen"] and not receipt["passed"] and not receipt["hostSettingsRestored"]
        return receipt

    def restored(self, label):
        self.idle()
        prefix = "files/qa-f16-journey/" + label + "/"
        cold = json.loads(self.device.adb("exec-out", "run-as", journey.PACKAGE, "cat", prefix + "cold-restored.json"))
        restored = json.loads(self.device.adb("exec-out", "run-as", journey.PACKAGE, "cat", prefix + "restoration.json"))
        assert cold == {"exactOriginalWallet": True, "fingerprint": BASELINE, "rawSha256": RAW}
        assert restored["exactRawRoomRestored"] and restored["before"] == restored["after"] == BASELINE
        assert restored["rawBefore"] == restored["rawAfter"] == RAW
        self.write(label + "-restoration-proof.json", {"cold": cold, "restoration": restored})
        self.fixture_closed = True

    def maestro(self, command, folder):
        exclusive(self.host());self.idle();self.unchanged()
        primary = None;seen = False
        self.write(folder.name + "-7001-free-bind.json", exclusive_free_bind())
        exclusive(self.host())
        with (folder / "maestro.stdout.log").open("xb") as out, (folder / "maestro.stderr.log").open("xb") as err:
            process = subprocess.Popen(command, cwd=ROOT, stdout=out, stderr=err)
            self.pending = {"kind": "maestro-java", "pid": process.pid, "command": command}
            deadline = time.monotonic() + 240
            try:
                while process.poll() is None:
                    seen = exclusive(self.host(), process.pid) or seen
                    assert time.monotonic() < deadline, "Maestro execution deadline expired"
                    time.sleep(0.2)
            except BaseException as error:
                primary = error
                try:
                    process.wait(timeout=max(1, deadline - time.monotonic()))
                except BaseException as cleanup:
                    primary.add_note("Owned Java not killed; completion uncertain: " + repr(cleanup))
            if process.poll() is not None:
                self.pending = None
            try:
                self.write(folder.name + "-driver.json", {"pid": process.pid, "owned7001BoundEndpointObserved": seen, "returncode": process.poll(),
                    "pending": self.pending, "primaryFailure": repr(primary) if primary else None})
            except BaseException as diagnostic:
                if primary is None:
                    primary = diagnostic
                else:
                    primary.add_note("Driver receipt write failed: " + repr(diagnostic))
        if primary is not None:
            raise primary
        assert process.returncode == 0, "Maestro CLI failed; inspect retained report and driver returncode"
        assert seen, "Maestro success lacks observed owned7001 bound endpoint"
        exclusive(self.host());self.unchanged()

    def mode(self, language, font, theme):
        label = "m-f16-" + self.label + "-" + language + "-" + font[0]
        assert not (EVIDENCE / label).exists()
        folder = self.folder / (language + "-" + font[0] + "-" + theme);folder.mkdir()
        originals = folder / "originals";originals.mkdir()
        primary = None
        exclusive(self.host());self.idle();self.unchanged()
        self.fixture = label;self.fixture_closed = False
        assert self.device.adb("exec-out", "run-as", journey.PACKAGE, "sh", "-c",
            "test ! -e files/qa-f16-journey/" + label + " && echo absent").strip() == b"absent", "Native label already has a checkpoint; do not adopt or remove it"
        try:
            self.child(label, language, font, theme, False)
            state = json.loads(self.device.adb("exec-out", "run-as", journey.PACKAGE, "cat", "files/qa-f16-journey/" + label + "/state.json"))
            assert state["captureOnly"] and state["stage"] == "prepared"
            fixture = state["name"];assert fixture == "F16 " + label
            d = self.device;d.wait_owner("activity")
            matching = [node for node in d.tree.iter("node") if node.get("text") == fixture]
            assert matching, "Require the exact fresh fixture name before Maestro starts"
            self.write(label + "-fixture-identity.json", {"uniqueFixtureName": fixture, "matchingNativeRows": len(matching), "nativeLabel": label})
            assert d.permissions() == self.permissions and d.uid == self.uid and self.secure() == self.secure_before
            assert d.settings() == {"global:airplane_mode_on": "1", "global:wifi_on": "0", "system:font_scale": font}
            d.capture(label + "-before")
            validate_png((self.folder / (label + "-before.png")).read_bytes())
            ar = language == "ar"
            values = {"FIXTURE_NAME": fixture, "ARTIFACT_DIR": originals.as_posix(),
                "NEW": "مصروف متكرر جديد" if ar else "New recurring expense", "SAVE": "حفظ" if ar else "Save",
                "NAME_ERROR": "اكتب اسماً للمصروف المتكرر." if ar else "Enter a recurring expense name.",
                "ADVANCED": "خيارات الجدول المتقدمة" if ar else "Advanced schedule", "EVERY": "كل" if ar else "Every", "CANCEL": "إلغاء" if ar else "Cancel"}
            command = [str(self.java), "-classpath", str(CLI / "lib") + "/*", "maestro.cli.AppKt", "--device", "emulator-18820", "--platform", "android",
                "test", "--format", "junit", "--output", str(folder / "report.xml"), "--debug-output", str(folder / "debug")]
            mode_flow = write_mode_flow(folder / "flow.yaml", values)
            self.pins[str(mode_flow)] = sha(mode_flow)
            command += [str(mode_flow)]
            assert all(argument.isascii() for argument in command), "Non-ASCII argv is not qualified on this Windows JDK"
            self.write(label + "-command.json", {"command": command, "environment": values, "uid": d.uid, "frame": d.size,
                "flowSha256": sha(mode_flow), "flowEncoding": "UTF-8", "originalFlowSha256": sha(FLOW)})
            self.maestro(command, folder)
            self.write(label + "-driver-selection.json", validate_driver_selection(folder))
            validate_junit((folder / "report.xml").read_bytes())
            for name in ("bills", "name-error", "advanced"):
                validate_png((originals / (name + ".png")).read_bytes())
            d.wait_owner("activity")
            assert any(node.get("text") == fixture for node in d.tree.iter("node"))
            d.capture(label + "-after");validate_png((self.folder / (label + "-after.png")).read_bytes())
            assert d.permissions() == self.permissions and d.uid == self.uid and self.secure() == self.secure_before
            assert d.settings() == {"global:airplane_mode_on": "1", "global:wifi_on": "0", "system:font_scale": font}
            artifacts = [folder / "report.xml", *(originals / (name + ".png") for name in ("bills", "name-error", "advanced")),
                self.folder / (label + "-before.png"), self.folder / (label + "-after.png")]
            self.write(label + "-artifacts.json", {path.relative_to(self.folder).as_posix(): sha(path) for path in artifacts})
        except BaseException as error:
            primary = error
        finally:
            try:
                self.idle();exclusive(self.host());self.unchanged()
                self.child(label, language, font, theme, True)
                self.restored(label)
                assert self.device.permissions() == self.permissions and self.secure() == self.secure_before
            except BaseException as cleanup:
                self.errors.append(repr(cleanup))
                if primary is None:
                    primary = cleanup
                else:
                    primary.add_note("Same-fixture rollback withheld or failed: " + repr(cleanup))
            try:
                self.write(label + "-result.json", {"passed": primary is None, "primaryFailure": repr(primary) if primary else None,
                    "primaryNotes": getattr(primary, "__notes__", []), "fixtureClosed": self.fixture_closed, "pendingProcess": self.pending})
            except BaseException as diagnostic:
                if primary is None:
                    primary = diagnostic
                else:
                    primary.add_note("Mode receipt write failed: " + repr(diagnostic))
        if primary is not None:
            raise primary
        self.results.append({"language": language, "font": font, "theme": theme, "fixture": label, "passed": True})

    def execute(self):
        primary = None
        try:
            d = self.device;d.identity();self.permissions = d.permissions();self.uid = d.uid;self.installed = d.installed_pins();self.before = d.settings();self.secure_before = self.secure()
            assert self.before["global:wifi_on"] in ("0", "1")
            assert not any(os.environ.get(name) for name in ("_JAVA_OPTIONS", "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS")), "Unqualified automatic JVM options"
            version = subprocess.run([str(self.java), "-version"], check=True, capture_output=True, timeout=15)
            assert re.search(rb'version "17\.', version.stdout + version.stderr), "Require the inspected JDK17"
            (self.folder / "java-version.txt").write_bytes(version.stdout + version.stderr)
            validate_flow(FLOW.read_text(encoding="utf8"))
            inspection = EVIDENCE / "maestro-runtime-inspection-01/receipt.json"
            expected = json.loads(inspection.read_bytes())["jarHashes"]
            assert all(sha(CLI / "lib" / name) == digest for name, digest in expected.items())
            launcher = CLI / "bin/maestro.bat";text = launcher.read_text(encoding="utf8")
            assert "set DEFAULT_JVM_OPTS=" in text and 'maestro.cli.AppKt %*' in text
            sources = [Path(__file__), EVIDENCE / "recurring_journey.py", ROOT / "app/src/androidTest/java/com/saldovault/app/RecurringJourneyPhase.kt", FLOW, inspection, launcher, self.java,
                d.options.app_apk, d.options.test_apk]
            self.jars = sorted(str(path) for path in (CLI / "lib").glob("*.jar"))
            sources += [Path(path) for path in self.jars]
            sources += [path for root in ("app/src/main", "core/src/main") for path in (ROOT / root).rglob("*.kt")]
            self.pins = {str(path): sha(path) for path in sorted(set(sources))}
            self.write("preflight.json", {"settings": self.before, "secureSettings": self.secure_before, "permissions": self.permissions,
                "installedApkSha256": self.installed, "sourceRuntimeFlowSha256": self.pins, "classpathJars": self.jars, "modes": self.modes, "fixedHostPort": 7001})
            exclusive(self.host());self.idle()
            assert tuple(map(int, re.findall(r"(\d+)x(\d+)", d.shell("wm", "size").decode())[-1])) == (480, 1000)
            d.size = (480, 1000)
            d.shell("cmd", "connectivity", "airplane-mode", "enable");d.shell("svc", "wifi", "disable")
            d.wait_setting("global", "airplane_mode_on", "1");d.wait_setting("global", "wifi_on", "0");self.offline = True
            for mode in self.modes:
                self.mode(*mode)
        except BaseException as error:
            primary = error
            try:
                (self.folder / "primary-failure.txt").write_text(traceback.format_exc(), encoding="utf8")
            except BaseException as diagnostic:
                primary.add_note("Diagnostic write failed: " + repr(diagnostic))
        finally:
            try:
                assert self.offline and self.fixture_closed, "Native fixture closure is unqualified; retain offline scope and checkpoints"
                self.idle();exclusive(self.host());self.unchanged()
                assert self.device.permissions() == self.permissions and self.secure() == self.secure_before
                self.device.restore_host(self.before, self.permissions, self.installed);self.host_restored = True
            except BaseException as cleanup:
                self.errors.append(repr(cleanup))
                if primary is None:
                    primary = cleanup
                else:
                    primary.add_note("Original network restoration withheld or failed: " + repr(cleanup))
            try:
                self.write("controller.json", {"passed": primary is None and len(self.results) == len(self.modes), "primaryFailure": repr(primary) if primary else None,
                    "primaryNotes": getattr(primary, "__notes__", []), "cleanupFailures": self.errors, "hostSettingsRestored": self.host_restored,
                    "fixtureClosed": self.fixture_closed, "pendingProcess": self.pending, "results": self.results, "requestedModes": self.modes, "releaseAuthorized": False})
            except BaseException as diagnostic:
                if primary is None:
                    primary = diagnostic
                else:
                    primary.add_note("Controller write failed: " + repr(diagnostic))
        if primary is not None:
            raise primary


def self_check():
    from tempfile import TemporaryDirectory
    from unittest.mock import Mock, patch
    from types import SimpleNamespace
    empty = {"java": [], "boundEndpoints": []}
    own = {"java": [{"pid": 101, "commandSha256": "a" * 64, "executable": "java.exe", "created": "now"}],
        "boundEndpoints": [{"pid": 101, "port": 7001, "address": "127.0.0.1", "remotePort": 0, "remoteAddress": "0.0.0.0", "observedState": 0}]}
    assert not exclusive(empty) and exclusive(own, 101)
    from copy import deepcopy
    for change in ({"pid": 0}, {"pid": 202}, {"remoteAddress": "127.0.0.2"}, {"remotePort": False}, {"observedState": None}):
        data = deepcopy(own);data["boundEndpoints"][0].update(change)
        try:exclusive(data, 101)
        except AssertionError:pass
        else:raise AssertionError("Unknown or foreign bound endpoint admitted")
    for state in (0, 2):
        data = deepcopy(own);data["boundEndpoints"][0]["observedState"] = state
        assert exclusive(data, 101)  # Raw provider state is retained, never a Listen classification.
    connected = deepcopy(empty)
    connected["boundEndpoints"] = [{"pid": 0, "port": 7001, "address": "127.0.0.1", "remotePort": 49000, "remoteAddress": "127.0.0.1", "observedState": 11}]
    assert not exclusive(connected), "Non-bound row became ownership proof"
    own_connected = deepcopy(connected);own_connected["java"] = deepcopy(own["java"]);own_connected["boundEndpoints"][0]["pid"] = 101
    assert not exclusive(own_connected, 101), "Owned connected row became bound-endpoint proof"
    foreign_connected = deepcopy(connected);foreign_connected["boundEndpoints"][0]["pid"] = 202
    mixed = deepcopy(own);mixed["boundEndpoints"].extend(foreign_connected["boundEndpoints"])
    for data, owner in ((foreign_connected, None), (mixed, 101)):
        try:exclusive(data, owner)
        except AssertionError:pass
        else:raise AssertionError("Foreign live connected endpoint admitted")
    for data, owner in ((own, None), (own, 102), ({"java": [], "boundEndpoints": own["boundEndpoints"]}, 101)):
        try:
            exclusive(data, owner)
        except AssertionError:
            pass
        else:
            raise AssertionError("Foreign/unproven listener admitted")
    validate_flow(FLOW.read_text(encoding="utf8"))
    good = b'<testsuite tests="1" failures="0"><testcase status="SUCCESS"/></testsuite>'
    validate_junit(good)
    for raw in (good.replace(b"SUCCESS", b"FAILED"), good.replace(b"failures=\"0\"", b"failures=\"1\""), b"<testsuite/>"):
        try:
            validate_junit(raw)
        except AssertionError:
            pass
        else:
            raise AssertionError("Wrong JUnit accepted")
    def chunk(kind, raw):
        return struct.pack(">I", len(raw)) + kind + raw + struct.pack(">I", zlib.crc32(kind + raw))
    def png(width):
        return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, 1000, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress((b"\0" + b"\0" * width * 4) * 1000)) + chunk(b"IEND", b"")
    validate_png(png(480))
    for raw in (png(479), png(480)[:-1], b"not a PNG"):
        try:
            validate_png(raw)
        except AssertionError:
            pass
        else:
            raise AssertionError("Wrong/incomplete PNG accepted")
    with TemporaryDirectory() as folder:
        selection = Path(folder) / "selection" / "debug";selection.mkdir(parents=True)
        log = selection / "maestro.log"
        line = "20:48:32.834 [ INFO] maestro.cli.command.TestCommand.runShardSuite: [shard 1] Selected device emulator-18820 using port 7001 with execution plan ExecutionPlan()"
        log.write_text(line + "\n", encoding="utf8")
        assert validate_driver_selection(selection.parent)["selected"]["port"] == "7001"
        for bad in ("", line.replace("18820", "5554"), line.replace("7001", "7002"), line.replace("shard 1", "shard 2"), line + "\n" + line):
            log.write_text(bad + "\n", encoding="utf8")
            try:validate_driver_selection(selection.parent)
            except AssertionError:pass
            else:raise AssertionError("Wrong or ambiguous selected-device/port log accepted")
        assert validate_driver_selection(EVIDENCE / "maestro-f16-m10q02/en-1-dark")["selected"]["device"] == "emulator-18820"
        for failure in (None, "bind", "close", "bind-and-close"):
            sockets = [];primary = OSError("owned probe refused")
            def make_socket(family, kind):
                endpoint = Mock();endpoint.getsockname.return_value = ("owned", 7001);sockets.append(endpoint)
                if failure in ("bind", "bind-and-close") and len(sockets) == 2:endpoint.bind.side_effect = primary
                if failure == "close" and len(sockets) == 2:endpoint.close.side_effect = primary
                if failure == "bind-and-close" and len(sockets) == 2:endpoint.close.side_effect = OSError("secondary close refused")
                return endpoint
            with patch.object(socket, "socket", side_effect=make_socket):
                try:proof = exclusive_free_bind()
                except OSError as error:
                    assert failure and error is primary
                    if failure == "bind-and-close":assert "secondary close refused" in error.__notes__[0]
                else:assert failure is None and proof["allOwnedSocketsClosed"] and len(proof["families"]) == 2
            assert len(sockets) == 2 and all(endpoint.close.call_count == 1 for endpoint in sockets)
            for endpoint in sockets:endpoint.listen.assert_not_called()
        d = SimpleNamespace(folder=Path(folder), adb=lambda *a: b"absent")
        with patch.object(journey, "Device", return_value=d):
            r = Run("mock", JAVA)
        r.host = lambda: empty;r.idle = Mock();r.unchanged = Mock()
        refused = OSError("bound elsewhere")
        with patch.object(sys.modules[__name__], "exclusive_free_bind", side_effect=refused), patch.object(subprocess, "Popen") as start:
            try:r.maestro(["mock-java"], Path(folder))
            except OSError as error:assert error is refused and r.pending is None
            else:raise AssertionError("Failed exclusive-bind probe started Java")
            start.assert_not_called()
        del r.host
        for write_failure in [False,True]:
            primary=subprocess.TimeoutExpired("owned PS observer",20,output=b"partial\r\n",stderr=b"diagnostic\xff")
            original_write=r.write
            if write_failure:r.write=Mock(side_effect=OSError("write refused"))
            with patch.object(subprocess,"run",side_effect=primary):
                try:r.host()
                except subprocess.TimeoutExpired as actual:
                    assert actual is primary
                    if write_failure:assert "write refused" in actual.__notes__[0]
                    else:
                        data=json.loads((r.folder/f"host-ownership-{r.observation:04d}-failed.json").read_bytes())
                        assert data["stdoutHex"]==b"partial\r\n".hex() and data["stderrHex"]==b"diagnostic\xff".hex() and data["budgetSeconds"]==20
                else:raise AssertionError("Observer timeout swallowed")
            r.write=original_write
        with patch.object(subprocess,"run",return_value=subprocess.CompletedProcess([],0,json.dumps(empty).encode(),b"")):
            assert r.host()==empty
        with patch.object(subprocess,"run",return_value=subprocess.CompletedProcess([],1,b"",b"provider refused")):
            try:r.host()
            except subprocess.CalledProcessError:pass
            else:raise AssertionError("Provider failure became empty ownership")
        r.host = lambda: own;r.idle = Mock();r.unchanged = Mock();r.child = Mock()
        try:
            r.mode("en", "1.0", "dark")
        except AssertionError:
            r.child.assert_not_called()
        else:
            raise AssertionError("Foreign port allowed fixture actions")
        r.host = lambda: empty;r.folder = Path(folder) / "primary";r.folder.mkdir()
        primary = RuntimeError("prepare child failure")
        calls = []
        def child(label, language, font, theme, restore):
            calls.append(restore)
            if not restore:
                raise primary
        r.child = child;r.restored = lambda label: setattr(r, "fixture_closed", True)
        d.permissions = lambda: [];r.permissions = [];r.secure = lambda: {};r.secure_before = {}
        try:
            r.mode("en", "1.0", "dark")
        except RuntimeError as error:
            assert error is primary and r.fixture_closed and not r.pending and calls == [False, True]
            result = json.loads(next(r.folder.glob("*-result.json")).read_bytes())
            assert not result["passed"] and result["fixtureClosed"]
        else:
            raise AssertionError("Child failure became a pass after rollback")
        for name, during, pending in (("owned", own, False), ("unobserved", empty, False), ("pending", own, True)):
            r.folder = Path(folder) / name;r.folder.mkdir()
            observations = iter([empty, empty, during, empty]);r.host = lambda: next(observations)
            r.pending = None
            class Process:
                pid = 101
                returncode = 0 if not pending else None
                polls = 0
                def poll(self):
                    self.polls += 1
                    return None if pending or self.polls == 1 else 0
                def wait(self, timeout):
                    raise subprocess.TimeoutExpired("mock owned Java", timeout)
            times = [0, 241, 242] if pending else [0, 1]
            with patch.object(subprocess, "Popen", return_value=Process()) as start, patch.object(time, "monotonic", side_effect=times), patch.object(time, "sleep"), patch.object(sys.modules[__name__], "exclusive_free_bind", return_value={"allOwnedSocketsClosed": True}):
                try:
                    r.maestro(["mock-java"], r.folder)
                except AssertionError:
                    assert name != "owned" and bool(r.pending) == pending
                else:
                    assert name == "owned" and not r.pending
                start.assert_called_once()
    print("Maestro admission, exact artifacts and primary/rollback controls pass; no device or Java access")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-check", action="store_true")
    parser.add_argument("--execute", action="store_true")
    parser.add_argument("--run")
    parser.add_argument("--java", type=Path, default=JAVA)
    parser.add_argument("--mode", action="append", choices=[language + "-" + font[0] + "-" + theme for language, font, theme in MODES])
    args = parser.parse_args()
    if args.self_check:
        self_check();return
    assert args.execute and re.fullmatch(r"[a-z0-9]{1,8}", args.run or ""), "Require explicit exclusive device/port baton and fresh label"
    Run(args.run, args.java, args.mode).execute()


if __name__ == "__main__":
    main()
