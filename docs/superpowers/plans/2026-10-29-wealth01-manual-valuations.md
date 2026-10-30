# WEALTH-01 Manual Valuations Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use subagent-driven-development to implement this plan task by task, with fresh SPEC then QUALITY review. Root owns source adoption, Gradle, emulator dispatch, Git and progress metadata.

**Goal:** Complete dated manual valuations, disposal and reversal as the first functional prerequisite of UX-F19.

**Architecture:** Existing ASSET/EQUITY journals supply wealth/history; strict immutable document events supply ownership and lifecycle. One validator closes both prospective posting and restore boundaries. Separate funding selection preserves reporting while preventing bookkeeping accounts from being spent.

**Tech stack:** Existing Kotlin, Compose, Room/SQLCipher, integer minor units, JVM/JUnit and owned API36 emulator. No new library, schema or service.

**Contract:** [Design](../specs/2026-10-29-wealth01-manual-valuations-design.md). Baseline `84130971`, frozen BUILD12 has303 source/305 total inputs. [Inventory](../../evidence/compact-native/f19-inventory01.json) and [design review02](../../evidence/compact-native/f19-wealth01-design-review02.json) provide exact callers, source hashes and edge cases. Do not invent a RestoreValidator file: the current boundary is `VaultRepository.restoreJson`.

## Task 1: Capture the existing native More baseline

Accepted in the original EN/light/font1 BUILD12 scope by [baseline acceptance06](../../evidence/compact-native/f19-baseline-acceptance06.json): two strict wallet cases, one OS route tap, three directly reviewed originals,13 native labels and Settings below the viewport. The failed05 resolver attempt and every rejected producer remain retained.

**Files:** Create an external versioned `compact-f19-baseline01.py` plus fully fenced self-check and receipt under `D:/_Personal_Apps/SaldoVault/artifacts`; archive exact approved bytes in `docs/evidence/compact-native`. Product and test sources remain unchanged for this task.

- [x] Reuse the qualified BUILD12 controller05 wallet, admission, strict-native-log, host completion and inactivity primitives, with fresh UUID output ownership. Bind all305 current inputs and actual installed APKs before and after. Read `compact-f17-combined-native05.py` and its frozen helper closure before writing the wrapper.
- [x] Capture a fresh full original wallet and positive main-database witness. Obtain the app UID through owned `run-as ... id -u`, retain its raw bytes, and validate against the current package `appId` and focused-window owner. Use the retained BUILD12 package/UID originals for positive protocol controls; an older `userId` fixture is not current-image authority.
- [x] Launch only the owned MainActivity, retain its actual focused native window, and select More using a fresh native tree and usable bounds. Capture the original tree and PNG. Require the selected More route and the expected initial ordered native label prefix; record observed labels/bounds separately from the full source-defined menu and unobserved rows. Source pins establish global F19 route absence, while native absence is limited to the captured viewport. Do not require the entire source list to be painted in one frame, or manufacture empty/error editors for nonexistent flows.
- [x] Use the actual current EN/light/font1 appearance for the baseline; do not change persisted settings merely to expand baseline coverage. Keep physical-input conclusions limited to the actual route selection performed.
- [x] Finish with another full native wallet capture, exact original OS/source/installed checks, known-main DB set and complete target/host inactivity. Retain any same-value restoration writes honestly. Do not replay financial data or kill native/host work on timeout.
- [x] Execute the real orchestration and exclusive writers in TempDir with only external SDK/process I/O virtualized. Refuse collisions, unknown host completion, active/truncated target, wrong foreground, ambiguous/hidden/undersized targets, changed wallet, missing known main DB and changed pins. Test actual current raw package/UID shapes at LF/CRLF, wrong UID/domain, a bounded partial More prefix, wrong order/selection and all raw-wallet drift paths. Keep imported roots/store globals fenced. Preserve the exact first timeout through secondary failure.
- [x] Root verifies RED/positive controls, fresh SPEC then QUALITY reviews, exact archive and one native dispatch. Independently inspect the original PNG and raw native results before marking the baseline accepted.

## Task 2: Implement exact domain rules with failing focused tests

**Files:** Create `core/src/main/kotlin/com/saldovault/core/ManualAssets.kt` and `core/src/test/kotlin/com/saldovault/core/ManualAssetsTest.kt`; modify `core/src/main/kotlin/com/saldovault/core/Ledger.kt` and its actual discovered test file. Inspect callers before editing.

- [x] Define only the typed header/event/request/derived-state values required by the design. Keep Android/JSON/Room dependencies out of core. Use the existing Account, Posting, JournalEntry, Money and exact sum/range checks.
- [x] Write failing assertions for valuation and disposal legs and salary separation. The numerical oracle is independent of the implementation:

```kotlin
// Carrying100000, new estimate120000: asset+20000, EQUITY-20000.
assertEquals(20000L, assetDelta)
assertEquals(-20000L, valuationEquityDelta)
// Sale125000 after that estimate: cash+125000, asset-120000, EQUITY-5000.
assertEquals(listOf(125000L, -120000L, -5000L), disposalLegs)
assertEquals(25000L, knownBasisGain) // basis100000, not carrying120000
assertNull(unknownBasisGain)
```

- [x] Add concrete cases for zero recognition/unchanged estimate/zero-zero disposal without a journal; positive-zero and zero-positive disposal; long-range boundaries; negative values; disposed/reopened state; same-time revisions; earlier dates; nonlatest/double/initial VOID; and archived cash reversal at the original effective timestamp.
- [x] Add a single reserved-managed-ID predicate and funding predicate. Test ordinary bank/credit behavior unchanged and managed accounts rejected by payment, transfer, split, installment and generic reconciliation helpers. A dedicated disposal constructs its validated TRANSFER directly.
- [x] Root runs the newly failing selected JVM tests, records the actual failure, then adopts the smallest implementation after SPEC/QUALITY. Run `gradlew.bat :core:test --tests com.saldovault.core.ManualAssetsTest` and the discovered Ledger regression tests in the owned build environment; require actual executed cases and zero failures. Commit the bounded accepted change with the configured user identity.

## Task 3: Persist immutable events and close posting/restore bypasses

**Files:** Create `app/src/main/java/com/saldovault/app/data/ManualAssets.kt` and `app/src/androidTest/java/com/saldovault/app/ManualAssetsPersistenceTest.kt`; modify `app/src/main/java/com/saldovault/app/data/VaultRepository.kt`. Reuse existing JSON and isolated encrypted-database test patterns.

- [ ] Implement strict typed decoding, canonical identities, bounded text/decimal/date/money fields and `validate(VaultState)` replay. Decode money as supported integer JSON types, never silently truncate floating or oversized numbers. No cached current value or mutable void flags.
- [ ] Add create/estimate/dispose/void owning commands inside `ledgerTransaction`. Exact operation-key replay precedes the new-request revision check. A mismatched replay or stale revision leaves every account, document, timestamp, journal and posting unchanged.
- [ ] Write header/event documents before the optional journal within the same transaction. At the existing posting boundary validate prospective managed state; validate metadata-only and final owning state before commit. An early duplicate-key no-op must never commit dangling new documents.
- [ ] Exercise a forged managed posting through public `post`, unmanaged attempts to claim reserved accounts/equity/keys, missing/extra/wrong-currency legs, wrong event link, overflow after partial work and forced failure between document/journal writes. Require whole-state rollback.
- [ ] Call the same validator inside the actual `restoreJson` validation phase before its destructive clears. Test valid encrypted export/reopen/restore; malformed kind/version/JSON type; orphan account/event/journal; duplicate/gapped revisions/keys; invalid evidence; bad undo; inconsistent carrying; and managed funding references. Restore refusal must preserve the destination bytes/state.
- [ ] Test disposal's existing TRANSFER receipt matcher: prior possible receipt refuses with zero writes by default; exact reviewed candidate IDs/reason allow genuinely separate receipts; missing/extra/stale consent refuses. Later SMS and CSV receipt intake enters review instead of adding income. Retain the existing24h matching limitation.
- [ ] Root builds/reviews the exact app/test source closure, admits only UUID-owned isolated test databases, and verifies positive main DB plus exact original app wallet before and after native domain tests. Never substitute the VaultApp singleton for the isolated test repository.

## Task 4: Apply funding and lifecycle rules to real callers

**Files:** Modify only the concrete caller inventory from review02: `Ui.kt`, `Editors.kt`, `AccountDetails.kt`, `data/VaultRepository.kt`, `data/PersonalLedger.kt`, and the actual discovered payment/transfer/capture/import/goal/recurring integration sources as required. Preserve `Planning.kt` owner changes and refresh main before adoption.

- [ ] Keep `userAccounts()` as display/report enumeration. Add the funding selector at actual money choices and validate again at command boundaries. A managed account must not become an instrument, recurring source, goal backing or capture mapping through UI, API or restore.
- [ ] Route managed account details into the owning asset screen; prevent generic rename/archive/reconcile/reverse/correct operations from invalidating event history. Preserve ordinary account and existing archived REVERSAL behavior.
- [ ] Add meaningful regression cases proving wealth/history include the asset exactly once, spending/income totals stay unchanged by estimates and disposal equity, managed funding attempts refuse, and ordinary account flows retain existing results.
- [ ] Handle exact wealth/history range failures from valid holdings and later FX/main-currency changes. Use [range audit01](../../evidence/compact-native/f19-wealth01-range-audit01.json): Accounts total, Accounts approximate row and Records Total catch only ArithmeticException around calculation and show localized unavailable text while preserving native balances and missing-rate detail. BalanceHistorySection uses the existing keyed Result/loading/failure pattern, resets stale results on query keys and rethrows CancellationException. Add bank8750 plus Long.MAX_VALUE, conversion overflow and stale-history/failure regression cases. Preserve exact core range exceptions; do not clamp or display zero. Broader existing cashflow-report overflow stays in its separate F20/shared scope unless touched.
- [ ] Root runs affected JVM/native tests and verifies all actual callers. Do not add broad refactors, a new navigation framework or unrelated F16 changes.

## Task 5: Add the working native destination and editors

**Files:** Create `app/src/main/java/com/saldovault/app/ManualAssetsPage.kt` and `app/src/androidTest/java/com/saldovault/app/ManualAssetsUiPhase.kt`; modify actual route/title/editor dispatch in `Ui.kt`, grouped More rows in `DesignSystem.kt`, and shared reader fixtures only after tracing their complete caller/cleanup chain.

- [ ] Add one real Manual valuations row under Wealth and plans. Use existing SectionLabel/MenuRow and parentRoute/moreReturn focus behavior. Leave the future reimbursement/template rows absent until their domain flows work.
- [ ] Show native currency, latest estimate/date, optional units, status and retained history. Respect amount privacy. Separate registration, estimate, disposal and latest-event undo forms using the existing Editor/Field/DateField/Choice/HelpDetails pattern, with explicit errors, busy/cancel behavior and stable operation keys/revisions.
- [ ] Display unknown cost basis/gain as unknown. Disposal previews recorded proceeds, carrying removal and known basis gain; it records the whole holding and already-received proceeds. Offer explicit existing-receipt review/correction or exact separation consent. No hidden automatic allocation or live price claim.
- [ ] Add native baseline/current comparison across EN/AR, both themes, normal/200%, short/landscape where shared geometry changes. Test empty/error/stale/overflow/receipt-consent/cancel paths, privacy and usable real IME actions. Copy-only fixtures must remain labelled presentation checks.
- [ ] Perform at least the actual persisted register→estimate→dispose→undo journey, complete native readback and separate OS keyboard/reader/focus-return paths. Retain durable owned preimages before mutation and restore owned rows before fingerprint assertions or ActivityScenario.close. No financial replay after reporting failures.

## Task 6: Qualify and record the bounded ticket

**Files:** `features_progress.html`, `docs/FEATURE_PROGRESS.md`, `docs/RELEASE_GATES.md`, the design/plan status and exact versioned `docs/evidence/compact-native` receipts.

- [ ] Freeze all changed source/helper/APK inputs. Run current debug/test assembly, affected JVM suites, lint and selected native cases; require complete logs, actual case identities/counts, exact full wallet/OS, known DB witness, natural host completion and installed/local hashes. Expand packaging checks only if changed inputs or unresolved concerns require it.
- [ ] Obtain fresh source SPEC/QUALITY and independent native/pixel review. Preserve failures, original bytes and scoped historical evidence. A published report is immutable; amendments use new versioned paths.
- [ ] Update the register through validated preimage/candidate/atomic-readback checks, preserving unrelated ticket objects and outer HTML. Verify the open desktop preview. WEALTH-01 closes only when its three criteria pass; WEALTH-02, PLAN-01 and UX-F19 remain unfinished.
- [ ] Audit actual staged evidence bytes and effective Git identity, commit the scoped result, refresh main and resolve incoming conflicts before the next dependency. Final root PR/main merge and owned cleanup wait for the full authorized feature scope or genuine external gates. No Docker is planned.

## Execution decisions

Proceed in this chat with fresh-context subagents and serial Root adoption/device control under the user's existing authorization. The approved PDF, expanded21-pass instruction and continuation authorize this dependency work; no repeated permission question is needed for routine implementation decisions. Keep physical/acoustic/live-service/study and final-release scopes explicit.


## Journal integer-reader checkpoint, 30 October 2026

Task3's journal number boundary has bounded acceptance: unchanged Android
JSON12 cases pass after genuine eight-failure/four-control RED, including both
oversized wire bounds and valid full Int/Long limits. The implementation only
replaces readEntry's two coercing reads with a private Int/Long-only helper.
Source SPEC/QUALITY and independent runtime review pass on BUILD17. App73
JVM tests are fresh; core224 results are reused with all60 inputs unchanged.

[Acceptance17](../../evidence/compact-native/f19-wealth01-json-integer-acceptance17.json)
retains the exact source/APK/native scope and the original wallet/OS guards.
The Task3 checkboxes above remain open for strict FX/reference and restore
fields, the owning immutable event service, rollback and portable restore.
This checkpoint does not establish manual-asset persistence or editor acceptance.


30 October 2026, journal checkpoint follow-up: commit736476fc7 retains the
actual12-case RED/GREEN evidence. Source inspection found two oversized-wire
tests construct JSONObject inside the expected-exception block. Their results
do not independently establish decoder-origin refusal for each bound. Move
parsing outside that block and rerun corrected12 alongside new restore11 and
FX/reference8 tests before crediting that stronger oracle. All broader WEALTH-01
work and existing ticket statuses remain open. See [oracle follow-up45](../../evidence/compact-native/f19-json-integer-oracle-followup45.json).


30 October 2026, next strict boundary scope: frozen v05 has33 methods
(corrected journal12, isolated restore11, FX/reference10). SPEC02 approves
source specification only, with no findings. Independent QUALITY, compilation,
actual native baseline and complete GREEN loop coverage remain pending.
Production remains the committed BUILD17 decoder; no ticket status changes.


30 October 2026, strict33 source adoption18: SPEC02 and independent QUALITY
accept the three test-only files by inspection.39 reviewed inputs are archived.
BUILD18 test compilation/lint is active with328 pinned inputs; production is
unchanged BUILD17. App73/core224 JVM evidence is reused, not freshly executed.
Guarded test-only install and actual native33 baseline remain pending.


30 October 2026, BUILD18 passed in3m22s: strict33 tests compile, test lint
analysis completed, and all328 inputs remain exact. Production APKs equal
BUILD17 byte-for-byte; only the preserved test APK changed. Lint reports stay
0errors44warnings2hints; app73/core224 JVM results remain reused. Controller
acceptance, guarded test-only installation and actual native33 remain pending.


30 October 2026, BUILD18 native baseline is PARTIAL: corrected integer12
pass; Restore11 has6pass5assertion-failure status pairs, but whole-state equality
diagnostics truncate the65534-character final stream. Strict summary parsing
refuses acceptance; FX10 was never dispatched. Final2 original full wallets,
OS,3 known main DB files and616 naturally completed clients are unchanged.
Preserve this attempt. Keep identical full-state predicates with bounded failure
messages, review/compile BUILD19 and qualify new UUID-owned fixtures. No native33
acceptance, production trust-boundary fix or ticket closure is claimed.


30 October 2026: independent runtime review accepts the complete BUILD19 RED
baseline (33 methods: 21 pass, 12 genuine assertions). All terminal summaries,
original wallet/OS/UID/database-set guards and natural SDK closure pass. The
prior truncated BUILD18 attempt is retained. The reviewed two-file reader fix
is adopted; BUILD20 passes 73 fresh app JVM cases with exact prior identities,
both debug builds and current lint analysis (reports: 0 errors, 44 warnings,
2 hints). Core 224 remains reused with all 60 inputs unchanged; the test APK
is exactly BUILD19. Production-only installation and native 33 GREEN remain
pending. Only supporting evidence links change for WEALTH-01; all ticket and
step statuses, the original note and all other ticket objects remain intact.


30 October 2026, strict reader acceptance20: all33 unchanged Android cases
pass on BUILD20 after complete RED19 (21pass/12 genuine assertions).
Independent runtime review and Root rehash745 bindings; only two main
reader files differ. Production-only install and native execution preserve
full original wallet/OS/UID and known DB set, with natural client closure.
App73 JVM cases are fresh; core224 is reused with all60 inputs unchanged.
Lint analysis ran; report bytes remain0errors44warnings2hints. This accepts
strict journal/reference/FX/raw restore decoding only. Atomic manual-event
ownership, caller guards, range presentation and native editors remain
unfinished. All ticket and execution-step statuses remain unchanged.
See [acceptance20](../../evidence/compact-native/f19-wealth01-strict-acceptance20.json).
