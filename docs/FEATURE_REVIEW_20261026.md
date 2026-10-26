# Feature and design review, 26 October 2026

The register covers the 27 required feature areas. Its principal weakness was broad verification tickets and an ambiguous whole-feature completion label. This review preserves all 128 original ticket IDs, statuses, criteria and evidence, including all 48 historically verified records. It adds 26 feature-specific UI/UX tickets, reuses UX-01 for the shared shell, and adds REL-NEXT for the next labelled TEST delivery. The resulting 155 tickets include 318 numbered execution steps across the 107 unfinished tickets. These are plans, not new test passes.

The sources are the approved design 3.3 PDF, subsequent owner requirements, AGENTS.md, the existing register, implementation order, release gates and native implementation references. In particular, the owner's bundled/offline/sub150MB constraint supersedes the PDF's optional model downloads. The owner currently authorizes emulator testing rather than physical-phone testing. Hardware and live-service release gates stay explicit.

## Keep the product simpler

Manual accounts and records must be useful before permission, voice or Google setup. Use one Review inbox for all capture sources, and one versioned encrypted archive for local and Drive recovery. Use existing Compose components and deterministic financial rules. Put advanced splits, recurrence, wealth and backup options behind concise disclosure rather than removing them. Do not add another framework, service, model download, general-purpose LLM or user-facing diagnostics page.

The required advanced finance scope remains: liabilities, manual dated valuations, reimbursements and reusable plans. Existing code references are not proof that every part is implemented. WEALTH-01/02 and PLAN-01 therefore begin with an implementation audit and exact ledger fixtures. Bank payments, account aggregation, multi-device sync, OCR, market feeds and domain purchasing remain outside this delivery.

## Design direction for all features

Use compact editorial finance layouts: prominent aligned amounts, quiet supporting metadata, restrained separators and a clear primary action. Retain bundled Manrope/Arabic fonts and the original licensed icon system. Black/gold and a crisp light theme share layout and semantic meanings, with tasteful category/graph accents. Avoid repeated nested cards, oversized pills, redundant headings, decorative glass/gradients and technical explanations in everyday flows.

UI/UX Pro Max's first automatic recommendation was a web marketing/glass style with unsuitable fonts. It was rejected. Its focused financial-dashboard guidance supports readable amounts, explicit variance, auditability and accessible chart labels; the native project design remains authoritative. Frontend Design's restraint and visual hierarchy principles apply, without replacing the Android UI with web components.

Every feature has a `designTicket`. F01 uses UX-01; F02–F27 each have UX-Fxx under their own feature. These are intentionally new, unverified scope even for accounts, ledger, credit, evidence and permissions whose functional checks were previously complete. A justified no-change design review can pass only with evidence; do not restyle a good screen solely to create activity.

Each new design ticket has three small stages: capture a concrete problem, improve one surface using existing components, and compare the actual native journey and original screenshots. A stage that contains unrelated fixes must be split into named cases before coding, without inventing extra accepted tickets. The shared checklist in the HTML defines localization, themes, scaling, 48dp actions, contrast, TalkBack, keyboard, error/empty/loading states, data invariants and runtime-log checks. It is not a claim that those checks already passed.

## Coverage map

| Required area | Owning feature and closure checks |
|---|---|
| Accounts, debit/cash/credit/liabilities, native balances | F05 ACC-01–03 history; UX-F05 new design; final current-candidate regression |
| Income, expense, transfers, split/refund/correction/reconciliation, tags/search/undo | F06 LED-01–04 history; UX-03/04 and UX-F06; exact persisted readback |
| Statements, due dates and repayments | F07 CARD-01–03 history; UX-F07 distinguishes debt, due and unknown values |
| Originals, safe linking and duplicate prevention | F08 LINK-01–03 history; UX-F08 explicit match reasons and reversible decisions |
| First launch, optional permissions, denial/revocation and return | F04 PERM-01–04 history; UX-F04 plus current shared lifecycle matrix |
| Compact layouts and every native page/dialog | F01 UX-01–04; feature design tickets; route/state inventory |
| English default, Arabic RTL and mixed numbers | F02 L10N-01–03 and UX-F02; real Arabic OS/keyboard/provider checks |
| Scaling, themes, contrast, TalkBack and keyboard | F03 A11Y-01–03 and UX-F03; original pixels and real assistive navigation |
| Custom categories, hierarchy, aliases, notes, icons and images | F14 CAT-01–03, QA-08R1, UX-F14; stable history and portable assets |
| Native EGP/EUR/USD, current wealth versus historical cashflow | F15 FX-01–05 and UX-F15; exact 50→55 revaluation, workers, offline and provider terms |
| Recurrence, mortgage principal/interest/fees and confirmed payment | F16 REC-01–05 and UX-F16; dates, retry identity, funding warnings and safe matching |
| Budgets, rollover and drill-down | F17 BUD-01/02, QA-04C7-B1, UX-F17; historical targets and unchanged failing oracle |
| Goals and account balance history | F18 GOAL-01/HIST-01/02 and UX-F18; no double allocation and missing-rate gaps |
| Manual wealth, reimbursements and reusable plans | F19 WEALTH-01/02, PLAN-01, UX-F19; no fabricated income or automatic bank payment |
| Statistics, CSV and English/Arabic PDF | F20 REP-01–03 and UX-F20; exact scopes, atomic import and actual native print output |
| Extraction, Review and personal learning | F13 NLU-01–04 and UX-F13; explicit uncertainty, intent, correction and undo |
| Read-only financial SMS | F09 SMS-01–05 and UX-F09; held-out templates, lifecycle, provider preservation and actual installer gate |
| Bundled model readiness and backend fallback | F11 MODEL-01–03 and UX-F11; real offline inference, hashes, size and runtime targets |
| Natural Arabic/English mixed speech and speed | F12 ASR-01–05 and UX-F12; independent corpus, paired scoring and long hardware sessions |
| Long capture, interruption, playback and retention | F10 VOICE-01–04 and UX-F10; acknowledged chunks, process death and storage pressure |
| Encrypted portable recovery | F21 BKP-01–05 and UX-F21; independent key, wrong secret, atomic restore and KDF review |
| Resumable jobs and safe local staging cleanup | F23 QA-09/CLEAN-01 scope and UX-F23; ownership, cancellation and no unknown-file deletion |
| Encryption, lock, key loss and privacy | F24 SEC-01–04 and UX-F24; causal fault evidence, no secret/raw-data leakage |
| Schedules, notifications, all action states and costs | F25 JOB-01–03/COST-01 and UX-F25; generations, permission refusal, licenses and current official terms |
| Native Google Drive | F22 QA-05A–D and UX-F22; app-marked folder, account switch, verified newest-three retention and live recovery |
| Compatibility and performance | F26 QA-MATRIX-01/02, PERF-01, UX-F26; phased suites, exact candidate and explicit unavailable targets |
| TEST and final delivery | F27 REL-NEXT/REL-FINAL, UX-F27; pinned signer, update/recovery, private publication and download hash verification |

## Execution and acceptance rules

The selected active ticket stays first in the displayed queue. Other eligible work follows the existing feature/ticket order; blocked work stays last. Finish one numbered step before starting another. An umbrella audit such as UX-01 may return to `review` while the next concrete feature ticket becomes active; it must not be falsely closed or require endless cosmetic iterations. Its all-screen criterion closes only after the feature-specific design and shared language/accessibility checks have evidence.

For each step, record the exact fixture, expected outcome, source/caller and existing test before editing. Use the smallest focused reproduction and fix. Add a regression only where it catches a meaningful failure. Verify relevant runtime states and independently read financial changes. Record evidence and status in the existing register; the browser does not let a manual checkbox manufacture verification. A newly verified step needs an evidence path, and a parent with unfinished steps cannot be marked verified.

Small steps reduce the size of changes, not the product requirements. Acceptance thresholds needing a benchmark decision are declared before running a candidate, especially speech exact-field quality and performance. Never choose a threshold afterward to make a candidate pass. A 2-second partial transcript remains a stretch target; emulator measurements do not establish low-end hardware performance or long-session reliability.

## Current limitations

UX-E27 Statistics is unfinished. Final418 native normal/200% checks and normal Maestro421 pass within their recorded scope. Enlarged422 failed with a system_server watchdog; retry429 lost the emulator connection. No clean enlarged-runtime postflight, proven root cause or final Statistics acceptance follows from those passes. Earlier306 ANR evidence remains open. The register now states this instead of saying the build is still running.

No APK, model, database, owner signer or historical test result is changed by this register review. No new UI design ticket is implemented or accepted by adding it. Live native Google, restricted SMS installation, representative ARM/low-memory/16KB execution and long hardware speech remain independent gates. The review cannot guarantee 100% correctness, recognition or production readiness.

The concrete next app task is still the interrupted Statistics acceptance, then the next selected feature design ticket. The owner requested stopping after the current task; finishing this register review does not launch another unattended app-implementation cycle.

## Register verification

Both existing register validators pass:27 features,155 tickets,107 unfinished,318 execution steps and1261 unique existing references. Six negative tests reject missing design ownership, missing small steps, unsupported verified-step claims, incomplete verified parents, duplicate step IDs and missing shared acceptance. All128 original criteria/status/evidence sets and all48 complete verified ticket objects match the pre-review snapshot.

The actual desktop browser renders the new design ticket, its three steps and the shared checklist link. Search and light theme survive reload; filtering verified work shows48 records; the queue keeps UX-01 before UX-F05/06/07. Dark and light originals were inspected, and no console errors were returned. Served HTML bytes match the saved file. See [validation](evidence/feature-review-20261026/validation.json), [dark overview](evidence/feature-review-20261026/tracker-dark.jpg) and [light design ticket](evidence/feature-review-20261026/design-ticket-light.jpg). This does not add Android, responsive-device or screen-reader acceptance.
