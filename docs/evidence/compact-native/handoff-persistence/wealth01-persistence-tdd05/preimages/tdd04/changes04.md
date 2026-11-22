# SPEC03 correction report

Scope: `ManualAssetsPersistenceTest.kt`, original18 methods retained. No production file or Root metadata changed. The prior tdd03 bundle and exact SPEC03 report/seal/evidence/readback are retained byte-for-byte.

| Finding | Bounded correction |
| --- | --- |
| F1 P1 | g15 header/event version4294967297L, revision4294967298L, expectedRevision4294967297L and VOID targetRevision4294967298L. Each is valid original+2^32 and uses the existing before-clears restore oracle. |
| F2 P2 | g01/g05 assert explicit writer JSON nulls and successful typed decoder equality. g05 checks semantically valid missing nullable journal/receiptConsent. g12 uses its real valid consent fixture for missing/unknown/wrong-type consent fields. g15 removes required fields including nullable null fields, adds unknown fields at every nested level, and uses strings/fractions/nulls that expose coercion before core validation. |
| F3 P2 | g17 excludes exactly id=device:restoreEpoch from portable document equality, retaining the exact id/kind/count proof. |

The g15 header fixture now has null basis/units/label so omitting those fields cannot be dismissed as an unrelated paired-value domain error. g01 retains its known-basis25000 gain oracle; its separate unknown-basis fixture now also checks null units/label. g05 positively restores its metadata-only export before omission checks. g12 positively restores the actual reviewed-consent export before consent negatives. Fixture construction remains outside refusal blocks, and none of the original transaction/state oracles is weakened.

`verify-candidate04.py` records source-only method identity, exact wrapping values, null/omission/nested-field coverage presence, unchanged raw equality and SQL witnesses, narrow epoch exclusion, current source hashes and retained03/SPEC bytes. Its checks do not execute Kotlin or establish decoder behavior. The freeze receipt contains the complete member inventory and records exact validation scope. Independent Root reviews and actual compilation/native evidence remain required.

Skipped: implementation, new suites/stubs, Gradle, SDK, Git and runtime claims. Risk: the candidate is uncompiled and source review cannot certify its runtime outcomes.
