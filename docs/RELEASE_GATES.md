# Release gates — APK withheld

This is a development implementation, version 0.1.0-dev.1, version code 1. It is not a complete or released product. A compiled APK and passing domain tests do not establish end-to-end correctness.

| Requirement | Implementation | Evidence | Release state |
| --- | --- | --- | --- |
| Persistent ledger, assets, credit cards, refunds, transfers | Exact minor-unit double-entry core; Room + SQLCipher; immutable reversal; split purchase and reconciliation UI | Core tests pass; encrypted DB restart/restore instrumentation written, device execution pending | Open |
| EGP/EUR/USD, daily FX, historical reports | Native balances; daily workers; complete reference-rate snapshots; provider revisions cannot rewrite original snapshots; explicit missing/stale rate labels | Core FX tests pass; real public API response retained; Android worker/offline and revision instrumentation pending | Open |
| Recurring bills and mortgage | Day/week/month/year/nth-weekday patterns; seven-day shortfall notices; prior commitments; actual principal/interest/fees; partial/overdue; linked debt principal; correction audit | Core recurrence/payment tests pass; mortgage/correction/idempotence device tests written, not yet executed | Open |
| English/Arabic, RTL, Black Gold/Porcelain | Native Compose; bundled Manrope/Noto Sans Arabic; explicit text/radio/dialog colors; privacy lock | UI tests written; real screenshots, large text, TalkBack, real-device permission/lock review pending | Open |
| Categories, icons, aliases and learning | Create/edit category, choose icon/accent, bilingual names, aliases, exact correction learning | Resolver tests pass; CRUD/Arabic UI device review pending | Open |
| Read-only financial SMS and automation | Exact enabled senders; mapped card suffixes; review default; optional user-approved structural bank templates; read-only history import; provenance and duplicate guard | Synthetic parser/template tests pass; receiver/permission/device fixture tests pending; bank corpus not supplied | Open |
| Long mixed-language voice | Pinned whisper.cpp; verified multilingual model download; encrypted eight-second overlapping audio windows; atomic transcript/draft commit; interruption/resume UI | Host English sample succeeds; model SHA-256 matches. Arabic/code-switch accuracy, Android engine, microphone interruption and 5/30/60/120-minute performance are NOT verified | Open |
| Intelligent natural-language capture | English/Egyptian/standard Arabic digits and number words, boundaries, amounts, methods, category aliases; uncertain parses remain in Review | Guarded parser tests pass. Broad semantic entity linking/optional local language model and held-out accuracy target remain incomplete | Open |
| Encrypted backup and Google Drive | Portable AES-GCM/PBKDF2; logical backup validation; narrow drive.file OAuth; verified upload/download; daily/N-day/weekly/monthly schedules; delayed-run cadence preserved | Crypto/cadence tests pass; OAuth app/client not registered; real upload/download, background schedule, account revoke and clean-device recovery pending | Open |
| Audio backup and retention | Transcripts included; original audio explicitly excluded from current backup format | Portable optional original-audio backup, retention controls and large resumable upload are not implemented | Open |
| Budgets, goals, reports and exports | Monthly overall budget, labelled goal allocation, category chart, ledger CSV | Core export tests pass. Category/account budget scoping, linked goal funding edits, complete drill-down filters, CSV import and print report remain incomplete | Open |
| Versioning, signing and migrations | Local Git, pinned Gradle wrapper and dependencies, schema 1 exported; stable package ID; no destructive fallback | ARM64/x86_64 internal test APKs compile; every packaged native library passes 16 KB ELF alignment. Owned release signer, same-signature version upgrade and future schema migration tests pending | Open |

## Current test evidence

- 72 JVM core tests: 0 failures, 0 errors, 0 skipped. See `evidence/core-tests/`.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` and `:app:lintDebug` pass. Lint has zero errors and four non-blocking warnings (two Compose version notices, KAPT and optional KTX style).
- Real reference-rate HTTPS request returns EGP/EUR/USD; public response and retrieval time are retained. This is not proof of the Android worker or offline behavior.
- Whisper multilingual base model hash/size verified. An English sample transcribes successfully on the build host. Host timing is not phone performance or Arabic accuracy evidence.
- Android 35 software emulator boots without KVM, but system services crash/time out during APK installation. Restarted with a larger system timeout multiplier and smaller display; no app instrumentation success is claimed yet.

## Prerequisites before a release decision

An authorized Google Android OAuth client must be registered for `com.saldovault.app` and the owned signing certificate; real Drive consent/account testing is required. Long real Arabic/English/code-switch recordings and sanitized bank-message fixtures must be tested on representative Android hardware. No paid inference or cloud speech fallback is used to conceal these gaps. Release remains withheld until all mandatory gates close.
