# Development 26 integration

30 November 2026. Private development branch `release/integration-2026-11-30`. Package `com.saldovault.app`. Version code 26 is reserved for this development candidate. The existing owner signer and database schema 1 are preserved. Portable wallets with managed holdings export payload schema 2. The linked reimbursement branch exports payload schema 3 when reimbursement links exist. Older app versions refuse unknown formats. Legacy portable payload schema 1 remains readable.

## Integrated source

| Input | Decision |
| --- | --- |
| Main `b330a419` and compact handoff `b5be711e` | Start from the compact handoff, which contains main and the reviewed navigation, finance, and privacy changes. |
| v25 dashboard checkpoint from `ca542e71` | Combine the dashboard and appearance recovery with compact navigation. Apply hide-amounts state to dashboard totals and the underlying chart. |
| Statistics handoff `8035bd23` | Keep current compact report controls, including the earlier handoff’s collapsible filters and aligned summaries. Compute totals, categories and months off the UI thread. |
| Capture changes from `98b1f55` | Merge multi-entry review and user-confirmed transfers with the v25 compound-amount parser. Keep per-clause dates, retain explicit review, and preserve stable SMS template handling. |
| Voice experiment `43417348` and archive `d3d8b645` | Preserve the baseline engine settings while collecting live evidence. Keep the rejected pause-window setting and lab files on their research branch. |
| Package gate `dc021e38` | Check exact ABI, version, SDK, release flags, model hashes and 16 KB alignment, plus size and owner certificate on signed delivery files. |

## Implemented

- Managed holdings use the existing journal and encrypted database. Dated estimates, disposal and reversal are atomic with their history and owned postings. Purchases, loans, payment instruments and goals cannot fund transactions using managed holdings. Restore validates holding and journal ownership before replacing any rows.
- A missing Keystore alias does not create a replacement over an encrypted wallet. Database sidecars protect against key regeneration. An unavailable wallet offers retry and independent recovery guidance.
- The entry editor includes a bilingual amount calculator. The report screen groups exact totals in one pass and renders PDF pages using the selected Android paper and margins.
- Reusable split templates support fixed amounts and percentages with deterministic minor-unit rounding. Creating or editing templates only changes draft inputs. Suggestions use three comparable paid records from the local ledger and open a schedule for confirmation. Both features have core tests and await native usability verification.
- Linked reimbursements separate gross payment, personal spending and outstanding receivables. An explicitly selected incoming record settles the matching currency without counting cash or income twice. Undo reverses the allocation and preserves source records and evidence. Restore validates the links and their balanced journal rows before writing a replacement wallet.
- The release workflow builds debug and minified candidates, checks each ABI, and tests a synthetic v24 update on a disposable emulator using a shared test signer. The published minified v24 test wallet is created through its UI. The updated build reads the exact balance, original postings and encryption-key file digest. The runner keeps staged APKs locally, frees temporary build space, and uses one compact emulator for both test phases.

## Verified scopes

- **Core.** All 309 tests passed on the reimbursements follow-up with Kotlin 2.2.20, JDK 17 and JVM target 17. The suite covers the recovered amount grammar, Arabic dates, transfers, calculator rounding, grouped report reconciliation, exact split-template allocations, local recurring suggestions and reimbursement accounting.
- **Host report benchmark.** Seven measurements on a synthetic 100,000-entry EGP/EUR/USD ledger reproduced all 38 totals and their completeness flags exactly. The median was about 165 ms for the grouped pass and 577 ms for repeated scans. Phone-side persistence, rendering and latency remain a separate gate.
- **Packaging controls.** The downloaded v24 x86_64 artifact (138,975,195 bytes) passes the stricter static gate, including owner signature, models and 16 KB ELF/ZIP alignment. The official v25-fix01 ARM64 download matches its published SHA-256 and fails the limit of under 150,000,000 bytes at 160,717,053 bytes. A synthetic APK carrying `android:testOnly=true` fails the gate.
- **Integration commit `6678ead4`.** [The pinned workflow](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46442687974) reports 306 core tests, 73 Android JVM tests, zero lint errors, 46 warnings and two hints. Its unsigned minified ARM64 APK is 138,103,857 bytes and its x86_64 APK is 139,288,240 bytes. Both pass the strict size, models and 16 KB layout checks. The Android runtime phases could not start because the runner had 2,807.72 MB free when the default emulator needed 7,372.80 MB. A new run is needed to verify the compact emulator and upgraded fixture.
- **Combined commit `e2bf0a99`.** [The combined workflow](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46454525415) verifies 309 core tests, 73 Android JVM tests and both unsigned minified packages, at 138,136,625 and 139,321,008 bytes. The compact API 35 x86_64 emulator started. Nine capture/transfer cases, two PDF cases, two split-template cases, two reimbursement persistence cases and both dashboard/reimbursement screen cases pass. Five of seven recovery cases pass. Two recovery fixtures compared volatile wallet startup data, and JUnit rejected four non-void method signatures before running the holdings suite. The instrumentation process on the minified v24 APK crashed before seeding. The successor tests isolate the recovery aliases, preserve the original ledger and wrapped key, fix the holdings method signatures, and drive the published v24 UI from outside its process before updating.
- **Platform API compilation.** The Android report and keystore sources compile against Android SDK 35 APIs with the pinned Kotlin/JDK. Native test outcomes and current build identity are recorded separately in [Android release checks](https://github.com/KyrellosAyman/saldovault-android/actions/workflows/android-release-checks.yml).

## Open release gates

- Finish the current pinned Android build and emulator tests. Retest on exact minified, owner-signed files with normal install, update, and independent restore, including physical ARM64 and confirmed 16 KB runtime. Existing labels remain scoped.
- Qualify linked reimbursements and reusable plans together with the remaining finance, interface, accessibility and scale acceptance in the [feature register](../features_progress.html).
- Verify the intended SMS installer on a real phone. Qualify offline voice on held-out real Egyptian Arabic, English and mixed recordings and all long-session durations. Run the live Google authorization, account-switch, backup, retention and recovery scenarios under the distribution identity.
