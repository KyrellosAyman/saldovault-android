# Budgets and historical rollover

Work starts on 29 October 2026 from a8f74bb27eacae7546c966fd2276d7a4295c0463
in the isolated feature/budgets-historical-rollover worktree.

Execute QA-04C7-B1, BUD-01, BUD-02 and UX-F17 in that order. Reuse
BudgetPlans, BudgetCalendar, FinancialReports, SavingsPlans and native Compose
components. No dependency, schema, service or Docker image is required.

1. Build the unchanged candidate and run the original 30-second 1250 EGP /
   250 EGP budget assertion. Retain each failure, producer/cancellation evidence
   and the original 25 EUR entry at its immutable historical rate of 50.
   A passing replay alone cannot close the historical finding.
2. Verify account/category/month scopes, dated targets, reset/unused rollover,
   previous months, refunds, zero/negative spending, missing rates and archive
   against encrypted persistence, with independent native money assertions.
3. Put period and spending/remaining before configuration details. Keep actual
   spending and allowance readable with a zero baseline, exact daily values and
   qualified gaps. Add matching-entry drill-down using the same report scope;
   preserve month and scroll position on return.
4. Capture before/after originals in English/Arabic, dark/light, normal/200%
   fonts. Exercise native input, Back, failure/empty states, keyboard and real
   TalkBack navigation. Guard financial state and restore every owned fixture.
5. Run focused and broader JVM/native regression, lint and dashboard checks.
   Record exact source/APK identities, evidence and limitations. Integrate latest
   main, resolve conflicts, create and merge a PR as KyrellosAyman, verify remote
   main and remove only owned unused build/emulator resources.

The shared product design and existing ticket criteria define acceptance. A
labelled development emulator scope does not establish physical ARM, owner
installer, speech, live-service or final release acceptance.

## QA-04C7-B1

Diagnostic02 reproduces the original30s1250EGP assertion failure after calculation
and assignment complete in15ms. Clean06 hoists observation into the dialog owner
and removes all probes. Three traced and three clean repeats pass, preserving
25EUR and its saved50 quote; normal/200% before-design matrices pass four modes
each. The scope is API36 x86_64 development25, on the owned
SaldoVault_Budgets_API36_20261029 emulator through isolated ADB5088. APK hashes are
in `evidence/f17-budgets/clean-hoist-06-apks.json`. See QA04_BUDGET_LOADING.md for
the distinction between observed publication failure and inferred framework
mechanism. Current baseline72 retains two unrelated failures;226 baseline JVM
cases pass. No final-release claim follows.

## BUD-01

Encrypted persistence02 passes5/5 on clean06 production with test07. It verifies
all/account/category/intersection/month scopes (1400/1350/1300/1250EGP), unchanged
25EUR at50 after a newer55 quote, positive unused carry, reset, incomplete carry,
refunds and zero/negative spending. Next-period targets survive encrypted reopen;
forbidden scope changes leave the fingerprint unchanged. Archive/restore retains
all journals and prior periods. The first synthetic newer-rate fixture incorrectly
reused its timestamp; its rejection is retained and the fixture was corrected.

Normal09 and large09 each pass2/2 native UI methods across EN/AR dark/light.
Missing conversion shows an explicit partial-history warning and no complete
remaining value; zero, negative and archived values stay exact. Each method
restores the full original wallet fingerprint. Test08's RTL geometry failure used
absolute line-right against a narrow String-text semantics box; test09 reuses
the calibrated house reconstruction and line-width check, preserving the red.
Selected originals reviewed include normal09 Arabic dark/light negative totals,
large09 English dark/light zero totals, large09 Arabic dark/light missing-rate
notice and archived negative history. These images establish functional scope;
configuration-first hierarchy and missing direct entry drill-down remain open.

See persistence-02-summary.json, domain-ui-{normal,large}-09-summary.json,
domain-ui-09-test-sha256.txt and originals-domain-ui09-manifest.json under
evidence/f17-budgets. Production APK identity remains clean-hoist-06-apks.json.

## BUD-02

FinancialReports.matchingEntries shares the total's exact date/account/category
posting scope. Monthly and cumulative-day lists retain refunds, reversals, split
postings and missing-rate records; the total rounds once after historical-rate
aggregation. Cards retain native account amounts, with an explicit explanation.
Existing transaction details supplies the source view. No schema or dependency
was added.

The budget dialog now puts period, net spending and remaining/overspend before
configuration. The category accent is adjusted against the actual dialog surface
for chart marks; text keeps the house contrast. Solid actual and dashed allowance
have numeric allowance/range/zero labels. Incomplete days break the actual line,
suppress complete remaining and retain source entries with a partial-total notice.
The daily disclosure stays expanded on Back, alongside month and both scroll
positions. Target/scope configuration remains available in the native disclosure.

Diagnostic15 proved disposal of the budget owner after opening an entry, before
entry dismissal and without budget dismissal. Root-owner, key and StateHolder
experiments did not solve both transitions. Unconditional configuration/inset
reads before the existing shortIme predicate correct the observed call-structure
problem. Minimal21 restores the original local modal owner, passes all four modes
and shows no disposal between entry opening/closing. The exact compiler/runtime
mechanism is not established. All probes and lifecycle workarounds are removed.

Production24 / test24 passes4/4 normal and4/4 at200%, each covering EN/AR dark/light.
Assertions include exact1250EGP/250EGP, long category labels, zero/negative totals,
remaining, missing FX, archive, valid error/retry/recovery, nondefault month and
nonzero matching-list/daily-overview scroll restoration within1px. Eight full
wallet fingerprints restore exactly. Test25 adds missing-rate plot/day/list
checks,1/1 normal and1/1 large across four modes, retaining original25EUR.
Persistence24 passes5/5; the unchanged original30s1250EGP oracle passes1/1 in a
3.956s method. Cards use Spent, leaving the original Net spending oracle specific
to the dialog. Core162 passes at21 with unchanged inputs22; app65 passes22 and
again24. Lint24 has0errors/22warnings.

Shared normal-layout regression25 passes3/3. Compact1000x600/200% passes category
validation and keyboard editor Cancel,2/3 initially; backup keyboard preflight
assumed its recovery field was initially visible. Test26 adds only the supported
setup scroll, then passes1/1 with unchanged native keyboard/navigation/action
geometry assertions. Device size, font and hardware-keyboard IME settings restore
exactly. Four independent native accessibility wallet guards remain unchanged.

Selected actual large originals reviewed: English dark and Arabic light plots,
Arabic dark zero baseline, English light restored scrolled entries, Arabic light
missing-rate gap and English dark partial-source list. Earlier before-design
originals remain under ui-before-normal-04/ui-before-large-04. Do not count
intermediate failed runs or all exported files as independent accepted cases.
See evidence/f17-budgets/BUD02-acceptance.json and pinned manifests/identities.
Actual TalkBack/keyboard and physical budget create/edit/cancel journeys belong
to UX-F17 and remain open; these results do not establish a final release.
