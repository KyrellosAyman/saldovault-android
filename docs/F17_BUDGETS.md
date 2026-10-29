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
