# UX-F18 savings goals and balance history implementation plan

> For agentic workers: use subagent-driven-development task by task, with specification and quality reviews. Root owns builds, device admission, Git and canonical progress.

**Goal:** Meet the approved UX-F18 criteria with explicit goal amounts and truthful funding state, then qualify the existing balance-history controls.

**Architecture:** Reuse `PlansPage`, `SavingsPlans`, `FinancialReports.goalCapacity`, the current history calculation and native components. No ledger, allocation policy, schema, dependency or navigation framework changes. Stored allocations remain metadata describing existing savings.

**Tech stack:** Kotlin, Jetpack Compose, existing SQLCipher/Room repository, Android instrumentation and the existing guarded hardware-key controller.

The user authorized all remaining feature design passes. This plan implements that approved scope. It does not close GOAL-01, HIST-01, HIST-02 or independent release gates by inheritance.

## Scope and ownership

- Base checkpoint: `62076b69081fab5f0773e0be681525c181c9ceeb`; fetched main is already included.
- The 13 registered worktree trackers leave UX-F18 queued. F17 is actively changing the shared `PlansPage` budget branch and its caller. Limit the goal change to its branch and preserve the current budget behavior; reconcile F17 when its reviewed change becomes available.
- The delivery worktree has scoped UX-F27 verification and is now working on UX-F20. Do not duplicate its CSV/PDF work.
- Reuse the detailed, source-only preparation in `docs/evidence/compact-native/f18-design-preparation01.json`. It is preparation, not runtime acceptance.
- Goal calculations, validation, account currencies, archive revisions and allocation history retain their existing semantics.

## Task 1: Capture the current goal presentation and a meaningful red check

**Create:** `app/src/androidTest/java/com/saldovault/app/F18GoalsPhase.kt`.

- [x] Admit only the exact original Compact API36 x86_64 debug fixture, strict font 1 or 2, offline and all four optional grants denied. Require `qaExpectedFontScale` to bind each case's Activity resources and Compose text-layout density to the invocation. Assert original09d accounts/journals/raw postings/documents and exact bank balance. Retain the full raw preimage with UTF-8 readback and fsync.
- [x] Render copied `VaultState` goal documents through the real `PlansPage`, using existing theme/localization and native screenshot/paint patterns. Do not insert fixture goals or financial rows, call seed, activate archive, or change stored appearance settings.
- [x] Capture zero/partial/full/underfunded/archived/large-value cards in EN/AR and dark/light. Distinguish copied presentation state from a persisted journey. Preserve complete raw-wallet equality on success and failure.
- [x] Add separate baseline and red methods: `captureGoalCardBaselineInFourModes` records the existing ratio; `goalCardAmountsAndFundingStatesAreExplicitInFourModes` requires the new labels and truthful state. Run the baseline first, then retain the exact missing-label red failure before changing production.
- [x] Build test-only with `D:/_Personal_Apps/SaldoVault/toolchains/ux01_build.ps1`, a unique relative log and `:app:assembleDebugAndroidTest`, `:app:lintDebug`, `-Pkotlin.compiler.execution.strategy=in-process`. Pin all sources and installed artifacts. Use a bounded, identity-guarded native controller with disjoint output namespaces and independent raw SQL/OS readback.

## Task 2: Add the smallest goal-card change

**Modify:** only the goal-specific presentation in `app/src/main/java/com/saldovault/app/Editors.kt` `PlansPage`.

- [x] Replace the unlabeled goal ratio with Target, Allocated existing savings and Remaining to allocate, using the existing isolated money formatter and checked integer target-minus-allocation. Preserve the budget branch.
- [x] Display Partial or Completed only with the existing account-backing context intact. If active account reservations exceed the balance, show Review funding and the existing warning instead of unqualified completion. Archived cards remain explicitly archived and retain their historical numbers.
- [x] Keep account/currency, allocation explanation, progress, Show archived, Edit and Archive/Restore behavior. Reuse the existing privacy gate. Do not reinterpret allocations as available cash or introduce a new apportionment policy after a withdrawal.
- [x] Run the red check green, then inspect complete text paint and native bounds at both font sizes. Exercise zero, partial, full, funding loss, archive and the largest supported amount strings. Review source and original before/after pixels independently.

Checkpoint04: Tasks1-2 have copied-presentation acceptance in `docs/evidence/compact-native/f18-goal-presentation-acceptance04.json`. The supported accountless import case is included. Actual persistence, history, process-cold and reader results below remain pending.

Reservation-range follow-up: source review01 identifies two individually valid
restored active goals whose aggregate allocations overflow the existing Long
sum in PlansPage. The checkpoint04 cases did not exercise that aggregate.
Reproduce it with copied goal documents before changing production, then use an
exact comparison without changing money storage or allocation policy.

Checkpoint08 completes that follow-up: the native red preserves the overflow;
the reviewed BigInteger comparison passes 72 ordinary and eight aggregate copied
cases at both fonts. Runtime review02 and root postflight08 bind 984 original
files, 968 PNGs, 888 paint rows, six byte-exact full wallets, restored OS and all
302 local/installed inputs. UX-F18.2 is verified together with the separately
accepted actual history controls and copied extreme-history presentation03.
No reader or whole-ticket acceptance follows from this checkpoint.

## Task 3: Verify the real goal journey and existing history

**Test:** extend the goal producer with a separate, explicitly owned metadata journey; add `F18HistoryPhase.kt` if the existing history producers cannot safely admit the original fixture.

- [x] Real goal Save/edit/cancel/archive/restore/cold readback must own a unique goal and its exact revision IDs. Durably record original row absence and appearance rows before mutation. Restore only owned metadata transactionally before guard assertions or Activity closure; require exact original journals, posting IDs, documents and balances. Do not post money to manufacture a state.
- [x] Recheck existing domain regressions for shared account capacity, rejected double allocation, native history, liabilities, overflow and expired/missing quotes. Isolated database tests must pass their own setup/teardown audit before dispatch.
- [x] Open actual Statistics → Balance history on the original bank. Verify period, native EGP choice, exact closing 8750 minor and currency selection with missing quotes. Use clearly labelled copied states for supported negative/large values; never invent persisted balances or rates.
- [x] Capture the current history row before any change. Change its layout only for demonstrated clipping/order problems. Keep exact values, date order, textual alternatives and missing-rate gaps.
- [x] Run actual TalkBack/hardware-key traversal for changed goal cards and relevant history/editor controls in EN/AR, both themes and both fonts. Verify names, roles, states, order, dismissal/return, native windows, complete bounds, IME clearance, request identities and ordered kernel delivery. Preparation actions are not OS tab-selection or acoustic recognition evidence.
- [x] Preserve the earlier `UX01_GOAL_FOCUS.md` finding and any new failures. No replay of completed financial actions for reporting. Exact wallet/OS/source/artifact restoration is required before another device producer starts.

Actual retry02 checkpoint: Save/edit/cancel/archive/restore and Activity relaunch,
plus actual original-bank history and missing-rate controls, pass four native
methods across both fonts and four appearance modes. Runtime review02 and root
postflight06 bind all300 sources/artifacts, six full raw wallets and restored OS.
At that checkpoint, the combined checks still awaited true process-cold, copied
extreme history and reader qualification. Failed actual01 and the unconfirmed cause stay
retained; the diagnostic alone did not qualify Save.

Cold checkpoint07 supersedes the preceding pending process-cold status:
two native stages and two independent original-wallet readers pass. Natural
exit of PID2794 precedes the exact saved-state reopen under PID3416, with native
kernel birth evidence and exact UUID cleanup. Runtime review01 and root
postflight07 verify all 302 inputs and installed artifacts, original OS and
setup-completed value. No signal branch, independent time-namespace or GUI Save
acceptance is inherited from this result. The prior 11 focused JVM tests and
isolated native capacity case retain their unchanged domain-source scopes.

## Task 4: Record bounded acceptance and continue

- [x] Obtain independent source, native/pixel and reader reviews of the final bound inputs.
- [x] Update only UX-F18 and the selected-ticket handoff in `features_progress.html`, with an archived preimage, validated candidate, atomic replacement and readback. Keep historical functional tickets and external gates unchanged.
- [x] Update release/design evidence, verify all staged raw bytes and the configured Git identity, then commit. Keep the progress page open. The root PR, main merge/push and owned-resource cleanup follow all actionable requested work.

Commit `5a69c242eacda00d1e6c790223b12b0b2cf507a3` records this F18
checkpoint under the verified user identity. Staged-byte audit28 covers all
3,048 feature files before its own receipt, including 3,037 byte-exact native
evidence files. The dashboard now selects UX-F17 for incoming-main integration.

## Limits that remain explicit

Acceptance28 binds the separately qualified checkpoints and final BUILD11
reader05 matrix: four calls, 16 appearances, 1,958 hardware requests and 84
native originals. All 302 source/installed bindings, complete original wallets,
OS and inactive native state pass final root readback. No new F18 140% or
landscape dispatch is claimed; shared UX01 typography/editor and post-merge
integration remain active. The narrow source quality review finds no concrete
new layout risk warranting another F18 case. Earlier intermittent focus and
failed reader attempts remain retained without being relabelled as passes.

Copied native presentations do not establish persistence. Native text and hardware focus do not establish acoustic output. The real-user study, physical/ARM/minified runtime, owner signing and other independent release gates retain their own status.
