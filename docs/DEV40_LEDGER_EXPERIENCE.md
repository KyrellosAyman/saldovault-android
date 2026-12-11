# Dev.40 — ledger experience and account organization

**Status:** development candidate based on the latest Dev.39 source (fd4aa0f47). The application remains native Jetpack Compose, with its existing SaldoVault green/neutral palette, English and Arabic, light/dark modes, and offline ledger. The reference screenshots were used for feature coverage, not as a pixel-exact copy. No financial figures, names, or other personal data from them were imported.

## Surface and behavior changes

| Surface | Implemented behavior |
| --- | --- |
| Records | Daily, Calendar, Weekly, Monthly and Total views retained. Each daily/weekly header summarizes all matching entries, even if the row list is paged. Dates follow the configured financial month and week start; calendar remains a conventional calendar. Calendar marks days with matching activity. Search includes account, note, category and tags. Manual add, quick written capture, voice and review remain accessible. |
| Statistics | Income/expense category breakdown with separate selectable chart and exact values/percentages. Month/year/custom-period navigation, historical FX completeness, category/account/tag filters, monthly financial-period trends and PDF export. Existing balance-history view retained. |
| Accounts | Separate positive assets, liabilities and net worth; current-rate group subtotals and native-currency account balances. Account groups for cash, bank, debit, credit, savings, prepaid, investments, gold, overdrafts, loans, insurance and other. Account details remain accessible. Credit accounts show latest recorded statement remaining separately from current balance. Gold weight and average *recorded* estimate per gram appear when compatible quantity data exists; no live metal price is implied. |
| Group management | Create/rename/reorder groups, assign accounts at creation or in account details, archive empty unprotected groups, and restore archived groups. Automatically inferred accounts fall back to a visible group when needed; archive never deletes postings. |
| Account management | Grouped active and archived lists, create loan/other asset accounts, existing edit/rename/archive/restore, card limits and statement workflows. Accounts with nonzero balance remain included in wealth after archive. |
| Income and spending categories | Income categories are separate from expenses. Ledger postings use stable, currency-specific counterpart accounts; older income stays in the uncategorized bucket. Existing expense/subcategory and icon studio retained. The subcategory preference affects new manual choices, not historical data. |
| Settings | Organized links to groups, accounts, archives, income/expense categories, budgets, recurring entries, existing permissions, language, theme, Drive, time zone, app lock and privacy. Configuration: secondary currency, week and financial-month start, start screen, amount colors, explicit time, prior net cash-flow carry-over, transfer visibility, quick add, description visibility, local description suggestions. |

## Accounting decisions

- Transfers between owned accounts do not count as income or spending; transfer fees remain expenses even when transfer rows are hidden. Card purchases count when made. Statement repayments are transfers, not a second expense. We deliberately do not introduce a setting that double-counts card payments or transfer principal.
- Assets and liabilities are classified by the sign of their native balance; all three combined totals independently round once after exact FX aggregation. Missing FX is explicitly reported; native amounts remain intact. Secondary currency is an optional current-rate valuation of wealth, not a different ledger or a historical FX substitution.
- Prior net carry-over is historical income less expenses before an unfiltered selected period, not a bank balance. Budget rollover rules remain independent.
- No Room table change, destructive migration, signer change, paid API, or cloud speech change. Group metadata, new categories and preferences are stored inside the existing encrypted wallet and validated on portable restore. Archiving an income category affects new entries, not prior postings. Automated income capture continues to use the original income bucket unless a user revises its category.
- Built-in grouping is inferred from the existing payment instruments and managed holding metadata. Existing accounts/entries are not rewritten. Current gold estimates use saved holding values and compatible quantities, not quotes from screenshots.

## Verification

- Initial core pass: 352/352. After the final income breakdown/period regression: **353 core + 73 app JVM tests = 426 passing**, zero failures/errors/skips.
- Both debug and release Kotlin application compilation succeeded locally using checksum-verified speech inputs from earlier owner-test APKs. The first compile identified and corrected two source integration errors.
- Added five device-test cases (four encrypted-store/restore cases and one grouped-account UI case across English/light and Arabic/dark). These are explicitly included in the GitHub emulator harness; execution on a real Android runtime is not yet established by the local JVM results.
- Local lint: **zero errors, 42 warnings and two hints**. Minified release APKs built for ARM64 and x86_64. Both passed package, version, ABI and 16 KB alignment checks. The Android instrumentation APK compiled and packaged.
- The ARM64 owner-test APK was signed in the existing owner Codespace using the pinned V2 certificate. APK v3 signature, 16 KB alignment, exact payload identity (666 entries) and version 40 all passed. Size: 141,994,240 bytes. SHA-256: `d0a9101d666e19b844ab0ece9ded99fb85726bb92a3b3a2ade59e497789d6771`. Unsigned input SHA-256: `72da1f937645c6b75c8eb7f2801406733aaff9944e8c5b067182bbd3a44e4e8c`. No signing secrets entered the repository.
- Actual Android runtime and in-place wallet upgrade acceptance for Dev.40 have not yet been run. The physical microphone/95% recognition and Drive/OAuth gates from Dev.39 remain open. Treat this as a test APK, not a completed production release.
