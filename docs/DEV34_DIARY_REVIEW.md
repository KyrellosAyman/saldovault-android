# Development 34 — offline diary transaction review

5 December 2026. Owner feedback confirms the existing large recognizer transcribes the owner's speech satisfactorily. This change focuses on extracting and reviewing transactions after transcription.

## Behavior

- Named active funding accounts and existing categories take precedence. A missing account or expense purpose can be suggested by its spoken name and created in the review without discarding the draft.
- The draft keeps the explicit amount/currency, original source, individual payment date, intent and any missing fields. Invalid numbers, unsupported currencies, uncertain intent, conflicting categories and ambiguous account directions require review.
- Account creation requires an explicit type and currency; opening balance defaults to zero and can be reviewed. The new entity becomes selectable immediately. Category creation preserves its identity and lookup name.
- A finalized source and an explicit confirmation remain necessary before posting. Ledger posts use integer minor units, existing atomic repository transactions, stable idempotency and duplicate-payment decisions.
- Existing SMS template parsing retains its established path. The package, schema and pinned native recognition runtime remain compatible with prior wallets.

## Final candidate build evidence

All ten modified source and test files in commit `636dac418449c2a255202caab2d5adeb25ec331f` were individually compared with their local Git blob hashes and matched. The QA build uses the same source files, with the verified previous native speech binaries and Android SDK Build Tools 36. All ten native library hashes per ABI are unchanged and ZIP integrity, package identity and 16 KB alignment passed.

| Check | Result |
| --- | --- |
| Core JVM | 332 passed, zero failed/errors/skipped |
| App JVM | 73 passed, zero failed/errors/skipped |
| Debug and instrumentation build | Passed |
| Minified release build, full lint | Passed; zero errors, 44 warnings, 2 hints |
| Final focused Android device regression | 17/17 passed across six invocations |
| Owner signing | Approved, existing signing file unavailable |
| Physical owner acceptance | Open |

Final SHA-256 identities:

- x86_64 debug APK: `c4484bde56ca65c45d5e1a2923fa6e74ee45505153fe652cfca8cf1c05464e70`
- Android instrumentation APK: `bf7de43bb7411fa046c77af0276ecf2faf43d1963777f5c6f7469ad213a7a0ff`
- ARM64 unsigned release: 141,748,069 bytes, `9a7ca2033f5f74275ecdf5b0d01b0c5ad56fc04f1a57530ea9fb5da583db27de`
- x86_64 unsigned release: 151,587,225 bytes, `2c749c3b9143c1c1742549701d5c02190c486e83078e31cbc1895f34dc28247b`

The earlier unsigned packages are superseded.

### Final Android run

Android 9 x86_64, disposable four-core software emulator. A previous two-core emulator stalled during installation. The recovered four-core device successfully installed both exact APKs and reported a status code of 0 for all 17 started tests. Each invocation returned a completed JUnit OK summary and no failure or timeout.

| Selected device class/method | Passed | Seconds |
| --- | ---: | ---: |
| PaymentEvidenceTest.diaryRelativeDateUsesCairoAndFutureDateStaysInReview | 1 | 21.833 |
| DiaryDraftIntegrationTest (complete class) | 4 | 75.477 |
| DiaryReviewJourneyTest (complete class) | 1 | 93.301 |
| ConfirmTransferTest (complete class) | 9 | 136.588 |
| LedgerUndoTest.merchantCorrectionsStayScopedAndArchivedChoicesRemainReviewable | 1 | 47.772 |
| LedgerUndoTest.linkingReviewLearnsItsChoiceWithoutRepostingAndUndoRetiresIt | 1 | 34.384 |
| Total | 17 | |

The earlier unfiltered LedgerUndoTest and PaymentEvidenceTest runs did not complete within their per-class budget. The latter's one observed date assertion failed on the superseded candidate; the final exact test passed. The final selected run has no failed or incomplete cases. The broader product acceptance gates retain their recorded scope.

All recognition, transaction parsing and creation functions are local. The owner approved signing Dev.34 using the existing certificate, but its private signer was not available in this isolated workspace. The unsigned artifact remains a signing candidate. Original certificate verification, signed delivery and physical owner acceptance remain pending.

## Mixed-language date correction

The earlier Android PaymentEvidenceTest invocation reached a failure in diaryRelativeDateUsesCairoAndFutureDateStaysInReview: expected Cairo yesterday (2026-12-04) but observed today (2026-12-05). The lead-in date was split away by a verb boundary. The new diary-only contextual split keeps Arabic or English date prefixes with the following payment, and recognizes conjunction-plus-date boundaries for distinct payments. Tests cover Arabic and English yesterday, an explicit calendar date, tomorrow requiring review and two payments on different dates. All 332 core tests passed against the corrected source. The original payment-evidence invocation reached its execution bound and was incomplete, with that observed date assertion failure. The final date-corrected APK and the exact failing Android regression subsequently passed; see the final verification table.

## Final compatibility refinement

The established service accepted older transfer drafts lacking an evidence reference. Preserve that internal legacy path only when a current expected payload has not been supplied. Current Review confirmations, creation actions and non-transfer confirmation continue requiring their source. A new Android test exercises both paths. The older candidate's APK identities and device results below are retained for that build's scope; the refined candidate subsequently passed the final device transfer checks and supersedes those unsigned packages.

The earlier unfiltered LedgerUndoTest invocation reached the seven-minute limit after 14 progress markers. It did not emit a completed test-class summary or any assertion failure before the limit. The earlier PaymentEvidenceTest invocation was incomplete with the date failure recorded above; the final focused date and ledger cases passed.

## Verification of the preceding candidate

The frozen production inputs use the verified Dev.32 native libraries from the prior official build archive and the same pinned speech assets. The QA build reused those native binaries and SDK 36 build tools, independent of the unavailable hosted CI. All ten native library hashes for each ABI matched. No paid ASR or AI service was introduced.

| Check | Result |
| --- | --- |
| Core test inventory using the latest parser and JUnit 4.13.2 | 331 passed |
| New diary test methods within that count | 12 passed |
| Android application JVM tests | 73 passed |
| Android debug and instrumentation build | Passed |
| New Android encrypted database integration tests | 3 passed, 69.514 seconds |
| New Compose Review inbox journey | 1 passed, 110.122 seconds |
| Minified release build and full lint | Passed; zero errors, 42 warnings, 2 hints |
| Existing ledger and payment evidence regressions | Running |
| Owner certificate signing | Owner approved; signer unavailable in current workspace |
| Physical Samsung acceptance | Open |

### Candidate identities

- Debug x86_64 APK SHA-256: `f8943563604e57d465f427ccef98a1745c8c01194cccfb36091724f7f61b0364`.
- Corrected instrumentation APK SHA-256: `290203d7e719761458f6455c64364a14fbd6af9507cb33cb126721727922233d`.
- ARM64 unsigned release: 141,748,069 bytes, SHA-256 `3eb9dffe070885b787afde6570c0ef439da7e6b2ed65c73ce76e1f280f4a6286`. Package `com.saldovault.app`, version code 34, version name `0.1.0-dev.34`, 16 KB ZIP alignment and ZIP integrity pass.
- x86_64 unsigned release: 151,587,225 bytes, SHA-256 `39c932a1057c450a31000c11aa650a8b61e0bd90322ad6d9c4c032693e6ad7f3`.

The initial UI run reached the exact ledger postings but failed a test assertion that omitted the expense posting's category metadata. The test expectations were corrected to assert the originating category account identifier as well as its amount, currency and account. The rerun passed both the three database tests and the actual UI journey. The application sources did not change between these runs.

Two earlier Gradle attempts compiled the parser before the corresponding regression updates were copied. The merchant and purpose-before-amount regressions each failed once against stale compiled code. Both pass in the latest independent core run. A synchronized Gradle rerun subsequently passed all 331 core and 73 app JVM tests. No production release or arbitrary speech-to-transaction accuracy guarantee is claimed.

Existing independent speech benchmarks and other release gates remain recorded in RELEASE_GATES.md.
