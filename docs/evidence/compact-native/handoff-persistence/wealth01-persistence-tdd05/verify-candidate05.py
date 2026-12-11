"""Seal the four SPEC04 fixture changes; no toolchain/native/source-tree writes."""
import difflib
import hashlib
import json
import re
import sys
from pathlib import Path

if sys.flags.optimize:
    raise RuntimeError("Assertions must remain enabled")

bundle = Path(__file__).resolve().parent
root = Path("D:/_Personal_Apps/SaldoVault/worktrees/compact-native-navigation")
prior = bundle.parent / "wealth01-persistence-tdd04"
spec = bundle.parent / "wealth01-persistence-tdd04-spec01"
report_hash, seal_hash = sys.argv[1:]

def member(path):
    data = path.read_bytes()
    return {"bytes": len(data), "sha256": hashlib.sha256(data).hexdigest()}

retained_counts = {}
for original, retained in ((prior, bundle / "preimages/tdd04"), (spec, bundle / "preimages/spec04")):
    sources = {p.relative_to(original).as_posix(): p for p in original.rglob("*") if p.is_file()}
    copies = {p.relative_to(retained).as_posix(): p for p in retained.rglob("*") if p.is_file()}
    assert sources.keys() == copies.keys()
    for relative in sources:
        assert sources[relative].read_bytes() == copies[relative].read_bytes(), relative
    retained_counts[retained.name] = len(copies)
assert retained_counts["tdd04"] == 53
assert member(spec / "report01.md")["sha256"] == report_hash
assert member(spec / "seal01.json")["sha256"] == seal_hash
seal = json.loads((spec / "seal01.json").read_text(encoding="utf-8"))
for relative, expected in seal["members"].items():
    assert member(bundle / "preimages/spec04" / relative) == expected

old_bytes = (prior / "ManualAssetsPersistenceTest.kt").read_bytes()
new_bytes = (bundle / "ManualAssetsPersistenceTest.kt").read_bytes()
substitutions = [
    (b'it.put("units","0")', b'it.put("units","0").put("unitLabel","units")'),
    (b'it.put("units","1e2")', b'it.put("units","1e2").put("unitLabel","units")'),
    (b'it.put("units","1".repeat(31))', b'it.put("units","1".repeat(31)).put("unitLabel","units")'),
    (b'it.put("units","0."+"0".repeat(20)+"1")', b'it.put("units","0."+"0".repeat(20)+"1").put("unitLabel","units")'),
]
expected_bytes = old_bytes
for before, after in substitutions:
    assert old_bytes.count(before) == 1 and new_bytes.count(after) == 1
    expected_bytes = expected_bytes.replace(before, after)
assert new_bytes == expected_bytes
recovered = new_bytes
for before, after in substitutions:
    recovered = recovered.replace(after, before)
assert recovered == old_bytes
old = old_bytes.decode("utf-8")
test = new_bytes.decode("utf-8")
methods = re.findall(r"@Test fun (g\d\d\w+)\(\)", test)
assert len(methods) == 18 and methods == re.findall(r"@Test fun (g\d\d\w+)\(\)", old)
pattern = r"    @Test fun (g\d\d\w+)\(\)=runBlocking \{([\s\S]*?)(?=\n    @Test fun|\n\}\s*$)"
old_bodies, bodies = dict(re.findall(pattern, old)), dict(re.findall(pattern, test))
assert [m for m in methods if old_bodies[m] != bodies[m]] == [methods[14]]
assert 'val h=header(null).copy(units=null,unitLabel=null);val first=create(h)' in test
source = {}
for captured in sorted((bundle / "preimages/tdd04/preimages/source").rglob("*")):
    if captured.is_file():
        relative = captured.relative_to(bundle / "preimages/tdd04/preimages/source").as_posix()
        assert captured.read_bytes() == (root / relative).read_bytes(), relative
        source[relative] = member(captured)
assert len(source) == 17
assert source["app/src/main/java/com/saldovault/app/data/VaultDatabase.kt"]["sha256"] == "91da3ba3d931b1a8127979dd2a9dd47d1ecf7a5c8bceaa46e5eaa1c87d388d8f"
assert source["app/src/main/java/com/saldovault/app/data/VaultRepository.kt"]["sha256"] == "1cd2f871385968d25e5fd6443c3586345bd24f518df956fd2fc4cd41edae7a18"
diff = "".join(difflib.unified_diff(old.splitlines(keepends=True), test.splitlines(keepends=True), fromfile="tdd04/ManualAssetsPersistenceTest.kt", tofile="tdd05/ManualAssetsPersistenceTest.kt"))
with (bundle / "test-diff05.patch").open("x", encoding="utf-8", newline="\n") as stream:
    stream.write(diff)
members = {p.relative_to(bundle).as_posix(): member(p) for p in sorted(bundle.rglob("*")) if p.is_file()}
receipt = {
    "status": "SOURCE_ONLY_UNCOMPILED_UNEXECUTED",
    "candidate": "wealth01-persistence-tdd05",
    "methodCount": len(methods), "methods": methods,
    "changedMethodBodies": [methods[14]], "unchangedMethodBodies": 17,
    "literalSubstitutions": 4, "inverseDiffRecoversTdd04Exactly": True,
    "spec04ReportSha256": report_hash, "spec04SealSha256": seal_hash,
    "retainedFileCounts": retained_counts, "sourcePreimages": source,
    "checks": ["only four unitLabel additions; every other test-source byte preserved", "null omission base preserved", "all18 method IDs unchanged; only g15 body changes", "all prior04 and sealedSPEC04 proof bytes retained exactly", "all17 current source bindings and BUILD20 reader pins exact"],
    "notRun": ["Kotlin compilation", "Gradle", "SDK", "instrumentation", "Git", "SPEC05 review", "QUALITY review"],
    "members": members,
}
path = bundle / "proposal-freeze05.json"
with path.open("x", encoding="utf-8", newline="\n") as stream:
    json.dump(receipt, stream, indent=2)
    stream.write("\n")
assert json.loads(path.read_text(encoding="utf-8")) == receipt
for relative, expected in members.items():
    assert member(bundle / relative) == expected
print(json.dumps({"receipt": str(path), **member(path), "members": len(members), "status": receipt["status"]}))
