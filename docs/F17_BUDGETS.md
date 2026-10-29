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
