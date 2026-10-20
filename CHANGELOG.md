# Change log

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
