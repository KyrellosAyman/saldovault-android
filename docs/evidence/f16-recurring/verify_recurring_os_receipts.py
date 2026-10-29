"""Independent, local-file-only recurring OS receipt verification. Never opens ADB."""
import argparse
import ast
from collections import Counter
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
from tempfile import TemporaryDirectory

if sys.flags.optimize:
    raise SystemExit("Run without -O: receipt verification guards are required")

ROOT = Path(__file__).resolve().parents[3]
EVIDENCE = ROOT / "docs/evidence/f16-recurring"
BASELINE = "6ec307854a40d4320d594e6fb772d2dd2690054ea7f0ac548f4492400cd027d2"
RAW = "15c97c5324d2439172de792e8536de9344846c366da9f6a63d57c9b0962c6d75"
PACKAGE = "com.saldovault.app"
METHODS = ("prepare", "created", "edited", "paused", "paid", "corrected", "coldReadback", "restore", "verifyRestored")
LATE = r"(?im)^\s*(?:Suppressed:|Caused by:)|TimeoutException|TimeoutCancellationException|timed out|teardown timeout"
MODES = {(lang, theme, font) for lang in ("en", "ar") for theme in ("dark", "light") for font in ("1.0", "2.0")}


def sha_bytes(raw):
    return hashlib.sha256(raw).hexdigest()


def unique(pairs):
    result = {}
    for key, value in pairs:
        assert key not in result, "Duplicate JSON key"
        result[key] = value
    return result


def load(raw):
    return json.loads(raw, object_pairs_hook=unique)


def spans(raw):
    # Decode only to locate tokens. Slice the original UTF8 bytes, never reserialize.
    text = raw.decode("utf8"); load(raw); decoder = json.JSONDecoder()
    opening = text.lstrip()[0]; assert opening in "{["
    position = len(text) - len(text.lstrip()) + 1; result = []
    while True:
        position += len(text[position:]) - len(text[position:].lstrip())
        if text[position] in "}]": break
        key = None
        if opening == "{":
            key, position = decoder.raw_decode(text, position)
            position += len(text[position:]) - len(text[position:].lstrip())
            assert text[position] == ":"; position += 1
            position += len(text[position:]) - len(text[position:].lstrip())
        start = position; _, position = decoder.raw_decode(text, position)
        result.append((key, raw[len(text[:start].encode("utf8")):len(text[:position].encode("utf8"))]))
        position += len(text[position:]) - len(text[position:].lstrip())
        if text[position] in "}]": break
        assert text[position] == ","; position += 1
    return result


def field_bytes(raw, key):
    assert isinstance(load(raw), dict)
    values = [value for name, value in spans(raw) if name == key]
    assert len(values) == 1, "Missing/ambiguous JSON field: " + key
    return values[0]


def array_bytes(raw):
    assert isinstance(load(raw), list)
    return [value for _, value in spans(raw)]


def validate_summary(summary, log):
    assert summary["runner_completed"] and summary["all_passed"] and summary["completed_cases"] == summary["passed"] == 1
    assert summary["failed"] == summary["skipped"] == 0
    assert not re.search(LATE, log), "Unexpected late native failure"
    return True


def posting(row, negate=False):
    assert type(row["signedMinor"]) is int and row["signedMinor"] != 0
    return (row["accountId"], -row["signedMinor"] if negate else row["signedMinor"], row["currency"], row["categoryId"])


def validate_reversal(original, reversal):
    assert Counter(posting(row, True) for row in original) == Counter(posting(row) for row in reversal), "Reversal differs, including duplicate rows"
    assert sum(row["signedMinor"] for row in original) == sum(row["signedMinor"] for row in reversal) == 0


def coverage(cells):
    by_scope = {}
    for row in cells:
        mode = (row["language"], row["theme"], row["fontScale"])
        assert mode in MODES
        by_scope.setdefault(row["scope"], []).append(mode)
    assert all(len(set(modes)) == len(modes) for modes in by_scope.values()), "Duplicate cell in a binary scope"
    return {"eightAcceptedModesAcrossDeclaredScopes": set(mode for modes in by_scope.values() for mode in modes) == MODES,
        "singleBinaryCompleteEightCellMatrix": any(set(modes) == MODES for modes in by_scope.values()),
        "binaryScopes": {scope: {"acceptedModes": sorted(modes), "missingModes": sorted(MODES - set(modes)), "completeEight": set(modes) == MODES}
            for scope, modes in by_scope.items()}}


def runtime_ast(raw):
    tree = ast.parse(raw.decode("utf8"))
    tree.body = [node for node in tree.body if not isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef)) or node.name != "self_check"]
    return sha_bytes(ast.dump(tree, include_attributes=False).encode())


def bindings(preflight, scope):
    assert preflight["installedApkSha256"] == scope["installedApkSha256"], "Declared APK scope differs"
    assert preflight["producerSha256"]["RecurringJourneyPhase.kt"] == scope["nativeProducerSha256"], "Native source scope differs"
    assert preflight["producerSha256"]["recurring_journey.py"] in scope["hostProducerSha256"], "Host source scope differs"


def finances(raw_state):
    state = load(raw_state); current = state["raw"]; bank, loan = state["bank"], state["loan"]
    assert len(current["entries"]) == 4 and len(state["paidRawEntries"]) == 3
    assert len(current["postings"]) == 10 and len(state["paidRawPostings"]) == 7
    entries = {row["id"]: row for row in current["entries"]}; assert len(entries) == 4
    assert len({row["id"] for row in current["postings"]}) == 10
    assert len({row["id"] for row in state["paidRawEntries"]}) == 3 and len({row["id"] for row in state["paidRawPostings"]}) == 7
    for table, saved_key in (("entries", "paidRawEntries"), ("postings", "paidRawPostings")):
        originals = array_bytes(field_bytes(raw_state, saved_key))
        now = {load(row)["id"]: row for row in array_bytes(field_bytes(field_bytes(raw_state, "raw"), table))}
        assert all(now[load(row)["id"]] == row for row in originals), "Original paid raw row bytes changed"
    payment = state["payment"]; journal = entries[payment["id"]]
    assert journal["kind"] == payment["kind"] == "INSTALLMENT" and journal["reversesId"] is None
    assert (journal["idempotencyKey"], journal["occurredAt"], journal["note"]) == (payment["key"], payment["at"], payment["note"])
    assert journal["fxId"] is None and journal["evidenceId"] is None
    original = [row for row in current["postings"] if row["entryId"] == journal["id"]]
    assert Counter(posting(row) for row in original) == Counter([(bank,-2750,"EGP",None),(loan,2500,"EGP",None),("interest:EGP",250,"EGP","interest:EGP")])
    assert Counter((row["account"],row["minor"],row["currency"],row.get("category")) for row in payment["postings"]) == Counter(posting(row) for row in original)
    reversals = [row for row in entries.values() if row["kind"] == "REVERSAL"]
    assert len(reversals) == 1
    reversal = reversals[0]
    assert reversal["reversesId"] == journal["id"] and reversal["idempotencyKey"] == "void-allocation:" + journal["id"]
    assert reversal["occurredAt"] == journal["occurredAt"] and reversal["note"] == "Payment correction: F16 correction"
    assert reversal["fxId"] is None and reversal["evidenceId"] is None
    assert {row["id"] for row in state["paidRawEntries"]} == set(entries) - {reversal["id"]}
    openings = [row for row in entries.values() if row["id"] not in (journal["id"],reversal["id"])]
    assert all(row["kind"] == "OPENING" for row in openings) and {row["idempotencyKey"] for row in openings} == {"opening:"+bank,"opening:"+loan}
    validate_reversal(original, [row for row in current["postings"] if row["entryId"] == reversal["id"]])
    for entry in entries.values():
        totals = Counter()
        for row in current["postings"]:
            if row["entryId"] == entry["id"]: posting(row); totals[row["currency"]] += row["signedMinor"]
        assert totals and all(value == 0 for value in totals.values()), "Unbalanced journal currency"
    def balances(rows):
        assert all(row["currency"] == "EGP" for row in rows)
        return {account: sum(row["signedMinor"] for row in rows if row["accountId"] == account) for account in (bank,loan,"interest:EGP")}
    assert balances(state["paidRawPostings"]) == {bank:97250,loan:-497500,"interest:EGP":250}
    assert balances(current["postings"]) == {bank:100000,loan:-500000,"interest:EGP":0}
    docs = {row["id"]: row for row in current["documents"]}; assert len(docs) == len(current["documents"])
    rule = load(docs[state["ruleId"]]["payload"])
    assert rule["zone"] == "America/New_York" and rule["minor"] == 12000 and rule["active"] is False and rule["auto"] is False and rule["autoConsent"] is False
    assert docs["setting:homeTimezone"]["payload"] == "Asia/Tokyo"
    occurrences = sorted((row for row in docs.values() if row["kind"] == "occurrence"), key=lambda row: load(row["payload"])["localDate"])
    assert len(occurrences) == 3
    created = {row["id"]: row for row in state["createdRows"]}; assert set(created) == {row["id"] for row in occurrences}
    first = load(occurrences[0]["payload"]); assert first["expectedMinor"] == 10000 and len(first["allocations"]) == 1
    allocation = first["allocations"][0]
    assert allocation["voided"] is True and allocation["voidReason"] == "F16 correction"
    assert (allocation["principal"],allocation["interest"],allocation["fees"],allocation["paidAt"]) == (2500,200,50,journal["occurredAt"])
    assert journal["idempotencyKey"] == occurrences[0]["id"] + ":" + allocation["id"] + ":settlement"
    for occurrence in occurrences[1:]:
        value = load(occurrence["payload"]); assert value["allocations"] == []
        prior = created[occurrence["id"]]; previous = load(prior["payload"])
        if "preparedAt" in previous or previous["dueAt"] <= rule["effectiveFrom"]:
            assert (occurrence["payload"],occurrence["updatedAt"]) == (prior["payload"],prior["updatedAt"])
        else: assert value["expectedMinor"] == 12000 and value["autoConsent"] is False
    return {"originalPaidRowBytesRetained":True,"singleExactBalancingReversal":True,"paidMinor":{"bank":97250,"loan":-497500,"interestFees":250},
        "correctedMinor":{"bank":100000,"loan":-500000,"interestFees":0},"voidAuditPreserved":True,"originalZoneAndOptOutPausePreserved":True,
        "paidRawEntriesSubstringSha256":sha_bytes(field_bytes(raw_state,"paidRawEntries")), "paidRawPostingsSubstringSha256":sha_bytes(field_bytes(raw_state,"paidRawPostings"))}


def verify_cell(cell, scope):
    run = cell["run"]; assert re.fullmatch(r"os-[a-zA-Z0-9-]+",run)
    folder = EVIDENCE / run; hashes = {}
    def read(name):
        raw = (folder/name).read_bytes(); hashes[name] = sha_bytes(raw); return raw
    preflight = load(read("preflight.json")); result = load(read("host-result-00.json"))
    assert result["passed"] is True and result["nativeAndOsFinancialJourneyPassed"] is True and result["hostSettingsRestored"] is True
    assert result["fixtureIntentionallyOpen"] is False and result["phaseStillRunning"] is False and result["captureOnly"] is False and result["failure"] is None
    assert preflight["run"] == run and preflight["fontScale"] == cell["fontScale"]
    bindings(preflight,scope)
    for name,digest in preflight["producerSha256"].items(): assert sha_bytes(read("producer/"+name)) == digest
    assert set(preflight["producerSha256"]) == {"recurring_journey.py","RecurringJourneyPhase.kt"}
    manifest = load(read("native/export-sha256.json"))
    assert set(manifest) == {name+".json" for name in ("preimage","state","prepared","created","edited","paused","paid","corrected","cold-readback","restoration","cold-restored")}
    assert {path.name for path in (folder/"native").iterdir()} == set(manifest) | {"export-sha256.json"}
    native = {}
    for name,digest in manifest.items():
        raw = read("native/"+name); assert sha_bytes(raw) == digest, "Native original JSON hash differs: "+name; native[name] = load(raw)
    original = native["preimage.json"]; state = native["state.json"]
    assert original["label"] == run and original["fingerprint"] == BASELINE and original["rawSha256"] == RAW
    assert sha_bytes(field_bytes(read("native/preimage.json"),"raw")) == RAW
    assert original["raw"]["entries"] == original["raw"]["postings"] == []
    assert sha_bytes(field_bytes(read("native/state.json"),"raw")) == state["rawSha256"]
    assert state["stage"] == "cold-readback" and state["coldFinancialReadback"] is True and state["captureOnly"] is False
    assert state["bank"] == "journey-bank:"+run and state["loan"] == "journey-loan:"+run
    for stage in ("prepared","created","edited","paused","paid","corrected","cold-readback"):
        observation=native[stage+".json"]
        assert observation["stage"] == stage and type(observation["pid"]) is int and observation["pid"] > 0
        assert all(re.fullmatch(r"[a-f0-9]{64}",observation[key]) for key in ("fingerprint","rawSha256"))
    assert native["paid.json"]["fingerprint"] != native["corrected.json"]["fingerprint"]
    settings = {row["id"]:row["payload"] for row in state["raw"]["documents"] if row["kind"] == "setting"}
    assert settings["setting:language"] == cell["language"] and settings["setting:theme"] == cell["theme"]
    for name in ("corrected.json","cold-readback.json"):
        assert native[name]["rawSha256"] == state["rawSha256"] and native[name]["fingerprint"] == state["fingerprint"]
    restoration = native["restoration.json"]
    assert restoration["before"] == restoration["after"] == BASELINE and restoration["rawBefore"] == restoration["rawAfter"] == RAW
    assert restoration["exactRawRoomRestored"] is True and restoration["scopedDeletionOnly"] is True
    assert native["cold-restored.json"] == {"exactOriginalWallet":True,"fingerprint":BASELINE,"rawSha256":RAW}
    for name in ("restoration.json","cold-restored.json"): assert read(name) == read("native/"+name)
    money = finances(read("native/state.json")); log_results = []
    assert {path.name for path in folder.glob("*-??.log")} == {method+"-00.log" for method in METHODS}
    with TemporaryDirectory() as temporary:
        for method in METHODS:
            name=method+"-00"; raw=read(name+".log"); assert not read(name+".stderr.txt").strip()
            target=Path(temporary)/(name+".json")
            command=[sys.executable,str(ROOT/"scripts/summarize_android.py"),str(folder/(name+".log")),"--output",str(target)]
            completed=subprocess.run(command,capture_output=True,timeout=30); assert completed.returncode == 0
            summary=load(target.read_bytes()); validate_summary(summary,raw.decode("utf8"))
            old=load(read(name+".json"));assert all(old[key] == summary[key] for key in ("expected","completed_cases","passed","failed","skipped","runner_completed","all_passed","cases"))
            assert summary["cases"] == [{"test":PACKAGE+".RecurringJourneyPhase#"+method,"status_code":0,"passed":True}]
            log_results.append({"method":method,"fullUtf8LogSha256":sha_bytes(raw),"lateFailureMatches":0,"completed":1,"passed":1,"skipped":0})
    actions=[load(line) for line in read("actions.jsonl").splitlines()]
    phases=[row for row in actions if row["action"] == "native-phase"]
    assert [row["method"] for row in phases] == list(METHODS)
    cold_index=next(i for i,row in enumerate(actions) if row["action"] == "native-phase" and row["method"] == "coldReadback")
    cold_stop=next(row for row in reversed(actions[:cold_index]) if row["action"] == "cold-process-stop")
    assert cold_stop["processAbsent"] is True and cold_stop["oldPid"].isdigit()
    old_pid=int(cold_stop["oldPid"]);new_pid=native["cold-readback.json"]["pid"]
    assert type(new_pid) is int and new_pid > 0 and old_pid > 0 and old_pid != new_pid and state["pid"] == new_pid
    restored=[row for row in actions if row["action"] == "host-restoration-readback"]
    assert restored and all(restored[-1][key] == preflight[key] for key in ("settings","permissions","installedApkSha256"))
    assert all(any(re.search(r"android.permission\."+name+r":\s+granted=false",line) for line in preflight["permissions"])
        for name in ("READ_SMS","RECEIVE_SMS","RECORD_AUDIO","POST_NOTIFICATIONS"))
    host_ast=runtime_ast(read("producer/recurring_journey.py"))
    assert all(sha_bytes((folder/name).read_bytes()) == digest for name,digest in hashes.items()), "Evidence changed during verification"
    return {**cell,"accepted":True,"nativeInvocations":log_results,"nativeJsonOriginals":len(manifest),
        "rawSubstringSha256":{"preimage":RAW,"coldState":state["rawSha256"]}, **money,
        "coldOldPid":old_pid,"coldNewPid":new_pid,"exactFullWalletRawSettingsPermissionFlagsRestored":True,
        "frozenProducerSha256":preflight["producerSha256"],"hostRuntimeAstSha256":host_ast,
        "installedApkSha256":preflight["installedApkSha256"],"allReadOriginalFilesSha256":hashes,"visualAcceptanceNotInferred":True}


def verify(manifest_path):
    manifest_raw=manifest_path.read_bytes(); manifest=load(manifest_raw)
    assert manifest["schema"] == "f16-os-independent-v1" and 1 <= len(manifest["cells"]) <= 8
    assert len({row["run"] for row in manifest["cells"]}) == len(manifest["cells"])
    assert not {row["run"] for row in manifest["cells"]}.intersection(manifest["excludedRuns"])
    coverage(manifest["cells"])
    scopes={};results=[];rejected=[];prior=manifest.get("priorIndependentReceipt")
    if prior is not None: assert sha_bytes((EVIDENCE/prior["path"]).read_bytes()) == prior["sha256"]
    for name in {row["scope"] for row in manifest["cells"]}:
        scope=manifest["scopes"][name]; build_path=EVIDENCE/scope["buildReceipt"]["path"]
        build_raw=build_path.read_bytes();assert sha_bytes(build_raw) == scope["buildReceipt"]["sha256"]
        build=load(build_raw);artifact_results={}
        for package,path in [(PACKAGE,"app/build/outputs/apk/debug/app-x86_64-debug.apk"),(PACKAGE+".test","app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk")]:
            artifact=build["apks"][path];retained=Path(artifact["retainedPath"])
            assert retained.is_absolute() and retained.is_file() and sha_bytes(retained.read_bytes()) == artifact["sha256"] == scope["installedApkSha256"][package]
            assert retained.stat().st_size == artifact["bytes"]
            artifact_results[package]={"retainedPath":str(retained),"sha256":artifact["sha256"],"bytes":artifact["bytes"]}
        assert build["sourceHashes"]["app/src/androidTest/java/com/saldovault/app/RecurringJourneyPhase.kt"] == scope["nativeProducerSha256"]
        scopes[name]={"declaration":scope,"buildReceiptSha256":sha_bytes(build_raw),"buildSourceHashesRawSubstringSha256":sha_bytes(field_bytes(build_raw,"sourceHashes")),"retainedApksVerified":artifact_results}
    for cell in manifest["cells"]:
        try: results.append(verify_cell(cell,manifest["scopes"][cell["scope"]]))
        except Exception as error: rejected.append({**cell,"accepted":False,"failure":repr(error)})
    excluded=[]
    for run in manifest["excludedRuns"]:
        assert re.fullmatch(r"os-[a-zA-Z0-9-]+",run)
        path=EVIDENCE/run/"host-result-00.json"; raw=path.read_bytes(); value=load(raw)
        assert value["passed"] is False
        excluded.append({"run":run,"accepted":False,"hostResultSha256":sha_bytes(raw),"failure":value["failure"]})
    return {"scope":"Independent local receipts, no device/build execution; binary coverage is explicit", "manifestSha256":sha_bytes(manifest_raw),
        "verifierSha256":sha_bytes(Path(__file__).read_bytes()),"summarizerSha256":sha_bytes((ROOT/"scripts/summarize_android.py").read_bytes()),
        "priorIndependentReceipt":prior,"declaredBinaryScopes":scopes,"acceptedCells":results,"rejectedCells":rejected,"excludedFailedCells":excluded,
        "allRequestedCellsAccepted":not rejected,**coverage(results),"deviceCommandsExecuted":False,"releaseAuthorized":False}


def self_check():
    raw = b'{"before":0,"raw":{"zone":"America\\/New_York","literal":"raw:}\\\"","child":{"raw":[]}},"after":1}'
    expected = b'{"zone":"America\\/New_York","literal":"raw:}\\\"","child":{"raw":[]}}'
    assert field_bytes(raw, "raw") == expected
    assert sha_bytes(field_bytes(raw, "raw")) != sha_bytes(json.dumps(json.loads(raw)["raw"], separators=(",", ":")).encode())
    assert array_bytes(b'[{"id":"a","url":"x\\/y"}, {"id":"b"}]') == [b'{"id":"a","url":"x\\/y"}', b'{"id":"b"}']
    for bad in (b'{"raw":{},"raw":{}}', b'{"raw":{"id":1,"id":2}}', b'{"x":{}}'):
        try: field_bytes(bad, "raw")
        except (AssertionError, ValueError): pass
        else: raise AssertionError("Ambiguous JSON field accepted")
    assert validate_summary({"runner_completed":True,"all_passed":True,"completed_cases":1,"passed":1,"failed":0,"skipped":0}, "clean")
    for extra in ("Suppressed: cleanup", "  Caused by: failure", "TimeoutException", "TimeoutCancellationException", "timed out", "teardown timeout"):
        try: validate_summary({"runner_completed":True,"all_passed":True,"completed_cases":1,"passed":1,"failed":0,"skipped":0}, "OK (1 test)\n"+extra)
        except AssertionError: pass
        else: raise AssertionError("Late native failure accepted")
    for key in ("runner_completed", "all_passed", "completed_cases", "passed", "failed", "skipped"):
        summary={"runner_completed":True,"all_passed":True,"completed_cases":1,"passed":1,"failed":0,"skipped":0};summary[key]=0 if summary[key] else 1
        try: validate_summary(summary, "clean")
        except AssertionError: pass
        else: raise AssertionError("Bad native summary accepted")
    rows=[{"id":"original","entryId":"p","accountId":"bank","signedMinor":-2750,"currency":"EGP","categoryId":None},
          {"id":"principal","entryId":"p","accountId":"loan","signedMinor":2500,"currency":"EGP","categoryId":None},
          {"id":"charges","entryId":"p","accountId":"interest:EGP","signedMinor":250,"currency":"EGP","categoryId":"interest:EGP"}]
    reversal=[{**row,"id":"reverse-"+row["id"],"entryId":"r","signedMinor":-row["signedMinor"]} for row in rows]
    validate_reversal(rows,reversal)
    for invalid in (reversal[:-1],reversal+[reversal[0]], [{**row,"signedMinor":0} for row in reversal]):
        try: validate_reversal(rows,invalid)
        except AssertionError: pass
        else: raise AssertionError("Wrong or duplicated reversal accepted")
    assert not coverage([{"scope":"old","language":"en","theme":"dark","fontScale":"1.0"}])["singleBinaryCompleteEightCellMatrix"]
    mixed=[{"scope":"old" if font=="1.0" else "new","language":lang,"theme":theme,"fontScale":font} for lang,theme,font in MODES]
    result=coverage(mixed);assert result["eightAcceptedModesAcrossDeclaredScopes"] and not result["singleBinaryCompleteEightCellMatrix"]
    one=[{**row,"scope":"one"} for row in mixed];assert coverage(one)["singleBinaryCompleteEightCellMatrix"]
    preflight={"installedApkSha256":{"app":"a","test":"b"},"producerSha256":{"RecurringJourneyPhase.kt":"native","recurring_journey.py":"host"}}
    scope={"installedApkSha256":{"app":"a","test":"b"},"nativeProducerSha256":"native","hostProducerSha256":["host"]}
    bindings(preflight,scope)
    for key,value in (("installedApkSha256",{"app":"wrong","test":"b"}),("nativeProducerSha256","wrong"),("hostProducerSha256",["wrong"])):
        try:bindings(preflight,{**scope,key:value})
        except AssertionError:pass
        else:raise AssertionError("Source/APK scope mutation accepted")
    print(json.dumps({"hostOnly":True,"checks":"raw UTF8 spans/slash escapes/duplicate keys, late native errors, summary refusal, exact reversal multiplicity, source/APK mutations, mixed-scope matrix refusal", "deviceCommandsExecuted":False}))


def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument("--self-check",action="store_true")
    parser.add_argument("--manifest",type=Path);parser.add_argument("--output",type=Path);options=parser.parse_args()
    if options.self_check: self_check();return
    if not options.manifest or not options.output: parser.error("--manifest and a NEW --output receipt are required")
    assert not options.output.exists(), "Refuse replacing existing evidence"
    report=verify(options.manifest.resolve(strict=True))
    with options.output.open("xb") as stream:stream.write((json.dumps(report,indent=2)+"\n").encode())
    print(json.dumps({key:report[key] for key in ("allRequestedCellsAccepted","eightAcceptedModesAcrossDeclaredScopes","singleBinaryCompleteEightCellMatrix")}))
    if not report["allRequestedCellsAccepted"]:raise SystemExit(1)


if __name__ == "__main__":main()
