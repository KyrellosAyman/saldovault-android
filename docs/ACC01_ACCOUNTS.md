# ACC-01: Account creation, opening balances and archive

Status: verified for the exact development25 green03 debug API36 x86_64 emulator scope below. ACC-02 follows; the whole Accounts feature remains unfinished.

Acceptance remains the original register scope: cash/debit/credit/liability accounts in EGP/EUR/USD with exact integer opening balances and preserved archive/history; reject invalid currencies, non-user account types and conflicting identifiers; opening balances must not count as income. An exact retry may succeed idempotently without another opening entry.

## Contract checks

- [x] Create the twelve currency/instrument combinations in a separate encrypted test database; verify native balances, equity offsets and OPENING entries only.
- [x] Reject invalid names/types/suffixes/identifiers and invalid imported currency/type without changing any existing row.
- [x] Keep exact retries idempotent, including after subsequent spending. Reject conflicting reuse of an account identifier without changes.
- [x] Archive and reopen the encrypted database, preserve the opening entry and payment history, refuse new spending on the archived account, then unarchive safely.

## Native UI and acceptance

- [x] Use the actual account editor, currency/type choices, opening balance and archive/restore controls on the dedicated synthetic emulator. Verify displayed values against the repository. Include English and Arabic without changing ordinary font sizes or disabling scaling.
- [x] Inspect current original screenshots, preserve any failures, run appropriate affected regressions/build checks and record source/APK identities. Check unsupported/negative inputs separately from happy paths.
- [x] Update ACC-01 only after every criterion is supported. No real wallet, owner APK installation or phone action is part of this ticket.

Existing `PersistenceTest` owns a fresh, independently encrypted database per method and closes/removes only that named synthetic database. The unchanged production baseline passed three of five selected cases and reproduced acceptance of blank identifiers and silent success for conflicting identifiers. The correction checks the original opening entry and saved account/instrument details inside the existing transaction. Exact retries, including archived accounts or later spending, remain idempotent.

The first corrected raw native persistence regression passes18/18 in23.07s, including all five selected checks, with zero failures/skips. Its preceding corrected selection reports `OK (5 tests)` but omitted raw runner status fields; the structured verifier correctly refused it. Both remain preserved. Current green03 instead passes19/19 in24.654s, including persistence and the delayed-dismissal error control. Current build2m55s:144 unchanged core JVM reports reused and30app cases executed, no failures/errors/skips, lint0errors/24warnings, debug/test/R8 compile.

Evidence: [unchanged baseline](evidence/acc01-accounts/native-baseline-01.json), [current native regression](evidence/acc01-accounts/native-green-03.json), [current source/build pins](evidence/acc01-accounts/green-pins-03.json), [acceptance](evidence/acc01-accounts/acceptance-03.json). The reusable feature emulator has a new synthetic wallet; other QA/owner installations remain separate. `AccountMaestroPhase` must run in prepare, Maestro, verify order rather than as an unordered whole class. It refuses a nonempty initial financial wallet, emulator/debug/version mismatches and reuse of its evidence marker.

The first actual Maestro run fails on empty-account Save: the owning dialog's native hierarchy and original screenshot contain no error, while the global snackbar belongs behind that modal. No financial rows were created. The editor now keeps localized, saveable inline feedback using the existing category-editor pattern. Edits/retry clear the inline error; the existing global fallback stays available if a pending Save fails after Cancel/Back. `LedgerActionLayoutTest#dismissedAccountSaveStillShowsItsDelayedFailure` holds an owned database transaction, submits the blank account, dismisses the editor, releases the transaction and requires a visible failure; its fixture cleanup also requires the original full wallet fingerprint. The original [Maestro failure](evidence/acc01-accounts/maestro-01.xml) remains preserved.

Current Maestro02 passes1/1 in180s. All eight original English/dark and Arabic/light images are inspected at actual font1.0. Preparation and the independent native verifier each pass1/1. Four UI-created accounts retain123.45EGP cash,100.25EUR debit,−25USD credit debt and67.89EGP cash; exactly four balanced OPENING entries create no income/expense. The Euro account remains archived; both cash accounts were restored. The verifier reads the persisted production repository after Maestro, rather than trusting selectors alone. Its fixture is intentionally retained for subsequent feature work.

Installed debug SHA256 `ecb37f61a20d3082934dcc79e59d0902773dd61b7c1ee3f2a9673b421703e4c5` matches the frozen green03 APK and current source hashes. Consumer unsigned ARM137726125bytes/x86138910524bytes remain below150MB;11ELF/ZIP16KB and37 byte-identical native/model/license entries perABI pass. This is packaging evidence, not signed/minified runtime acceptance. SurfaceFlinger confirms NVIDIA RTX5060Ti graphics; speech is unchanged and unbenchmarked. The closed emulator has no crash-buffer entries and preserves its userdata. Independent review has no remaining scopedP1/P2.

Remaining boundaries: only the stated normal-font account modes are accepted; broader font/theme/TalkBack/keyboard checks stay with their own tickets. The short-lived global snackbar can duplicate inline guidance; retain this for the shared UX-01 audit. Signed25 update/recovery, ARM/16KB-kernel, speech, live Google and final release remain unverified.
