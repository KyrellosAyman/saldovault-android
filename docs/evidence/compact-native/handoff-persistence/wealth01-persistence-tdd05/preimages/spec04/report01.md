# WEALTH-01 Task 3 candidate04 SPEC review01

Verdict: REVISE, source review only. F1–F3 are corrected. One new fixture regression weakens four retained unit-validation vectors. No other issue was found in the bounded changes. Root and candidate bytes were read only; this review writes only this new report directory and keeps SPEC03 unchanged.

Candidate `D:/_Personal_Apps/SaldoVault/artifacts/wealth01-persistence-tdd04/ManualAssetsPersistenceTest.kt`, SHA256 `77ee63e3c79cdb30185a60c44c7566a609c0f6c0e933c6987ce45caad66e83ad`. Freeze SHA256 `d5c3f66798be722f25672fe32ef690e7af3af3f3a8ce5b416815e4cd238a988e`. Bounded scope: corrections of SPEC03 F1–F3 plus all changes against the retained03 test and supporting correction documents. The original approved design, Task3 plan and retained03 contract remain binding.

## New finding

F4 [P2], `ManualAssetsPersistenceTest.kt:351,360–361`: keep the invalid-unit vectors independent of the pair invariant. g15 changes its baseline header to `units=null,unitLabel=null` to isolate omission tests, but the four retained mutations set only units to `0`, `1e2`, a31-digit value, or a scale21 value. Every resulting fixture has non-null units and null unitLabel. The actual core normalizer rejects that pair at `core/src/main/kotlin/com/saldovault/core/ManualAssets.kt:53`, before checking units syntax/positivity/precision/scale at55–59. Therefore these four refusals can pass without establishing the intended unit rule, unlike candidate03's populated units/label baseline. This contradicts changes04's claim that no original oracle is weakened.

Minimal correction: in each of those four units mutations also set `unitLabel` to the valid string `units`. Keep g15's null baseline and its independent omission vectors. This retains the18 method identities, adds no new matrix or abstraction, and restores each original negative's intended cause. The finding concerns source oracle isolation; no runtime result is inferred.

## Corrections verified

| Prior finding | Actual correction and source assessment |
| --- | --- |
| F1 P1 | Header version4294967297L at357; event version4294967297L and estimate revision4294967298L at377; expectedRevision4294967297L at380; VOID targetRevision4294967298L at387–388. Each wire integer is original-valid1/2 plus2^32, so unchecked narrowing would restore the valid typed fact. Existing calibrated before-clears restore refusal is retained. Strings/fractions also cover meaningful coercion paths. |
| F2 P2 | g01 lines139–142 check request/action field sets and explicit null evidence. Lines157–161 check null basis/units/label from the real writer and exact decoded header. g05 lines197–208 positively verifies metadata-only null journal/evidence/receiptConsent and the DISPOSE field set, restores its valid export, then removes semantically nullable fields. g12 lines311–324 uses the real successful consent, checks its field set/exact decoded facts, positively restores, then rejects missing/unknown/wrong-type consent fields. g15 lines364–388 removes header/event/request/action fields, separately removes both null units/label, adds nested unknown fields and meaningful type cases. All fixture construction/serialization remains outside refusal. F4 concerns only the retained invalid-unit cases after the base changes. |
| F3 P2 | g17 line481 filters exactly `id != "device:restoreEpoch"`; line482 keeps the exact id/kind/count assertion. Other device-kind documents remain visible to raw equality. |

Only g01/g05/g12/g15/g17 method bodies change; the other13 bodies and all18 identities remain exact. Outside methods, changes are the candidate comment and the one-line explicitNull assertion helper. The row/fingerprint/refusal helpers, SQL INSERT/DELETE witnesses, teardown, UUID/key ownership, financial numerical assertions, global ownership/replay cases and intake fixtures remain unchanged. New positive restore controls precede their negative fixtures. Existing before-clears helper and bounded full-state diagnostics are preserved.

The candidate remains source only and uncompiled. The app ManualAssets/applyManualAsset owner is absent; no extra definite compilation error was identified by source inspection. That is not compilation evidence. Compiler absence can establish API absence only, and cannot establish behavioral RED. No UnsupportedOperation scaffold is supplied. Independent QUALITY, compilation and genuine native behavior remain separate gates.

## Evidence boundary

Fresh independent readback hashes every52 declared frozen members plus the freeze itself (53 physical files), checks the exact physical path set, compares all26 retained03 files and four retained SPEC03 files against their original artifacts, and compares17 fresh source preimages against current Root bytes. Relevant additional source pins from SPEC03 are also freshly checked. Method-body comparison independently confirms the five changed/13 unchanged split. These facts are recorded in evidence01.json and sealed with this report; no candidate verifier is run because it writes an exclusive freeze.

Skills reused: coding-workflow, Ponytail full, code-review-excellence, verification-before-completion and TDD. Relevant portable lessons about isolated exception oracles, bounded financial equality and immutable evidence were consulted. The earlier review's PowerShell readback lesson was applied by materializing property collections before counting. No new reusable workflow gap requires a skill.

Skipped: Kotlin/Gradle/SDK/instrumentation/Git, production implementation, Task4/UI/range and generalized new matrices. Risk: F4 needs a small source correction; the absent app owner and all persistence outcomes remain unqualified at runtime.
