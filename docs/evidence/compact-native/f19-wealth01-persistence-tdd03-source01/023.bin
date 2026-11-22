# WEALTH-01 Task 3 candidate 03

Status: PRIVATE, SOURCE ONLY, UNCOMPILED, UNEXECUTED. This reconciles the 18-method draft02 with the accepted strict-reader BUILD20, retaining draft02 and proposal01 unchanged. Root reports native33 RED19 to GREEN20 and checkpoint d9d313af0604be8b9940341b7b93110375fb2b32. This worker independently read current source and verified the two production SHA256 pins below; it did not execute or independently accept that native checkpoint.

Root owns SPEC then QUALITY review, source adoption, compilation, SDK/native dispatch, Git and progress metadata. This bundle supplies one test candidate and the concrete owner contract needed to compile and implement it. It does not supply production code or new dependencies, schema, services, UI changes or extra existing-API test suites.

## Current source boundary

`VaultDatabase.kt` is 91da3ba3d931b1a8127979dd2a9dd47d1ecf7a5c8bceaa46e5eaa1c87d388d8f. `VaultRepository.kt` is 1cd2f871385968d25e5fd6443c3586345bd24f518df956fd2fc4cd41edae7a18. Their exact bytes and the current core/domain, capture, planning, savings, CSV, backup and fingerprint sources are retained under `preimages/source` and inventoried in the freeze receipt. These are the code read for the contract. The strict reader prework is complete in Root's accepted scope; this candidate does not reopen it.

The current shared integer reader accepts actual Int/Long values. Required/optional journal reference strings, FX times and restore envelope/account/document scalar types are strict. Existing `ledgerTransaction` checks exact per-account balances after the operation; `postInside` currently returns on a duplicate key before validation. `restoreJson` currently validates existing domains before four clears. The new app ManualAssets owner/codec and validator are absent. Core already exposes all typed values, financial preparation/replay and global validation used here.

## Required API

The app data file must expose this exact narrow API, using the existing core types:

```kotlin
object ManualAssets {
    fun header(row:DocumentRow):ManualAssetHeader
    fun event(row:DocumentRow):ManualAssetEvent
    fun headerRow(header:ManualAssetHeader,recordedAt:Instant):DocumentRow
    fun eventRow(event:ManualAssetEvent):DocumentRow
    fun validate(state:VaultState)
}
suspend fun VaultRepository.applyManualAsset(
    header:ManualAssetHeader,request:ManualAssetRequest
):ManualAssetChange
```

Alias the core object as `CoreManualAssets`, since the app object has the same name. The g01 test exercises all five app codec/validator methods, concrete stored identities/timestamps/field sets, and the owner command. No wrapper commands, managed-account bypass flag or test hook are required.

Compilation against unmodified BUILD20 is expected to report these absent app symbols. Root may record the actual compiler result as API-absence evidence. It does not establish behavioral RED for ownership, persistence, rollback, restore or receipt intake. There is no proposed UnsupportedOperation scaffold; implement the owner after review and obtain real native behavior. Core's separately accepted actual RED/GREEN remains its own evidence.

## Closed manual payloads

All fields listed below are required in new manual rows, including explicit JSON nulls for optional values. Writers must use JSONObject.NULL, since JSONObject.put(key,null) removes a field. Readers reject unknown or missing fields, wrong scalar types, unknown enum/action/version, invalid range and noncanonical stored values. Existing JsonCodec journal snapshots retain their existing supported optional-field representation. This settles proposal02's optional omission ambiguity for the new, not-yet-shipped manual format.

Header row ID is `manualAsset:<canonical header UUID>`, kind `manualAsset`. Its immutable updatedAt equals the initial CREATE request.recordedAt in whole epoch milliseconds. Header payload fields are exactly:

```json
{"version":1,"id":"canonical UUID","account":"managed:wealth:<same UUID>","name":"Synthetic holding","kind":"PROPERTY","currency":"EGP","costBasisMinor":100000,"units":"2.5","unitLabel":"units"}
```

`costBasisMinor` is nonnegative Int/Long JSON or null. `units` and `unitLabel` are both strings or both null. Reuse core normalization: name/label maximum80, normalized nonblank control-free text, positive decimal units precision30/scale20, no scientific notation, canonical stored decimal text. Units describe the holding and never multiply the whole-asset estimate. UUIDs must equal UUID.fromString(value).toString(). The account must equal the exact derived managed ID. Header/account facts are immutable.

Event row ID is `manualAssetEvent:<canonical event UUID>`, kind `manualAssetEvent`, updatedAt exactly its request.recordedAt. Payload fields are exactly version, asset, revision, request and journal:

```json
{"version":1,"asset":"canonical header UUID","revision":1,"request":{"eventId":"canonical event UUID","journalId":"canonical planned journal UUID","operationKey":"manual-asset:<canonical UUID>","expectedRevision":0,"effectiveAt":1786784400000,"recordedAt":1786794400000,"evidenceId":null,"action":{"type":"CREATE","valueMinor":100000}},"journal":"actual linked UUID or JSON null"}
```

The request field set is exactly the eight shown. Journal ID is retained even for metadata-only requests, whose actual journal link is null. Effective/recorded times are strict signed Long epoch milliseconds with effectiveAt <= recordedAt, matching core's supported range. Do not introduce an additional nonnegative/newer-only timestamp policy. Revision/expectedRevision/targetRevision require checked integer range before conversion to Int, with positive revision/target and nonnegative expectedRevision. Money never narrows, clamps or coerces a string, Double, oversized number, Boolean or null.

Action field sets are CREATE and ESTIMATE `{type,valueMinor}`, DISPOSE `{type,proceedsMinor,destinationAccountId,receiptConsent}`, and VOID `{type,targetRevision,reason}`. Consent is null or `{entries,reason}`. Entries are complete existing JsonCodec journal snapshots, canonicalized by existing core normalization, sorted by entry ID; preserve every reviewed original fact. Text reason maximum500, evidence/destination maximum200 reuse core rules. A non-null evidence ID must resolve to an existing actual `source` DocumentRow. `sourceIndex`, `captureResult`, an arbitrary row or an invented evidence kind is insufficient.

## Transaction and validation contract

Normalize the supplied header and compare its complete typed value with the stored strict header before replay, including zero-effect retries. Decode/normalize requests before writes. Use prospective exact managed/equity account rows to satisfy core.prepare's required accounts input. Pass all accounts/entries plus the holding's events into prepare; the shared final validator receives every holding's header/event.

For an exact operation request, replay precedes expected-revision admission and returns replayed=true with current derived state. It changes no rows, posting IDs, documents or timestamps. A changed request under that key, a changed immutable header or a stale new request refuses unchanged. Still validate the entire final domain on replay and zero-effect operations; corruption of a different holding must not escape via a no-op.

New owning writes occur inside existing ledgerTransaction: insert missing exact managed/equity accounts and immutable header/event documents before the optional journal. Post through the prospective shared boundary, then validate final state before returning. Validate reserved managed IDs, valuation accounts, operation keys and reversals of owned journals before existing-key return, comparing exact owned journal facts. An ordinary duplicate-key no-op cannot commit a newly dangling event. Ordinary account creation refuses the reserved namespaces. Keep ordinary nonreserved duplicate behavior and core financial/range behavior.

`ManualAssets.validate(VaultState)` strictly decodes all owned rows, checks row identity/timestamps and source evidence, invokes CoreManualAssets.validate over all headers/events/accounts/entries, and checks the concrete funding fields below. Invoke it in restoreJson before the first destructive clear. Existing validators retain their own checks. Keep exact per-account range checks; holding MAX plus unrelated bank8750 is valid, while bank1 plus proceeds MAX overflows that account and rolls back. Aggregate wealth overflow is later display scope, not admission refusal.

Historical disposal destinations and ordinary instruments can be archived during restore. New disposals require an ordinary active same-currency ASSET. Existing archived-account REVERSAL behavior permits an owning VOID without unarchiving cash. Do not apply an active funding predicate globally to historical data. Receipt admission recomputes exact current candidates in the transaction, requiring the reviewed full candidate set and normalized nonblank reason. Historical consent remains original facts after an ordinary receipt reversal; it is not recomputed as current admission during restore.

## Actual payload and provenance sources

Paths below are relative to retained `preimages/source`. The receipt binds exact source bytes; method names identify the producer rather than relying on shifting line numbers.

| Field | Actual producer/consumer | Rule |
| --- | --- | --- |
| instrument.account | data/VaultRepository.saveInstrument, JsonCodec.readInstrument, core Instrument.validate | Reject managed/valuation IDs, preserve ordinary archived history. |
| recurring.account / loanAccount | integration/Planning.kt PlanningService.create, PlanCodec.funding | Reject managed/valuation references, including inactive rules. Loan counterparty is a distinct field. |
| occurrence.account / loanAccount | PlanningService.occurrencePayload, settlement/PlanCodec | Same exclusions for retained selections; no new historical active requirement. |
| goals.account | integration/SavingsPlans.goal/archive, restoreJson | Funding backing; reject managed/valuation references, including archived goals. |
| smsTemplate.account | integration/CaptureService.approveTemplate/ingest | Mapping, including disabled templates; reject reserved references. |
| candidate.account | CaptureService.ingest/unlink | Optional review choice; reject reserved IDs when present, retain legacy missing/null selection support. |
| captureLink.review.account | CaptureService.confirm/unlink, restoreJson | Optional reviewed choice; reject reserved IDs when present, retain legacy links without review. |
| budgets.account / budgetRevision.account | SavingsPlans.budget and BudgetPlans reporting | Report scope; managed assets are allowed. |
| card.account / statement.account | existing CardStatements validation | Existing LIABILITY requirement already rejects ASSET managed holdings. No new framework needed. |
| source/sourceIndex/captureResult/captureLearning | CaptureService.ingest/confirm | Source is financial provenance; index/result/learning contain evidence/entry/category links, not extra funding selectors. |

Entry metadata, corrections, allocation matchedEntry, notices/cursors and plan/statement revisions retain existing reference/history semantics. Do not reinterpret every old history payload as an active funding request. No broad strict-schema rewrite of unrelated existing documents is included.

Paid input is the exact PaymentEvidenceTest.text fixture. The incoming fixture is a controlled Received/debit variant of that fixture and existing PaymentEvidenceTest Received messages; g18 first independently asserts real FinancialParser account, kind, amount and empty issues. It is source-derived and unexecuted, not claimed to be a previously observed parser-positive literal. CSV uses actual TransactionCsv.template/columns and the current INCOME row syntax, and g18 asserts preview issues are empty before testing duplicate refusal. CaptureService.ingest and CsvImport.commit operate solely on the isolated repository. No SMS-provider access or main-wallet import occurs.

## Candidate scope and independent oracles

The candidate retains exactly g01 through g18. All databases are UUID-owned `wealth-manual-<UUID>.db`, opened with independent random SQLCipher keys. No VaultApp singleton, global fixture, Activity, preferences, jobs, notification manager, OS setting, SDK or real financial row is used. The second portable-restore database has its own UUID/key and finally cleanup.

Every refusal captures complete sorted VaultState, raw AccountRow/EntryWithPostings/PostingRow/DocumentRow lists, posting identities, all document timestamps and the full fingerprint, then compares exact equality using short fixed Boolean assertion messages. Request/header/copy/JSON/CSV fixture construction is outside the exception oracle. Runtime Exceptions qualify refusal; AssertionError does not. Equality predicates are not weakened to balances or counts.

g01 independently asserts recognition +100000/-100000, estimate +20000/-20000, disposal bank+125000/asset-120000/equity-5000, ADJUSTMENT/TRANSFER kinds, gain25000 from basis100000, unknown basis/gain null, exact reversal time/legs and no income. It also checks actual codec row identities, timestamps and payload shape. g02-04 cover replay-before-stale admission, immutable metadata retries and changed/stale requests. g05 covers four event-only zero effects and final validation after an actual SQLite document-insertion trigger corrupts the header. g06-07 exercise actual journal/key collisions, forged balanced managed/equity/reserved-key/reversal/extra-leg postings, changed reserved duplicate payloads and reserved account creation.

g08 installs an actual BEFORE INSERT entries trigger scoped to the planned journal UUID. It checks both exact owned document IDs and kinds before RAISE(ABORT,'owned-doc-seen'); the test requires that exact reached message and complete rollback. It cannot pass on a missing-document branch or a different earlier refusal. No production injection hook is used. g09 proves independent per-account admission/overflow. g10 proves global validation across two holdings, including replay refusal after other-holding corruption. g11 verifies new archived sale refusal, exact retry, VOID and restore without unarchiving cash. g12-13 verify exact independently asserted receipt candidate IDs, changed/missing/extraneous/blank consent, retained canonical consent and original facts after reversal.

g14 obtains genuine source documents through CaptureService, tests absent/non-source evidence and missing-source restore. g15 mutates valid exported data across header kind/version/type/identity/basis/units/text, timestamps, revision duplication/gaps, request keys/planned IDs, scalar money/time/action/link, bad undo, journal note/kind/time/key/evidence/currency, balanced incorrect amounts/accounts/extra legs, missing journal/header/event and orphan/duplicate identity rows. g16 creates actual instrument/planning/occurrence/goal/budget/template/candidate/link fixtures through their real producers, positively restores valid data, then tests every listed funding field. Managed budget and budgetRevision scope is a positive control.

All negative restores prepare and assert an actual changed serialized fixture before entering the oracle. Four temporary BEFORE DELETE triggers cover the actual postings/entries/accounts/documents clears. An actual clearPostings call first must raise the exact marker while preserving every row, proving the tripwire is armed on the writer connection. The malformed restore must refuse without that marker and preserve full state/raw rows/timestamps/fingerprint. This proves before-clears validation rather than relying only on transaction rollback. Valid restore controls run before the negative matrices.

g17 compares exact rows/state after SQLCipher reopen, encrypts/decrypts the actual export through existing BackupCrypto, requires identical decrypted bytes, restores into a second database and compares all portable account/raw-entry/posting/document bytes/timestamps. Only the intentionally fresh device:restoreEpoch is excluded, and exactly one is required. It checks a real encrypted database prefix without claiming a cryptographic audit. g18 independently calibrates parser and CSV positive fixtures, verifies later disposal receipts produce SMS review/CSV refusal with no added income, and verifies a distinct ordinary incoming amount still posts normally. The inherited exact amount/currency/sign and24h matching limitation remains.

## Verification and handoff limits

The freeze receipt records source-only structural checks and SHA256 readback, not Kotlin compilation, lint or native success. Static checks require all18 original method identities, all required proposed symbols, unchanged production pins/preimages, no global fixture reference and bounded full-state diagnostics. Root must inspect exact candidate bytes, obtain fresh SPEC then QUALITY, adopt the reviewed tests, compile and qualify actual persistence behavior under existing wallet/OS/APK guards. If driver connection behavior defeats either SQL trigger witness, the native case must fail and retain that evidence; do not weaken its oracle.

The initial preimage inventory command refused a guessed BackupService.kt path before copying source snapshots. File discovery located actual core/BackupCrypto.kt and data/StateFingerprint.kt, then the complete corrected17-file source inventory was prevalidated and copied. No production bytes were changed and no failed build/native attempt occurred. The partial private directory was retained and completed rather than deleted.

Skipped: production/source-tree edits, SDK, Gradle, Git and runtime claims. Risk: the owner API is absent and this source candidate still needs Root compilation and genuine native execution; no persistence acceptance is claimed.
