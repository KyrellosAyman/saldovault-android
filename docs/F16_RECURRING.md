# Recurring bills, loans and mortgages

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
