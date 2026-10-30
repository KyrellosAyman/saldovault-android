# WEALTH-01 Task 3 private payload and native test proposal 02

Status: PRIVATE, UNCOMPILED, UNEXECUTED. This refines proposal01 without changing its published bytes. No actual JSON RED has been reported to this worker. There is no production implementation in this bundle. Root owns adoption, builds, actual RED/GREEN, native/OS/full-wallet/known-main-database guards and SPEC/QUALITY review.

The active skills are Coding Workflow, Ponytail full, TDD, the delegated subagent workflow and Verification Before Completion. Existing Android isolated Room/SQLCipher patterns are reused; emulator execution remains with Root. There is no dependency, schema, service, production fault hook, clock replacement, VaultApp fixture, preference mutation or device/SDK action here.

## Proposed API and complete payload

The candidate imports the existing core `ManualAssets` as `CoreManualAssets`, and the proposed app object as `AppManualAssets`. It uses actual current `ManualAssetHeader`, `ManualAssetRequest`, all four nested `ManualAssetAction` constructors, `ManualReceiptConsent`, `ManualAssetEvent` and `ManualAssetChange` signatures.

Only these proposed app APIs are required by the candidate:

```kotlin
object ManualAssets {
    fun event(row:DocumentRow):ManualAssetEvent
    fun validate(state:VaultState)
}
suspend fun VaultRepository.applyManualAsset(
    header:ManualAssetHeader, request:ManualAssetRequest
):ManualAssetChange
```

Proposal01's header/row codec functions can remain private implementation details unless a real caller needs them. One typed command handles creation, estimate, disposal and void. It has no duplicate-allow Boolean or public managed-account bypass.

Header `DocumentRow.id` is `manualAsset:<header.id>`, kind exactly `manualAsset`, and payload has this closed field set:

```json
{
  "version": 1,
  "id": "canonical header UUID",
  "account": "managed:wealth:<same UUID>",
  "name": "normalized holding name",
  "kind": "PROPERTY",
  "currency": "EGP",
  "costBasisMinor": null,
  "units": "2.5",
  "unitLabel": "units"
}
```

All optional fields are explicit JSON null or their exact supported type; a decoder may accept omission as null while the writer emits a stable complete field set. They must not be coerced. `units` is a decimal string normalized by the existing core rules, never a JSON floating number or a multiplier applied to whole-asset value. `costBasisMinor` is an integer Long or null. Header name80, unit label80, normalized text/control-character checks, positive units, precision30 and scale20 reuse CoreManualAssets.normalize. Stored normalized values must already equal their normalized form. Header timestamp equals initial Create request.recordedAt in whole epoch milliseconds and never changes.

Event row ID is `manualAssetEvent:<request.eventId>`, kind exactly `manualAssetEvent`, updatedAt exactly request.recordedAt in whole epoch milliseconds. Payload fields:

```json
{
  "version": 1,
  "asset": "canonical header UUID",
  "revision": 1,
  "request": {
    "eventId": "canonical event UUID",
    "journalId": "canonical planned journal UUID, including zero effects",
    "operationKey": "manual-asset:<canonical UUID>",
    "expectedRevision": 0,
    "effectiveAt": 1786784400000,
    "recordedAt": 1786794400000,
    "evidenceId": null,
    "action": { "type": "CREATE", "valueMinor": 100000 }
  },
  "journal": "actual journal UUID or null for zero effects"
}
```

Action closed field sets are CREATE/ESTIMATE `{type,valueMinor}`, DISPOSE `{type,proceedsMinor,destinationAccountId,receiptConsent}`, and VOID `{type,targetRevision,reason}`. Receipt consent is null or `{entries:[existing JsonCodec journal snapshots],reason}`. Core canonicalizes snapshot posting order and candidate entry order. Store all exact reviewed journal facts, not IDs alone. Reason limits500 and evidence/destination limits200 reuse core normalization. Refuse unrecognized versions/types/fields, primitive coercion, noncanonical row/header/event/request IDs, noninteger times/revisions/money, invalid reference/link and inconsistent row timestamps before writes/restore clears.

Core checks support whole-millisecond instants throughout the signed Long epoch range and effectiveAt<=recordedAt. Do not invent a newer-only date policy in the adapter. For decimal FX quotes preserve the existing BigDecimal/string representation and decimal precision; only timestamp fields receive strict integer decoding.

Before writes inside ledgerTransaction, normalize and compare the entire supplied header to the existing strict decoded registration, even on exact request retry. A changed basis or units on a zero-effect exact retry must fail. Build missing managed/equity rows as a prospective account list for CoreManualAssets.prepare, since core requires the owned accounts to be present in its input. Compare any existing owned account against its exact expected row. Pass all existing entries and per-holding events to prepare; global validate always receives all holdings/events. Exact retry returns before stale-revision admission and does not rewrite rows or timestamps.

Insert missing owned accounts, immutable registration/event rows, then the optional journal, within the same ledger transaction. The posting boundary validates the prospective complete domain before insertion and before any duplicate-key return. Final owning validation runs for zero effects and existing-key paths too. Ordinary account creation rejects reserved managed/valuation IDs; only the owning command inserts these exact rows. Preserve the existing exact per-account balance checks. Do not use aggregate Valuator.total as admission: MAX holding+bank8750 is valid, bank1+MAX sale proceeds is not.

## Actual funding and provenance inventory

This inventory is based on current production sources, not guessed payloads. Line numbers identify the retained preimage snapshot and may move on later adoption.

| Document kind / field | Actual producer and consumer | Task 3 restore/domain rule |
| --- | --- | --- |
| instrument.account | VaultRepository.saveInstrument130–137; JsonCodec.readInstrument; CaptureService31; core Capture Instrument.supports/validate | Reject reserved managed/valuation IDs. Preserve ordinary archived historical mappings; do not add an active-account requirement to historical decode. Instrument aliases are strings, not additional account IDs. |
| recurring.account | PlanningService.create33–46 and PlanCodec.funding21; actual PlanCodec is in Planning.kt | Funding source; reject managed/valuation references even for inactive rules. Preserve existing ordinary schema validation. |
| recurring.loanAccount | PlanningService.create33/37/40 | Optional principal counterparty. New caller requires a separate same-currency active LIABILITY. Restore must reject managed/valuation references without making all historical counterparties active. |
| occurrence.account | PlanningService.occurrencePayload60, settlement123 and funding21 | Retained funding source; reject managed/valuation IDs. |
| occurrence.loanAccount | occurrencePayload60, settle136 and historical settlement validation156 | Optional retained principal account; same managed/valuation exclusion. Do not overlook it merely because rule.account is ordinary. |
| goals.account | SavingsPlans.goal35–44; archive restore29–32 | Funds backing, reject managed/valuation IDs including archived goals. |
| budgets.account / budgetRevision.account | SavingsPlans.budget8–24; BudgetPlans report calculations | Historical report scope, explicitly allow a managed holding; it does not allocate or spend funds. |
| smsTemplate.account | CaptureService.approveTemplate17–24 and automatic intake54–56 | Stored capture mapping; exclude managed/valuation IDs even when disabled. |
| candidate.account | CaptureService.ingest58; unlink97–102 recreates older incomplete reviews | Optional draft selection, absent/null is valid. Exclude a managed/valuation ID when actually present; do not force a missing old review field to exist. |
| captureLink.review.account | CaptureService.confirm74–75; restore249–251 | Optional retained reviewed selection. Exclude managed/valuation IDs when the review exists; preserve ordinary archived history. Legacy links can omit review. |
| card.account / statement.account | CardStatements.configure/save/validate | Existing restore validator already requires LIABILITY; exact manual account ownership requires ASSET, so managed holding substitution already fails. No duplicate manual-specific framework is needed. |
| sourceIndex / captureResult | CaptureService51/57 | Evidence/key references only; no account funding field to scan. |
| captureLearning | CaptureService85; restore256–258 | References source, entry and category, not an account. |
| entrymeta, correction, allocations.matchedEntry, notice, cursor | Existing tags/corrections/planning | Entry/occurrence/rule references or history, not extra account selectors. Validate their existing relationships through existing code. |
| planRevision / statementRevision | Existing retained history | Do not reinterpret old payload history as an active funding request. Current owning documents retain their own checks. |

The minimal new shared exclusion is the existing core managed namespace predicate plus valuation namespace exclusion at these concrete fields. It must not call `Ledger.isFundingAccount` on all historical restored rows because that includes the active flag. Keep ordinary historical archived disposal cash and archived instruments valid. Existing validators retain their other checks; this ticket does not silently broaden every old draft into a new strict document schema.

Actual financial evidence is produced at CaptureService50 as `DocumentRow("source:<fingerprint>","source",...)`. `postPayment` passes that ID to journal.evidenceId. PersonalLedger correction/split retains the old evidence ID, and Planning reclassification/settlement retains bank provenance. A manual event's non-null evidence must resolve to an existing row of kind `source`; mere document existence or a made-up `evidence` kind is insufficient. SourceIndex/captureResult are links to the source, not substitute evidence. Keep this existence/kind check in app validation. Core remains Android/document-independent. The candidate obtains its positive source from actual CaptureService.ingest.

## Eighteen concrete native domain groups

`ManualAssetsPersistenceTest.kt` has exactly18 methods g01–g18. Each owns only `wealth-manual-<UUID>.db`, uses the existing Room/SupportOpenHelperFactory SQLCipher setup, synthetic seed/accounts, raw account/entry/posting/document comparisons and fingerprint. The copied SQLCipher key survives reopen; no main DB/VaultApp/preference/work/notification/OS mutation occurs. Cleanup closes/deletes only owned UUID DBs and checks main/sidecar absence. The second backup restore DB has a separate UUID/key and finally cleanup.

| Group | Assertions in candidate |
| --- | --- |
| g01 lifecycle/basis | Independent recognition/estimate/sale/reversal legs, carrying/cost gain, null unknown basis/gain, no INCOME and original effective-time reversal. |
| g02 exact retry | Old request succeeds after a later revision with replayed=true/latest state and exact raw-row identity. |
| g03 header immutability | Changed name/kind/currency/basis/units/label on identical metadata-only retry refuses without writes. |
| g04 request/stale | Same key changed action and new stale request both refuse. |
| g05 zero/final validation | Create0/estimate0/dispose0/VOID remain event-only; a real AFTER INSERT documents trigger corrupts the header during a new zero operation and requires final validator refusal/whole rollback. |
| g06 collisions | Existing ordinary journal UUID and raw reserved operation-key collision leave no new header/event rows. Raw DAO setup deliberately represents corrupt/preexisting input, not an allowed public bypass. |
| g07 public boundaries | Balanced forged managed journal, reserved ordinary-account key, generic owned reversal, changed reserved duplicate payload and reserved createAccount IDs all refuse. |
| g08 transaction order/failure | A real SQLite BEFORE INSERT entries trigger checks both owned doc kinds exist then aborts with owned-doc-seen. Assert that exact reached message and whole raw-row rollback. No production test hook. |
| g09 overflow/admission | MAX holding+ordinary bank8750 succeeds. Set only the synthetic ordinary bank to1 through existing reconcile, then MAX sale refuses with complete equality. |
| g10 global holdings | Two holdings share one currency valuation account; corruption of the other holding blocks an operation on the first. |
| g11 archived cash | New sale refuses while archived; past sale exact retry and VOID work after archival with archived flag preserved. |
| g12 receipt admission | Default prior receipt, blank reason, changed facts, extraneous noncandidate and newly missing candidate refuse. Complete current candidates/reason succeeds. |
| g13 retained consent | An ordinary reviewed receipt is legitimately reversed later; retained facts validate/restore and the exact old disposal retry is still a no-op. |
| g14 evidence | Actual capture source accepted; missing/non-source evidence refused; exported restore missing the source refuses unchanged. |
| g15 malformed restore | Wrong kind/version/scalar/UUID/account/basis/units/text/timestamp, duplicate/gapped revisions, duplicate operation/planned IDs, action/link/undo forgery, changed journal note/kind/time/key/evidence/currency/extra legs, missing journal/header and orphan managed account each mutate an actual export and require unchanged destination. Every mutation is asserted to change the raw JSON. |
| g16 funding references | Build real instrument/recurrence/occurrence/goal/budget/template/candidate/review payloads through current APIs, then mutate each concrete funding field including both loanAccount fields to managed ID. Budget scope is the positive restore control. |
| g17 encrypted recovery | Compare exact raw rows after SQLCipher reopen; encrypt/decrypt actual export through BackupCrypto and restore into a second UUID DB; compare portable rows and carrying value, except the intentionally new device restore epoch. Check actual encrypted database prefix, without claiming a security audit. |
| g18 SMS/CSV | Assert the actual parser recognizes the synthetic incoming debit receipt, approve its real template, ingest after disposal and require a duplicate-review candidate/no added INCOME. Actual CSV schema preview succeeds but default commit refuses the existing receipt. A distinct amount still posts ordinary INCOME. |

## Separate existing-API follow-up controls

`JsonCodecReferencesAndFxTest.kt` is read-only and has no setup/teardown, context, app, preferences or DB access. It contains8 proposed methods: writer-produced fractional decimal FX roundtrip, fractional/string/oversized times across effective/fetched/next, null/absent nextUpdateAt, optional journal refs null/absent/string, and numeric/Boolean refs refused. These cover the gap Root found in the earlier11 restore candidates. No dependency or mock JSON is added. They are not part of the current12-case first-RED adoption unless Root deliberately selects them later.

## Scoped assumptions and remaining evidence

The new app codec/API do not exist yet, so the owning test candidate intentionally will not compile against BUILD16. Compilation failure is not a behavioral RED and is not claimed as one. Actual first RED must still be obtained from the already frozen read-only12 existing-API cases. All tests in this bundle are private preparation only.

Payload names/closed sets are a concrete proposed contract, not an assertion about implemented storage. The candidate depends on that exact shape for exported-JSON corruption tests. Field/API changes must version both proposal and candidate together. The optional journal ref and FX tests use current JsonCodec APIs and can be adopted separately after the first RED/scope review.

Incoming SMS text is derived from existing PaymentEvidenceTest's Received-style input and its existing debit suffix fixture; it has not been run here. The test first asserts actual FinancialParser output, so a fixture failure is distinguishable from duplicate-integration failure. Paid source fixtures are copied from actual PaymentEvidenceTest. CSV uses the actual TransactionCsv.template and tested INCOME row schema. Neither is claimed to be calibrated native evidence yet.

The real temporary SQLite triggers assume Room/SQLCipher uses the same owned write connection for the transaction. If the actual driver does not retain TEMP triggers across that boundary, g08 must fail its explicit message witness; it cannot silently count as a rollback pass. A future adjustment must preserve that proof and avoid a production test hook.

Existing repository helpers read system time internally for seed/openings/plan sync and budgets. No test changes or replaces system time. Domain effective timestamps are synthetic fixed instants; request.recordedAt is chosen no earlier than effectiveAt. All mutable financial fixtures live only in the UUID databases. This is domain persistence coverage, not native UI/keyboard/reader or full release acceptance.

Skipped: production edits, source326 changes, actual builds/SDK/emulator/Git/progress edits and test execution. Risk: compiler and runtime defects remain possible until Root adopts the exact reviewed version and executes it under current custody guards.
