# Proposed sequential design reuse checklist

This proposes work in the current canonical register order. It changes no status and creates no new acceptance. Finish UX-03 actual reader and UX-04 scopes first. Integrate F02/F03 from their existing owners; do not duplicate their audits or edit their checkouts.

Each existing design ticket keeps its three numbered stages: inspect one concrete gap using pinned evidence, make the smallest justified change or record no-change, then compare actual native journeys/originals against shared acceptance. Historical functional passes remain scoped history.

The detailed inventory records exact criteria, step IDs, dependencies and all28 register-verified reuse records: [inventory](design-reuse-inventory01.json).

## Existing-owner integrations

- [ ] UX-F02: integrate verified localization/direction changes and exact evidence from its owner.
- [ ] UX-F03: integrate verified accessibility changes and exact evidence from its owner.

## Sequential continuation

- [ ] UX-F14 / Categories, icons and personal vocabulary: Inspect category tree/editor and photo/emoji states against existing before/after frames; preserve category-save timeout and picker failures; fix only an uncovered defect.
- [ ] UX-F15 / Multi-currency valuation and automatic FX: Reuse native account/rate-date and FX-cache checks; compare missing/stale/native-balance hierarchy before changing Rates/provider disclosure.
- [ ] UX-F16 / Recurring bills, loans and mortgages: Start from existing recurring editor/date/settlement cases; compare one due/partial/overdue row and exact remaining amount, then recurrence preview/disclosure.
- [ ] UX-F17 / Budgets and historical rollover: Read retained budget-loading failure and unchanged oracle first; qualify spent/remaining/overspend and drill-down with fixed historical ledger before layout changes.
- [ ] UX-F18 / Savings goals and account balance history: Reuse goal-label/focus cases; inspect backed allocation versus target, then native history period and missing-rate gaps with exact closing balances.
- [ ] UX-F19 / Valuations, reimbursements and reusable plans: Audit existing model/service support and absent More destinations first; implement only required manual valuation, linked reimbursement and reusable-plan gaps with exact reversible money fixtures.
- [ ] UX-F20 / Statistics, CSV and bilingual PDF reports: Reuse current Statistics scope and scoped CSV localization; inspect selected-filter visibility then CSV/PDF preview and actual native output separately.
- [ ] UX-F13 / Local extraction, Review and learning: Reuse UX03 physical known/missing-account/source/undo evidence; inspect remaining amount/currency/account/intent conflict surfaces and targeted correction, without reposting sources.
- [ ] UX-F09 / Read-only financial SMS: Inspect sender/card mapping and uncertain Review source side by side using sanitized SMS fixtures; keep real restricted-installer SMS gate separate.
- [ ] UX-F11 / Bundled compact offline speech: Reuse pinned bundled-hybrid payload/backend evidence; inspect availability/failure/retry copy and optional details, no model change or download UI.
- [ ] UX-F12 / Bilingual speech accuracy and speed: Reuse independent scorer/corpus infrastructure; inspect unresolved-field correction and relevant original-segment replay before any new paired speech candidate run.
- [ ] UX-F10 / Long voice capture and recovery: Reuse saved-processing interruption proof; inspect record/pause/stop/time/capture-state first, then distinguish transcript/draft/backlog/recovery with durable chunk fixtures.
- [ ] UX-F21 / Encrypted portable backup and recovery: Reuse independent-key fresh recovery and local wrong-secret/corruption fixtures; inspect contents/date/size, secret-before-preview and explicit replace/cancel without changing archive format.
- [ ] UX-F23 / Durable backup jobs and safe staging cleanup: Reuse verified QA09/CLEAN checkpoint, picker, process-death and cancellation cases; inspect truthful Resume/Cancel/progress and exclude internal checkpoint paths from user copy.
- [ ] UX-F24 / Privacy, encryption and local protection: Reuse source-owned key-reopen/rollback failures and lock fixtures; inspect protection/retention consequences and calm key-loss recovery with no destructive default.
- [ ] UX-F25 / Background schedules, failures and notifications: Reuse startup scheduling reconciliation/stop proofs; inspect cadence/next expected run, denied notification in-app state and nonrepeating actionable failures.
- [ ] UX-F22 / Native Google Drive connection and copies: Reuse fake transport/account-binding/recovery guards for design states; inspect account/latest verified copy/backup action and empty/offline/quota/switch copy. Live OAuth/Drive remains separate external gate.
- [ ] UX-F26 / Compatibility, performance and complete QA: Consolidate existing exact source/APK route/state originals into a gap matrix, including already-completed features; rerun only changed-contract scopes now and reserve final integrated suites for the final candidate.
- [ ] UX-F27 / Versioning, signing and delivery: Reuse prior owner-signed TEST publication/update/recovery evidence as history; inspect next actual release page, labels/keyboard links and downloaded version/size/hash against the newly qualified artifact.

Shared closure requires applicable empty/loading/denied/offline/error/cancel/retry/success states; EN/AR, dark/light and normal/200%; measured48dp/contrast; actual reader/keyboard name-role-state-order-return; exact persisted financial/source guards; runtime logs; and source/APK/runner pins. Reuse exact unchanged scopes, preserve original failures, and never infer a missing acceptance from a route inventory.

F19 absent routes require implementation. Live Google, restricted SMS installer, ARM/low-memory/16KB, long physical speech, human usability and final release retain their independent gates. Keep heavy builds, emulator controllers and financial fixtures serial.
