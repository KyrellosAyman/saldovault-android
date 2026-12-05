# SaldoVault implementation contract

- The approved product specification is Money_Management_Product_and_System_Design.pdf, design 3.3, with subsequent user instructions taking precedence.
- Implement a real native Android application. Do not package the HTML simulation as an APK or present demo rates/transcripts as real integration results.
- Keep the stable package `com.saldovault.app`, SemVer names, monotonically increasing version codes and encrypted data migrations. The owner explicitly authorized a one-time new signing identity for Dev.34 on 5 December 2026, accepting that a clean install is required. Preserve V2 for all subsequent updates; no further signing key reset or destructive migration.
- Money is integer minor units; rate calculation is decimal/rational. Validate balanced postings per currency and distinguish current wealth valuation from historical cashflow rates.
- Preserve overdue/partial installment history, native account currencies, originals/evidence, and backup portability to a clean device.
- No paid API, cloud speech/NLU fallback, raw financial-data telemetry or bank payment initiation.
- Every meaningful change needs appropriate tests. Record implemented, tested and blocked independently in docs/RELEASE_GATES.md. Unverified real-device/OAuth/audio results remain unverified.
- Final release requires all mandatory gates to pass. On 21 October 2026 the owner explicitly approved labelled test APK delivery for their own phone testing; keep its limitations clear and never call it a completed release. Development commits and internal test APKs are permitted.
- Signing/recovery secrets and real financial data never enter Git or test fixtures.
- Keep `features_progress.html` synchronized when ticket evidence or blockers change. Follow `docs/FEATURE_PROGRESS.md`; scoped historical passes must retain their build identities.
