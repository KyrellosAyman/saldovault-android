# Development 27 recovery and wallet performance

1 December 2026. Source `b5595af9115f39cf9ae50e10b7221b54393530e5`. Android package `com.saldovault.app`, code 27, version `0.1.0-dev.27`. The database schema, financial postings, and released signing identity are preserved. [Development 28](DEV28_VERIFICATION.md) follows this internal candidate.

## Implemented

- The backup page generates a 256-bit recovery key and requires the user to confirm the complete key. The dialog protects the displayed key from screen capture and flags clipboard copies as sensitive. New exports, manual Drive backups, and newly enabled schedules require a recovery key. Old copies and existing scheduled secrets retain compatibility. To switch an existing schedule to the new key, save and verify it, then enable the schedule again.
- `SVBK0003` wraps a fresh AES-256 data key for each snapshot. The wrapping key follows the [HKDF-SHA-256 standard](https://www.rfc-editor.org/rfc/rfc5869.html), using a random salt and the context string `SaldoVault backup v3 key wrap`. The format uses [AES-GCM authenticated encryption](https://csrc.nist.gov/pubs/sp/800/38/d/final) for both the wrapped key and every frame. The existing v1 and v2 readers accept their original secrets. The encrypted ZIP payload, reference validation, and atomic wallet replacement remain shared.
- Exact balance verification aggregates bounded SQLite integer chunks when writing. It combines the chunks with arbitrary-precision arithmetic before checking the signed minor-unit range. Ledger reads group postings in one pass while preserving the existing entry and posting order. Accounts and documents remain observable independently. Records selection and totals run off the UI thread and update only for the current filters.
- SMS capture reads enabled sender rules directly. Learning checks query only entries referenced by active decisions. Transfer confirmation reads candidate transfers in the date window and keeps the existing exact duplicate and reversal checks.

## Archive format

| Bytes | Field |
| --- | --- |
| 0–7 | ASCII `SVBK0003` |
| 8–39 | 32-byte HKDF salt |
| 40–51 | 12-byte key-wrap IV |
| 52–59 | 8-byte frame IV prefix |
| 60–107 | AES-GCM ciphertext of the 32-byte data key plus a 16-byte tag |
| 108 onward | Authenticated data frames and a mandatory authenticated empty terminal frame |

Key wrapping authenticates bytes 0–59. Frame metadata consists of the big-endian 32-bit frame index, the 32-bit plaintext size, and the terminal flag. The frame IV appends the index to the frame IV prefix. Frame authentication covers the entire header and the frame metadata. Restore validates the authenticated terminal and rejects trailing data before replacing the wallet.

## Verification

| Scope | Evidence |
| --- | --- |
| Hosted Kotlin and JDK 17 | 315 JUnit tests passed, including v3 random data keys, wrong secret, tampering, missing terminal, and older framing. |
| Independent format interoperability | Kotlin and Python cryptography each opened an archive written by the other. Both recovered the same 160,000 bytes across three data frames and authenticated the terminal frame. |
| Host SQLite arithmetic | Exact agreement with individual-row integer sums across 110,001 regular postings, 13,001 full-range postings including a negative rowid, and an absent account. |
| Full Android | [The exact-source JVM and lint step passed](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46526407225). The release-branch job was superseded before the full Android run. |
| Offline Drive and accessibility | [83 checks passed](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46527385803). They cover offline speech, mocked Drive and scheduling, generated-key upload recovery across processes, and English/Arabic layout and touch checks at 140% font scale including landscape. |
| Large-wallet UI | [The native journey](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46526901780) verified seeding all 110,001 entries and exact starting cash, then timed out after 90 seconds waiting for the dashboard balance control. The trace has no UI tree at timeout. Search, reporting and posting did not run. |
| Signed packaging | [Private staged APK inputs](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46526452372) passed checksum, size and ABI checks. Both outputs use the pinned owner certificate and satisfy the 16 KB APK layout checks. |
| Exact signed runtime and restore | Fresh install and a cold restart with the same encrypted wallet key passed on [Android 9](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46529324977/job/142238751786) and [Android 16 using 16,384-byte pages](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46529324977/job/142238752259), both x86_64. [Signed independent recovery](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46529326804) restored a legacy synthetic archive through Android's document picker with EUR 975, sealed original audio and the destination wallet key intact. |
| Exact signed upgrade | The [direct dev.26-to-dev.27 update](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46530336018) kept the existing installation identity, wrapped key and exact EGP 1,111.11 balance after a cold restart. The [earlier v24-seeded driver](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46529324977/job/142238752208) stayed in the v24 account type dialog before it could install either newer version. |

| Owner Test APK | Bytes | SHA-256 |
| --- | ---: | --- |
| ARM64 | 138,233,964 | `20ff4630ac80f6125161da96cf67d2bdf192f543374a20ede5fb78b14031a642` |
| x86_64 | 139,417,675 | `8bc2ccba347248fe9681cfa7753bc3a40162a76baa25345a7eb17556f2401b5a` |

## Final acceptance

Scope physical testing to the signed ARM64 build and a synthetic wallet. Keep the old recovery secret alongside the new key while there are older backups in use. Check actual install/update, SMS permission and receipt, native accessibility with TalkBack and an external keyboard, and bilingual and long-running voice on a representative phone. Exercise live Google Drive consent, backup, independent restore, account changes and revocation using a separate test account. See [mandatory release gates](RELEASE_GATES.md) and the [feature register](../features_progress.html).
