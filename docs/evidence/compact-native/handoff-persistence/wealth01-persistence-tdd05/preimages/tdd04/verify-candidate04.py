"""Freeze private SPEC03 corrections. Source checks only; no Kotlin/toolchain calls."""
import difflib
import hashlib
import json
import re
import sys
from pathlib import Path

if sys.flags.optimize:
    raise RuntimeError("Assertions must remain enabled")

bundle = Path(__file__).resolve().parent
artifacts = bundle.parent
root = Path("D:/_Personal_Apps/SaldoVault/worktrees/compact-native-navigation")
prior = artifacts / "wealth01-persistence-tdd03"
spec = artifacts / "wealth01-persistence-tdd03-spec01"

def member(path):
    data = path.read_bytes()
    return {"bytes": len(data), "sha256": hashlib.sha256(data).hexdigest()}

assert member(spec / "report01.md")["sha256"] == "d55beeeb9cc84d1f71dba34d90a0346dea670223a2de7e3526f9fdb624032240"
assert member(spec / "seal01.json")["sha256"] == "b9b3a4c925482de8fbdc841beab337b3637fc32432877f2c5be64618f69ff27f"
retained_counts = {}
for original, retained in ((prior, bundle / "preimages/tdd03"), (spec, bundle / "preimages/spec03")):
    originals = {p.relative_to(original).as_posix(): p for p in original.rglob("*") if p.is_file()}
    copies = {p.relative_to(retained).as_posix(): p for p in retained.rglob("*") if p.is_file()}
    assert originals.keys() == copies.keys()
    for relative, path in originals.items():
        assert path.read_bytes() == copies[relative].read_bytes(), relative
    retained_counts[retained.name] = len(copies)
assert retained_counts == {"tdd03": 26, "spec03": 4}
seal = json.loads((spec / "seal01.json").read_text(encoding="utf-8"))
for relative, expected in seal["members"].items():
    assert member(bundle / "preimages/spec03" / relative) == expected

old = (prior / "ManualAssetsPersistenceTest.kt").read_text(encoding="utf-8")
test = (bundle / "ManualAssetsPersistenceTest.kt").read_text(encoding="utf-8")
methods = re.findall(r"@Test fun (g\d\d\w+)\(\)", test)
assert methods == re.findall(r"@Test fun (g\d\d\w+)\(\)", old)
assert len(methods) == 18
pattern = r"    @Test fun (g\d\d\w+)\(\)=runBlocking \{([\s\S]*?)(?=\n    @Test fun|\n\}\s*$)"
old_bodies = dict(re.findall(pattern, old))
bodies = dict(re.findall(pattern, test))
changed = [name for name in methods if bodies[name] != old_bodies[name]]
assert [name[:3] for name in changed] == ["g01", "g05", "g12", "g15", "g17"]
assert bodies[methods[16]] == old_bodies[methods[16]].replace('it.kind!="device"', 'it.id!="device:restoreEpoch"')
for source in (
    'it.put("version",4294967297L)',
    '"version" to 4294967297L,"revision" to 4294967298L',
    '"expectedRevision" to 4294967297L',
    'for(value in listOf(4294967298L,"2",2.5))',
    'val h=header(null).copy(units=null,unitLabel=null);val first=create(h)',
    'for(field in listOf("costBasisMinor","units","unitLabel"))explicitNull',
    'explicitNull(rp,"evidenceId")',
    'explicitNull(zeroPayload,"journal")',
    'explicitNull(disposal,"receiptConsent")',
    'p.remove("units");p.remove("unitLabel")',
    '"recordedAt" to estimate.event.request.recordedAt.toEpochMilli().toString()',
    '"valueMinor" to "120000"',
    'mutate(p.getJSONObject("request").getJSONObject("action").getJSONObject("receiptConsent"))',
    'val trip=refusal { repo.dao.clearPostings() }',
    'refusal { repo.restoreJson(bytes) }',
    'before==rows()',
    'assertEquals(1,after.documents.count { it.id=="device:restoreEpoch"&&it.kind=="device" })',
):
    assert source in test, source
for wide, valid in ((4294967297, 1), (4294967298, 2)):
    assert wide > 2147483647 and wide - (1 << 32) == valid
assert not any(term in test for term in ("VaultApp", "applicationContext", "UnsupportedOperationException"))
assert not re.search(r"assert(?:Equals|NotEquals)\([^\n]*(?:before,rows\(|beforeEntries|before\.accounts|before\.entries|before\.documents)", test)
assert not (root / "app/src/main/java/com/saldovault/app/data/ManualAssets.kt").exists()
for method in ("header", "event", "headerRow", "eventRow", "validate"):
    assert f"AppManualAssets.{method}(" in test
for witness in (
    "BEFORE INSERT ON entries WHEN NEW.id='${r.journalId}'",
    "id='manualAsset:${h.id}' AND kind='manualAsset'",
    "id='manualAssetEvent:${r.eventId}' AND kind='manualAssetEvent'",
    'messages(failure).contains("owned-doc-seen")',
    'tables=listOf("postings","entries","accounts","documents")',
    "BEFORE DELETE ON $it",
):
    assert witness in test

tokens = re.sub(r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|//[^\n]*|/\*[\s\S]*?\*/', "", test)
stack = []
pairs = {")": "(", "]": "[", "}": "{"}
for char in tokens:
    if char in "([{":
        stack.append(char)
    elif char in pairs:
        assert stack and stack.pop() == pairs[char]
assert not stack
source = {}
for path in sorted((bundle / "preimages/source").rglob("*")):
    if path.is_file():
        relative = path.relative_to(bundle / "preimages/source").as_posix()
        assert path.read_bytes() == (root / relative).read_bytes(), relative
        source[relative] = member(path)
assert len(source) == 17
assert source["app/src/main/java/com/saldovault/app/data/VaultDatabase.kt"]["sha256"] == "91da3ba3d931b1a8127979dd2a9dd47d1ecf7a5c8bceaa46e5eaa1c87d388d8f"
assert source["app/src/main/java/com/saldovault/app/data/VaultRepository.kt"]["sha256"] == "1cd2f871385968d25e5fd6443c3586345bd24f518df956fd2fc4cd41edae7a18"

diff = "".join(difflib.unified_diff(old.splitlines(keepends=True), test.splitlines(keepends=True), fromfile="tdd03/ManualAssetsPersistenceTest.kt", tofile="tdd04/ManualAssetsPersistenceTest.kt"))
assert diff
with (bundle / "test-diff04.patch").open("x", encoding="utf-8", newline="\n") as stream:
    stream.write(diff)
members = {p.relative_to(bundle).as_posix(): member(p) for p in sorted(bundle.rglob("*")) if p.is_file()}
receipt = {
    "status": "SOURCE_ONLY_UNCOMPILED_UNEXECUTED",
    "candidate": "wealth01-persistence-tdd04",
    "methodCount": len(methods),
    "methods": methods,
    "changedMethodBodies": changed,
    "unchangedMethodBodies": 13,
    "retainedFileCounts": retained_counts,
    "checks": [
        "all original 18 method identities retained; only g01/g05/g12/g15/g17 bodies change",
        "checked-range vectors equal original-valid 1/2 plus 2^32",
        "positive explicit nulls, required/nullable omissions and nested unknown/type vector source present",
        "valid actual non-null consent fixture and baseline restore retained before consent negatives",
        "g17 only changes portable exclusion from device kind to exact restore epoch id",
        "full state/raw row/posting identity/timestamp/fingerprint predicates and SQL witnesses retained",
        "source-only Kotlin lexical delimiter check; no compiler/type claim",
        "17 fresh source preimages and accepted BUILD20 reader hashes match current Root bytes",
        "all 26 prior bundle and four exact SPEC03 proof files retained byte-for-byte",
    ],
    "notRun": ["Kotlin compilation", "Gradle", "SDK", "instrumentation", "Git", "SPEC04 review", "QUALITY review"],
    "sourcePreimages": source,
    "members": members,
}
path = bundle / "proposal-freeze04.json"
with path.open("x", encoding="utf-8", newline="\n") as stream:
    json.dump(receipt, stream, indent=2)
    stream.write("\n")
readback = json.loads(path.read_text(encoding="utf-8"))
assert readback == receipt
for relative, expected in readback["members"].items():
    assert member(bundle / relative) == expected
print(json.dumps({"receipt": str(path), **member(path), "methods": len(methods), "members": len(members), "status": receipt["status"]}))
