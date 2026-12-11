# WEALTH-01 manual valuations and disposal

The approved design 3.3, A9, requires manual dated asset estimates, native currency, optional units, valuation changes separated from salary, and disposal proceeds, cost and gain. Completing this dependency is necessary for the user-authorized UX-F19 design pass. This document records implementation decisions within that scope. Manual valuations and their updated native screens remain unfinished; the existing-screen baseline has the separate bounded acceptance below.

The baseline is commit `84130971`. [Inventory01](../../evidence/compact-native/f19-inventory01.json) establishes that the domain and destination are absent. [Independent design review02](../../evidence/compact-native/f19-wealth01-design-review02.json) maps the real callers and six issues that the implementation must resolve. The reviewed predecessor has separate reconstruction provenance; it is not described as a retained preimage.

## Chosen structure

Use existing ASSET accounts, balanced journals, `DocumentRow` and `ledgerTransaction`. This keeps wealth and balance history on the existing ledger. A metadata-only balance would require a second valuation path through every report; a new account enum/schema would add migration work without satisfying an additional requirement. No new dependency, service, market feed, archive format or generic event framework is needed.

Two strict document kinds describe an asset: one immutable `manualAsset` registration and immutable `manualAssetEvent` operations. The header contains version, UUID, managed account ID, name, PROPERTY/INVESTMENT/DEPOSIT/GOLD/OTHER kind, native currency, optional known cost basis, and optional positive decimal units/unit label. Units describe the holding; they are never multiplied into an already-entered whole-asset estimate. Bound and normalize decimal text using the existing supported precision/scale pattern. Unknown cost basis is null and remains visibly unknown.

Use `managed:wealth:<UUID>` accounts and `system:valuation:<CURRENCY>` EQUITY accounts. Reserve the managed namespace in one core predicate, compatible with a future receivable purpose. Ordinary account creation cannot claim these identities. Preserve existing `userAccounts()` for reports, history, exports and display; introduce a distinct funding selection and enforce it at write boundaries.

Events have contiguous positive revisions, a globally unique operation key, effective and recorded timestamps, optional evidence and optional linked journal. CREATE starts revision one. ESTIMATE records a nonnegative new value. DISPOSE records nonnegative proceeds and an ordinary active ASSET destination in the same currency. VOID references the latest eligible active ESTIMATE or DISPOSE and retains a reason. Initial recognition, another VOID, an already voided event or a nonlatest active event cannot be voided. Replaying events derives current value, lifecycle, revision and undo target; do not duplicate these in a mutable header/cache.

## Financial behavior

- Recognition and estimates post the exact value difference against valuation EQUITY with `ADJUSTMENT`, never an INCOME posting. Reject negative values, unsupported dates and overflow before committing. Same effective timestamp is permitted because revision orders operations; a new estimate/disposal cannot precede the current active effective date.
- Disposal converts the whole carrying value into recorded cash proceeds. Its dedicated `TRANSFER` journal contains cash `+proceeds`, managed asset `-carrying`, and valuation EQUITY `carrying-proceeds`, omitting zero legs. The typed DISPOSE event owns the meaning; the UI calls it disposal, not an ordinary transfer. Display proceeds, carrying value, and known cost/gain separately. Do not infer cost from the first estimate or present unknown gain as zero.
- A zero initial value, unchanged estimate, or zero-carrying/zero-proceeds disposal is metadata-only. Never create an all-zero journal or relax the existing journal validator. Positive carrying/zero proceeds and zero carrying/positive proceeds remain valid balanced cases.
- VOID posts the exact reversal at the target's original effective time, with the correction's actual recorded time and reason in its new event. Retain all originals. Preserve the existing archived-account REVERSAL exemption without silently unarchiving the cash destination.
- New estimates after disposal require undoing the disposal first. Partial lot sales, live prices, acquisition automation and cross-currency sale conversion are outside this ticket; the form explicitly records disposal of the whole named holding.

Valid per-account manual values can overflow a combined wealth total, including after a later FX or main-currency change. Keep exact core Valuator/conversion range exceptions. At the three existing Accounts/Records wealth display calculations, catch only ArithmeticException and show a localized unavailable result while preserving native balances and missing-rate information. History must reset keyed loading/results, preserve CancellationException and expose calculation failure without retaining a stale chart. Test large same-currency sums and converted totals, query changes and recovery. [Range audit01](../../evidence/compact-native/f19-wealth01-range-audit01.json) identifies the four required sites; broader existing cashflow-report range issues retain their separate F20/shared scope.

## Atomicity and ownership

Decode and normalize requests before writes. Check the stable operation key before the expected revision: an exact retry returns the existing result after revision advances; a changed payload under that key fails. New requests require the current expected revision inside the existing ledger transaction.

Write the owned immutable header/event and any new account rows inside that transaction before its optional journal. A single `ManualAssets.validate(VaultState)` must verify exact ownership, event sequence and expected journal legs. For managed IDs, valuation equity or reserved operation keys, the shared posting boundary validates the prospective state including the candidate journal before insertion. Generic `post(JournalEntry)` must not bypass this. Metadata-only operations validate before commit, and every owning command validates its final state even if insertion took an existing-key path. Keep existing aggregate integer balance checks and rollback.

Close generic payment, transfer, split, installment, reconciliation, account mutation, capture/import and funding-reference bypasses. A managed account remains visible in wealth/history but is unavailable as spendable money or goal backing. Inspect each caller; do not globally hide ASSET accounts. A managed row opens its own details instead of exposing inappropriate payment-method or generic lifecycle actions.

## Existing receipt and duplicate review

TRANSFER lets the existing cash-leg matcher recognize a later bank message or CSV row without introducing another matching framework. Test that it enters review instead of adding salary income. This inherits the existing exact amount/currency/sign and 24-hour matching scope; do not claim arbitrary delayed-notification protection.

A prior possible receipt causes no disposal writes by default. Show its original record and correction guidance. A genuinely separate receipt can proceed only after the owner reviews the exact current candidate IDs and enters an explicit separation reason. Recompute candidates within the transaction and reject stale/missing/extraneous consent; store that consent in the immutable event. Do not accept an unchecked duplicate-allowing Boolean or automatically reclassify an existing receipt. Historical consent retains original entry facts even if the old entry is later reversed.

## Restore and history

The restore boundary is `VaultRepository.restoreJson`, not a nonexistent RestoreValidator class. Run the same strict domain validator before any destructive clear. Validate JSON types/version, canonical identities, currencies, text/number/date limits, contiguous revisions, keys, evidence, event references, exact optional journal kind/legs/time/key/evidence/reversal and nonnegative replayed carrying balance. Reject unowned managed/valuation postings and malformed or orphan rows.

Validate managed funding references in instruments, recurring/occurrence records, goals, capture mappings and reviews. Historical report/budget scope remains a view, not funding. An archived cash destination is valid historical data; do not require it to be active during restore. Existing full backup framing and fingerprints already carry the documents; prove encrypted round trips without a new archive format. Ledger CSV does not replace full domain recovery metadata.

## Native surface

Add the real Manual valuations destination under a Wealth and plans group in More, using existing SectionLabel/MenuRow and parent-route/focus-return behavior. Add the other two destinations only when their domain implementations work. Keep registration, new estimate, disposal and undo as separate short existing native editors. Use current localized fields, date/currency choices, disclosure, busy/error handling, amount privacy and cancellation behavior. Clearly label whole-asset value, recorded proceeds, cost basis/unknown basis and corrections. Disposal records proceeds already received; it initiates no payment.

The asset page shows current estimate/native currency/date, optional units, status and chronological retained events. Disposal preview separates the current carrying amount from cost-based gain. Native fields and actions must remain fully readable and usable across EN/AR, both themes, normal/enlarged text and constrained viewports. Verify actual keyboard/reader focus and route return independently of copied presentation checks.

## Verification

Start with failing focused tests for exact journals, income/expense separation, current/historical wealth, known/unknown basis, zero effects, overflow, chronological revisions, strict retries, stale edits, void ordering and archived cash reversal. Add bypass, forged/orphan metadata, malformed restore and atomic rollback cases. Exercise prior-receipt refusal, reviewed separate receipt, stale consent and later bank/CSV duplicate review.

Use UUID-owned isolated encrypted databases for domain persistence/reopen/backup tests. Capture the existing More baseline without running legacy mutating setup. For real app journeys retain durable owned preimages before mutation, preserve original rows/IDs/timestamps and secret absence, and restore before guard checks and ActivityScenario closure. Keep exact full-wallet, source/installed APK and OS proofs. Run applicable normal/200%, EN/AR/theme, failure/cancel, OS keyboard and real TalkBack paths. Retain failures; copied presentation does not prove persisted financial writes or physical input.

The accepted [BUILD12 baseline06](../../evidence/compact-native/f19-baseline-acceptance06.json) observes the original EN/light/font1 More viewport [0,106,540,1063] at210dpi:13 native labels, selected More and one OS route tap, with Settings below the viewport. Three original PNGs were directly reviewed by Root and an independent reviewer; two strict wallet cases, original raw rows/timestamps, full captured OS, positive main DB/file set and actual installed APKs verify. This is a viewport observation, not whole-menu layout acceptance. Preserve source-defined content and unobserved rows separately. Current package UID and exact MAIN/LAUNCHER component-only query bind to retained actual SDK bytes. Rejected raw-byte, UID, ancestry, first-wait and launcher-header attempts remain retained. Changed-surface full-text, action, scroll, keyboard and reader checks remain required after implementation.

WEALTH-02, PLAN-01 and the final UX-F19 acceptance remain unfinished. Real-user study, audible reader output, physical/ARM/minified runtime, signing and final-release gates remain separately open.
