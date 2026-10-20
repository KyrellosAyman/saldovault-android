# SaldoVault implementation contract

- The approved product specification is Money_Management_Product_and_System_Design.pdf, design 3.3, with subsequent user instructions taking precedence.
- Implement a real native Android application. Do not package the HTML simulation as an APK or present demo rates/transcripts as real integration results.
- Keep the stable package `com.saldovault.app`, SemVer names, monotonically increasing version codes and encrypted data migrations. No destructive migration or signing key reset.
- Money is integer minor units; rate calculation is decimal/rational. Validate balanced postings per currency and distinguish current wealth valuation from historical cashflow rates.
- Preserve overdue/partial installment history, native account currencies, originals/evidence, and backup portability to a clean device.
- No paid API, cloud speech/NLU fallback, raw financial-data telemetry or bank payment initiation.
- Every meaningful change needs appropriate tests. Record implemented, tested and blocked independently in docs/RELEASE_GATES.md. Unverified real-device/OAuth/audio results remain unverified.
- Do not distribute an APK until all mandatory release gates pass. Development commits and internal test APKs are permitted.
- Signing/recovery secrets and real financial data never enter Git or test fixtures.
