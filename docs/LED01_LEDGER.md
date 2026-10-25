# LED-01: Exact payments, transfers and repayments

Status: verified within the development25 debug emulator scope below, against main6827166. Original criteria remain balanced per-currency integer postings/exact FX, and own transfers/card repayments without duplicated income/expense or hidden fees.

- [x] Inspect Ledger.payment/transfer, repository commits, EntryEditor/TransferEditor, TransferAmounts, valuation and historical reports; reuse their existing paths.
- [x] Reproduce exact FX rounding failure with independent half-cent examples.
- [x] Verify the shared exact-fraction correction across core/native contracts.
- [x] Exercise income, expense, own transfer and cross-currency card repayment in the native emulator; inspect original English/Arabic images and independently verify exact postings/all prior rows.
- [x] Record acceptance, build identities and limits, then select LED-02.

## FX red01 and first correction

The unchanged implementation first rounds converted decimal amounts to20 places and then to integer minor units. An accepted rate1.99999999999999999999 makes one cent strictly greater than half a converted cent, but the intermediate decimal rounds it into an even tie and returns0 instead of1. A rate just above2 similarly moves3 cents below1.5. The same early conversion is used for combined wealth and historical income/spending.

Three added golden-value tests fail in FinanceTest:28 completed,25 pass/3 fail, zero errors/skips, build22s. Exact red XML/logs are retained in evidence/led01-ledger. A shared internal BigInteger fraction sum now reduces denominators and rounds once with HALF_EVEN at the final minor unit, preserving missing-rate and overflow behavior. All151 core tests pass in19s on the first correction. Additional sign/decimal-scale/cancellation/overflow and encrypted-repository payment/transfer/repayment cases are still being qualified. No dependency, schema, speech or runtime download is added. No Android/UI acceptance yet.

Native expected values are independent: six EGP/EUR/USD asset/liability payment cases each post income2537 and expense411 minor, net2126; explicit same-currency transfers debit212/credit205/fee7 and repayments debit503/credit500/fee3. A cross-currency repayment debits2770EGPminor (principal2750+fee20) and credits50USDminor, preserving both native amounts and per-currency clearing. Historical fees total930EGPminor using saved reference rates, unaffected by later quotes. Reference rates are not bank settlement prices.


## Green01 acceptance

The full build succeeds in174s with152 core and32 app JVM cases executed, zero failures/errors/skips, lint0errors24warnings and debug/test/R8 compile. The first three FX red failures stay retained; the fourth added test also verifies symmetric negative HALF_EVEN ties, differing positive/negative decimal scales, cancellation across Long limits and final overflow refusal. The shared helper uses standard BigInteger fractions reduced by GCD, so no intermediate decimal approximation determines the final cent. Stored amounts/rates, schema1, models and dependencies remain unchanged.

Current native44/44 pass in48.041s. The two added encrypted-repository cases verify income2537/expense411 across EGP/EUR/USD assets and liabilities with exact postings/evidence/reopen; own transfers, same-currency credit repayments and cross-currency actual settlement with explicit fees; historical fees930EGPminor remain fixed while current wealth revalues from6368820 to6998980 with a new quote. Native account amounts and prior entries remain unchanged by that quote. Self-transfer, mismatched native amounts, negative amounts, wrong fee currency and unknown accounts are refused with the full wallet fingerprint unchanged.

UI preparation passes1/1 in0.488s on the retained synthetic feature wallet. Actual Maestro English/dark passes1/1 in74s and Arabic/light1/1 in108s, with all twelve original captures inspected. The user records income25.37EGP, expense4.11EGP, own transfer2.12 including0.07fee, and card repayment27.70EGP including0.20fee with actual0.50USD received. The Arabic report shows income25.37, expenses4.38 and difference20.99EGP, proving principal was not counted as another expense or income. Exact final native readback passes1/1 in0.414s: four added entries only, all expected posting sets/native balance deltas and saved quote references, unchanged prior accounts/entries/documents after guarded restoration of just the language/theme fixture rows. Final balances are114.89EGP cash,69.94EGP destination and-24.50USD credit. No clear/import/reset is used.

[acceptance-01.json](evidence/led01-ledger/acceptance-01.json), [green-pins-01.json](evidence/led01-ledger/green-pins-01.json), [test-green-pins-02.json](evidence/led01-ledger/test-green-pins-02.json) and [runtime-pins-01.json](evidence/led01-ledger/runtime-pins-01.json) bind exact sources, reports, binaries and originals. Installed debug SHA2568039587323e4c0d7e25262e5e440e5cc54c5dedced3e6cf53f552ac582efa8ee matches the frozen APK. Unsigned consumer ARM137742509/x86138926908bytes remain under150MB;11ELF-perABI/ZIP16KB and37 unchanged native/model/license payload entries perABI pass. Internal debug179736558bytes is not a consumer deliverable. Actual runtime is API36/x86/4096-byte pages/font1.0/NVIDIA RTX5060Ti graphics; the retained crash buffer is empty and shutdown preserves the wallet.

Read-only review finds no scoped P1/P2 in the arithmetic, matrices or final posting verifier. Repeated source-account names in the transfer record and persisted English transfer/audit prefixes remain the existing UX-01/L10N-01 scope. Large ten-year report performance, full fonts/TalkBack, signed25 update/recovery, ARM/16KB-kernel runtime, speech and live Google/final gates are unverified. This accepts the small ticket only; LED-02 is next.
