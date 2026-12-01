# Development 29 paged ledger checks

Source `1c8997092cf3fef6da3f4936ca2fd89fd3a9d815`. Android package `com.saldovault.app`, code 29, version name `0.1.0-dev.29`. [Development 28](DEV28_VERIFICATION.md) passed the functional large-wallet journey. Its measured delays were 61.284 seconds to the balance and 60.277 seconds from save to the updated balance.

## Implementation

- Read complete encrypted journal snapshots in bounded primary-key pages. Assemble rows in one consistent transaction and retain the original timestamp order, with rowid as the tie-breaker. The two table scans handle empty results and either rowid boundary.
- Refresh an open screen from newly committed journal rows. Rebuild from the database when the restore epoch changes, when sequence or counts do not reconcile, or when a large commit exceeds the small append path. Transactional snapshots and backup fingerprints continue to read the database directly.
- The new observation regression checks successive commits, equal timestamps and a wallet restore with an unchanged row count. The large-wallet test checks the original ledger digest after one native UI purchase, in addition to startup, search, reporting and exact balances.

## Verification

| Scope | Evidence |
| --- | --- |
| Hosted SQLite query plans | Both bounded scans returned all 110,000 entries and 220,000 postings in rowid order, including extreme rowids. SQLite used a primary-key seek for the appended entries. |
| Room build | [The first build](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46536702861) rejected a reserved result alias. The successor uses explicit `entryCount` and `lastRowId` names. |
| Android feature regression | [Exact release regression](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46538185893) passed all 315 core JVM, 73 app JVM and 128 Android feature checks. Lint reported zero errors, 46 warnings and two hints. This includes SMS denial, delivery and deduplication, exact dated funding, local rollback, independent reinstall recovery and bilingual key confirmation. The first v24 upgrade fixture stalled in the old account-type menu before installing the candidate. |
| Large-wallet UI | [Both native checks passed](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46537585780). An open observer correctly picked up successive commits and a same-size replacement. The 110,001-entry journey verified startup, search, reporting and a purchase while preserving the original ledger digest and the exact post-purchase cash balance of EGP 98.77. |
| Native holdings | [The bilingual UI journey passed](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46542472848). It created a dated USD gold holding in an EGP wallet, recorded its units and cost, revalued it, and recorded the sale in Arabic. The exact sale proceeds, cost, gain and receiving account balance matched the ledger. An earlier run stopped at shell parsing before the test executed. |
| Offline and accessibility | [83 checks passed](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46537585122) against identical production app sources. Coverage includes 23 Drive folder and account cases, 21 schedule cases, 30 upload cases, two process-restart upload checks, two offline speech and permission cases, and five 140% text and landscape accessibility cases. |
| Minified packaging | [Exact ABI staging](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46537618147) passed. Both subsequently signed APKs pass the pinned owner certificate, package/version and 16 KB ZIP and native ELF checks. Both meet the 150,000,000-byte limit. |
| Signed Android runtime | The [exact signed x86_64 APK](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46540071151) opened its encrypted wallet in a new process on Android 9 and 16. Android 16 used 16 KB pages. The Android 15 update from the delivered dev.26 APK preserved the installation, wallet key and EGP 1,111.11 after a cold restart. |
| Signed published upgrade | The [direct published dev.24-to-dev.29 update](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46546206304) on Android 15 preserved the original installation, wallet key and EGP 1,111.11 through update and cold restart. The [first exact signed attempt](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46545438889) was interrupted by an unresponsive emulator launcher before installing the candidate. |
| Signed independent recovery | [Android 15 recovery](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46540069535) used the document picker and a fresh destination to restore EUR 975 from an older archive. The destination kept its own key and the restored encrypted original audio. |

The 18 holdings persistence cases cover recognition and revaluation against equity, receiving-account proceeds, cost and gains, reversal, encrypted reopen and portable restore. The reimbursement regression checks gross and personal spending, distinct partial and final repayments, journal ownership, duplicate and ambiguous-allocation refusals, rollback and a bilingual partial-repayment view. Split template tests verify exact fixed and percentage calculations, deterministic remainders, persistence, and preservation of posted splits after a template edit or removal.

## 110,001-entry wallet timings

Each column is a single native debug emulator run on the same synthetic fixture. These runs used separate hosts. Startup and save improved. Search remained the slowest interaction and was slower in the dev.29 run. Physical ARM64 performance still needs measurement.

| Interaction | Dev.28 | Dev.29 |
| --- | ---: | ---: |
| Launch to balance | 61.284 s | 11.071 s |
| Search to result | 7.506 s | 8.646 s |
| Date filter to exact report | 6.336 s | 5.958 s |
| Save to updated balance | 60.277 s | 4.308 s |

In the separate native ledger regression, the full encrypted snapshot took 1.948 s. The earlier dev.28 run measured 36.578 s. The dev.29 run's exact writes took 450–473 ms and the 110,006-row ledger retained the expected minor-unit balances.

## Signed owner test APKs

| Variant | Bytes | SHA-256 |
| --- | ---: | --- |
| `arm64-v8a` | 138,233,964 | `9e5c0b14643d16d54547944e937e0f99c9c3b0eba79ce1725db61ac07abde0a1` |
| `x86_64` | 139,417,675 | `2cd1e505f7d6ad674e14ec01b70f10de68eb1383358cb355a38558b751ee25b0` |

Both files were downloaded from the private owner delivery and matched the exact SHA-256 values above.

Use the ARM64 APK for the Samsung test. Install it over the existing owner-signed version to exercise data preservation. Use the separate test account and a synthetic wallet when checking live Drive backup and restore. Keep the generated recovery key outside the app and retain the previous secret for any existing archive.

Physical Samsung, real SMS and speech, and a live Google test account remain part of [production acceptance](RELEASE_GATES.md).
