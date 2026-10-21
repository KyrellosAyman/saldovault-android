# Change log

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
