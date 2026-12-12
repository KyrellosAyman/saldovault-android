# SaldoVault implementation contract

- The approved product specification is Money_Management_Product_and_System_Design.pdf, design 3.3, with subsequent user instructions taking precedence.
- Implement a real native Android application. Do not package the HTML simulation as an APK or present demo rates/transcripts as real integration results.
- Keep the stable package `com.saldovault.app`, SemVer names, monotonically increasing version codes and encrypted data migrations. No destructive migration or signing key reset.
- Money is integer minor units; rate calculation is decimal/rational. Validate balanced postings per currency and distinguish current wealth valuation from historical cashflow rates.
- Preserve overdue/partial installment history, native account currencies, originals/evidence, and backup portability to a clean device.
- No paid API, cloud speech/NLU fallback, raw financial-data telemetry or bank payment initiation.
- Every meaningful change needs appropriate tests. Record implemented, tested and blocked independently in docs/RELEASE_GATES.md. Unverified real-device/OAuth/audio results remain unverified.
- Final release requires all mandatory gates to pass. On 21 October 2026 the owner explicitly approved labelled test APK delivery for their own phone testing; keep its limitations clear and never call it a completed release. Development commits and internal test APKs are permitted.
- Signing/recovery secrets and real financial data never enter Git or test fixtures.
- Keep `features_progress.html` synchronized when ticket evidence or blockers change. Follow `docs/FEATURE_PROGRESS.md`; scoped historical passes must retain their build identities.

## Default owner-test delivery

- Push versioned candidates to `release/dev<number>-<slug>` with matching version code and `0.1.0-dev.<number>`. Start from the latest released Android source, retaining the Android checks and verified ARM64 artifact step.
- Automatically publish the V2-signed owner-test prerelease and three verified deltas after all Android checks pass. Use the trusted default-branch publisher. If unattended signing is unavailable, run the same publisher in the existing signing Codespace. Never publish from a fork, replace an existing tag, sign untested bytes, or skip a failed gate. Verify and return the download link.
- This standing instruction covers development prereleases. Production still requires all release gates.
