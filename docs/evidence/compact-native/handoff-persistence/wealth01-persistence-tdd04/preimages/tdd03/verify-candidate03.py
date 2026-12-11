"""Source-only bundle verification; no Kotlin, Gradle, SDK or Git execution."""
import hashlib
import json
import re
import sys
from pathlib import Path

if sys.flags.optimize:
    raise RuntimeError("Assertions must remain enabled")

bundle = Path(__file__).resolve().parent
root = Path("D:/_Personal_Apps/SaldoVault/worktrees/compact-native-navigation")
prior = bundle.parent / "wealth01-persistence-tdd02"
test = (bundle / "ManualAssetsPersistenceTest.kt").read_text(encoding="utf-8")
old = (prior / "ManualAssetsPersistenceTest.kt").read_text(encoding="utf-8")
methods = re.findall(r"@Test fun (g\d\d\w+)\(\)", test)
assert methods == re.findall(r"@Test fun (g\d\d\w+)\(\)", old)
assert len(methods) == 18
assert [name[1:3] for name in methods] == [f"{i:02}" for i in range(1, 19)]
assert not (root / "app/src/main/java/com/saldovault/app/data/ManualAssets.kt").exists()
assert not any(term in test for term in (
    "VaultApp", "applicationContext", "SharedPreferences", "ActivityScenario",
    "UnsupportedOperationException", "getDefaultSharedPreferences",
))
for method in ("header", "event", "headerRow", "eventRow", "validate"):
    assert f"AppManualAssets.{method}(" in test
assert "import com.saldovault.app.data.applyManualAsset" in test
assert 'before==rows()' in test
assert 'val state:VaultState' in test
assert 'p->p.id' in test
assert 'r.fingerprint()' in test
assert not re.search(r"assert(?:Equals|NotEquals)\([^\n]*(?:before,rows\(|beforeEntries|before\.accounts|before\.entries|before\.documents)", test)
assert 'refusal { repo.applyManualAsset(h,r) }' in test
assert 'refusal { repo.restoreJson(bytes) }' in test
assert 'val trip=refusal { repo.dao.clearPostings() }' in test
assert 'tables=listOf("postings","entries","accounts","documents")' in test
assert "BEFORE DELETE ON $it" in test
assert "BEFORE INSERT ON entries WHEN NEW.id='${r.journalId}'" in test
assert "id='manualAsset:${h.id}' AND kind='manualAsset'" in test
assert "id='manualAssetEvent:${r.eventId}' AND kind='manualAssetEvent'" in test
assert 'messages(failure).contains("owned-doc-seen")' in test

# Delimiter balance after removing Kotlin comments, strings and character literals.
# This is lexical evidence only and deliberately makes no compiler/type claim.
tokens = re.sub(r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|//[^\n]*|/\*[\s\S]*?\*/', "", test)
stack = []
pairs = {")": "(", "]": "[", "}": "{"}
for char in tokens:
    if char in "([{":
        stack.append(char)
    elif char in pairs:
        assert stack and stack.pop() == pairs[char]
assert not stack

def member(path):
    data = path.read_bytes()
    return {"bytes": len(data), "sha256": hashlib.sha256(data).hexdigest()}

source = {}
for captured in sorted((bundle / "preimages/source").rglob("*")):
    if not captured.is_file():
        continue
    relative = captured.relative_to(bundle / "preimages/source").as_posix()
    assert captured.read_bytes() == (root / relative).read_bytes(), relative
    source[relative] = member(captured)
assert len(source) == 17
assert source["app/src/main/java/com/saldovault/app/data/VaultDatabase.kt"]["sha256"] == "91da3ba3d931b1a8127979dd2a9dd47d1ecf7a5c8bceaa46e5eaa1c87d388d8f"
assert source["app/src/main/java/com/saldovault/app/data/VaultRepository.kt"]["sha256"] == "1cd2f871385968d25e5fd6443c3586345bd24f518df956fd2fc4cd41edae7a18"
for captured in (bundle / "preimages/draft02").iterdir():
    assert captured.read_bytes() == (prior / captured.name).read_bytes()
assert (bundle / "preimages/task3-api-test-proposal01.md").read_bytes() == (bundle.parent / "wealth01-persistence-tdd01/task3-api-test-proposal01.md").read_bytes()
members = {
    path.relative_to(bundle).as_posix(): member(path)
    for path in sorted(bundle.rglob("*")) if path.is_file()
}
receipt = {
    "status": "SOURCE_ONLY_UNCOMPILED_UNEXECUTED",
    "candidate": "wealth01-persistence-tdd03",
    "currentStrictReader": "BUILD20 pins verified; native33 acceptance reported by Root, not rerun here",
    "methodCount": len(methods),
    "methods": methods,
    "checks": [
        "18 original test method identities preserved",
        "all five required proposed codec/validator methods and owner extension referenced",
        "complete state/raw row/posting ID/timestamp/fingerprint predicates retained with bounded diagnostics",
        "restore DELETE tripwire and actual clear calibration source present",
        "journal BEFORE INSERT witness names both exact owned document identities",
        "no global app fixture or UnsupportedOperation scaffold",
        "Kotlin lexical delimiter balance only, not syntax/types/compilation",
        "all 17 captured current source preimages match current source bytes",
        "both accepted production reader hashes match",
        "retained predecessor bytes exactly match original published artifacts",
    ],
    "notRun": ["Kotlin compilation", "Gradle", "SDK", "instrumentation", "Git", "SPEC review", "QUALITY review"],
    "sourcePreimages": source,
    "members": members,
}
receipt_path = bundle / "proposal-freeze03.json"
with receipt_path.open("x", encoding="utf-8", newline="\n") as stream:
    json.dump(receipt, stream, indent=2)
    stream.write("\n")
readback = json.loads(receipt_path.read_text(encoding="utf-8"))
assert readback == receipt
for relative, expected in readback["members"].items():
    assert member(bundle / relative) == expected
print(json.dumps({"receipt": str(receipt_path), **member(receipt_path), "methods": len(methods), "members": len(members), "status": receipt["status"]}))
