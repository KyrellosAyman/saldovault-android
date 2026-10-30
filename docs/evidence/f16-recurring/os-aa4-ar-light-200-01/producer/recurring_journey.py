"""Actual OS recurring journey. Source preparation is safe with --self-check; execution needs the device baton.

This controller never builds, installs, changes permissions, or operates another AVD.
Use --capture-only for compatible before/current MainActivity originals, --prepare-only
to leave that authenticated fixture open for a separate read-only driver, and --restore-only
with the same run identity to finish its independent native readback and raw restoration.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shlex
import struct
import subprocess
import sys
import time
import traceback
import xml.etree.ElementTree as ET

if sys.flags.optimize:
    raise SystemExit("Run without -O: journey guards must remain enabled")

ROOT = Path(__file__).resolve().parents[3]
PACKAGE = "com.saldovault.app"
RUNNER = PACKAGE + ".test/" + PACKAGE + ".VaultTestRunner"
ADB = ["C:/Users/User/AppData/Local/Android/Sdk/platform-tools/adb.exe", "-s", "emulator-18820"]


def assert_native_log_clean(content):
    assert not re.search(r"(?im)^\s*(?:Suppressed:|Caused by:)|TimeoutException|TimeoutCancellationException|timed out|teardown timeout", content),"Unexpected late native failure"


def bounds(value):
    match = re.fullmatch(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", value)
    if not match:
        raise ValueError("Malformed native rectangle")
    result = tuple(map(int, match.groups()))
    if min(result) < 0 or result[2] <= result[0] or result[3] <= result[1]:
        raise ValueError("Empty or off-screen native rectangle")
    return result


def named(node, label, prefix=False):
    values = [node.get(key, "") for key in ["text", "content-desc", "hint"]]
    values += node.get("text", "").splitlines()
    return any(value.startswith(label) if prefix else value == label for value in values)


def main_activity_resumed(activity):
    return bool(re.search(r"(?:topResumedActivity|mResumedActivity)=ActivityRecord\{[^\n]*\bu\d+ com\.saldovault\.app/(?:com\.saldovault\.app\.|\.)MainActivity(?:\s|\})", activity))


def window_frame(block):
    values=re.findall(r"^\s+Frames: [^\n]*\bframe=(\[-?\d+,-?\d+\]\[-?\d+,-?\d+\])",block,re.M)
    assert len(values)==1,"Missing/ambiguous full native window frame"
    return bounds(values[0])


def ime_frame(block):
    left,top,right,bottom=window_frame(block)
    values=re.findall(r"\bmGivenVisibleInsets=(\[\d+,\d+\]\[\d+,\d+\])",block)
    assert len(values)==1,"Missing/ambiguous actual IME visible insets"
    inset=list(map(int,re.findall(r"\d+",values[0])))
    return bounds(f"[{left+inset[0]},{top+inset[1]}][{right-inset[2]},{bottom-inset[3]}]")


def arrival_ime_frame(method, windows, expected):
    method=method.replace("\r\n","\n");windows=windows.replace("\r\n","\n")
    block=focused_window(windows,expected["uid"],expected["scope"],expected["title"])
    assert re.search(r"Window #\d+ Window\{(\S+)",block)[1]==expected["token"],"App window changed during IME arrival"
    def one(pattern):
        values=re.findall(pattern,method,re.M);assert len(values)==1,"Unknown/ambiguous current IME identity"
        return values[0]
    assert one(r"^\s+mCurId=(\S+)$")==expected["component"]
    assert one(r"^\s+mCurIntent=Intent \{[^\n]*\bcmp=(\S+)[^\n]*\}")==expected["component"]
    client=one(r"^\s+mCurClient=ClientState\{[^\n]*\bmUid=(\d+) mPid=(\d+) [^\n]*\}$")
    assert client==(str(expected["uid"]),expected["pid"]),"IME client has another owner/process"
    shown=one(r"^\s+mInputShown=(true|false)$")=="true"
    candidates=[part for part in re.split(r"(?=\s+Window #\d+ Window\{)",windows)
        if re.search(r"\bty=(INPUT_METHOD|2011)\b",part) and "mHasSurface=true" in part and "isVisible=true" in part]
    assert len(candidates)<=1,"IME arrival surface is ambiguous"
    if not candidates:return None
    candidate=candidates[0]
    assert re.search(r"mOwnerUid="+str(expected["imeUid"])+r"\b",candidate) and re.search(r"\bpackage="+re.escape(expected["component"].split("/")[0])+r"\s",candidate),"IME surface has another owner"
    token=re.search(r"Window #\d+ Window\{(\S+)",candidate)[1]
    assert re.findall(r"mInputMethodWindow=Window\{(\S+) u\d+ InputMethod\}",windows)==[token],"Current IME window identity differs"
    rectangle=window_frame(candidate)
    assert rectangle[2]<=expected["size"][0] and rectangle[3]<=expected["size"][1],"IME arrival window exceeds display"
    values=re.findall(r"\bmGivenVisibleInsets=(\[\d+,\d+\]\[\d+,\d+\])",candidate);assert len(values)==1
    inset=list(map(int,re.findall(r"\d+",values[0])))
    # Only arrival may wait on the observed full-height inset; ordinary geometry stays strict.
    if inset==[0,rectangle[3]-rectangle[1],0,0]:return None
    frame=ime_frame(candidate)
    return frame if shown else None


def switch_parent(parent, label, checked):
    assert parent.get("package")==PACKAGE and parent.get("enabled")=="true" and parent.get("clickable")=="true" and parent.get("checkable")=="true","Invalid native switch parent"
    assert parent.get("checked")==str(checked).lower(),"Native switch state differs before input"
    assert sum(named(node,label) for node in parent.iter("node"))==1,"Native switch parent name differs"


def switch_child(parent, label, checked, rtl, allow_missing=False):
    switch_parent(parent,label,checked)
    parent_bounds=bounds(parent.get("bounds",""));found=[]
    def blank(node):
        return node.get("package")==PACKAGE and node.get("class")=="android.view.View" and node.get("enabled")=="true" and all(not node.get(key) for key in ["text","content-desc","hint"]) and node.get("clickable")=="false" and node.get("checkable")=="false"
    for child in parent:
        descendants=list(child)
        if not blank(child) or len(descendants)!=1 or not blank(descendants[0]):continue
        rectangle=bounds(child.get("bounds",""))
        if (rectangle[0] if rtl else rectangle[2])!=(parent_bounds[0] if rtl else parent_bounds[2]):continue
        assert parent_bounds[0]<=rectangle[0]<rectangle[2]<=parent_bounds[2] and parent_bounds[1]<=rectangle[1]<rectangle[3]<=parent_bounds[3],"Native switch child exceeds its parent"
        found.append(child)
    assert len(found)<=1,"Native end-side switch child is ambiguous"
    if not found and allow_missing:return None
    assert found,"Native end-side switch child is missing"
    return found[0]


def dialog_identity(tree, frame, title, heading_required=True):
    # The supported CLI exposes the active AX root, not AccessibilityWindowInfo.title.
    headings=[node for node in tree.iter("node") if node.get("text")==title and node.get("package")==PACKAGE]
    assert len(headings)<=1 and (headings or not heading_required),"Active native dialog heading differs"
    editor=title in ["Recurring expense","مصروف متكرر","Edit recurring expense","تعديل المصروف المتكرر","Actual payment","السداد الفعلي","Correct actual payment","تصحيح السداد الفعلي"]
    actions=[("Save","حفظ"),("Cancel","إلغاء")] if editor else [("Close","إغلاق")]
    for candidates in actions:
        found=[node for node in tree.iter("node") if node.get("package")==PACKAGE and node.get("text") in candidates]
        assert len(found)==1,"Active native dialog action pair differs"
        headings+=found
    for node in headings:
        left,top,right,bottom=bounds(node.get("bounds",""))
        assert frame[0]<=left<right<=frame[2] and frame[1]<=top<bottom<=frame[3],"Dialog identity lies outside focused native frame"


def focused_window(windows, uid, scope, title):
    match = re.search(r"mCurrentFocus=Window\{(\S+) u\d+ (.+?)\}", windows)
    assert match, "No current native window"
    token, actual_title = match.groups()
    blocks = re.split(r"(?=\s+Window #\d+ Window\{)", windows)
    current = [part for part in blocks if re.search(r"Window #\d+ Window\{" + re.escape(token) + r"\s", part)]
    assert len(current) == 1, "Focused native window cannot be resolved uniquely"
    block = current[0]
    assert re.search(r"mOwnerUid=" + str(uid) + r"\b", block), "Native window has another owner"
    assert "mHasSurface=true" in block, "Focused app surface is not present"
    if scope == "dialog":
        assert re.search(r"\bty=(APPLICATION|2)\b", block), "Expected a native application dialog"
        hosts=[part for part in blocks if re.search(r"mOwnerUid="+str(uid)+r"\b",part) and re.search(r"\bty=(BASE_APPLICATION|1)\b",part) and "mHasSurface=true" in part]
        assert len(hosts)==1 and hosts[0]!=block,"Dialog lacks a distinct underlying native Activity window"
        window_frame(block);window_frame(hosts[0])
    else:
        assert actual_title in [PACKAGE + "/" + PACKAGE + ".MainActivity", PACKAGE + "/.MainActivity"], actual_title
        assert re.search(r"\bty=(BASE_APPLICATION|1)\b", block), "Expected full MainActivity ownership"
    return block


def target_instrumentation(dump, uid):
    # API36 rejects the dedicated instrumentation command; use its supported process section.
    header = "ACTIVITY MANAGER RUNNING PROCESSES (dumpsys activity processes)\n"
    assert dump.count(header) == 1 and uid is not None, "Unrecognized instrumentation observation"
    processes = dump.split(header, 1)[1]
    markers = list(re.finditer(r"^  OOM levels:\n", processes, re.M))
    assert len(markers) == 1, "Incomplete process/instrumentation section"
    section, after = processes[:markers[0].start()], processes[markers[0].end():]
    assert re.search(r"\n  Process OOM control \(\d+ total,", after), "Incomplete process dump"
    if not section.strip():
        return False
    assert section.startswith("  Active instrumentation:\n"), "Unrecognized process preamble"
    blocks = re.split(r"(?=^    Instrumentation #\d+: )", section.removeprefix("  Active instrumentation:\n"), flags=re.M)
    assert not blocks[0] and len(blocks) > 1, "Unrecognized instrumentation list"
    target = False
    seen = set()
    for block in blocks[1:]:
        entry = re.match(r"    Instrumentation #(\d+): ActiveInstrumentation\{[a-f0-9]+ \{([^{} ]+/[^{} ]+)\}(?: FINISHED)? (\d+) procs\}\n", block)
        assert entry and entry[1] not in seen, "Unrecognized/duplicate instrumentation entry"
        seen.add(entry[1])
        def field(pattern):
            values = re.findall(pattern, block, re.M)
            assert len(values) == 1, "Missing/ambiguous instrumentation identity"
            return values[0]
        component, finished = field(r"^      mClass=ComponentInfo\{([^{} ]+/[^{} ]+)\} mFinished=(true|false)$")
        assert component == entry[2], "Instrumentation component disagreement"
        assert (" FINISHED " in entry[0]) == (finished == "true"), "Instrumentation completion disagreement"
        package = field(r"^      mTargetInfo=ApplicationInfo\{[a-f0-9]+ ([\w.]+)\}$")
        assert field(r"^        packageName=([\w.]+)$") == package
        target_uid = int(field(r"^        uid=(\d+) flags=.*$"))
        targets = field(r"^      mTargetProcesses=\[([^\]\n]*)\]$")
        running = field(r"^      mRunningProcesses:\n((?:        #\d+: ProcessRecord\{[^\n]+\}\n)*)")
        assert len(running.splitlines()) == int(entry[3]), "Instrumentation process count disagreement"
        assert re.search(r"^      mArguments=[^\n]+\n?\s*\Z", block, re.M), "Truncated instrumentation entry"
        target |= (package == PACKAGE or target_uid == uid or
                   component.split("/", 1)[0] in [PACKAGE, PACKAGE + ".test"] or
                   any(value.strip().split(":", 1)[0] == PACKAGE for value in targets.split(",")))
    return target


class Device:
    def __init__(self, options):
        self.options = options
        self.folder = ROOT / "docs/evidence/f16-recurring" / options.run
        self.folder.mkdir(exist_ok=options.restore_only)
        self.remote = "files/qa-f16-journey/" + options.run
        self.sequence = len(list(self.folder.glob("*.xml")))
        self.scope, self.title = "activity", None
        self.phase_pending = False
        self.dialog_tokens = {}
        self.live_pid = None
        self.uid = None

    def adb(self, *args, timeout=40, check=True):
        result = subprocess.run(ADB + list(args), capture_output=True, timeout=timeout)
        if check and result.returncode:
            raise RuntimeError("Owned ADB command failed: " + repr(args) + "\n" + result.stderr.decode(errors="replace"))
        return result.stdout

    def shell(self, *args, **kwargs):
        return self.adb("shell", shlex.join(list(args)), **kwargs)

    def identity(self):
        assert self.shell("getprop", "ro.boot.qemu.avd_name").strip() == b"SaldoVault_Recurring_API36"

    def record(self, action, **fields):
        with (self.folder / "actions.jsonl").open("a", encoding="utf8") as stream:
            stream.write(json.dumps({"action": action, **fields}, ensure_ascii=False) + "\n")
        if action=="native-phase":print(json.dumps({"nativePhasePassed":fields["method"],"run":self.options.run}),flush=True)

    def settings(self):
        return {area + ":" + key: self.shell("settings", "get", area, key).decode().strip() for area, key in
                [("global", "airplane_mode_on"), ("global", "wifi_on"), ("system", "font_scale")]}

    def permissions(self):
        package = self.shell("dumpsys", "package", PACKAGE).decode()
        assert "DEBUGGABLE" in package
        identities = set(re.findall(r"^\s+(?:appId|userId)=(\d+)\s*$", package, re.M))
        assert len(identities) == 1, "Missing/ambiguous application UID"
        self.uid = int(identities.pop())
        lines = [line.strip() for line in package.splitlines() if "granted=" in line]
        for permission in ["READ_SMS", "RECEIVE_SMS", "RECORD_AUDIO", "POST_NOTIFICATIONS"]:
            assert re.search(r"android.permission\." + permission + r":\s+granted=false", package)
        return lines

    def installed_pins(self):
        pins = {}
        for package, source in [(PACKAGE, self.options.app_apk), (PACKAGE + ".test", self.options.test_apk)]:
            expected = hashlib.sha256(source.read_bytes()).hexdigest()
            location = self.shell("pm", "path", package).decode().strip().removeprefix("package:")
            assert location.startswith("/data/app/") and location.endswith("/base.apk")
            actual = self.shell("sha256sum", location).decode().split()[0]
            assert expected == actual, "Installed APK differs from the requested artifact"
            pins[package] = actual
        return pins

    def wait_setting(self, area, key, value):
        deadline = time.monotonic() + 20
        while self.shell("settings", "get", area, key).decode().strip() != value:
            assert time.monotonic() < deadline, "Device setting did not settle: " + key
            time.sleep(0.1)

    def cold_stop(self):
        assert not self.phase_pending, "Never stop a still-running native phase"
        self.identity()
        dump = self.shell("dumpsys", "activity").decode().replace("\r\n", "\n")
        self.record("cold-stop-instrumentation-observation", dump=dump)
        if target_instrumentation(dump, self.uid):
            self.phase_pending = True
            raise AssertionError("Native target instrumentation is still registered; retain fixture and offline state")
        old = self.shell("pidof", PACKAGE, check=False).decode().strip()
        self.shell("am", "force-stop", PACKAGE)
        assert not self.shell("pidof", PACKAGE, check=False).strip()
        self.dialog_tokens={};self.live_pid=None
        self.record("cold-process-stop", oldPid=old, processAbsent=True)
        return old

    def restore_host(self, before, permissions, pins):
        # FX startup must not remain alive when the original network becomes available.
        self.cold_stop()
        self.shell("cmd","connectivity","airplane-mode","enable" if before["global:airplane_mode_on"]=="1" else "disable")
        self.shell("svc","wifi","enable" if before["global:wifi_on"]=="1" else "disable");self.wait_setting("global","wifi_on",before["global:wifi_on"])
        self.shell("settings","put","system","font_scale",before["system:font_scale"]);self.wait_setting("system","font_scale",before["system:font_scale"])
        deadline=time.monotonic()+15
        while True:
            actual={"settings":self.settings(),"permissions":self.permissions(),"installedApkSha256":self.installed_pins()}
            self.record("host-restoration-readback",**actual)
            if actual=={"settings":before,"permissions":permissions,"installedApkSha256":pins}:break
            assert time.monotonic()<deadline,"Original host settings/permission flags did not settle"
            time.sleep(0.1)

    def export_native(self):
        self.identity()
        destination=self.folder/"native";destination.mkdir(exist_ok=True)
        names=self.adb("exec-out","run-as",PACKAGE,"ls","-1",self.remote).decode().splitlines()
        manifest={}
        for name in names:
            if not name.endswith(".json"):continue
            assert re.fullmatch(r"[A-Za-z0-9-]+\.json",name),"Unrecognized private receipt filename"
            data=self.adb("exec-out","run-as",PACKAGE,"cat",self.remote+"/"+name);json.loads(data)
            digest=hashlib.sha256(data).hexdigest()
            assert self.adb("exec-out","run-as",PACKAGE,"sha256sum",self.remote+"/"+name).decode().split()[0]==digest
            target=destination/name
            if target.exists():assert target.read_bytes()==data,"Refuse replacing a retained native receipt"
            else:target.write_bytes(data)
            assert hashlib.sha256(target.read_bytes()).hexdigest()==digest
            manifest[name]=digest
        assert {"preimage.json","state.json","restoration.json","cold-restored.json"}<=manifest.keys()
        (destination/"export-sha256.json").write_text(json.dumps(manifest,indent=2)+"\n",encoding="utf8")

    def phase(self, method):
        assert method in {"prepare", "created", "edited", "paused", "paid", "corrected", "coldReadback", "readOnlyReadback", "restore", "verifyRestored"}
        old_pid = self.cold_stop()
        if method == "coldReadback":
            assert old_pid.isdigit(), "Cold readback requires an actually running MainActivity predecessor"
        command = ["am", "instrument", "-w", "-r", "-e", "class", PACKAGE + ".RecurringJourneyPhase#" + method,
                   "-e", "evaluationLabel", self.options.run, "-e", "f16Journey", "true",
                   "-e", "journeyLanguage", self.options.language, "-e", "journeyTheme", self.options.theme,
                   "-e", "captureOnly", str(self.options.capture_only).lower(),
                   "-e", "expectedFingerprint", self.options.expected_fingerprint, RUNNER]
        process = subprocess.Popen(ADB + ["shell", shlex.join(command)], stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        self.phase_pending = True
        try:
            try:
                output, error = process.communicate(timeout=100)
            except subprocess.TimeoutExpired:
                # Leave native cleanup time; killing adb does not stop instrumentation safely.
                output, error = process.communicate(timeout=100)
        except subprocess.TimeoutExpired:
            self.record("native-phase-still-running", method=method, durablePreimageRetained=True)
            raise
        self.phase_pending = False
        count = len(list(self.folder.glob(method + "-*.log")))
        log = self.folder / f"{method}-{count:02d}.log"
        log.write_bytes(output);log.with_suffix(".stderr.txt").write_bytes(error)
        summary = log.with_suffix(".json")
        parsed = subprocess.run([sys.executable, str(ROOT / "scripts/summarize_android.py"), str(log), "--output", str(summary)], capture_output=True)
        assert parsed.returncode == 0
        result = json.loads(summary.read_bytes())
        assert process.returncode == 0 and result["runner_completed"] and result["all_passed"] and result["completed_cases"] == result["passed"] == 1 and result["failed"] == result["skipped"] == 0, method
        assert_native_log_clean(log.read_text(encoding="utf8",errors="replace")+"\n"+log.with_suffix(".stderr.txt").read_text(encoding="utf8",errors="replace"))
        self.record("native-phase", method=method, summary=summary.name)

    def native_state(self):
        return json.loads(self.adb("exec-out", "run-as", PACKAGE, "cat", self.remote + "/state.json"))

    def observe(self):
        self.identity()
        remote = "/sdcard/f16-" + self.options.run + ".xml"
        self.shell("uiautomator", "dump", remote)
        xml = self.adb("exec-out", "cat", remote)
        tree = ET.fromstring(xml)
        windows = self.shell("dumpsys", "window", "-a").decode()
        activity = self.shell("dumpsys", "activity", "activities").decode()
        self.sequence += 1
        stem = f"{self.sequence:03d}"
        (self.folder / (stem + ".xml")).write_bytes(xml)
        (self.folder / (stem + "-windows.txt")).write_text(windows, encoding="utf8")
        (self.folder / (stem + "-activity.txt")).write_text(activity, encoding="utf8")
        assert main_activity_resumed(activity), "Full MainActivity is not resumed"
        block=focused_window(windows, self.uid, self.scope, self.title)
        self.focused_token=re.search(r"Window #\d+ Window\{(\S+)",block)[1]
        assert any(node.get("package") == PACKAGE for node in tree.iter("node")), "AX root is not the app"
        pid=self.shell("pidof",PACKAGE).decode().strip();assert pid.isdigit(),"Main app process identity is ambiguous"
        if pid!=self.live_pid:self.dialog_tokens={}
        self.live_pid=pid
        live={re.search(r"Window #\d+ Window\{(\S+)",part)[1] for part in re.split(r"(?=\s+Window #\d+ Window\{)",windows)
              if re.search(r"Window #\d+ Window\{",part) and re.search(r"mOwnerUid="+str(self.uid)+r"\b",part) and re.search(r"\bty=(APPLICATION|2)\b",part) and "mHasSurface=true" in part}
        self.dialog_tokens={token:title for token,title in self.dialog_tokens.items() if token in live}
        if self.scope=="dialog":
            token=re.search(r"Window #\d+ Window\{(\S+)",block)[1]
            heading_required=self.dialog_tokens.get(token)!=self.title
            dialog_identity(tree,window_frame(block),self.title,heading_required)
            self.dialog_tokens[token]=self.title
            self.record("native-dialog-identity",titleAuthority="Exact active AX heading at token binding; unchanged focused token and fresh action pair thereafter",expectedTitle=self.title,headingRequired=heading_required,processPid=pid,focusedToken=token,focusedFrame=window_frame(block),xml=stem+".xml")
        else:self.dialog_tokens={}
        self.tree, self.windows = tree, windows
        self.parents = {child: parent for parent in tree.iter() for child in parent}
        return tree

    def wait_owner(self, scope, title=None):
        self.scope, self.title = scope, title
        deadline = time.monotonic() + 20
        while True:
            try:
                return self.observe()
            except AssertionError:
                if time.monotonic() >= deadline:
                    raise
                time.sleep(0.2)

    def ime(self):
        deadline=time.monotonic()+3
        while True:
            if "mInputShown=true" not in self.shell("dumpsys", "input_method").decode():return None
            windows = self.shell("dumpsys", "window", "-a").decode()
            candidates = []
            for block in re.split(r"(?=\s+Window #\d+ Window\{)", windows):
                if not re.search(r"\bty=(INPUT_METHOD|2011)\b", block) or "mHasSurface=true" not in block or "isVisible=true" not in block:continue
                candidates.append(ime_frame(block))
            assert len(candidates)<=1,"The actual visible IME frame is ambiguous"
            if candidates:return candidates[0]
            assert time.monotonic()<deadline,"Shown IME never acquired a visible native surface"
            time.sleep(0.05)

    def wait_ime_arrival(self):
        component=self.shell("settings","get","secure","default_input_method").decode().strip()
        assert re.fullmatch(r"[\w.]+/[\w.$]+",component),"Unknown configured IME"
        package=self.shell("dumpsys","package",component.split("/")[0]).decode()
        identities=set(re.findall(r"^\s+(?:appId|userId)=(\d+)\s*$",package,re.M));assert len(identities)==1
        expected={"uid":self.uid,"pid":self.live_pid,"token":self.focused_token,"scope":self.scope,"title":self.title,
            "component":component,"imeUid":int(identities.pop()),"size":self.size}
        if self.scope=="dialog":assert self.dialog_tokens.get(self.focused_token)==self.title
        deadline=time.monotonic()+10;previous=None
        while True:
            raw_method=self.shell("dumpsys","input_method");raw_windows=self.shell("dumpsys","window","-a")
            raw_pid=self.shell("pidof",PACKAGE)
            number=len(list(self.folder.glob("ime-arrival-*-method.txt")));stem=f"ime-arrival-{number:03d}"
            (self.folder/(stem+"-method.txt")).write_bytes(raw_method)
            (self.folder/(stem+"-windows.txt")).write_bytes(raw_windows)
            (self.folder/(stem+"-pid.txt")).write_bytes(raw_pid)
            pid=raw_pid.decode().strip()
            self.record("ime-arrival-observation",stem=stem,pid=pid,expected=expected)
            assert pid==expected["pid"],"App process changed during IME arrival"
            frame=arrival_ime_frame(raw_method.decode(),raw_windows.decode(),expected)
            assert time.monotonic()<deadline,"Actual IME arrival did not acquire stable valid geometry"
            if frame is not None and frame==previous:
                self.record("ime-arrival-stable",frame=frame,latestStem=stem,consecutiveEqualValid=2)
                return frame
            previous=frame
            time.sleep(0.05)

    def capture(self, name):
        self.observe()
        data = self.adb("exec-out", "screencap", "-p")
        assert data.startswith(bytes.fromhex("89504e470d0a1a0a"))
        assert struct.unpack(">II", data[16:24]) == self.size
        (self.folder / (name + ".png")).write_bytes(data)

    def swipe(self, direction, distance=None):
        self.observe()
        viewports = [bounds(node.get("bounds", "")) for node in self.tree.iter("node") if node.get("scrollable") == "true"]
        assert viewports, "No native scroll viewport"
        left, top, right, bottom = max(viewports, key=lambda r: (r[2]-r[0])*(r[3]-r[1]))
        ime = self.ime()
        if ime:
            bottom = min(bottom, ime[1]-8)
        assert bottom-top >= 100
        x = (left+right)//2;high = top+(bottom-top)//5;low = bottom-(bottom-top)//5
        if distance is not None:
            span=min(int(distance),low-high);assert span>0
            high=(top+bottom-span)//2;low=high+span
        self.shell("input", "swipe", str(x), str(low if direction == "down" else high), str(x), str(high if direction == "down" else low), "300")
        self.record("os-swipe", direction=direction, viewport=[left, top, right, bottom],requestedDistance=distance)

    def matches(self, label, *, prefix=False, context=None, editable=False):
        roots = [self.tree]
        if context:
            anchors = [node for node in self.tree.iter("node") if named(node, context)]
            if len(anchors) != 1:
                return []
            ancestor = anchors[0]
            while ancestor in self.parents:
                if ancestor.get("scrollable")=="true":return []
                found = [node for node in ancestor.iter("node") if named(node, label, prefix)]
                if len(found) == 1:
                    roots = [ancestor];break
                ancestor = self.parents[ancestor]
            else:
                return []
        found = []
        for node in roots[0].iter("node"):
            if not named(node, label, prefix):
                continue
            target = node
            while (target.get("class") != "android.widget.EditText" if editable else target.get("clickable") != "true"):
                if target not in self.parents:
                    target = None;break
                target = self.parents[target]
            if target is not None and target.get("package") == PACKAGE and target not in found:
                try:
                    bounds(target.get("bounds", ""))
                except ValueError:
                    continue
                found.append(target)
        return found

    def node_viewport(self, node):
        assert any(current is node for current in self.tree.iter("node")),"Stale native target"
        assert node.get("package")==PACKAGE,"Native target has another owner"
        rectangle=bounds(node.get("bounds",""));viewport=(0,0,*self.size)
        parent=node
        while parent in self.parents:
            parent=self.parents[parent]
            if parent.get("scrollable")=="true":
                area=bounds(parent.get("bounds",""))
                viewport=(max(viewport[0],area[0]),max(viewport[1],area[1]),min(viewport[2],area[2]),min(viewport[3],area[3]))
        ime=self.ime()
        if ime:viewport=(*viewport[:3],min(viewport[3],ime[1]))
        assert viewport[0]<viewport[2] and viewport[1]<viewport[3],"No visible native target viewport"
        return rectangle,viewport

    def target_area(self, node):
        rectangle,viewport=self.node_viewport(node)
        assert rectangle[2]-rectangle[0]<=viewport[2]-viewport[0] and rectangle[3]-rectangle[1]<=viewport[3]-viewport[1],"Native target exceeds its visible viewport"
        assert viewport[0]<=rectangle[0]<rectangle[2]<=viewport[2],"Native target is horizontally clipped"
        return rectangle,viewport

    def target(self, label, *, direction="down", **kwargs):
        for _ in range(14):
            self.observe();found = self.matches(label, **kwargs)
            if len(found) == 1:
                rectangle,viewport=self.target_area(found[0])
                if viewport[1]<=rectangle[1]<rectangle[3]<=viewport[3] and min(rectangle[2]-rectangle[0],rectangle[3]-rectangle[1])+1>=48*self.density:
                    return found[0]
                scroll="up" if rectangle[1]<=viewport[1] else "down" if rectangle[3]>=viewport[3] else direction
                self.record("native-target-needs-scroll",label=label,bounds=rectangle,viewport=viewport,direction=scroll)
                overflow=max(viewport[1]-rectangle[1],rectangle[3]-viewport[3],0)
                self.swipe(scroll,overflow+48*self.density)
                continue
            assert len(found) <= 1, "Ambiguous native target: " + label
            context=kwargs.get("context")
            self.swipe(direction,48*self.density if context and any(named(node,context) for node in self.tree.iter("node")) else None)
        raise AssertionError("Native target not fully reachable after bounded scroll: " + label)

    def visible_text(self, label, direction="down"):
        for _ in range(14):
            self.observe();found=[node for node in self.tree.iter("node") if node.get("package")==PACKAGE and node.get("text")==label]
            assert len(found)<=1,"Ambiguous native text: "+label
            if found:
                rectangle,viewport=self.target_area(found[0])
                if viewport[1]<=rectangle[1]<rectangle[3]<=viewport[3]:return found[0]
                scroll="up" if rectangle[1]<viewport[1] else "down"
                self.swipe(scroll,max(viewport[1]-rectangle[1],rectangle[3]-viewport[3],0)+48*self.density)
            else:self.swipe(direction)
        raise AssertionError("Native text not fully visible after bounded scroll: "+label)

    def touch(self, node, label):
        rectangle,viewport=self.target_area(node)
        assert viewport[1]<=rectangle[1]<rectangle[3]<=viewport[3],"Native target is vertically clipped"
        rectangle = bounds(node.get("bounds", ""));left, top, right, bottom = rectangle
        assert node.get("enabled") == "true"
        assert 0 <= left < right <= self.size[0] and 0 <= top < bottom <= self.size[1]
        assert min(right-left, bottom-top)+1 >= 48*self.density, "Native action is below48dp: " + label
        ime = self.ime()
        assert not ime or bottom <= ime[1], "Native action overlaps the actual IME"
        current=focused_window(self.shell("dumpsys", "window", "-a").decode(), self.uid, self.scope, self.title)
        assert re.search(r"Window #\d+ Window\{(\S+)",current)[1]==self.focused_token,"Native window changed after target observation"
        self.shell("input", "tap", str((left+right)//2), str((top+bottom)//2))
        self.record("os-tap", label=label, bounds=rectangle, ime=ime, xml=f"{self.sequence:03d}.xml", min48dp=True)

    def tap(self, label, **kwargs):
        self.touch(self.target(label, **kwargs), label)

    def hide_ime(self):
        if self.ime():
            self.shell("input", "keyevent", "4")
            deadline = time.monotonic()+10
            while True:
                shown="mInputShown=true" in self.shell("dumpsys","input_method").decode()
                windows=self.shell("dumpsys","window","-a").decode()
                visible=any(re.search(r"\bty=(INPUT_METHOD|2011)\b",block) and "isVisible=true" in block for block in re.split(r"(?=\s+Window #\d+ Window\{)",windows))
                if not shown and not visible:break
                assert time.monotonic() < deadline,"IME did not finish its native dismissal transition"
                time.sleep(0.05)
            self.record("os-hide-ime")

    def replace(self, label, value, *, direction="down", prefix=False, keep_ime=False):
        assert re.fullmatch(r"[A-Za-z0-9 .:_-]{1,80}", value)
        node = self.target(label, direction=direction, prefix=prefix, editable=True)
        self.touch(node, label)
        self.wait_ime_arrival()
        node = self.target(label, direction=direction, prefix=prefix, editable=True)
        previous = node.get("text", "");assert len(previous) <= 80 and previous != label
        self.shell("input", "keyevent", "123")
        self.shell("input", "keyevent", *(["67"]*(len(previous)+1)))
        self.observe();assert self.matches(label, prefix=prefix, editable=True)[0].get("text", "") == "", "OS value clearing failed"
        self.shell("input", "text", value.replace(" ", "%s"))
        self.observe();assert self.matches(label, prefix=prefix, editable=True)[0].get("text") == value, "OS replacement was not read back"
        self.record("os-replace", label=label, before=previous, after=value, freshNativeReadback=True)
        if not keep_ime:
            self.hide_ime()

    def choice(self, label, value):
        parent_title = self.title
        self.tap(label);self.wait_owner("dialog", label)
        selected = [node for node in self.tree.iter("node") if named(node,value)]
        assert len(selected) == 1
        target = selected[0]
        while target in self.parents and target.get("clickable") != "true" and target.get("selected") != "true" and target.get("checked") != "true":
            target = self.parents[target]
        if (target.get("selected") == "true" or target.get("checked") == "true") and target.get("clickable") != "true":
            self.tap(self.tr("Close", "إغلاق"))
        else:
            self.tap(value)
        self.wait_owner("dialog", parent_title)

    def switch_target(self, label, before, direction="down", align_label=False):
        for _ in range(14):
            self.observe();found=self.matches(label)
            assert len(found)<=1,"Ambiguous named native switch"
            if not found:self.swipe(direction);continue
            parent=found[0];switch_parent(parent,label,before)
            parent_bounds,viewport=self.node_viewport(parent)
            if align_label:
                if parent_bounds[1]<viewport[1]+48*self.density:
                    self.swipe("up",max(48*self.density,viewport[1]+48*self.density-parent_bounds[1]));continue
                return parent,None
            child=switch_child(parent,label,before,self.options.language=="ar",allow_missing=True)
            if child is None:self.swipe(direction,48*self.density);continue
            rectangle,viewport=self.target_area(child)
            if viewport[1]<=rectangle[1]<rectangle[3]<=viewport[3] and min(rectangle[2]-rectangle[0],rectangle[3]-rectangle[1])+1>=48*self.density:return parent,child
            scroll="up" if rectangle[1]<viewport[1] else "down"
            self.swipe(scroll,max(viewport[1]-rectangle[1],rectangle[3]-viewport[3],0)+48*self.density)
        raise AssertionError("Native switch region not fully reachable after bounded scroll: "+label)

    def toggle(self, label, before, direction="down"):
        self.switch_target(label,before,direction,align_label=True)
        # Retain actual painted label evidence separately from the delegated pointer region.
        self.capture(f"switch-label-{self.sequence:03d}")
        parent,node=self.switch_target(label,before,direction)
        window=self.focused_token;pid=self.live_pid
        self.record("delegated-switch-target",label=label,parentBounds=bounds(parent.get("bounds")),switchHitBounds=bounds(node.get("bounds")),checkedBefore=before,focusedToken=window,processPid=pid,parentFullyVisibleClaim=False)
        self.touch(node, label)
        deadline = time.monotonic()+10
        while True:
            self.observe();found=self.matches(label)
            assert self.focused_token==window and self.live_pid==pid,"Switch window changed during state readback"
            assert len(found)==1 and found[0].get("package")==PACKAGE and found[0].get("enabled")=="true" and found[0].get("checkable")=="true","Named switch parent changed during state readback"
            if found[0].get("checked")==str(not before).lower():break
            assert found[0].get("checked")==str(before).lower(),"Unknown native switch state"
            assert time.monotonic() < deadline, "The native toggle state did not change"

    def save(self, name):
        assert self.ime(), "Require a real keyboard for the primary Save clearance proof"
        for label in [self.tr("Save", "حفظ"), self.tr("Cancel", "إلغاء")]:
            node = self.target(label);r = bounds(node.get("bounds", ""));ime = self.ime()
            assert min(r[2]-r[0], r[3]-r[1])+1 >= 48*self.density and r[3] <= ime[1]
        self.capture(name+"-ime-actions")
        self.tap(self.tr("Save", "حفظ"));self.wait_owner("activity")
        deadline = time.monotonic()+10
        while self.ime():
            assert time.monotonic() < deadline, "The committed editor did not release the IME"
        self.capture(name+"-saved")

    def tr(self, en, ar):
        return ar if self.options.language == "ar" else en

    def open_bills(self):
        self.cold_stop();self.shell("am", "start", "-W", "-n", PACKAGE + "/.MainActivity")
        self.wait_owner("activity")
        self.tap(self.tr("More", "المزيد"))
        self.tap(self.tr("Recurring expenses", "المصروفات المتكررة"))
        self.wait_owner("activity")

    def full_journey(self):
        state = self.native_state();self.open_bills();self.capture("01-full-main-empty")
        editor = self.tr("Recurring expense", "مصروف متكرر")
        auto = self.tr("Automatically prepare expected records", "تجهيز القيود المتوقعة تلقائياً")
        self.tap(self.tr("New recurring expense", "مصروف متكرر جديد"));self.wait_owner("dialog", editor)
        self.replace(self.tr("Name", "الاسم"), state["name"])
        self.choice(self.tr("Source account", "حساب الخصم"), state["bankName"]+" · EGP")
        self.replace(self.tr("Amount · ", "المبلغ · ")+"EGP", "100.00")
        self.choice(self.tr("Period", "الفترة"), self.tr("Days", "أيام"))
        self.replace(self.tr("First date · YYYY-MM-DD", "أول تاريخ · سنة-شهر-يوم"), state["anchor"])
        self.tap(self.tr("Advanced schedule", "خيارات الجدول المتقدمة"))
        self.replace(self.tr("Maximum occurrences · optional", "أقصى عدد للاستحقاقات · اختياري"), "3")
        self.choice(self.tr("Principal reduces debt · optional", "الأصل يقلل ديناً · اختياري"), state["loanName"])
        self.toggle(auto, False)
        self.replace(self.tr("Time · HH:mm · ", "الوقت · ساعة:دقيقة · "), "00:01", prefix=True, direction="up", keep_ime=True)
        self.save("02-create");self.phase("created")
        self.open_bills();self.tap(self.tr("Edit schedule", "تعديل الجدول"))
        self.wait_owner("dialog", self.tr("Edit recurring expense", "تعديل المصروف المتكرر"))
        self.replace(self.tr("Name", "الاسم"), state["editedName"], direction="up")
        self.toggle(auto, True)
        self.replace(self.tr("Amount · ", "المبلغ · ")+"EGP", "120.00", direction="up", keep_ime=True)
        self.save("03-edit-optout");self.phase("edited")
        self.open_bills();self.toggle(self.tr("Prepare future occurrences", "تجهيز الاستحقاقات القادمة"), True)
        self.capture("04-paused");self.phase("paused")
        self.open_bills()
        caption=state["anchor"]+" · "+state["bankName"]
        self.tap(self.tr("Record actual payment", "تسجيل السداد الفعلي"), context=caption, direction="down")
        self.wait_owner("dialog", self.tr("Actual payment", "السداد الفعلي"))
        self.replace(self.tr("Actual installment paid", "المبلغ المسدد من القسط")+" · EGP", "25.00")
        self.replace(self.tr("Actual interest", "الفائدة الفعلية")+" · EGP", "2.00")
        self.replace(self.tr("Actual fees", "الرسوم الفعلية")+" · EGP", "0.50", keep_ime=True)
        self.save("05-partial-payment");self.phase("paid")
        self.open_bills();self.tap(self.tr("Correct this payment", "تصحيح هذا السداد"))
        self.wait_owner("dialog", self.tr("Correct actual payment", "تصحيح السداد الفعلي"))
        self.replace(self.tr("Correction reason", "سبب التصحيح"), "F16 correction", keep_ime=True)
        self.save("06-correction");self.phase("corrected")
        self.open_bills();self.visible_text(self.tr("Reversed · audit retained", "معكوس · محفوظ للمراجعة"))
        self.capture("07-reversed-audit");self.phase("coldReadback")


def self_check():
    good_log="سجل\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n"
    assert_native_log_clean(good_log)
    for late in ["Caused by: java.lang.AssertionError: late", "  Suppressed: java.lang.IllegalStateException: late", "TimeoutCancellationException", "teardown timeout"]:
        try:assert_native_log_clean(good_log+late)
        except AssertionError:continue
        raise AssertionError("Successful runner summary hid a late native failure")
    from tempfile import TemporaryDirectory
    from unittest.mock import patch
    failed=ROOT/"docs/evidence/f16-recurring/os-aa4-ar-light-100-01"
    method=(failed/"failure-00-ime.txt").read_bytes().decode("utf8")
    windows=(failed/"failure-00-windows.txt").read_bytes().decode("utf8")
    assert "\r\n" in method and "\r\n" in windows,"Retained transport control must exercise actual CRLF bytes"
    token=re.search(r"mCurrentFocus=Window\{(\S+)",windows)[1]
    expected={"uid":10216,"pid":"30872","token":token,"scope":"dialog","title":"تعديل المصروف المتكرر",
        "component":"com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME","imeUid":10154,"size":(480,1000)}
    assert arrival_ime_frame(method,windows,expected)==(0,656,480,1000)
    for ending in ["\n","\r\n"]:
        assert arrival_ime_frame(method.replace("\r\n","\n").replace("\n",ending),windows.replace("\r\n","\n").replace("\n",ending),expected)==(0,656,480,1000)
    hidden=(failed/"065-windows.txt").read_bytes().decode("utf8")
    assert arrival_ime_frame(method,hidden,expected) is None
    zero=windows.replace("mGivenVisibleInsets=[0,621][0,0]","mGivenVisibleInsets=[0,965][0,0]")
    assert zero!=windows and arrival_ime_frame(method,zero,expected) is None
    ime_block=next(block for block in re.split(r"(?=\s+Window #\d+ Window\{)",windows) if re.search(r"\bty=(INPUT_METHOD|2011)\b",block))
    try:ime_frame(ime_block.replace("mGivenVisibleInsets=[0,621][0,0]","mGivenVisibleInsets=[0,965][0,0]"))
    except ValueError:pass
    else:raise AssertionError("Ordinary IME geometry admitted an empty frame")
    def arrival_control(frames, *, bad_pid=False, malformed_pid=False):
        with TemporaryDirectory() as temporary:
            device=object.__new__(Device);device.folder=Path(temporary);device.uid=10216;device.live_pid="30872";device.focused_token=token
            device.scope="dialog";device.title=expected["title"];device.dialog_tokens={token:device.title};device.size=(480,1000)
            state={"poll":0,"clock":0.0,"records":[]}
            def shell(*args):
                if args==("settings","get","secure","default_input_method"):return expected["component"].encode()
                if args==("dumpsys","package",expected["component"].split("/")[0]):return b" appId=10154\n"
                if args==("dumpsys","input_method"):return method.encode()
                if args==("dumpsys","window","-a"):
                    value=frames[min(state["poll"],len(frames)-1)];state["poll"]+=1;return value.encode()
                if args==("pidof",PACKAGE):return b"\xff" if malformed_pid else b"99999\r\n" if bad_pid else b"30872\r\n"
                raise AssertionError("Arrival wait attempted physical input or an unknown operation")
            def sleep(_):state["clock"]+=1.0
            device.shell=shell;device.record=lambda *args,**kwargs:state["records"].append(kwargs)
            with patch.object(time,"monotonic",lambda:state["clock"]),patch.object(time,"sleep",sleep):
                if malformed_pid:
                    try:device.wait_ime_arrival()
                    except UnicodeDecodeError:
                        assert (device.folder/"ime-arrival-000-method.txt").read_bytes()==method.encode()
                        assert (device.folder/"ime-arrival-000-windows.txt").read_bytes()==frames[0].encode()
                        assert (device.folder/"ime-arrival-000-pid.txt").read_bytes()==b"\xff"
                        return None,state
                    raise AssertionError("Malformed PID was accepted")
                result=device.wait_ime_arrival()
            assert len(list(device.folder.glob("ime-arrival-*-method.txt")))==state["poll"]
            assert all(path.read_bytes()==method.encode() for path in device.folder.glob("ime-arrival-*-method.txt")),"Raw transport bytes were rewritten"
            assert all(path.read_bytes()==frames[min(index,len(frames)-1)].encode() for index,path in enumerate(sorted(device.folder.glob("ime-arrival-*-windows.txt"))))
            assert all(path.read_bytes()==b"30872\r\n" for path in device.folder.glob("ime-arrival-*-pid.txt"))
            return result,state
    result,state=arrival_control([zero,windows,windows]);assert result==(0,656,480,1000) and state["poll"]==3
    result,state=arrival_control([windows,zero,windows,windows]);assert state["poll"]==4
    result,state=arrival_control([windows],malformed_pid=True);assert result is None and state["poll"]==1
    for changed_method,changed_expected in [(method,{**expected,"token":"stale"}),(method.replace("mCurId="+expected["component"],"mCurId=foreign/.Ime"),expected)]:
        try:arrival_ime_frame(changed_method,windows,changed_expected)
        except AssertionError:continue
        raise AssertionError("Stale app window or changed current IME identity was accepted")
    wrong_app=windows.replace("mOwnerUid=10216 ","mOwnerUid=99999 ")
    wrong_ime=windows.replace("mOwnerUid=10154 ","mOwnerUid=99999 ")
    negative=windows.replace("mGivenVisibleInsets=[0,621][0,0]","mGivenVisibleInsets=[0,1001][0,0]")
    malformed=windows.replace("mGivenVisibleInsets=[0,621][0,0]","mGivenVisibleInsets=unknown")
    oversize=windows.replace(ime_block,ime_block.replace("frame=[0,35][480,1000]","frame=[0,35][500,1000]"))
    for frames,bad_pid in [([zero],False),([wrong_app],False),([wrong_ime],False),([negative],False),([malformed],False),([oversize],False),([windows+ime_block],False),([windows],True)]:
        try:arrival_control(frames,bad_pid=bad_pid)
        except (AssertionError,ValueError):continue
        raise AssertionError("Invalid, ambiguous, wrong-owner or deadline IME arrival was accepted")
    assert ime_frame(" Frames: parent=[0,136][480,1000] frame=[0,136][480,1000]\n mGivenVisibleInsets=[0,520][0,0]")==(0,656,480,1000)
    for component in ["com.saldovault.app/.MainActivity","com.saldovault.app/com.saldovault.app.MainActivity"]:
        assert main_activity_resumed("    topResumedActivity=ActivityRecord{40309109 u0 "+component+" t292}")
    for component in ["other/.MainActivity","com.saldovault.app/.MainActivityOther","com.saldovault.app/.Other"]:
        assert not main_activity_resumed("    topResumedActivity=ActivityRecord{40309109 u0 "+component+" t292}")
    assert bounds("[10,20][90,80]") == (10,20,90,80)
    for value in ["[0,0][0,1]", "[0,0][-1,2]", "[0,2][1,1]", "10,20,30,40"]:
        try:
            bounds(value)
        except ValueError:
            continue
        raise AssertionError("Bad geometry accepted")
    sample = "mCurrentFocus=Window{abc u0 com.saldovault.app/com.saldovault.app.MainActivity}\n  Window #0 Window{abc u0 com.saldovault.app/com.saldovault.app.MainActivity}:\n mOwnerUid=123 mHasSurface=true\n mAttrs={ty=APPLICATION}\n Frames: parent=[0,0][480,1000] frame=[0,0][480,1000]\n  Window #1 Window{def u0 com.saldovault.app/com.saldovault.app.MainActivity}:\n mOwnerUid=123 mHasSurface=true\n mAttrs={ty=BASE_APPLICATION}\n Frames: parent=[0,0][480,1000] frame=[0,0][480,1000]\n"
    focused_window(sample,123,"dialog","Recurring expense")
    for uid, scope, title in [(124,"dialog","Recurring expense"),(123,"activity",None)]:
        try:
            focused_window(sample,uid,scope,title)
        except AssertionError:
            continue
        raise AssertionError("Bad native owner accepted")
    dialog=ET.fromstring('<hierarchy><node package="com.saldovault.app" text="Recurring expense" bounds="[60,150][300,190]"/><node package="com.saldovault.app" text="Save" bounds="[300,900][390,940]"/><node package="com.saldovault.app" text="Cancel" bounds="[190,900][290,940]"/></hierarchy>')
    dialog_identity(dialog,(0,0,480,1000),"Recurring expense")
    scrolled=ET.fromstring('<hierarchy><node package="com.saldovault.app" text="Save" bounds="[300,600][390,640]"/><node package="com.saldovault.app" text="Cancel" bounds="[190,600][290,640]"/></hierarchy>')
    dialog_identity(scrolled,(0,0,480,1000),"Recurring expense",heading_required=False)
    try:dialog_identity(scrolled,(0,0,480,1000),"Recurring expense")
    except AssertionError:pass
    else:raise AssertionError("New unbound dialog accepted without heading")
    for title,frame in [("Other",(0,0,480,1000)),("Recurring expense",(0,0,200,500))]:
        try:dialog_identity(dialog,frame,title)
        except AssertionError:continue
        raise AssertionError("Wrong active dialog identity accepted")
    assert named(ET.fromstring('<node text="Period&#10;Days"/>'),"Period")
    assert not named(ET.fromstring('<node text="Days later"/>'),"Days")
    device=object.__new__(Device)
    device.tree=ET.fromstring('<hierarchy><node class="android.widget.EditText" text="100.00" package="com.saldovault.app" bounds="[0,0][200,70]"><node text="Amount"/></node><node><node text="First date"/><node clickable="true" package="com.saldovault.app" bounds="[0,80][200,140]"><node text="Pay"/></node></node><node><node text="Second date"/><node clickable="true" package="com.saldovault.app" bounds="[0,150][200,210]"><node text="Pay"/></node></node></hierarchy>')
    device.parents={child:parent for parent in device.tree.iter() for child in parent}
    assert device.matches("Amount",editable=True)[0].get("text")=="100.00"
    assert len(device.matches("Pay"))==2 and len(device.matches("Pay",context="First date"))==1
    def scrolling_fixture(rectangles):
        native=object.__new__(Device);native.size=(400,1000);native.density=1.25;native.uid=123;native.scope="activity";native.title=None;native.sequence=0
        state={"uid":123,"token":"abc","scrolls":[],"distances":[],"taps":[],"index":0}
        def window():
            return f"mCurrentFocus=Window{{{state['token']} u0 com.saldovault.app/com.saldovault.app.MainActivity}}\n  Window #0 Window{{{state['token']} u0 com.saldovault.app/com.saldovault.app.MainActivity}}:\n mOwnerUid={state['uid']} mHasSurface=true\n mAttrs={{ty=BASE_APPLICATION}}\n"
        def observe():
            focused_window(window(),native.uid,native.scope,native.title)
            rectangle=rectangles[min(state["index"],len(rectangles)-1)];state["index"]+=1
            native.tree=ET.fromstring('<hierarchy><node scrollable="true" bounds="[0,100][400,900]"><node text="Action" package="com.saldovault.app" enabled="true" clickable="true" bounds="'+rectangle+'"/></node></hierarchy>')
            native.parents={child:parent for parent in native.tree.iter() for child in parent};native.focused_token=state["token"];native.sequence+=1
        def shell(*args):
            if args==("dumpsys","window","-a"):return window().encode()
            assert args[:2]==("input","tap"),"Unexpected mocked native command"
            state["taps"].append(args);return b""
        native.observe=observe;native.ime=lambda:None;native.record=lambda *args,**kwargs:None
        def swipe(direction,distance=None):state["scrolls"].append(direction);state["distances"].append(distance)
        native.swipe=swipe;native.shell=shell
        return native,state
    def context_fixture():
        native,state=scrolling_fixture(["[20,600][200,660]"]);original_observe=native.observe
        def observe():
            original_observe()
            own='<node text="Pay" package="com.saldovault.app" enabled="true" clickable="true" bounds="[0,200][200,260]"/>' if state["scrolls"] and state["scrolls"][-1]=="down" else ""
            native.tree=ET.fromstring('<hierarchy><node scrollable="true" bounds="[0,100][400,900]"><node><node text="First date"/>'+own+'</node><node><node text="Second date"/><node text="Pay" package="com.saldovault.app" enabled="true" clickable="true" bounds="[0,500][200,560]"/></node></node></hierarchy>')
            native.parents={child:parent for parent in native.tree.iter() for child in parent}
        native.observe=observe
        return native,state
    context_native,context_state=context_fixture()
    context_native.tap("Pay",context="First date")
    assert context_state["scrolls"]==["down"] and context_state["distances"]==[60] and context_state["taps"]==[("input","tap","100","230")],"Context search selected another card or skipped its anchor"
    context_native,context_state=context_fixture()
    try:context_native.tap("Pay",context="First date",direction="up")
    except AssertionError:assert context_state["scrolls"]==["up"]*14 and not context_state["taps"]
    else:raise AssertionError("Wrong cold-open search direction was accepted")
    navigation=object.__new__(Device);navigation.options=argparse.Namespace(language="en");calls=[]
    navigation.native_state=lambda:{"name":"Fixture","editedName":"Edited fixture","bankName":"Fixture bank","loanName":"Fixture loan","anchor":"2026-10-28"}
    navigation.open_bills=lambda:calls.append(("cold-open",))
    navigation.tap=lambda label,**kwargs:calls.append(("tap",label,kwargs))
    for method in ["capture","wait_owner","replace","choice","toggle","save","phase","visible_text"]:setattr(navigation,method,lambda *args,**kwargs:None)
    navigation.full_journey()
    opened=0
    for call in calls:
        if call[0]=="cold-open":opened+=1;continue
        assert call[2].get("direction","down")=="down","Cold-open page navigation searched upward"
        if call[1]=="Record actual payment":assert opened==4 and call[2]=={"context":"2026-10-28 · Fixture bank","direction":"down"}
    assert opened==6 and sum(call[0]=="tap" and call[1]=="Record actual payment" for call in calls)==1
    for partial in ["[20,880][200,900]","[20,850][200,930]"]:
        native,state=scrolling_fixture([partial,"[20,600][200,660]"])
        native.tap("Action");assert state["scrolls"]==["down"] and len(state["taps"])==1
        assert 60<=state["distances"][0]<480,"Partial target used an overshooting full-viewport swipe"
    def overshoot_fixture(force_full):
        native=object.__new__(Device);native.size=(400,1000);native.density=1.25;native.ime=lambda:None;native.record=lambda *args,**kwargs:None
        state={"top":850,"swipes":[]}
        def observe():
            top=state["top"]
            node=f'<node package="com.saldovault.app" text="Time" clickable="true" bounds="[20,{top}][200,{top+80}]"/>' if top+80>100 and top<900 else ""
            native.tree=ET.fromstring('<hierarchy><node scrollable="true" bounds="[0,100][400,900]">'+node+'</node></hierarchy>')
            native.parents={child:parent for parent in native.tree.iter() for child in parent}
        def swipe(direction,distance=None):
            delta=1000 if force_full or distance is None else int(distance)
            state["swipes"].append((direction,delta));state["top"]+=-delta if direction=="down" else delta
        def forbidden(*args):raise AssertionError("Target search dispatched an OS command")
        native.observe=observe;native.swipe=swipe;native.shell=forbidden
        return native,state
    native,state=overshoot_fixture(False)
    assert bounds(native.target("Time",direction="up").get("bounds"))==(20,760,200,840) and state["swipes"]==[("down",90)]
    native,state=overshoot_fixture(True)
    try:native.target("Time",direction="up")
    except AssertionError:assert len(state["swipes"])==14 and state["swipes"][:4]==[("down",1000),("up",1000),("down",1000),("up",1000)]
    else:raise AssertionError("Overshoot/reversal regression missed")
    gesture=object.__new__(Device);gesture.tree=ET.fromstring('<hierarchy><node scrollable="true" bounds="[0,100][400,900]"/></hierarchy>')
    gesture.observe=lambda:None;gesture.ime=lambda:(0,600,400,1000);gesture.record=lambda *args,**kwargs:None;gestures=[]
    gesture.shell=lambda *args:gestures.append(args);gesture.swipe("down",90)
    x1,y1,x2,y2=map(int,gestures[0][2:6]);assert x1==x2==200 and 100<y2<y1<592 and y1-y2==90
    native,state=scrolling_fixture(["[20,600][200,660]"])
    native.tap("Action");assert not state["scrolls"] and len(state["taps"])==1
    native,state=scrolling_fixture(["[20,600][200,627]"])
    original_observe=native.observe
    def static_observe():
        original_observe();node=next(node for node in native.tree.iter("node") if node.get("text")=="Action");node.set("clickable","false")
    native.observe=static_observe
    assert native.visible_text("Action").get("clickable")=="false" and not state["taps"] and not state["scrolls"]
    native,state=scrolling_fixture(["[20,880][200,900]"])
    try:native.tap("Action")
    except AssertionError:assert len(state["scrolls"])==14 and not state["taps"]
    else:raise AssertionError("Persistent partial target accepted")
    def switch_fixture():
        parent=ET.fromstring('<node package="com.saldovault.app" class="android.view.View" enabled="true" clickable="true" checkable="true" checked="false" bounds="[60,274][420,879]"><node package="com.saldovault.app" text="Consent" class="android.widget.TextView" bounds="[60,304][340,397]"/><node package="com.saldovault.app" class="android.view.View" enabled="true" clickable="false" checkable="false" bounds="[355,609][420,669]"><node package="com.saldovault.app" class="android.view.View" enabled="true" clickable="false" checkable="false" bounds="[345,609][405,669]"/></node></node>')
        native,state=scrolling_fixture(["[20,600][200,660]"]);native.observe();native.size=(480,1000)
        native.tree=ET.fromstring('<hierarchy><node scrollable="true" bounds="[60,304][420,849]"/></hierarchy>');native.tree[0].append(parent)
        native.parents={child:owner for owner in native.tree.iter() for child in owner};native.live_pid="1234"
        return native,state,parent
    native,state,parent=switch_fixture();visual=switch_child(parent,"Consent",False,False)
    native.touch(visual,"Consent");assert len(state["taps"])==1
    assert bounds(parent.get("bounds"))[3]-bounds(parent.get("bounds"))[1]==605
    for refusal in ["wrong-child","ambiguous-child","off-viewport","ime-overlap","foreign-parent","state-mismatch","stale-window"]:
        native,state,parent=switch_fixture()
        if refusal=="wrong-child":parent[1][0].set("text","Unexpected")
        if refusal=="ambiguous-child":parent.append(ET.fromstring(ET.tostring(parent[1])))
        if refusal=="off-viewport":parent.set("bounds","[60,274][420,960]");parent[1].set("bounds","[355,850][420,910]")
        if refusal=="ime-overlap":native.ime=lambda:(0,650,400,1000)
        if refusal=="foreign-parent":parent.set("package","foreign.app")
        if refusal=="stale-window":state["token"]="def"
        try:
            visual=switch_child(parent,"Consent",refusal=="state-mismatch",False)
            native.touch(visual,"Consent")
        except AssertionError:assert not state["taps"],"Unsafe delegated switch dispatched input"
        else:raise AssertionError("Unsafe delegated switch accepted: "+refusal)
    for refusal in ["wrong-owner","stale-node","stale-window","oversize","ambiguous"]:
        native,state=scrolling_fixture(["[20,600][200,660]" if refusal!="oversize" else "[20,100][200,950]"])
        try:
            if refusal=="wrong-owner":state["uid"]=124;native.tap("Action")
            elif refusal=="oversize":native.tap("Action")
            else:
                node=native.target("Action")
                if refusal=="stale-node":native.observe()
                if refusal=="stale-window":state["token"]="def"
                if refusal=="ambiguous":
                    parent=native.parents[node];parent.append(ET.fromstring(ET.tostring(node)));native.observe=lambda:None
                    native.tap("Action")
                else:native.touch(node,"Action")
        except AssertionError:assert not state["scrolls"] and not state["taps"],"Unsafe native target dispatched input"
        else:raise AssertionError("Unsafe native target accepted: "+refusal)
    chooser=object.__new__(Device);chooser.title="Recurring expense";chooser.options=argparse.Namespace(language="en")
    chooser.tree=ET.fromstring('<hierarchy><node checked="true" clickable="false"><node text="Account"/></node></hierarchy>')
    chooser.parents={child:parent for parent in chooser.tree.iter() for child in parent};choices=[]
    chooser.tap=lambda label:choices.append(label);chooser.wait_owner=lambda *args:None
    chooser.choice("Source account","Account");assert choices==["Source account","Close"]
    dismiss=object.__new__(Device);dismiss.ime=lambda:(0,656,480,1000);dismiss.record=lambda *args:None
    states=iter([b"mInputShown=true",b"mInputShown=false"])
    dismiss.shell=lambda *args:next(states) if args==("dumpsys","input_method") else b""
    dismiss.hide_ime()
    showing=object.__new__(Device)
    frames=iter(["", "  Window #0 Window{abc u0 InputMethod}:\n mAttrs={ty=INPUT_METHOD}\n mHasSurface=true isVisible=true\n Frames: parent=[0,136][480,1000] frame=[0,136][480,1000]\n mGivenVisibleInsets=[0,520][0,0]\n"])
    showing.shell=lambda *args:b"mInputShown=true" if args==("dumpsys","input_method") else next(frames).encode()
    assert showing.ime()==(0,656,480,1000),"Shown-flag/surface arrival transition was not awaited"
    permissions="DEBUGGABLE\n"+"\n".join(" android.permission."+name+": granted=false" for name in ["READ_SMS","RECEIVE_SMS","RECORD_AUDIO","POST_NOTIFICATIONS"])
    for identity in ["    appId=10216\n","    userId=10216\n"]:
        device.shell=lambda *args:(identity+permissions).encode()
        device.permissions();assert device.uid==10216
    device.shell=lambda *args:("    appId=10216\n    userId=10217\n"+permissions).encode()
    try:
        device.permissions()
    except AssertionError:
        pass
    else:
        raise AssertionError("Ambiguous application UID accepted")
    header="ACTIVITY MANAGER RUNNING PROCESSES (dumpsys activity processes)\n"
    tail="\n  OOM levels:\n    -900: SYSTEM_ADJ (   73,728K)\n\n  Process OOM control (61 total, non-act at 4, non-svc at 4):\n"
    active=("  Active instrumentation:\n"
        "    Instrumentation #0: ActiveInstrumentation{36dc29 {com.saldovault.app.test/com.saldovault.app.VaultTestRunner} 1 procs}\n"
        "      mClass=ComponentInfo{com.saldovault.app.test/com.saldovault.app.VaultTestRunner} mFinished=false\n"
        "      mRunningProcesses:\n        #0: ProcessRecord{def8b9b 5394:com.saldovault.app/u0a216}\n"
        "      mTargetProcesses=[com.saldovault.app]\n      mTargetInfo=ApplicationInfo{f266bae com.saldovault.app}\n"
        "        packageName=com.saldovault.app\n        uid=10216 flags=0x20c83e46\n      mArguments=Bundle[mParcelledData.dataSize=1292]\n")
    native=header+active+tail
    foreign=native.replace(PACKAGE,"dev.mobile.maestro").replace("10216","10217")
    idle=header+tail.lstrip("\n")
    assert target_instrumentation(native,10216)
    assert not target_instrumentation(foreign,10216) and not target_instrumentation(idle,10216)
    assert target_instrumentation(foreign.replace("uid=10217","uid=10216"),10216)
    for invalid in ["", "Unknown command: instrumentation\n", header, header+"  Other state:\n"+tail,
                    native.replace("mClass=ComponentInfo", "missingClass=ComponentInfo"),
                    native.replace("1 procs}", "2 procs}"), native.replace("      mArguments=Bundle[mParcelledData.dataSize=1292]\n", ""),
                    native.replace("mTargetProcesses=[com.saldovault.app]", "mTargetProcesses=?")]:
        try:
            target_instrumentation(invalid,10216)
        except AssertionError:
            continue
        raise AssertionError("Unrecognized instrumentation dump accepted")
    for observation, allowed in [(native,False),(foreign,True),(idle,True),("Unknown command: instrumentation",False)]:
        # A fresh recovery instance has no memory of the previous controller's timeout.
        recovery=object.__new__(Device);recovery.phase_pending=False;recovery.uid=10216
        calls=[];recovery.identity=lambda:calls.append("identity")
        recovery.record=lambda *args,**kwargs:None
        def shell(*args,**kwargs):
            calls.append(args)
            if args==("dumpsys","activity"):return observation.encode()
            if args==("pidof",PACKAGE):return b""
            if args==("am","force-stop",PACKAGE):return b""
            raise AssertionError("Unexpected mocked command")
        recovery.shell=shell
        try:
            recovery.cold_stop()
        except AssertionError:
            assert not allowed
        else:
            assert allowed
        assert (("am","force-stop",PACKAGE) in calls)==allowed
        assert calls[0]=="identity" and calls[1]==("dumpsys","activity")
    before={"global:airplane_mode_on":"0","global:wifi_on":"1","system:font_scale":"1.0"}
    calls=[];device.cold_stop=lambda:calls.append("stop");device.record=lambda *args,**kwargs:None
    device.shell=lambda *args:calls.append(args)
    device.wait_setting=lambda *args:None
    device.settings=lambda:before;device.permissions=lambda:[];device.installed_pins=lambda:{}
    device.restore_host(before,[],{})
    assert calls[0]=="stop" and calls[1]==("cmd","connectivity","airplane-mode","disable")
    calls.clear()
    def refused():raise AssertionError("Native still running")
    device.cold_stop=refused
    try:
        device.restore_host(before,[],{})
    except AssertionError:
        assert not calls, "Network changed after shutdown refusal"
    else:
        raise AssertionError("Shutdown refusal ignored")
    from tempfile import TemporaryDirectory
    from unittest.mock import Mock, patch
    with TemporaryDirectory() as temporary:
        folder=Path(temporary)
        (folder/"preflight.json").write_text(json.dumps({"settings":before,"permissions":[],"installedApkSha256":{}}),encoding="utf8")
        recovery=Mock(folder=folder,remote="files/qa-f16-journey/self-check",phase_pending=False)
        recovery.permissions.return_value=[];recovery.installed_pins.return_value={};recovery.settings.return_value=before
        recovery.shell.side_effect=lambda *args: b"Physical density: 200" if args==("wm","density") else b"Physical size: 400x1000"
        primary=RuntimeError("Original readback failure")
        recovery.phase.side_effect=[primary,RuntimeError("Restore refused: active native")]
        recovery.restore_host.side_effect=RuntimeError("Stop refused: active native")
        with patch.dict(globals(),Device=lambda options:recovery), patch.object(sys,"argv",[__file__,"--execute","--run","self-check","--restore-only","--capture-only","--expected-fingerprint","0"*64]):
            try:
                main()
            except RuntimeError as error:
                assert error is primary, "Cleanup replaced the original failure"
            else:
                raise AssertionError("Failed recovery accepted")
        result=json.loads((folder/"host-result-00.json").read_text(encoding="utf8"))
        assert not result["passed"] and not result["hostSettingsRestored"] and repr(primary)==result["failure"]
        assert (folder/"preflight.json").is_file() and (folder/"cleanup-failure-00.txt").is_file()
        assert (folder/"host-restoration-failure-00.txt").is_file()
    print("Geometry, ownership, instrumentation recovery and stop-before-network checks pass; no device access")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-check",action="store_true")
    parser.add_argument("--execute",action="store_true")
    parser.add_argument("--run")
    parser.add_argument("--language",choices=["en","ar"],default="en")
    parser.add_argument("--theme",choices=["dark","light"],default="dark")
    parser.add_argument("--font-scale",choices=["1.0","2.0"],default="1.0")
    parser.add_argument("--expected-fingerprint")
    parser.add_argument("--capture-only",action="store_true")
    parser.add_argument("--prepare-only",action="store_true")
    parser.add_argument("--restore-only",action="store_true")
    parser.add_argument("--app-apk",type=Path,default=ROOT/"app/build/outputs/apk/debug/app-x86_64-debug.apk")
    parser.add_argument("--test-apk",type=Path,default=ROOT/"app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk")
    options=parser.parse_args()
    if options.self_check:
        self_check();return
    assert options.execute, "Execution requires the explicit owned device baton"
    assert re.fullmatch(r"[a-z0-9-]{1,48}",options.run or "")
    assert re.fullmatch(r"[a-f0-9]{64}",options.expected_fingerprint or "")
    assert not (options.prepare_only and options.restore_only)
    assert not options.prepare_only or options.capture_only
    d=Device(options);d.identity();permissions=d.permissions();pins=d.installed_pins();before=d.settings()
    if options.restore_only:
        original=json.loads((d.folder/"preflight.json").read_bytes())
        assert original["installedApkSha256"]==pins and original["permissions"]==permissions
        before=original["settings"]
    assert before["global:wifi_on"] in ["0","1"]
    d.size=tuple(map(int,re.findall(r"(\d+)x(\d+)",d.shell("wm","size").decode())[-1]))
    d.density=int(re.findall(r"(?:Physical|Override) density: (\d+)",d.shell("wm","density").decode())[-1])/160
    resume_number=len(list(d.folder.glob("resume-preflight-*.json")))
    producer=d.folder/(f"resume-producer-{resume_number:02d}" if options.restore_only else "producer");producer.mkdir()
    producer_hashes={}
    for source in [Path(__file__),ROOT/"app/src/androidTest/java/com/saldovault/app/RecurringJourneyPhase.kt"]:
        data=source.read_bytes();(producer/source.name).write_bytes(data);producer_hashes[source.name]=hashlib.sha256(data).hexdigest()
    initial={"settings":before,"permissions":permissions,"installedApkSha256":pins,"run":options.run,"fontScale":options.font_scale,"producerSha256":producer_hashes,
             "switchPointerScope":"Unique native end-side child within exact named/state-bound parent; full48dp/viewport/IME checks on pointer region; whole-parent visibility not claimed",
             "retainedGroupedSwitchDiagnostic":"os-565f-en-dark-200-01","retainedLargeCardDiagnostic":"os-565f-en-dark-200-02"}
    (d.folder/(f"resume-preflight-{resume_number:02d}.json" if options.restore_only else "preflight.json")).write_text(json.dumps(initial,indent=2)+"\n",encoding="utf8")
    prepared=False;leave_open=False;failure=None;host_restored=False
    try:
        d.shell("cmd","connectivity","airplane-mode","enable");d.shell("svc","wifi","disable");d.wait_setting("global","wifi_on","0")
        d.shell("settings","put","system","font_scale",options.font_scale);d.wait_setting("system","font_scale",options.font_scale)
        if options.restore_only:
            prepared=True
            if options.capture_only:
                d.phase("readOnlyReadback")
        else:
            d.phase("prepare");prepared=True
            if options.capture_only:
                d.open_bills();d.capture("01-full-main-capture")
                if options.prepare_only:
                    leave_open=True
                else:
                    d.phase("readOnlyReadback")
            else:
                d.full_journey()
    except BaseException as error:
        failure=error
        count=len(list(d.folder.glob("primary-failure-*.txt")))
        (d.folder/f"primary-failure-{count:02d}.txt").write_text(traceback.format_exc(),encoding="utf8")
        if not d.phase_pending:
            try:
                d.identity()
                for suffix,args in [("screen.png",("exec-out","screencap","-p")),("windows.txt",("shell","dumpsys","window","-a")),("ime.txt",("shell","dumpsys","input_method"))]:
                    (d.folder/f"failure-{count:02d}-{suffix}").write_bytes(d.adb(*args))
            except BaseException as diagnostic:
                (d.folder/f"failure-{count:02d}-diagnostic.txt").write_text(repr(diagnostic),encoding="utf8")
    finally:
        # Never tear down a running native phase. Its durable preimage remains recoverable.
        if not prepared and not d.phase_pending:
            prepared=d.adb("exec-out","run-as",PACKAGE,"sh","-c","test -f "+d.remote+"/preimage.json && echo present",check=False).strip()==b"present"
        if prepared and not leave_open and not d.phase_pending:
            try:
                d.phase("restore");d.phase("verifyRestored")
                for name in ["restoration.json","cold-restored.json"]:
                    data=d.adb("exec-out","run-as",PACKAGE,"cat",d.remote+"/"+name)
                    result=json.loads(data);(d.folder/name).write_bytes(data)
                    assert result.get("exactRawRoomRestored",result.get("exactOriginalWallet",False))
                d.export_native()
            except BaseException as cleanup:
                if failure is None:
                    failure=cleanup
                else:
                    count=len(list(d.folder.glob("cleanup-failure-*.txt")))
                    (d.folder/f"cleanup-failure-{count:02d}.txt").write_text(repr(cleanup),encoding="utf8")
        if not leave_open and not d.phase_pending:
            try:
                d.restore_host(before,permissions,pins);host_restored=True
            except BaseException as cleanup:
                if failure is None:
                    failure=cleanup
                else:
                    count=len(list(d.folder.glob("host-restoration-failure-*.txt")))
                    (d.folder/f"host-restoration-failure-{count:02d}.txt").write_text(repr(cleanup),encoding="utf8")
        result_number=len(list(d.folder.glob("host-result-*.json")))
        (d.folder/f"host-result-{result_number:02d}.json").write_text(json.dumps({"passed":failure is None and not leave_open,
            "fixtureIntentionallyOpen":leave_open,"phaseStillRunning":d.phase_pending,"hostSettingsRestored":host_restored,"failure":repr(failure) if failure else None,
            "captureOnly":options.capture_only,"nativeAndOsFinancialJourneyPassed":failure is None and not leave_open and not options.capture_only,
            "inputPath":"Fresh native XML, focused full MainActivity/dialog UID/title and actual OS input",
            "releaseAuthorized":False},indent=2)+"\n",encoding="utf8")
    if failure:
        raise failure
    print(json.dumps({"run":options.run,"fixtureIntentionallyOpen":leave_open,"nativeAndOsJourneyPassed":not leave_open and not options.capture_only,"captureReadbackAndRestorePassed":not leave_open and options.capture_only}))


if __name__=="__main__":
    main()
