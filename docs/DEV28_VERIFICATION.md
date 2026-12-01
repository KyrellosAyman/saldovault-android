# Development 28 startup and funding checks

1 December 2026. Exact app source `e308cb0ba8543bc738240d209402f9117236f57c`. Android package `com.saldovault.app`, version code 28 and version name `0.1.0-dev.28`. This candidate carries forward the [recovery key and exact ledger changes in Development 27](DEV27_VERIFICATION.md).

## Implementation

- The due worker reads only the audio retention preference and the recurring-payment metadata it needs. It no longer loads complete wallet snapshots to prune audio, prepare eligible occurrences or recalculate funding notices.
- Funding reads only the exact balances of accounts with unpaid installments. Dated sums include postings at or before the evaluation instant, with the same currency, chronological commitments and warning rules as the screen. Orphaned or resolved notices still go through cleanup. Cancellation propagates to WorkManager.
- The dashboard calculates monthly cash flow off the main thread and ties visible charts to the current wallet, month and currency. Its licensing screen now describes the speech models as bundled in the APK.
- The large-wallet fixture asserts the original ledger digest and exact money after one UI purchase. The follow-up preserves the native view tree and Android crash log if a stage fails. The dev.27 dashboard timeout remains recorded separately.

## Verification

| Scope | Evidence |
| --- | --- |
| Hosted SQLite arithmetic | The exact dated query matches arbitrary-precision reference sums in 24 cases across 110,001 signed postings, including equality at the cutoff, extreme amounts and an absent account. |
| Full Android | [The regression](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46531612238) passed 315 core tests, 73 app JVM tests, all eight funding cases and the v24 upgrade. Lint had zero errors, 46 warnings and two hints. The Arabic key fixture did not reach the expected inline message, and the fresh-install recovery guard observed a concurrent destination change and refused replacement. The successor explicitly settles the keyboard and initialises the isolated recovery destination offline before confirming. |
| Full native large-wallet journey | [The Android 15 x86_64 journey passed](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46531691344). It opened 110,001 entries, found the expected transaction, calculated the exact report, and saved one EGP 1.23 payment with the original ledger digest intact. The measured launch to visible balance was 61.284 seconds, search 7.506 seconds, report 6.336 seconds, and save to visible balance 60.277 seconds. These remaining delays motivated the paged ledger candidate. |
| Isolated ledger reads and writes | At 110,001 entries the full snapshot took 36.578 seconds and the old Room relation took 11.820 seconds for entries alone on the same regression runner. Five exact writes took 364–376 ms each. The visible update still waited for a new full read. |
| Offline and accessibility | [The first run](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46531752801) passed all 78 mocked Drive and speech checks and four accessibility cases. One enlarged-calendar check reported focus before the date was visible. The [same-source rerun](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46535222411) passed all 83 cases, including the date becoming visible through normal automatic scrolling. |
| Minified packaging | [Exact ABI staging](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46531687009) passed. Both owner-signed outputs pass the consumer package, ABI, size, native alignment, model integrity and certificate checks. |
| Exact signed update | [The owner-signed dev.26-to-dev.28 run](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46534571705/job/142257005012) verified the EGP 1,111.11 balance before and after the update and again after a cold start. Android installation identity and the wrapped database key matched. |
| Exact signed Android 9 | [Clean startup and a cold start with the same wallet key](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46534571705/job/142257005405) passed. |
| Exact signed Android 16 with 16 KB pages | [The fresh retry](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46534571705/job/142260122840) passed encrypted startup and cold reopen. The preceding emulator suffered a system process failure before it installed the app. |
| Exact signed independent recovery | [The signed document-picker run](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46535557879) restored EUR 975 and sealed original audio, while retaining the destination installation's wrapped database key. |

| Owner Test APK | Bytes | SHA-256 |
| --- | ---: | --- |
| ARM64 | 138,233,964 | `d92794436c3ed93cc0c6fd589f44e8c25c7f81ab39179ab82305360d68c8571d` |
| x86_64 | 139,417,675 | `0aa638579c3c1a1b79fa7c20697bea5a86feff6dc7fe64a53fd39bbe09d6305b` |

## Physical acceptance

Use the owner-signed ARM64 Test APK with a synthetic wallet on the Samsung. Verify an in-place update, the SMS permission and actual receipt flow, English and Egyptian Arabic speech including interruption and longer sessions, and native TalkBack behavior. Run live Drive consent, upload, restore and revocation using a separate Google test account. Track all open conditions in [release gates](RELEASE_GATES.md).
