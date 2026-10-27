# Feature completion implementation plan

**Goal:** Complete every required SaldoVault ticket with evidence, one active ticket at a time. The saved feature register is the work queue; this document explains its order and execution rules.

**Approach:** Reuse the existing native implementation, tests and Maestro flows. Verify the financial foundation first so later UI, capture and reporting checks have trustworthy expected values. Preserve all ticket identities, requirements, historical results, failed evidence and Git history. No app functionality is removed to improve completion counts.

**Tools:** Kotlin/Compose, the pinned Android toolchain, dedicated synthetic emulators, JVM/native tests and Maestro. The companion HTML remains a local tracker. No new dependency or service is needed.

Execute this plan ticket by ticket using the executing-plans workflow in the existing restored checkout, as already authorized. Do not create a separate product, history or parallel work queue.

## Dependency roadmap, 27 October 2026

The HTML now includes four delivery stages and six work lanes covering all27 features: money/reports, native experience, capture, recovery/privacy, schedules/Drive, and integrated QA/delivery. Each feature lists exact upstream ticket contracts, their live status, why they matter, independently useful work, and downstream consumers. The47 feature dependency edges form an acyclic integration graph; the validators reject missing prerequisites and cycles.

These are integration gates, not a demand to finish every upstream cosmetic change before preparing a downstream fixture. For example, budgets integrate after CAT-01 and FX-04; recurrence after FX-02 and LINK-03; voice after PERM-03, MODEL-01 and NLU-03. The historical pass of an input is valid only in its stated scope and must be rerun when the contract or final candidate changes.

The selected-ticket list remains a working queue, not an automatic parallel scheduler or topological sort. Use the roadmap before selecting a downstream integration task. Parallel design/corpus/fixture work is possible with separate ownership and non-overlapping files; no concurrent jobs are started by this update. One controller owns the emulator/wallet, shared-file and schema/key/backup-contract edits stay coordinated, and heavy build/inference jobs stay sequential on this host. GPU support does not replace host RAM or make an unsupported speech backend available.

REL-NEXT can qualify a labelled TEST before all final gates close. F26/F27's roadmap is the final integration/delivery route, so an unavailable ARM/live-service gate remains visible rather than preventing independent preparation. Actual final release still requires every mandatory feature and release gate, not merely the subset of prerequisite links shown in the roadmap.

Roadmap verification: both register validators and nine negative tests pass; all155 complete ticket objects are unchanged. Browser checks cover prerequisite navigation, parallel-rule keyboard disclosure, pending/external labels, dark/light layout and a390px viewport without horizontal overflow. See [roadmap evidence](evidence/roadmap-20261027/validation.json). No Android or concurrent-worker acceptance is added.

## Register review, 26 October 2026

The [feature/design review](FEATURE_REVIEW_20261026.md) adds a UI/UX pass to every feature, including historically verified features. The register now contains155 tickets:128 preserved,26 new design tickets and REL-NEXT. Each unfinished ticket has2–5 numbered execution steps. These are unverified plans, not accepted work.

Keep the selected active ticket first, then the feature order below, with external blockers last. This lets the current Statistics check finish without silently switching to a newly added design ticket. After a bounded check, an unfinished umbrella audit may return to review while a concrete feature ticket becomes active. Exactly one ticket remains active. Historical narrative below retains its original counts and scope; it does not override the current embedded register.

Use the HTML's shared delivery/design checklist and each feature's specific design outcomes. Do not expand scope with a new design framework or rewrite functioning finance code for cosmetic reasons.

## Execution order

| Order | Feature | Purpose |
|---|---|---|
| 1 | F05 Accounts | Exact opening balances, instruments and reconciliation |
| 2 | F06 Ledger | Income, expenses, transfers, corrections and undo |
| 3 | F07 Credit | Statements and repayments without double counting |
| 4 | F08 Evidence | Replay, linking and duplicate prevention |
| 5 | F04 First launch | Permissions and setup without forced access |
| 6 | F01 Native UX | Compact everyday journeys and navigation |
| 7 | F02 Languages | English, Arabic and mixed-direction values |
| 8 | F03 Accessibility | Font scaling, contrast, TalkBack and keyboard |
| 9 | F14 Categories | Hierarchy, icons and personal vocabulary |
| 10 | F15 FX | Native balances, revaluation and historical rates |
| 11 | F16 Recurrence | Occurrences, mortgages and matching |
| 12 | F17 Budgets | Scopes, rollover and readable graphs |
| 13 | F18 Goals/history | Allocations and native closing balances |
| 14 | F19 Other finance | Valuations, reimbursements and reusable plans |
| 15 | F20 Reports | Exact statistics, CSV and bilingual PDF |
| 16 | F13 Review/learning | Financial extraction and safe confirmation |
| 17 | F09 SMS | Read-only ingestion, parsing and duplicate handling |
| 18 | F11 Bundled speech | Payload/readiness and supported backend paths |
| 19 | F12 Recognition | Held-out mixed Arabic/English accuracy and latency |
| 20 | F10 Voice diary | Capture lifecycle and long-session recovery |
| 21 | F21 Portable backups | Authentication, independent recovery and concurrency |
| 22 | F23 Backup staging | Remaining checkpoint/cleanup ownership and findings |
| 23 | F24 Privacy/security | Lock, key loss, durability and network review |
| 24 | F25 Background work | Schedules, notifications and failure states |
| 25 | F22 Live Google Drive | Owner setup and real account integration, last |
| 26 | F26 Full QA | Current regression, compatibility and performance matrix |
| 27 | F27 Delivery | Final qualification and accurately labelled APKs |

The order of feature objects and their tickets in `features_progress.html` is authoritative. The displayed ticket queue excludes verified tickets and closed experiments, keeps the selected active ticket first, then preserves feature/ticket order for other eligible work and moves external blockers last. Completed records stay under their original feature with their original build scope. F23 CLEAN-01, F15 FX-03 and F25 JOB-01 are parked as needs verification, not marked complete. ACC-01/ACC-02/ACC-03 now have separate bounded emulator acceptance; LED-01 also has bounded emulator acceptance; LED-02 now has bounded emulator acceptance; LED-03 now has bounded emulator acceptance; LED-04 now has bounded emulator functional/measurement acceptance; CARD-01 now has bounded statement/debt/due acceptance; CARD-02 now has bounded allocation/reversal/history acceptance; CARD-03 now has bounded manual/scheduled repayment evidence acceptance; LINK-01 now has bounded source replay/reopen/restore acceptance; LINK-02 now has bounded undo/relink acceptance; LINK-03 now has bounded pending/final/transfer/recurring evidence and conflict acceptance; PERM-01 now has bounded fresh-install/sequential permission/process recovery acceptance; PERM-02 now has bounded refusal/retry/native Settings return/local finance acceptance; PERM-03 now has bounded temporary-access/revocation/audio-retention/provider-recovery acceptance; PERM-04 now has bounded initial-setup/timezone/first-account acceptance; UX-01 is the single current ticket, starting with shared Done/nested-dialog IME refocus before the complete native survey. Large-wallet visible refresh remains in PERF-01. Nested instrument-editor keyboard refocus remains in the later shared UX audit.

## Each ticket

- [ ] Read its criteria, callers, existing code and exact test prerequisites. Record the expected values and build identity before changing production code.
- [ ] Reproduce a suspected failure with the smallest meaningful check. Keep the original failure; fix only an established cause in the shared implementation.
- [ ] Run the focused tests and actual native emulator flow. Inspect original screenshots when the result concerns layout, localization or contrast. Record exact results and limitations.
- [ ] Verify every acceptance criterion, update the register and relevant release notes, then commit the coherent change with the configured owner identity.
- [ ] Select the next eligible ticket from the same ordered register. Keep exactly one active ticket. A partial pass leaves the ticket unfinished.

A parent spanning many screens may use test cases or a checklist inside its existing ticket. Do not keep adding small tickets merely to increase verified counts. Add a new ticket only for a distinct blocking defect with its own concrete acceptance. A failed or inconclusive finding is never silently closed; record the actual blocker and continue other eligible work if it cannot be resolved with the available environment.

Keep live Google setup last. Do not repeatedly ask for the same external action. Unsupported ARM/physical-device, installer and hardware-specific acceptance cannot be manufactured on an x86 emulator. Those gates remain explicit even after eligible work is finished. The final release stays withheld until all mandatory gates pass.

## Tracker change and checks

Files: `features_progress.html`, `scripts/check_feature_progress.py`, `scripts/check_feature_progress.mjs` and `docs/FEATURE_PROGRESS.md`. Reuse the existing renderer, filters and local storage. Add only an ordered remaining-ticket list, stable feature IDs and validation of the single active selection.

Run both tracker checks, including controls for closed tickets, stable order and blockers last. Verify the actual browser list, ticket links, search/filter preservation and every existing own tracker pane. This rearrangement changes no APK, speech model, dependency, schema, signing identity or acceptance result.


UX-E19 has bounded corrupt-image feedback acceptance on273/276;see [evidence](UX01_PHOTO_INVALID.md). UX-01 remains the only active canonical ticket,and UX-E20 valid-image preview/cancellation cleanup is the selected next small check. All128 ticket identities/criteria/order/statuses and9 blockers remain unchanged;48 scoped verified/80 unfinished.


UX-E20 retains the measured cancellation fix on BUILD298/test300: encrypted saveable image draft and atomic category/image Save. Native301/302/303/304 pass6 cases;26 selected originals reviewed of88 retained. Maestro305/306/307 assertions report SUCCESS106/149/111s, but Android records a5002ms chooser-return FocusEvent ANR during200%306. Clean GUI runtime acceptance remains OPEN;UX-E21 diagnoses it before valid UI Save/reopen.49app JVM executed297/reused298+155unchanged core=204reports;lint0errors13warnings;consumer137775277/138959676B and bundled/ELF/ZIP16KB checks pass.308d pins identities/font1/denied/offline while recording ANR. Red/failure/recovery evidence retained,including unavailable original pre290 appearance timestamps. No owner25/tag/release. See [scope](UX01_PHOTO_VALID.md).


UX-E21 investigation313 retains the real 5002ms chooser-return ANR from306. The main thread waits on HardwareRenderer and RenderThread on emulator EGL surface creation. Same unchanged298/300 and same bilingual200% Maestro flow312 pass126s with zero new am_anr events;the original event remains retained. Two preview originals inspected of8. Host sample shows about16GiB free RAM and1.55GiB/16GiB GPU use;it is not a measurement of the original failure. Exact companion inventory identifies the headless emulator with -gpu host;the initial non-headless-name probe returned null. Official graphics docs and installed help do not support reviving deprecated ANGLE modes. Historical Vulkan65 remains incomplete. No rendering/app/dependency/model change or improvement claim. Root cause and clean long-run acceptance remain OPEN. UX-E22 valid Save/reopen is the next eligible small check within the same canonical UX-01;graphics diagnosis remains on its gap list. See evidence/ux01-editors/photo-return-anr-investigation313.json.


UX-E22 accepts bounded existing-category image Save/reopen on unchanged298/test324: native normal/200% pass105.537/99.97 seconds across four modes; Maestro passes103/105 seconds with two actual Saves and independent exact-wallet restoration per flow. Seven selected native cases pass;16 selected originals inspected of52. Offscreen-target failures318/320 and cleanup red323 remain retained; cleanup green325 passes after owned restoration commits before its separate fingerprint guard. Current postflight333 records no new ANR, while original306 and historical findings remain open. Static/JVM/consumer packaging retain exact298 scope; no product/model/dependency/signing change. UX-E23 oversized-image rejection is next. See [scope](UX01_PHOTO_SAVE.md).


UX-E24 has bounded Records visual acceptance on product355/test359: native normal/200% pass32.95/32.003s across four modes; Maestro passes133/137s for bilingual period/month/search journeys.49 fresh app JVM tests,155 unchanged cached core reports,lint0errors/13warnings; unsigned ARM/x86 consumers137,775,277/138,959,676B,37 matching bundled/native inputs per ABI,11 ELF libraries and ZIP16KB checks pass. Eight before and16 selected current originals reviewed of16/32 retained. Current covered event window has no new app ANR; original306 remains open. Measurement failures352/354/356 are retained. E23 rejection has separate exact298/338 acceptance365, including full-buffer qualification after failed344. Next is UX-E25 Calendar weekday/selected-date clarity; whole UX and final release stay open. See [Records scope](UX01_RECORDS_DESIGN.md) and [oversized scope](UX01_PHOTO_OVERSIZED.md).


UX-E25 Calendar clarity has bounded374 acceptance: native200%/normal33.229/35.202s across four modes, Records regression31.686s, Maestro normal85s/200%89s.24 selected originals reviewed of36, plus12 separate regression originals retained. Missing-heading baseline371 and fragmented-Arabic373 failures remain. Native narrow Arabic weekday labels keep full accessible names/dates and unchanged font scaling.49 fresh app JVM tests,155 unchanged cached core reports,lint0errors/13warnings; unsigned ARM/x86137,791,661/138,976,060B,37 unchanged bundled/native inputs,11 ELF/ABI and ZIP16KB pass. Covered current event window has no new app ANR; original306 and full UX/final gates remain open. Next: UX-E26 Accounts visual hierarchy. See [Calendar scope](UX01_CALENDAR_DESIGN.md).


UX-E26 Accounts has bounded product387/test389 acceptance: native200%/normal44.832/47.161s across four modes, bilingual Maestro147s at each font scale, and four-tab navigation58s at200%. Balances have stronger hierarchy, actions group, partial totals identify missing currencies, and cached valuations show a localized rate date/stale warning. Synthetic fresh/stale fixtures check5965EGP while preserving100EUR, then restore the complete original wallet.24 selected current originals reviewed of40;4 before of16.49 fresh app JVM cases,155 unchanged cached core reports,lint0errors/13warnings; unsigned ARM/x86137,791,661/138,976,060B,37 unchanged bundled/native inputs,11 ELF/ABI and ZIP16KB pass. Covered event window398b has zero new app ANRs; original306 stays open. Oracle393 and parser398 failures remain retained. Whole UX/final gates remain open. Next: UX-E27 Statistics visual hierarchy. See [Accounts scope](UX01_ACCOUNTS_DESIGN.md).
