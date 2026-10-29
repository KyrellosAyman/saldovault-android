# Recurring bills, loans and mortgages

Final source review reopened REC-04 on29 October: restored journals can reserve a
derived matching/correction key, or an allocation can point at unrelated matched
evidence. Five explicit native cases reproduce those defects on unchanged merged09
production, with zero skips or cleanup failures and exact wallet/OS restoration.
See [the retained RED](evidence/f16-recurring/rec04-correction-red01/result.json).
Two additional methods reproduce already-reversed installment and bank-link
ownership defects in the first guard candidate; [RED02](evidence/f16-recurring/rec04-correction-red02/result.json)
also retains exact private cleanup and original wallet/OS restoration.
Atomic ownership and key-conflict guards still need current green regression
coverage. Earlier passing receipts retain their recorded scope.

Merged Statistics checkpoint,29 October2026: source565f7de9 builds debug/test and both unsigned consumer APKs. App71 JVM cases execute freshly; core167 reuse unchanged inputs. All pass without skips; debug lint has0errors/0fatal,21warnings and2hints. ARM/x86 consumer APKs remain137,907,029/139,091,428bytes, each11native libraries aligned to16KB and9exact bundled model pins. Artifact/source/report hashes and retained APK locations are in [merged09](evidence/f16-recurring/merged09-build-packaging.json). The earlier56-run viewport packet remains scoped to its original binary; all recorded F16 production surfaces, native screenshot helper and presentation test are byte-identical. The unrelated EntryEditorSurveyPhase gained upstream Statistics setup/tests. Current full MainActivity OS journeys and TalkBack qualification remain in progress.

Scope: REC-01 through REC-05 and UX-F16, from design 3.3 sections A14–A15.
Work starts at `38cb6e6c234d2034433a1c66c0408e263949da93` in the isolated
`feature/recurring-bills-loans-mortgages` worktree. The main checkout's ongoing
Statistics changes are outside this work.

## Acceptance sequence

1. REC-01: preserve all recurrence inputs in encrypted storage; test every
   interval, selected weekdays, calendar month end, all nth weekdays, bounds,
   original anchors, DST and pause/resume. Gaps resolve to the first valid instant;
   repeated local times use the earlier offset.
2. REC-02: use stable occurrence identities across replay, reboot, time changes
   and encrypted restore. Future unpaid edits preserve paid, partial and overdue
   history. Do not rewrite journal history.
3. REC-03: calculate obligations in due order using only the selected account's
   native balance. Refresh current warnings after financial changes. Notification
   refusal must preserve the in-app warning; replay must not duplicate alerts.
4. REC-04: verify exact liability reduction, separate actual interest/fees,
   multiple partial payments and idempotent reversal. Never infer a payment or
   penalty from a due date.
5. REC-05: explicit opt-in prepares unconfirmed expected records only when funded.
   User confirmation or linked bank evidence establishes actual payment. Retried
   and mismatched evidence must preserve Review and avoid duplicate debits.
6. UX-F16: compare the existing and changed native journeys, including due labels,
   recurrence presets/preview and advanced conditions. Exercise English/Arabic,
   both themes, enlarged text, keyboard/TalkBack, errors and persisted-state guards.

## Implementation boundaries

Reuse the existing recurrence model, document store, ledger transactions,
WorkManager worker, native Compose controls and synthetic Android fixtures. No new
dependency, schema version, signing identity, payment service or Docker resource is
needed. Expected obligations remain outside actual cashflow. Historical acceptance
and unrelated release gates remain scoped to their recorded builds.

## Evidence

Evidence is recorded under `docs/evidence/f16-recurring/`. Implementation,
verification and blockers are updated separately in the feature register and
release gates. No ticket is accepted by this plan alone.

The first native build failed because the nested Vulkan compiler probe exceeded
Windows path limits. Its original log is retained. An unused `R:` mapping points
to this same worktree for shorter native build paths; product build files are
unchanged.

REC-02 service acceptance: seven current encrypted scheduling cases and two
fresh phases around an actual emulator reboot pass. The full private database
fingerprint survives reboot and replay; its temporary key/database are removed.
Template changes preserve overdue, paid, partial and corrected history and keep
same-date occurrence IDs. A retained red test proves that moving today's future
time into the past previously created a retroactive overdue obligation; the
original same-day row now remains intact while later dates update. See
[current receipt](evidence/f16-recurring/rec02-acceptance-02.json). UI edit controls
and whole-feature acceptance remain open.

## Native design scope

29 October merged checkpoint: the F03/F15 integration passes 167 core and
71 app JVM cases, with lint at zero errors and 21 warnings. All 56 native
component executions pass across normal, 140%, 200%, 320dp and landscape;
648 original PNGs and 56 exact-wallet guards are retained. The corrected
geometry protocol waits for matching native and painted bounds before capture.
The interrupted enlarged run and stale-accessibility-bound failure remain
separate diagnostics. Both unsigned consumer variants stay below 150 MB and
pass ELF/ZIP 16KB checks. Actual OS financial journeys, cold readback and
TalkBack remain pending. See the [merged presentation receipt](evidence/f16-recurring/ux-f16-merged08-presentation-acceptance.json)
and [packaging checks](evidence/f16-recurring/merged04-packaging.json).

Candidate07 implements due-first rows, accessible schedule editing/pause,
bounded recurrence previews and advanced conditions, exact payment totals,
inline validation and reachable correction history. Legacy undated and voided
history remains readable; interest-only payments remain partial; compatible
mortgage links survive source-account reselection. Source review and 70 fresh
app JVM tests pass. Thirteen normal-text component methods have scoped passing
results across retained test versions, with exact empty-wallet guards. The full
final test class and enlarged/compact/landscape matrix are not accepted by that
union. Actual IME clearance was observed in a normal-text capture; OS input and
reader navigation remain separate. See
[presentation handoff](evidence/f16-recurring/ux-f16-presentation-acceptance.json).
The next integration uses main's parallel F15 and F03 changes before full native
journey qualification. Evidence byte preservation is explicit in `.gitattributes`.

UX-F16 baseline component captures now cover English/Arabic, both themes and
normal/200% native text. Exact wallet guards pass. Retained failures establish
that unpaid rows follow history, recurrence details lack disclosure, total cash
is absent and a valid aggregate overflow crashes the bills component. Invalid
payment presentation with an in-memory-only row is not financial validation.
Source snapshots, binary hashes and original screenshots are recorded in
[the baseline receipt](evidence/f16-recurring/ux-f16-baseline-acceptance.json).
The local design catalog had no verified disclosure match; the approved native
design and existing controls govern the refinement. Actual Save and reader
qualification remain pending.

FX-02 integration requires no production change. Two current native cases
qualify actual transfer totals, fees, per-currency balancing, mortgage allocation
and correction, and immutable reference snapshots distinct from bank settlement.
All 164 core tests execute freshly and pass. The private encrypted fixture and
key are removed with the exact actual wallet preserved. Full FX UI and live
reference-provider qualification remain outside this prerequisite scope. See
[FX-02 acceptance](evidence/f16-recurring/fx02-acceptance.json).

REC-05 prepares an unconfirmed expected record only after explicit consent, at
its due time and with current same-account funds covering earlier obligations.
Older unused automation flags do not establish consent. Preparation updates the
existing occurrence identity and never posts a payment. Prepared and payment
history survives template edits and clock changes. Future-dated journals do not
count as current funding; stored financial rows remain unchanged.

Current bounded acceptance has 67 successful native executions across 60 distinct
methods, including twelve new encrypted preparation/matching cases, existing
accounting/funding/worker regressions and two native component methods in four
language/theme modes. Twelve private database/key cleanups, seven actual-wallet
restorations and both component wallet guards pass. Reopen covers the encrypted
database; restore covers repository JSON. Minimal create-toggle/caption evidence
does not qualify actual Save, existing-rule edit/opt-out, enlarged text or reader
journeys, which remain UX-F16 scope. See
[acceptance](evidence/f16-recurring/rec05-acceptance.json).

REC-04 adds exact settlement identity and ownership checks before financial
writes. A payment correction must resolve to one installment journal and one
historical allocation, with the original source, principal and charge postings.
Ambiguous legacy aliases fail atomically; archived destinations remain eligible
for correction. Retained failures demonstrate prefix selection, concatenated
identity collisions and malformed historical allocation risks. Native acceptance
is recorded separately from the remaining payment UI work.

The current REC-04 candidate passes eleven focused encrypted cases and twenty-four
existing payment-evidence/scheduling regressions. Private databases and in-memory
keys are removed, and every actual-wallet fingerprint is unchanged. See
[acceptance](evidence/f16-recurring/rec04-acceptance.json). Ambiguous restored
history is refused without changing money; no repair migration is introduced.

REC-03 acceptance covers twenty current native cases, including real worker
rechecks after committed financial changes, notification refusal and later grant,
exact string identities and silent migration of colliding legacy alerts. Funding
uses stable due order and only the selected account's native balance. All seven
actual-wallet fixtures restore their exact fingerprints. Four readable EN/AR
theme renders verify the shared funding caption at normal text size; complete
journey/accessibility acceptance remains UX-F16 scope. Original failures and the
earlier frozen service receipt remain retained. See the
[current receipt](evidence/f16-recurring/rec03-acceptance.json).

Keep unpaid due-date rows ahead of schedule controls and paid history. Every row
names its account and shows the exact remaining native amount with a pending,
partial or overdue text label. A partially paid overdue installment needs both
facts. Empty states explain the next action. Schedule toggles reuse the existing
accessible `SettingToggle`; editing reuses the same schedule identity and the
future-only service contract.

The editor keeps common recurrence presets and the first date visible, previews
the next three dates, and discloses advanced interval/time/end/count controls.
Pattern-specific weekday controls appear when selected. Automatic preparation is
an explicit opt-in with an explanation that an expected record is unconfirmed.
Actual payment shows principal, interest, fees and total cash paid. Existing
native controls, typography, inline errors and the actual payment/correction
workflows are reused. These are planned changes, not visual acceptance.

The initial OS screenshot is a protected black frame; its XML can establish
navigation only. It is retained as a failed visual capture. Readable before/after
originals must use an explicitly guarded synthetic fixture and restore its exact
privacy preference and wallet afterward.
