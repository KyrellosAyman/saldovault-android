# WEALTH-01 Task 3 private proposal 01

Status: UNEXECUTED. No production implementation is supplied or authorized before Root observes the actual existing-API JSON RED. These files have not been compiled. Root retains adoption, build, native admission and source ownership.

## Existing API RED, independently adoptable

`JsonCodecStrictTypesTest.kt` contains 12 read-only AndroidJUnit4 cases. It has no setup, teardown, application/context access, database or preference writes. Root can adopt only that file to obtain real-platform behavior. Source inspection predicts RED for fractional, floating and string time/money and oversized wire numbers. Boolean refusal and valid Int/Long controls are expected to pass. These are predictions, not observations.

The app currently configures only JUnit for JVM tests and default Android stub returns. There is no configured real JSON JVM dependency and the standard Gradle org.json cache module is absent. Adding a dependency or testing a JSON substitute is unnecessary.

`RestoreJsonStrictTypesTest.kt` is a separate, later isolated-native proposal using only existing APIs. Each case creates a `wealth-json-<UUID>.db` SQLCipher database and closes/deletes only that database. Its fixture derives from the repository's actual seed/export APIs; it never accesses VaultApp.repository. Eleven cases exercise raw restore coercions and a writer-produced schema-one backup. Refusals compare the entire state and raw account, entry, posting identity and document/timestamp rows. No main wallet fixture is replayed.

## Smallest shared strict fix after behavioral RED

Actual production `readEntry` caller: `VaultRepository.restoreJson`. Test/evidence readers also use the API. Replace the two coercing integer reads in `JsonCodec.readEntry` with a shared `JSONObject` integer reader accepting actual Int and Long values only. This rejects fractional and integral Double values, strings, booleans, nulls and Android-tokenized oversized numbers; it does not clamp or convert them. Preserve the complete signed Long range.

Use that same helper for integer times in `readFx` and raw restore envelope/document timestamps. `readFx` also feeds `VaultState.fxSnapshots`, `saveFx` and restore validation. Keep FX rates decimal strings and BigDecimal as currently exported, including fractional quote values; never apply the integer helper to quote values. Snapshot's existing mapNotNull failure handling is not evidence that malformed restored FX can be accepted: restore must strictly decode every FX row before clears.

Raw restore must check actual string/Boolean types before `getString`/`getBoolean` can erase them: package, account id/name/type/currency/archived and document id/kind/payload/updatedAt, schema as an actual integer equal to one. Entry required/optional string fields and posting account/currency/category require actual strings when present. Use narrow shared strict string/nullable-string/Boolean readers at these boundaries, not a global behavioral rewrite of the widely used `optional` extension. A manual-document decoder alone cannot repair already-coerced accounts or journals. Writer-produced schema-one backups remain supported; formerly accepted malformed/coercible inputs are intentionally refused.

Scope: `VaultDatabase.kt` JsonCodec plus narrow shared readers, `VaultRepository.restoreJson`, new app data ManualAssets codec/owner/validator, and the new native tests. No schema/version/library change. Ordinary journal duplicate behavior outside the reserved manual domain remains unchanged unless its invariant is specifically tested.

## Proposed owning API

```kotlin
// App data ManualAssets.kt imports the core object with an explicit alias.
import com.saldovault.core.ManualAssets as CoreManualAssets

object ManualAssets {
    fun header(row:DocumentRow):ManualAssetHeader
    fun event(row:DocumentRow):ManualAssetEvent
    fun headerRow(header:ManualAssetHeader, recordedAt:Instant):DocumentRow
    fun eventRow(event:ManualAssetEvent):DocumentRow
    fun validate(state:VaultState)
}
suspend fun VaultRepository.applyManualAsset(
    header:ManualAssetHeader, request:ManualAssetRequest
):ManualAssetChange
```

One typed owning command handles Create, Estimate, Dispose and Void. No Boolean bypass, new service framework, injected test hook or command wrappers are needed. Header document ID is `manualAsset:<canonical UUID>`; event ID is `manualAssetEvent:<canonical event UUID>`. Kinds are exactly `manualAsset` and `manualAssetEvent`; payload version is the integer 1. Header payload stores the complete normalized immutable header plus derived account ID, requiring equality with `managed:wealth:<UUID>`.

Event payload stores asset UUID, contiguous integer revision, the full immutable request (including its planned journal UUID even for metadata-only effects), and the optional actual journal link. Requests retain expectedRevision, effective/recorded whole-millisecond Long timestamps, operation key, typed action, optional evidence and exact receipt-consent journal snapshots/reason. Actions use explicit CREATE/ESTIMATE/DISPOSE/VOID tags and only their own fields. Reject unknown kind/version/action/extra fields, noncanonical IDs, wrong JSON types, unbounded strings/decimal units, normalized-but-not-canonical stored values and invalid times. Core already supplies canonical UUID, text, unit precision/scale, date order, amount and replay rules; reuse those checks rather than independently reimplementing financial math.

Before any write inside ledgerTransaction, normalize the supplied header and compare its full typed value with the existing decoded registration. This comparison applies even to exact operation retries; core.prepare alone cannot compare an old immutable header with a separately supplied new one. Fetch per-holding events but pass all accounts and entries to core.prepare. Exact request retry precedes expected-revision admission and performs no writes or timestamp refresh. Global validation receives all headers and events across holdings, not one filtered holding.

For a new operation, write missing managed/equity accounts, immutable registration and immutable event before its optional journal, within the existing transaction. Post through the shared prospective validator. Always validate final state, including metadata-only and duplicate-key paths, before commit. Keep ledgerTransaction's per-account exact range checks. Do not calculate aggregate wealth to admit a holding: a MAX holding plus an unrelated bank 8750 is valid, while bank 1 plus disposal proceeds MAX overflows that bank and rolls back.

At `postInside`, reserved managed accounts, valuation equity, reserved keys and reversals of owned journals require a full prospective ManualAssets.validate, including evidence references. Apply the check before any existing-key early return; a changed reserved journal under an existing key must refuse, and duplicate no-op must not commit new dangling documents. Validate complete final owning state even if a nested call returns early. Ordinary `createAccount` must reject reserved IDs; the owner inserts its exact accounts directly. Keep the reserved predicate shared with core. No public allowManaged flag.

`ManualAssets.validate` strictly decodes every owned row, requires exact document identity/timestamps, resolves referenced evidence documents, calls CoreManualAssets.validate on all accounts/entries/headers/events, and rejects managed funding references. Evidence existence belongs here, not core. Existing intake financial evidence is stored as source documents; use that actual provenance pattern for new fixtures and explicitly settle allowed evidence kinds before implementation rather than inventing evidence rows. Restore invokes this same validator before its first clear. Reject managed funding in instrument, recurring, occurrence, goal account, smsTemplate, candidate account and captureLink.review account; historical budget/report account scope remains allowed. Inspect all actual funding-bearing payloads before finalizing that inventory.

Task 4/5 retain actual UI/account mutation/funding selectors/range presentation. Task 3 owns only the essential reserved-create/post/restore safety boundaries and receipt integration checks.

## Required native persistence assertions

Use a new `ManualAssetsPersistenceTest` with the existing BudgetPersistenceTest SQLCipher pattern and a separate `wealth-manual-<UUID>.db` per test. Open through Room and SupportOpenHelperFactory, seed through repo.seed, create only synthetic ordinary accounts, and close/delete only that UUID database. Never borrow RecurringFundingTest setup, VaultApp.repository, notification/work/preference state, or original financial history. Compare raw rows including PostingRow IDs and document updatedAt plus fingerprint on every refused operation.

| Case | Independent expected result |
| --- | --- |
| Registration 100000, estimate120000, disposal125000, VOID | Asset/equity +100000/-100000 then +20000/-20000; disposal cash+125000/asset-120000/equity-5000; VOID exact opposite at disposal time. Income remains untouched. |
| Unknown versus known basis | Unknown basis/gain stays null; known100000 gives gain25000 after carrying120000 disposal125000. |
| Exact retry after later revision | Return replay result with latest state, all raw rows/timestamps unchanged even if original expectedRevision is now stale. |
| Immutable header mutation under exact key | Changed name/kind/currency/basis/units/label refuses before writes even if journal effect is zero. |
| Changed request under key; stale new key | Both refuse with exact raw-state equality. |
| Zero create; unchanged estimate; zero/zero disposal; VOID | Immutable events advance, no zero journal is created, global validator still runs. |
| Existing ordinary key/journal UUID collision | Refuse before account/doc writes or roll back every row; no dangling event or refreshed header. |
| Public forged managed/equity/reserved-key/reversal post | Refuse with exact raw-state equality, including balanced missing/extra/wrong-currency legs and wrong event/journal/evidence links. |
| Real failure between document and journal writes | Install an isolated SQLite BEFORE INSERT trigger on entries that first requires both owned document kinds to exist, then RAISE(ABORT,'owned-doc-seen'). Assert the real exception message and complete preimage rollback; drop the exact trigger in finally. No production fault-injection hook. |
| Overflow after documents | Bank1 plus saleMAX refuses and rolls back event/header/account/posting/timestamps. Separate valid holdingMAX plus bank8750 must succeed. |
| Multiple holdings | Two registrations share one currency valuation account, independent histories validate globally and survive restore; corrupt one holding to prove the other cannot hide it. |
| Archived cash lifecycle | New disposal to archived cash refuses; exact past disposal retry and VOID after archival remain allowed with archive state unchanged. |
| Receipt admission | Default prior possible receipt refuses with zero writes. Exact sorted current candidate snapshots plus nonblank reason succeeds. Missing/extra/changed/new candidate, stale facts or empty reason refuses. No unchecked duplicate Boolean. |
| Historical consent | A later legitimate reversal of an earlier reviewed receipt does not invalidate retained original facts; restore preserves them. Current admission separately recomputes active candidates. |
| Evidence | Present actual source fixture passes; missing/wrong reference refuses before commit and at restore. |
| Raw restore corruption | Kind/version/scalar type/identity/account mismatch, units/decimal/date bound, orphan account/event/journal, revision gap/duplicate, duplicate request key/planned UUID, invalid journal legs/time/key/evidence/undo and inconsistent carrying all refuse before clears with raw destination unchanged. Mutate exported JSON and assert each intended mutation actually occurred. |
| Funding restore | Each actual funding-bearing document referencing a managed account refuses; historical budget/report scope and archived ordinary historical disposal cash remain accepted. |
| SQLCipher and full backup | Reopen same UUID database with same owned test key and compare exact rows. Encrypt export via existing BackupCrypto, decrypt/restore into a second separately owned UUID database, compare complete portable rows and manual replay; account for the intentionally fresh device:restoreEpoch. |
| Later SMS and CSV | Use CaptureService(repo).ingest and CsvImport(repo).commit against the isolated repo: same disposal cash receipt within existing24h matcher scope produces review/refusal and no added INCOME. Confirm unrelated legitimate receipt flow still works. No real SMS provider or main-wallet import. |

Tests for SMS/CSV must reuse an existing actual parser-positive input, not invented bank text. CSV row schema and source fixtures must be read before coding those tests. Exact restore framing may use the existing BackupCrypto API; no new archive format or crypto is proposed.

## Adoption order and limits

1. Root adopts and executes only the 12-case read-only existing-API candidate, retaining actual JUnit failures and controls under its current source/APK/native guards.
2. After behavioral RED, review the smallest shared strict-decoder production diff, then run the same cases GREEN and valid schema-one/FX regressions.
3. Agree the narrow owning API and strict payload shape, then draft/adopt native persistence tests before production ownership logic. Root executes/reviews in its owned isolated DB/native environment.
4. Adopt the smallest complete implementation only after those test failures are understood; obtain SPEC then QUALITY and required native evidence before declaring Task 3 complete.

Skipped: production edits, dependencies, compilation, Gradle, SDK/emulator/Git actions and implementation claims. Risk: all proposed native cases remain unexecuted; the strict coercion bug and persistence behavior are not yet experimentally qualified by this worker.
