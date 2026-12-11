# Change log

## 0.1.0-dev.42 — holdings and backup owner-test candidate

- English-digit comma grouping without changing saved precision.
- Automatically refreshed gold spot estimates, karat selection, manually recorded sale proceeds, transaction history and confirmed deletion.
- Explicit Google account selection, private folder reuse/creation, keyless Drive backups and Android file/folder picker fallback. Legacy encrypted recovery stays available.
- [Scope and verification](docs/DEV42_GOLD_AND_BACKUP.md).

## 0.1.0-dev.41 — GitHub delta update candidate

- Automatic checks, in-app download and verification, optional unmetered pre-download, bilingual update UI and user-confirmed installation.
- Exact signed APK deltas with full APK fallback and public release automation. No wallet schema or signer changes. [Verification](docs/DEV41_GITHUB_UPDATES.md).

## 0.1.0-dev.40 — ledger organization candidate

- Grouped accounts and archives, assets/liabilities/net-worth overview, gold estimate details, and card statement balances.
- Daily/weekly totals, configurable financial periods, income and expense category breakdown, and organized ledger preferences.
- Existing encrypted schema, native currencies, package and V2 signing retained. See [verification](docs/DEV40_LEDGER_EXPERIENCE.md).

## 0.1.0-dev.37 — continuous voice transcription candidate

- 7 December 2026. Dev.37 candidate implements one durable ordered live/final voice decoder, automatic completion on stop/timeout, unique-sample progress and foreground background processing. Prior Dev.36 evidence remains scoped. Build, runtime, speed, signing and physical-device gates are pending; see docs/DEV37_CONTINUOUS_VOICE.md.

## 0.1.0-dev.34 — internal transaction-review candidate

- Resolve spoken amounts, currencies, named funding accounts, multiple expenses, refunds and explicit transfers in Arabic and English.
- Suggest and create missing accounts/categories from draft review, then select the saved entity automatically. Preserve the original evidence and require transaction confirmation. Block unintended currency changes and duplicate confirmation.
- Speech runtime and application identity retain their previous configuration. See [current verification](docs/DEV34_DIARY_REVIEW.md).

## 0.1.0-dev.31 — owner test candidate

- Choose Automatic, Arabic or English for a saved voice note, independently of the app language. Automatic handles mixed notes. Keep the choice when resuming transcription.
- Handle short audio and digital silence without changing the encrypted original. Improve Arabic amount and currency parsing and retain mandatory transaction review.
- See [voice recognition measurements and remaining accuracy gates](docs/DEV31_VOICE_ACCURACY.md).

## 0.1.0-dev.30 — owner test candidate

- Add Google Drive sign-in and backups to Settings. Keep encrypted file export and restore accessible when amounts are hidden and guide the first export through recovery-key confirmation.
- Record voice notes with a live waveform and timer, a two-minute limit, and encrypted playback or discard before optional offline transcription.
- Keep the existing application identity and signing certificate. See [development 30 verification](docs/DEV30_PHONE_FEEDBACK.md).

## 0.1.0-dev.29 — owner test candidate

- Read large encrypted wallets in smaller database pages. Refresh the open journal from newly committed entries and re-read the wallet after a restore, including when the two wallets have the same number of entries.
- Check releases using a synthetic 110,001-entry wallet, a mocked Drive service and permission and accessibility scenarios. See [Development 29 verification](docs/DEV29_VERIFICATION.md).

## 0.1.0-dev.28 — owner test candidate

- Cut full-wallet reads from the due worker. Check dated installment balances and resolve warnings without reloading the journal.
- Run the home cash-flow calculation off the main thread. Use only the results for the current wallet, month and currency. See [Development 28 verification](docs/DEV28_VERIFICATION.md).

## 0.1.0-dev.27 — internal candidate

- Generate and verify a recovery key before creating a new local or Drive backup. Older backups still open with their original secrets. Existing schedules keep their saved secret until re-enabled with a new key.
- Improve large-wallet reads, exact balance checks and transaction filtering. Capture looks up only the sender rules, learned entries and recent transfers it needs.
- Keep the stable Android package, database schema and owner certificate. See [Development 27 verification](docs/DEV27_VERIFICATION.md) for test evidence and remaining production acceptance.

## 0.1.0-dev.15 — experimental speech test build

- Include the compact model in the app, with no extra download and mandatory voice-draft review, as introduced in the internal development14 checkpoint.
- Mark saved-audio processing busy before loading/transcribing, so recording/playback controls reflect the actual operation from the start.
- Keep the original wallet format and signer. Current validation and remaining gates are in DEV15_VALIDATION.md.

## 0.1.0-dev.14 — experimental speech test build

- Include compact multilingual speech in the APK, with pinned checksum verification and direct native asset loading. Remove the large model selector and in-app download step.
- Keep every voice transaction in Review until explicit confirmation, including words matching an approved SMS template. Preserve existing recordings, wallet data and legacy preferences.
- Label speech experimental in English and Arabic. Accuracy, speed and hardware limitations remain explicit in DEV14_VALIDATION.md and SMALL_SPEECH_REVIEW.md.

## 0.1.0-dev.13 — test build

- Keep compact navigation labels centered at enlarged fonts and use matching gold selection colors. Localize picker, backup and lock failure messages. Disable Stop for inactive voice sessions and remove unmeasured model-quality claims.
- Support Windows signing/inspection executable names and normalize the generated native Ninja path while retaining the pinned toolchains and owner signer. Package and database schema stay unchanged.
- Add explicit synthetic-emulator permission, recreation, account-token and native screenshot checks. Retain failed runs and separate native keyboard animation settling from application behavior.
- Give Settings switches a labelled whole-row action, improve disabled voice-control contrast and group audio retention in expandable help. Refuse signing over an existing APK output.
- Evaluate smaller speech models against pinned public English, Arabic and mixed-language clips. Their measured limitations and the new bundled-app size target are recorded in docs/SMALL_SPEECH_REVIEW.md; the production recognizer has not been replaced.
- See docs/DEV13_VALIDATION.md for exact current APK and test identities. Native OAuth/live Drive, recoverable model download, cross-process upload recovery, bilingual/long-session/hardware and other release gates remain open.

## 0.1.0-dev.11 — unreleased

- Keep forms, navigation and recovery actions above the software keyboard. Request native password input without autocorrection and dismiss single-line keyboards with Done.
- Preserve unlocked page/input state across file-picker returns while retaining enabled app-lock protection from development 10.
- Built the minified candidate with the existing owner signer; no package, database schema or signing-key reset.
- 151 JVM checks pass. All 53 selected Android cases have passing results across runs; the normal 52-case run retains one budget timeout, followed by passing isolated and four-case-sequence repeats with the original timeout. Physical voice/SMS, native Drive and the other mandatory gates remain open. See docs/DEV11_VALIDATION.md and docs/RELEASE_GATES.md.

## 0.1.0-dev.3 — unreleased

- Added a searchable native Lucide icon catalog, metadata-stripped personal category images, category parents and notes, and portable encrypted image storage.
- Added explicit transaction CSV templates, preview/validation, atomic import, repeat-file idempotence and duplicate-payment acknowledgement.
- Added historical report filters, category drill-down, monthly trends and native PDF printing with Arabic shaping and pagination.
- Added authenticated bounded-memory backup framing, optional portable original audio, immediate destination-key sealing on restore, resumable Drive transfer, full list pagination and opt-in retention tiers.
- Added encrypted original-audio playback, finished-audio retention and full diary/transcript paging. Debug native inference now retains symbols with optimization enabled.
- Added core corruption/truncation/retention/import/category checks and Android portable-feature/UI tests. New Android tests remain unverified until their execution completes; check RELEASE_GATES.md for actual results.

## 0.1.0-dev.2 — unreleased

- Completed the Black Gold/Porcelain native palette, neutral dialog surfaces, visible currency radio selectors, five date tabs and income/expense colors; added contrast regression checks.
- Preserved editor input and stable save identities across recomposition/rotation; close forms only after successful validation/storage.
- Added evidence linking across SMS, voice/manual entries, transfers and whole installment settlements. Similar payments need an explicit link or separate-payment decision. Mortgage allocation undo retains a previously matched bank debit.
- Guarded declined/pending purchases, card credits, refund direction and signed template shapes. Added Cairo-relative dates and exclusion of date/reference numbers from amounts.
- Added monthly account/category budgets and editable goals backed by unallocated native account savings; retained historical FX in scoped reports.
- Added Accurate/Turbo and Balanced speech profiles, verified downloads, ARM Vulkan build support and bounded JNI exception handling. Arabic host samples improved with the larger model; mixed-language/phone performance gates remain open.
- Improved selective database reads for capture/audio work and secret cleanup on failed restore. Retained explicit original-audio exclusion in the current portable backup format.
- Added encrypted persistence, native UI, same-debug-signer upgrade and financial-evidence integration tests. See the evidence register for actual completed runs and incomplete attempts.

## 0.1.0-dev.1 — unreleased

Native Kotlin/Compose implementation of the approved money-management design. Exact accounting and FX; encrypted persistent storage; bilingual screens and categories; recurring installment tracking; read-only message capture with approved-template automation; local speech capture/transcription; portable encrypted backup and Drive scheduling adapters. Added core tests, Android instrumentation tests, pinned wrapper, schema export and release evidence. All remaining work and external tests are tracked in docs/RELEASE_GATES.md. No APK release tag or release signing key exists.
