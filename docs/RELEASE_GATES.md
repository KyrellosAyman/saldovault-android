# Release gates — final release withheld

12 December 2026, Cairo. Dev.46 development candidate revises native page layouts, forms, transaction navigation, gold groups, reports, first use and voice controls. The wallet schema, signing identity, posting rules and backup formats remain unchanged. Passed 373 core and 83 app JVM tests. Android test sources compiled. Two local Robolectric API 35 checks passed with synthetic data, covering the Home, Accounts and More layouts, option search using Arabic digits, calendar selection, and a 300 dp layout at 155% font scale. Debug lint passed with 0 errors, 59 warnings and 2 hints. Android emulator execution, screen-reader focus, physical-device acceptance, release packaging, signing and upgrade remain unverified for Dev.46.

12 December 2026, Cairo. Dev.45 groups active gold by exact weight and purity while retaining piece-level sales. Offline Egyptian Arabic and English use a quantized bilingual model and local vocabulary scoring. The signed ARM64 owner-test prerelease passed 452 JVM tests, the Android API 35 emulator workflow including an in-place Dev.24 upgrade, and validation of three delta patches. Physical microphone accuracy is unverified. [Scope and reproduction](DEV45_GOLD_VOICE.md)

12 December 2026, Cairo. Dev.44 uses iSagha Egypt dealer buy prices by karat, estimates unlisted purities from local 24K and generates gold names from weight and karat. Six focused JVM tests and a live five-karat parse with cache round-trip passed. Android persistence, editor, signing and phone acceptance are tracked separately. Historical purchases and manual sale proceeds are unchanged.

Dev.42 implements grouped monetary amounts, automatic gold spot valuation, confirmed holdings transaction deletion, opt-in keyless Drive backups with Android picker fallback, and one-minute foreground update checks with reliable pending-update reminders. Live OAuth, provider-specific folder grants and Android runtime acceptance remain unverified; see docs/DEV42_GOLD_AND_BACKUP.md.

11 December 2026, Cairo. Dev.41 implements signed GitHub delta updates, periodic detection, in-app progress, exact-base SHA-256 matching, V2 signer validation and full APK fallback. Release asset generation is designed for free public standard runners. Runtime update/installation and encrypted-wallet preservation acceptance remain separate; see docs/DEV41_GITHUB_UPDATES.md.

11 December 2026, Cairo. Dev.40 ledger UX candidate adds account grouping and archives, asset/liability/net summaries, gold quantity and credit-statement information, income categories and dual-direction statistics, financial-period navigation and persistent ledger preferences. 426 JVM tests passed (353 core + 73 app); debug/release and Android-test APKs compiled; lint: 0 errors, 42 warnings, 2 hints. Both unsigned packages passed identity/16 KB alignment checks. The ARM64 owner-test APK was signed with pinned V2 and verified (666 identical payload entries). Real Android runtime acceptance and previous speech/OAuth gates remain open. See docs/DEV40_LEDGER_EXPERIENCE.md.

11 December 2026. Dev.39 source 6fc9426 passed 421 JVM and 151 emulator checks, including the upgrade rerun. Seven saved-audio tests passed on each of two physical Galaxy devices. V2-signed ARM64 owner test verified and archived as an unpublished GitHub draft release. Bundled mixed word accuracy was 33.96% on three clips; optional Sawt reached 85.14% on 18 host replays. The 95% goal and microphone evaluation remain open. See docs/DEV39_VOICE_REVIEW.md.

11 December 2026, Cairo. Dev.39 candidate builds on Dev.38. Voice review shows one payment excerpt at a time. Completed diary and chunk transcripts clear after the final decision. Original audio follows the independent retention setting. Ledger evidence and the edit audit remain encrypted. Longer pause-aware windows, mixed-script checks, language selection, Egyptian price parsing and a shared interface refresh are implemented. Local Kotlin core suite passed 345 tests. Android tests and release verification are separate. The new 95% per-group recognition target is unverified. No signed Dev.39 release.

8 December 2026, Cairo. Owner reproduced the Dev.37 transcription stall at 0%. Dev.38 candidate changes isolated decoder timeout/recovery, durable transcript commit and accurate phase/progress states. Real-speech Android regression tests are implemented for English, Arabic and code-switching, but not executed. GitHub-hosted Android testing was rejected before execution by the Actions budget; the active Codespace has no accessible KVM or connected Android device. No reviewed or signed Dev.38 APK is released. Existing V2, offline speech and encrypted wallet remain unchanged. See docs/DEV38_VOICE_STALL.md.

7 December 2026. Dev.37 candidate implements one durable ordered live/final voice decoder, automatic completion on stop/timeout, unique-sample progress and foreground background processing. Prior Dev.36 evidence remains scoped. Build, runtime, speed, signing and physical-device gates are pending; see docs/DEV37_CONTINUOUS_VOICE.md.

6 December 2026. Dev.36 is published as a private V2-signed owner-test prerelease (https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.36), from exact source 83bfb0a3a10163d322bd70a037b538a9a3988afa. Voice decoding is isolated from the microphone/wallet process; compact live preview, memory-gated final decoding, encrypted audio recovery, and streamlined recorder/home review UI are implemented. The initial build passed 410 JVM and 31 release/feature/APK-policy tests, zero lint errors after correcting one new Compose lint finding, and both ABI, native pin and signing checks. Its Android instrumentation APK was compiled. A workspace reset erased temporary signed files before upload; the durable exact-source rebuild succeeded again (BUILD SUCCESSFUL in 16m 23s), with 337 core and 73 app JVM tests and release lint {'Warning': 56, 'Hint': 2}. The original V2 signer and signed payloads are verified. Runtime execution was blocked by inaccessible KVM in both tried emulator modes (ADB had no device). Actual Samsung recording, physical UI and in-place upgrade, held-out bilingual accuracy and Google OAuth remain open. See docs/DEV36_VOICE_RELIABILITY.md, docs/evidence/dev36-initial-build.json, and docs/evidence/dev36-v2-signed-release.json.

6 December 2026, 09:38 Cairo. Development 35 is published as a private V2-signed owner-test prerelease [v0.1.0-dev.35](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.35). The exact corrected source is `8a3603f7e5f62d46fa17b350a81f6a396ae6c950`. The final Gradle build succeeded in 11 minutes (145 tasks; 72 executed, 73 up-to-date), with 334 core and 73 app JVM tests passing (407 total), zero failures/errors/skips, release lint zero errors (56 warnings, two hints), minified release packages for both ABIs, debug packages, and a compiled Android instrumentation APK. The duplicate Sawt recipe packaging failure was corrected by verifying the committed and runtime bytes match and packaging one copy. Both unsigned packages passed all pinned native-library/recipe, package/version and 16 KB alignment checks. Both signed APKs use the existing V2 certificate, retain the payload, and match GitHub's remote checksums; the publisher reported `DEV35_OWNER_RELEASE_VERIFIED`. ARM64 signed size 141,830,400 bytes, x86_64 151,668,956 bytes. [Exact build and release evidence](evidence/dev35-v2-signed-release.json). This is an owner-test build only; actual Samsung upgrade/install, Android instrumentation execution, 90% per-language held-out speech accuracy, live preview latency, and live Drive/OAuth acceptance remain open. Google Cloud Console returned HTTP 403; no new signing key was generated. A V2 Dev.34 installation can update in place; a V1 installation requires the previously authorized one-time clean install after preserving any needed data.

6 December 2026. Dev.35 source `f7ca225dd0dc29d61784017f36ad6c973aaf2ad9` adds an explicit review-only measured grocery hint, e.g. `كيلو لحمة`, `one kilo of meat` or `2 kg chicken`. The new regression first failed because no draft was returned. The corrected source passed 334/334 Kotlin core JVM tests (44 classes). Quantity is not recognized as money, payment intent stays unresolved, and unrelated conversation is not converted to a draft. The first Android build stopped because AGP requested absent Build Tools 35; commit `a1742ff7951555bd1ae43b616b728c8f3eb15fc3` pins installed 36.0.0, and the retry reached core Kotlin/Java compilation. That intermediate build was deliberately superseded by the grocery fix; the final exact-revision Android build is running. Google Cloud Console access returned HTTP 403, so V2 OAuth registration remains unverified. [Regression evidence](evidence/dev35-grocery-regression.json)

6 December 2026. The Dev.35 source candidate at `e68f771b08099ac530256610db5fb0884b954499` passed all 333 Kotlin core JVM tests in 44 compiled test classes (zero failures). The workflow's stale version-code 33 validation now derives the unique numeric source version, retains package/certificate/native integrity checks and limits artifact retention. The hosted build still failed before executing steps. An isolated Codespace build uses checksum-verified Dev.34 native inputs and official SDK 36; Android compilation, lint, APK verification, signed publication and hardware acceptance are not asserted by this checkpoint. Actual code-switch accuracy, live-recording latency, physical phone checks and V2 Drive OAuth remain open. [Core regression evidence](evidence/dev35-core-regression.json)

6 December 2026. The owner-authorized fresh V2 RSA-4096 signing identity was created in encrypted SaldoVault GitHub Codespaces secrets and successfully restored after applying the secret to a reloaded Codespace. Its public certificate was committed. All nine cloud signer tests and ten release-process tests passed. Official Android Build Tools 36 verified both exact reviewed unsigned inputs; both signed APKs matched the pinned V2 certificate, package identity, payload bytes, native/model assets and 16 KB alignment. Six final release assets were uploaded and verified. The published private owner-test `v0.1.0-dev.34` points to c6b972f3ac431fe793371315c1aeb6697be543ba. A one-time clean install is needed because the owner authorized changing the signing identity. Future updates must preserve V2 and increase version codes. GitHub Actions secrets are not configured; the Codespaces route works within the zero-dollar spending cap. Physical phone acceptance and Google OAuth registration for the new SHA-1 remain open. [Signed release evidence](evidence/dev34-v2-signed-release.json)

6 December 2026. The actual owner Codespace successfully ran all 18 previous release-process tests. Its authenticated owner identity and private repository were verified. GitHub returned HTTP 403 for Actions-secret metadata while Codespaces-secret metadata was accessible and showed no V2 secret. Signing initialization stopped before creating a key. Codespaces-secret provisioning is now the default, with Actions provisioning an explicit optional owner-authenticated step. The narrower route passed nine signer tests and ten publisher tests. No Actions credential permission was expanded.

6 December 2026. Private GitHub draft `qa-unsigned-c6b972f3ac43` now contains the complete exact reviewed Dev.34 archive in thirteen 16 MiB-or-smaller parts, a transport SHA-256 inventory and the original input manifest. All 15 remote asset sizes and digests matched their original bytes; the actual reconstructed archive reproduced both APK hashes. Eight cloud signer tests and ten release-process tests passed, including rejection of corrupt archive parts. Live V2 owner key initialization and signed publication still require the owner-authorized cloud setup. [Staging verification evidence](evidence/dev34-staged-release.json)

6 December 2026. GitHub's web release composer selects branches or recent commits. A dedicated `qa/dev34-reviewed-inputs` branch points to the exact reviewed Dev.34 commit c6b972f3ac431fe793371315c1aeb6697be543ba. The cloud signer resolves any such pinned staging branch and rejects a changed SHA before downloading files. Seven cloud signer tests and ten release-process tests passed. The authenticated GitHub browser is available, Codespaces has included allowance and a zero-dollar budget, and the new owner signing identity and release upload are still pending.

5 December 2026. The owner authorized a one-time signing identity reset for Dev.34, accepting a clean installation because no wallet data needs to be retained. The new cloud signer bootstrap and release publisher are saved in GitHub. Six signer tests (including a real disposable RSA key round-trip) and ten release-process tests passed. V1 remains pinned for historical releases through Dev.33, Dev.34+ requires the new committed V2 public certificate after secret provisioning. Live V2 initialization requires an authenticated owner Codespace, and APK staging/publication, certificate-bound Google OAuth and phone acceptance remain pending. [Cloud signer setup](OWNER_RELEASE_ARCHIVE.md)

5 December 2026. The release archive now targets an entirely cloud-based GitHub workflow. The key-free publisher validates already-signed APKs against the exact reviewed inputs and pinned owner certificate before archival. All ten release-process tests passed, and both unsigned Dev.34 input packages passed revalidation. The optional PC runner workflow has been removed from the current development branch. Live owner signing in an isolated owner-controlled cloud environment and authenticated GitHub binary uploads remain pending. [Cloud-only owner release archive](OWNER_RELEASE_ARCHIVE.md)

5 December 2026. Durable owner release publishing was added for the private GitHub repository. The publisher verifies both reviewed Dev.34 input APK hashes, package metadata, original signing certificate and signed payloads, then verifies remote release bytes before making the owner-test prerelease available. All nine publisher tests passed; both real unsigned Dev.34 APKs passed APK validation, a disposable QA signature was correctly rejected, and the recovered Dev.33 owner APK passed the full signed validator. The original signer remains on the owner's machine. Live Windows signing, GitHub release publication and phone acceptance are pending one-time owner setup. [Owner release archive](OWNER_RELEASE_ARCHIVE.md)

5 December 2026. The final Dev.34 transaction-review candidate passed 332 core and 73 app JVM tests (405 total) and all 17 selected Android 9 x86_64 instrumentation cases, including the previously failing Cairo-date regression, four new encrypted ledger tests, full Review inbox UI creation journey, all nine transfer-confirmation methods and the two selected category-learning/evidence-linking regressions. The final device run completed all six invocations with zero failures. Minified release packaging and lint passed with zero errors (44 warnings, two hints), package identity and 16 KB alignment passed, and each ABI matched all ten expected native hashes. The ARM64 unsigned candidate SHA-256 is 9a7ca2033f5f74275ecdf5b0d01b0c5ad56fc04f1a57530ea9fb5da583db27de (141,748,069 bytes). Earlier unfiltered legacy ledger and payment-evidence runs were bounded/incomplete; the observed date failure was corrected and its exact Android regression passed on the final candidate. Owner signing is approved, but the original signing material has not been supplied to this workspace. Physical acceptance and the prior formal 90% recognition gate remain open. [Development 34 evidence](DEV34_DIARY_REVIEW.md)

5 December 2026. The earlier Android PaymentEvidenceTest run exposed a mixed-language leading-date problem: an Arabic yesterday prefix was separated from the English payment clause. The parser now retains leading date evidence and splits explicit conjunction-plus-date payment boundaries so multiple payments retain their respective dates. The complete 332-test core inventory passed against this corrected source. The previous date-imperfect device build is superseded; the final candidate includes both this date correction and legacy transfer compatibility and will be rebuilt and retested. The earlier unfiltered payment-evidence invocation was incomplete with the one observed date assertion failure. Owner signing approval is recorded; signer availability and physical acceptance remain open. [Development 34 evidence](DEV34_DIARY_REVIEW.md)

5 December 2026. Final compatibility refinement for Development 34 preserves the established confirmation path for imported transfer drafts without evidence and continues to require a source for current Review confirmations. A focused Android regression checks both branches. The preceding candidate passed 404 JVM tests, three Android database tests and the full Review inbox journey, release lint and packaging. The unfiltered legacy ledger run reached its seven-minute execution limit after 14 progress markers and reported no assertion failures before timeout; the payment evidence class is running. The newer candidate is rebuilding and will be verified before signing. Owner signing is approved, but the signer is absent from the current workspace. The previous unsigned APK is superseded. [Development 34 evidence](DEV34_DIARY_REVIEW.md)

5 December 2026. Development 34 improves finalized offline diary transaction review. Named active accounts, explicit currencies, bilingual amounts, individual payments and explicit own-account transfers are resolved locally. Missing payment accounts and categories have editable creation suggestions; unknown fields require review. All 331 core tests and 73 app JVM tests passed. All four new Android 9 x86_64 instrumentation tests passed, including the actual Review inbox workflow and encrypted-ledger creation, idempotency, confirmation and FX checks. The minified unsigned ARM64 package and release lint passed with zero errors. Existing ledger and evidence regressions are running. Owner-certificate signing has been approved by the owner; the private signer is not present in the current workspace. Physical phone acceptance and the prior formal 90% recognition gate remain open. [Development 34 evidence](DEV34_DIARY_REVIEW.md)

2 December 2026. Expanded Android 9 x86_64 QA matched the installed Dev.33 debug app and instrumentation APK hashes recorded below. The emulator passed 23 mock Drive folder, isolation and retention tests, seven focused recovery tests and both phases of the interrupted-upload restart test in a fresh Android profile. The restart test verified different process IDs, one upload session, the identical ciphertext digest and an unchanged synthetic ledger. The separate, unfiltered recovery class invocation reached its eight-minute limit. Wallet upgrade readback, Home and Statistics accessibility semantics, low storage and corrupt model input also passed. The native document provider crashed on the first export attempt. The retry saved an encrypted local archive and displayed that archive in the import picker. Automated file selection did not complete the import.

A Linux stream verified every byte of the pinned 4,131,863,008-byte model download against the installer's SHA-256 `ada47dab05441fc5edd2f663cc5799cf7335be44589a906a763cde3afdd04cc3`. The separate 16-recording host replay of the app's recording windows measured 69.53% Egyptian mixed and 81.35% Saudi mixed. Several input variants recovered some accuracy and all scored below 90%. The 56-recording independent whole-clip audit remains 85.68% and 81.87%. The live Android install, microphone, Google consent and backup restore still require physical acceptance. [Recording-window comparison](VOICE_LARGER_BENCHMARK.md#recording-window-replay)

The original Dev.33 owner-test APK was repackaged using standard DEFLATE ZIP compression. The 106,704,943-byte archive passed ZIP integrity checks. Its extracted APK SHA-256 still equals `fc620642235d238c32a9f2d241e30ade58fb19262f3b97f73a56b57e2b7d5202`, the exact signed build used for the earlier physical Robo run.

2 December 2026. Home gives the net worth or partial total, monthly income, and monthly expenses individual accessibility descriptions that include the displayed amount. Decorative chart bars use the amounts' accessible text. The Android 9 x86_64 debug test completed the Home and Statistics journey and confirmed distinct descriptions for all three values even when each displayed zero EGP. It also verified the separate Statistics heading and selected navigation tab. The tested app SHA-256 is `afa046089756817e807892fadcb87409473a6018e9b1e3db23aeed9df4c91a59` and the test APK SHA-256 is `e6d062947a3ec6834e85b585d3323780e606929dd1441177cea6f0da7180b3c7`. Shipping this accessibility change requires the next owner-signed build and TalkBack verification on a physical phone.

2 December 2026. The corrected test harness passed eight focused checks against the Dev.33 x86_64 debug APK on an Android 9 emulator. Two installer checks rejected low storage and corrupt weights without activating a model. The Statistics check verified a distinct heading and selected tab, and the Home audit found three identical raw zero-EGP text nodes. Three synthetic Drive checks verified folder reuse and account isolation. The interrupted upload preserved its acknowledged ciphertext and resumed the same session. The encrypted restore rotated the device binding and rejected imported device records. The corrected test APK SHA-256 is `fee1adb8abcf33296c123ca53f3bfe110e1df46d7f98c1ac0704413779ab457c`. Live Drive, complete on-device model setup, TalkBack and 90% offline voice accuracy remain open.

2 December 2026. The free local QA run passed 319 core tests and 73 app JVM tests. On the Android 9 x86_64 emulator, a Dev.32 debug APK signed with the disposable QA certificate seeded an encrypted synthetic wallet. A Dev.33 debug APK with the same certificate and verified Dev.32 x86_64 speech binaries updated it in place. Dev.33 preserved the EUR 1,111.11 balance, expense, category, preference, recovery secret, wrapped wallet key, installed user ID and original install time. The Dev.33 debug APK SHA-256 is `73f336f90deb32e56c590e473e241ed8122fb4ca563074c5fe8c76adab0439d6`.

The published 4,131,863,008-byte Sawt download matches the installer revision and declared SHA-256. Two HTTP range requests at different offsets both returned HTTP 206 with the expected bytes. Full Android model retrieval, conversion and activation remain open. The Google Cloud console shows Drive API enabled, the Dev.33 owner-signed Android package and certificate registered, the approved account in Testing and `drive.file` as the Drive scope. The Android 9 interrupted-upload test reached its ciphertext check and encountered a Java API unavailable on Android 9. The assertion now uses `DataInputStream.readFully` and the revised test harness compiled. Its device rerun and live Google Drive backup and restore remain open at this checkpoint.

Two Audar configurations completed all 16 calibration clips and scored below Sawt in both bilingual groups. The existing 56-clip Sawt result remains 85.68% Egyptian mixed and 81.87% Saudi mixed. [Candidate comparison](VOICE_LARGER_BENCHMARK.md)

2 December 2026. The signed Dev.33 owner-test APK passed the Firebase Robo smoke test on a physical Samsung Galaxy S23 running Android 15 (API 35) under the free Spark plan. Robo performed 98 actions across six activities and 45 screens before reaching its 4m 58s crawl timeout. The lab's Google account received HTTP 403 because SaldoVault's OAuth consent is in Testing. The accessibility scan reported two content-labeling tips for repeated text and two minor findings for unsupported item types. Physical in-place wallet update, offline model setup and microphone playback, live Drive backup and restore with the approved test account, and manual accessibility verification remain open. [Firebase test matrix](https://console.firebase.google.com/project/saldovault-testlab/testlab/histories/bh.65494209e67ac3f2/matrices/9004553741585791109) · [Accessibility findings](https://console.firebase.google.com/project/saldovault-testlab/testlab/histories/bh.65494209e67ac3f2/matrices/9004553741585791109/executions/bs.46c81d218d8be056/a11y)

The pinned native Sawt runtime and 8-bit encoder reproduced the independent 56-recording Linux results with two beams. Egyptian Arabic–English measured 85.68% (65 edits in 454 words) and Saudi Arabic–English measured 81.87% (124 edits in 684 words). Both were below the release minimum of 90%. A separate calibration check supported keeping the current two-beam decoder and the Arabic language hint for Arabic-dominant speech. [Benchmark and calibration details](VOICE_LARGER_BENCHMARK.md)

2 December 2026. Dev.33 moves offline speech setup into the app. The owner-test APK was built locally from commit 873ee18 with the verified Dev.32 native speech binaries. Release lint and 392 JVM tests passed. APK identity, original signer, 16 KB alignment, and the bundled model recipe were verified. The full Android model install, physical Samsung acceptance, live Drive backup and restore, and the 90% per-group accuracy gate remain open. The owner-test ARM64 APK is 141,765,008 bytes and has SHA-256 `fc620642235d238c32a9f2d241e30ade58fb19262f3b97f73a56b57e2b7d5202`. GitHub Actions failed before starting because of the account billing or spending limit. [Build run](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46889317086) · [Owner-test APK ZIP](https://drive.google.com/file/d/1iy_4dNEK2OpmZgTFrC9LcsoBFeVnV8lq/view?usp=drivesdk)

2 December 2026. Sawt with two beams and an 8-bit encoder qualifies above 85% in all six language groups on the 76-recording Linux benchmark. Its Android model file is 2,552,059,904 bytes. The branch adds checksum-verified model import and native routing for both Android ABIs. The signed 0.1.0-dev.32 ARM64 owner test passed package identity, 16 KB alignment and original signer verification. The Android API 35 emulator passed all six fixture transcriptions and cancellation. The independent 56-recording check scored 85.7% Egyptian mixed and 81.9% Saudi mixed. Physical Samsung verification and the production accuracy gate remain open. [Native scores](evidence/voice-larger/native-sawt-85.json)

The follow-up Android CI configuration builds the pinned speech runtime from source and exports an ARM64 debug APK with its instrumentation test APK. Installer verification runs before the speech fixture check. The offline speech test still requires verified public fixtures. The hosted Android build and device checks are pending.

## Current voice accuracy release gate

[Larger offline voice candidates](VOICE_LARGER_BENCHMARK.md). The owner approved larger speech APKs for improved recognition. Offline operation and at least 90% word accuracy in every tested group are still required. The paired Sawt benchmark reduced model tensor storage by 40.0% using an 8-bit encoder. At four beams, word accuracy was 89.2% on the added Egyptian mixed set and 85.0% on Saudi mixed speech. The release accuracy gate remains open for fresh audio and Android. The earlier comparison retains its original evidence and release scope.

## Development 31 voice recognition

[Development 31 voice recognition](DEV31_VOICE_ACCURACY.md) records the frozen diagnostic corpus, language choices, parser changes and comparison with dev.30. The English diagnostic scored 2.1% word error. Read Arabic scored 18.8% in the selected path and Egyptian Arabic–English measured 60.2% in Automatic. The mixed-only experiment produced more errors and was removed. Broader dialects, natural financial audio and physical playback remain open. Development 31 fell short of the 95% criterion used for that diagnostic.

## Development 30 owner test

[Development 30 phone feedback](DEV30_PHONE_FEEDBACK.md) records the signed ARM64 and x86_64 package hashes, bounded automated results and checks still needed on the Samsung. The settings entry point exposes Google Drive sign-in and encrypted import/export even in amount privacy mode. The recorder provides a waveform, timer, hard two-minute limit and encrypted audio review before transcription.

Google Drive API and the Android OAuth client are configured in Testing for one approved account using the file-specific `drive.file` scope. Live backup/restore and automatic backup after authorization expiry remain hardware acceptance. The exact owner-signed candidate still needs a preserved Samsung upgrade, acoustic testing and physical SMS installer qualification.

1 December 2026. [Development 29 verification](DEV29_VERIFICATION.md) records the bounded journal reads, recovery checks and exact candidate evidence. [Development 28 verification](DEV28_VERIFICATION.md) records the startup and dated funding work. [Development 27 verification](DEV27_VERIFICATION.md) retains the generated recovery key and original large-wallet results. [Development 26 integration](DEV26_INTEGRATION.md) records the earlier delivered build.

### Wallet recovery and import hardening

- Framed restore observes cancellation during decoding and transaction writes. Ledger replacement and ownership of restored original audio complete together. A cancellation before commit rolls back replacement. Restore validates archive references with indexed lookups and writes rows in batches within the original transaction.
- CSV import checks the reviewed account/category mapping again in the write transaction. It batches validated postings and indexes possible existing payments while retaining the 24-hour confirmation window and exact file retry keys. The bilingual dialog presents posting status and announces validation errors.
- Local restore captures the reviewed wallet identity before launching the file picker. It refuses to replace records if a payment arrives while the picker is open.
- [Expanded Android regression at `5fbc8afe`](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46500733292) passes 311 core tests, 73 app JVM tests and 115 Android feature cases. This includes cancellation and storage failure after SQL replacement starts, process termination on both sides of commit, independent-key reinstall and cold restore, a 10,000-row encrypted import, the 100,000-entry wallet, read-only SMS and bilingual heading semantics.
- [Mock Drive and phone checks](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46501941094) pass 78 cases. The exact owner-signed `faa258b7` packages pass the static gates. The x86_64 APK passes the [Android 15 in-place published v24 update](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46506256059/job/142157205511) with the original wallet key, installation identity and balance. See [the exact build identities and acceptance plan](DEV26_INTEGRATION.md).
- The Android 9 fixes seal fresh wallet keys before opening the atomic writer and preserve exact arithmetic using the supported range checks. Signed `7b27384a` passes [Android 9](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46517946220/job/142198567039) and [16 KB Android 16](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46517946220/job/142198567131) encrypted startup and cold key read on x86_64. The [current-source offline mocks](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46516243503) pass all 78 cases.
- The earlier owner-signed `7b27384a` APK passes the [v24 upgrade on Android 15](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46521075673/job/142209701094) with exact balance, installation identity and wrapped key intact. [Independent signed restore](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46520001698) restores EUR 975 and keeps the destination wallet key and encrypted original audio.
- The [full regression on `7b27384a`](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46515623840) passes 312 core JVM tests, 73 app JVM tests, 117 Android feature cases, the separate v24 upgrade and minified cold launch. Lint reports zero errors, 46 warnings and two hints. The 110,001-entry encrypted snapshot takes 14.985 seconds on the emulator and preserves exact financial results.
- Physical ARM64 including 16 KB hardware, the intended installer and live SMS grant/revocation, the full accessibility and performance matrix, live Drive authorization and backup/recovery, and consented bilingual and long-session speech remain independent release gates. Development 29 also needs a live round trip with its generated recovery key.

29 October 2026, UX-F18 acceptance28 records scoped design verification,
including the completed BUILD11 reader matrix and independent final source
reviews. The complete original SQL wallets and OS are restored; all 302 local
and installed bindings and native inactivity pass root postflight11.
Historical presentation, actual metadata and natural process-cold evidence
retain their original probes and builds. This does not close shared UX01
140%/landscape integration, the intermittent focus finding, real-user study,
physical/ARM/minified runtime, consumer size, signing or final release.
Incoming F17 and the combined-candidate regression remain pending.
See [acceptance28](evidence/compact-native/f18-design-acceptance28.json).

Earlier checkpoint:

29 October 2026, UX-F18 checkpoint23 retains reader04's mounted-opener identity
failure after actual goal-editor Cancel. Root recovery verifies complete original
wallet/OS and source/artifact restoration; no reader mode or matrix is accepted.
Actual native directory diagnostics verify the earlier test-path repair. The
stable-composition and role-observer candidates remain unqualified. Step 2's
goal/history acceptance retains its scope; step 3 and all independent gates stay
open. See [evidence and limits](UX01_GOALS_HISTORY_DESIGN.md).

Earlier checkpoint:

29 October 2026, UX-F18 checkpoint18 accepts step 2 in its recorded design
scope: goal amounts/funding state, aggregate-overflow correction, original-bank
history controls and copied extreme-history presentation. BUILD08 green and
independent review bind original pixels, complete wallet readbacks and exact
device/source/artifact restoration. Reader02 remains failed; approved source03
is compiling in test-only build09. Step 3, the full ticket, human study and final
release remain open. See [evidence and limits](UX01_GOALS_HISTORY_DESIGN.md).

Earlier checkpoint:

29 October 2026, UX-F18 host checkpoint14 retains the history host02 geometry
rejection and reader01 pre-input discovery failure. Both extreme-history native
methods pass; their presentation acceptance awaits the calibrated offline
validator review. The reader successor retains exact official Suite identity
and input guards. Original-wallet, OS and 302-binding postflights pass; no reader,
reservation-green or final-release acceptance follows. See
[the current scope](UX01_GOALS_HISTORY_DESIGN.md).

Earlier checkpoint:

29 October 2026, UX-F18 cold checkpoint07 accepts repository goal persistence
after natural process exit. Exact saved metadata reopens in a different process
and only the owned UUID is removed; two full original-wallet readbacks, all 302
source/artifact bindings, OS and setup entry pass independent review and root
postflight. This leaves the signal path and independent namespace qualification
unverified. Current history, reader and reservation-green work remain open;
UX-F18 and final release are not accepted. See
[the bounded scope](UX01_GOALS_HISTORY_DESIGN.md).

Earlier checkpoint:

29 October 2026, UX-F18 actual retry02 has scoped emulator acceptance for goal
metadata Save/edit/cancel, Activity relaunch, archive/restore and original-bank
history controls at normal/200% text in all four appearance modes. Independent
runtime/pixel review and root postflight06 verify exact wallet, device and
source/APK bindings. This does not establish process-cold persistence or reader
acceptance. Aggregate restored-goal reservation overflow and copied extreme
history remain under qualification; UX-F18 and final release remain open.
See [the current evidence](UX01_GOALS_HISTORY_DESIGN.md).

Earlier checkpoint:

29 October 2026, UX-F18: goal-card presentation checkpoint04 has scoped debug
emulator acceptance for 72 copied cases at normal/200% text, with independent
review and exact full-wallet/device restoration. Eleven focused JVM tests pass.
Actual persistence, history, process-cold and reader journeys remain open;
neither UX-F18 nor final release is accepted. See
[the evidence and limits](UX01_GOALS_HISTORY_DESIGN.md).

29 October 2026, Compact Statistics integration: checkpoint15 has scoped
debug emulator acceptance on the original 09d wallet. Native14 and reader14 each
pass both fonts across four language/theme modes. Independent reviews verify
96 complete amount measurements, 112 original screenshots covered by 20
inspected unique pixel hashes, 604 ordered hardware requests, exact wallet and
OS restoration, and matching source/APK bindings. Build14 changes tests only; the application APK
is unchanged, and lint reports 0 errors and 21 warnings. Native13's failed Back
fallback remains retained with its original restoration evidence. UX-01 stays
active for the remaining 17 design passes and whole-screen matrix; UX-F20
CSV/PDF, the real-user study and independent release gates remain open. See
[Statistics scope](UX01_STATISTICS_DESIGN.md) and
[acceptance15](evidence/compact-native/f03-statistics-integration-acceptance15.json).


Parallel budget checkpoint from incoming main:
30 October UX-01 continuation: UX-F25 has bounded schedule acceptance22 and UX-F26 has [visual artifact acceptance03](evidence/ux-f26/acceptance03.json). The [contact sheet](visual_coverage.html) lists27 feature inventories,155 cards/79 exact originals and explicit missing coverage. Main8ae2acf recurrence/FX records are preserved exactly; combined production97 passes239 fresh JVM cases and four enlarged reader modes. Final integrated compact200/local-validation/backup-stop checks and exact wallet/APK/OS/current-boot runtime pass. [Final delivery acceptance](evidence/ux-integration/delivery-acceptance01.json) preserves exact original wallet/APKs/runtime, current source snapshots and scoped test binaries. The owned emulator/AVD/private ADB and9072 unused generated files are retired; current APKs, proof and the active preview/log remain useful and retained. [Design PR #9](https://github.com/KyrellosAyman/saldovault-android/pull/9) contains these verified updates. Nine registered design owners and the whole-screen matrix remain open; the active peer owns the shared design passes and has an unmerged F18 acceptance. Google and independent release gates remain separate.

29 October UX-F23 checkpoint: [bounded acceptance96](evidence/ux-f23/acceptance96.json) qualifies candidate95/native96 with227 fresh production JVM cases, lint0errors/31warnings, eight actual reader modes/319 exact hardware shortcuts, nine timestamp-qualified polite status events and three final ordinary stopping/navigation cases. Exact wallet/device/runtime recovery, an empty crash buffer and no ANR since boot pass. Pre-reader frames remain observations; full caption geometry is qualified after reader focus. Earlier85 dialogue/ordinary and47 local-file cases retain their exact scopes. Original failures and the explicit criterion correction stay in [the design record](UX_F23_BACKUP_JOBS_DESIGN.md). Live Google, full functional/staging, physical/acoustic, signing/minified/ARM and final-release gates remain open.

29 October local backup checkpoint: UX-F21 has bounded candidate68 acceptance, alongside UX-F20 and UX-F27. Its12 ordinary-input/profile cases,8 actual TalkBack modes/454 exact shortcuts,6 native contracts, saved-state restoration and exact wallet/runtime recovery pass.226 fresh JVM tests pass; lint has no errors and24warnings. [Backup scope](UX_F21_BACKUP_DESIGN.md) and [sealed evidence](evidence/ux-f21/acceptance89.json) retain failed controls and historical build limits. UX-01 remains unfinished with its blocked closure step; remaining design dependencies require a fresh ownership check. Independent functional, physical, acoustic, signing and live Google gates remain open.

29 October continuation: bounded UX-F27 delivery and UX-F20 report/CSV design
acceptance reduce the remaining UX-01 design owners to15. Their exact scopes are
in [the closure record](UX01_CLOSURE_GATES.md); the dated17-owner assessment below
is retained. UX-F21 is the next unowned design dependency. These scoped results
do not close independent functional, physical, signing or final-release gates.

29 October2026 F16 completion: all six tickets are verified in their declared
API36 debug emulator scopes. Merged10 source `aa4a9c9b` implements the reviewed
restored-payment identity and reversal-ownership guards.239 fresh JVM cases and77
selected Android executions/70 distinct methods pass, including all18 allocation
cases and an actual reboot.17 supporting cold guards preserve the exact wallet
and raw Room state. Original OS/permission flags restore; both unsigned consumer
APKs remain below150MB with16KB alignment and nine pinned models. Lint has0errors,
28warnings and2hints. All eight financial OS modes now pass on those app/test
binaries: English/Arabic, both themes, normal/200% text, 72 native phases,
actual payment/correction, cold readback and exact wallet/OS recovery. Independent
review rehashes 5,141 originals, and 112 PNGs have direct visual review. The failed
initial Arabic-light attempt is retained separately; the reviewed host arrival
guard passes the fresh complete journey. Both landscape/IME and both same-fixture
before/current comparisons pass with exact wallet/OS recovery. Four read-only
Maestro modes are independently qualified, including 16 native fixture/restore
cases and 12 reviewed originals. Eight actual TalkBack modes pass with 1,284
hardware shortcuts and 64 Switch role/state proofs, retaining the normal and
enlarged test-binary scopes separately. Final AndroidTest lint analysis passes
with zero errors, 28 warnings and two hints. The bounded runtime audit finds no
target-app crash or ANR, with historical system failures retained. This closes no independent
physical, signed-release or speech gate. See [current evidence](F16_RECURRING.md)
and [final acceptance](evidence/f16-recurring/ux-f16-final-acceptance01.json).

F17 budgets and historical rollover completes all four tickets in its declared
API36 x86_64 debug emulator scope. Normal/enlarged UI,140% and compact200%,
encrypted persistence, eight actual TalkBack modes/1038 shortcuts, read-only
Maestro and the unchanged historical30s oracle pass. Exact original financial
rows are independently checked; original69 adds its explicit synthetic fixture.
Build64 passes65 fresh app JVM cases and162 unchanged core reports, lint0errors/
28warnings, and both unsigned consumer packaging/alignment checks. No physical,
audible speech, ARM/minified runtime, signing or final-release gate is closed.
See [F17 acceptance](F17_BUDGETS.md) and
[the final packet](evidence/f17-budgets/acceptance-final69.json).

29 October 2026: UX-01.1 has bounded Statistics acceptance53. Normal/enlarged
native and OS-input checks, four actual TalkBack modes/268 hardware shortcuts,
exact wallet/device restoration and independent runtime52 pass. Production13
executes226 JVM cases; final native-only50 retains that unchanged production
scope with fresh lint0errors21warnings. Inventory54 covers native routes,
dialogs, providers and notifications; shared review55 retains byte-identical
F03 components. UX-01.4 remains blocked on17 incoming feature-design acceptances
and the whole-screen matrix, as [assessment56](UX01_CLOSURE_GATES.md) records.
Earlier watchdog/teardown failures remain unresolved and retained. No physical,
acoustic, ARM/minified runtime, signing or final-release gate is closed.

29 October2026: the compact F03/FX integration checkpoint has scoped debug
emulator acceptance. Build02 executes67 app JVM cases and reuses171 unchanged
core cases; final test build08 has lint0errors21warnings. Selected native
regressions, five Rates layout profiles, six actual reader/font phases and a
read-only GUI journey pass with exact raw-wallet/OS restoration. Original
wrapper failures remain separate from independently qualified native packets
and late readback. Whole UX-01,17 remaining design passes, the real-user study
and independent final-release gates stay open. See
[integration scope](COMPACT_F03_INTEGRATION.md) and
[acceptance](evidence/compact-native/f03-integration-acceptance11.json).
Earlier checkpoint paragraphs below retain their original build scopes.

UX-F15 remains active. Rates05 removes the reproduced date/provider/busy-state
defects in its copied-state matrix, but independent pixels expose insufficient
contrast on the default disabled Refresh label. Candidate08 reuses the existing
readable button colors; its66 fresh app JVM cases and lint0errors18warnings pass.
Five affected layout profiles and independent contrast review08 pass with exact
wallet and display restoration. Reader09 then reproduces an enabled native
Refresh target below48dp; candidate10 adds explicit minimum layout height and
retains the strict reader guard.66 fresh app JVM cases and lint0errors18warnings
pass; candidate10 runtime/layout/GUI acceptance remains open. Reader06–09
failures, complete original-wallet restoration and exact device restoration are
retained separately. No new release acceptance follows. See
[Rates design scope](UX_F15_RATES_DESIGN.md).

UX-04 acceptance13 completes the period/filter/privacy ticket on merged debug product11/test13, within API36 x86_64 emulator scope.165core/61app JVM and lint0errors15warnings pass.73 selected native methods qualify exact views, retained filters/reversals, safe long-text viewport, masking/Recents, localized-note search, actual font1 TalkBack and direct due notifications. Original failures and intrinsic-only test11 frames remain retained. Complete raw wallet and accessibility/font/UID/notification-permission restoration pass. The selected ticket returns to UX-01 shared audit; real-user study,200% reader, actual service/scheduler, phone, signed/minified/ARM and final delivery gates remain separate. See [UX-04 acceptance](evidence/compact-native/ux04-acceptance13.json).
F16 UI implementation, 29 October 2026: candidate07 implements the bills,
schedule-edit and actual-payment refinements. Source review and 70 fresh app
JVM tests pass. Thirteen normal-text component methods have scoped passing
results across retained test versions on the same app APK; this does not qualify
the final whole class or enlarged matrix. Exact empty-wallet guards pass.
Parallel F15/F03 integration, full viewport and actual OS/reader journeys remain
pending. See [presentation scope](evidence/f16-recurring/ux-f16-presentation-acceptance.json).

F16 prerequisite FX-02, 28 October 2026: 164 fresh core tests and two current
API36/x86_64/debug native cases pass. Actual transfers and fees remain separate
from reference quotes through mortgage allocation, reversal, correction and
encrypted database reopen. No production change; private cleanup and exact
wallet preservation pass. Whole FX UI/live-provider, UX-F16 and independent
release gates remain open. See [acceptance](evidence/f16-recurring/fx02-acceptance.json).

F16 REC-05, 28 October 2026: explicit default-off consent and funded due
preparation are implemented without ledger/payment initiation. Current native
qualification passes 67 executions across 60 distinct methods, including
preparation, accounting, matching, funding, actual worker and four-mode minimal
UI checks. Exact wallet, private cleanup and restored host settings pass. Failed
product tests and harness diagnostics remain retained. Actual save/edit/opt-out,
full UX/accessibility, FX-02 integration and independent release gates remain
open. See [acceptance](evidence/f16-recurring/rec05-acceptance.json).

F16 REC-04, 28 October 2026: eleven focused encrypted native cases and twenty-four
existing regressions pass on development25/API36/x86_64/debug. Principal,
interest/fees, partial and overdue history, all three native currencies, immutable
bank evidence and allocation-specific correction are verified. New identity and
economic ownership guards refuse ambiguous history atomically. Exact actual
wallet and private cleanup guards pass. REC-05, full payment UX and independent
release gates remain open. See [acceptance](evidence/f16-recurring/rec04-acceptance.json).

F16 REC-03, 28 October 2026: twenty current development25 debug native cases
pass on the dedicated API36 x86_64 emulator. Same-account due ordering, committed
balance/payment rechecks, denied/granted delivery, collision-safe notification
identities and legacy migration are implemented and tested. Seven actual-wallet
fixtures restore exactly; four normal-text EN/AR theme renders cover only the
shared funding caption. REC-04–05, complete UX and independent release gates
remain open. See [acceptance](evidence/f16-recurring/rec03-acceptance.json).

F16 REC-02,28 October2026: current encrypted scheduling7/7 and actual reboot
prepare/verify1/1 each pass on their pinned development25 debug APKs. Future-only
edits preserve audited history and original slot IDs; a same-day backward-time
regression is fixed after a retained failure. Implemented/tested service scope
is separate from pending UI edit controls, REC-03–05, UX-F16 and final release.
See [current receipt](evidence/f16-recurring/rec02-acceptance-02.json).

28 October 2026, F16: REC-01 is implemented and verified only for development25
debug recurrence scope:164 fresh core tests and2 API36 x86_64 encrypted-storage
cases pass. Selected weekdays/count persist; month-end/nth anchors, DST gap and
overlap, and pause/resume are covered. REC-02–05 and UX-F16 remain open. Long-path
build failure and native/core red results are retained. This does not qualify a
signed release, physical device, or unrelated feature. See
[scope and evidence](F16_RECURRING.md).

F15 completes all seven multi-currency/automatic-FX tickets in their recorded
scopes. Final debug25/API36 x86_64 acceptance passes 226 JVM, 74 selected native,
five normal and five enlarged UI cases, eight actual TalkBack modes/78 keyboard
shortcuts, offline constrained workers and live primary/fallback recovery.
Financial fingerprints are restored. Lint has zero errors/18 warnings; both
unsigned consumer APKs remain below150MB and pass16KB alignment. Provider
cooldowns, immutable quote revisions and historical/as-of boundaries have
regressions. Failed controls are retained. Physical ARM, minified runtime,
signing/distribution and independent final gates remain open. See
[F15 scope](F15_MULTI_CURRENCY.md) and [acceptance](evidence/f15-fx/acceptance.json).

F14 actionable work has scoped debug acceptance with concurrent F02 main integrated: six tickets verified, QA-08R1 blocked by unavailable original failing state. Current enlarged11/11, compact6/6, landscape6/6, normal/domain/shared34/34, both chooser callers, eight actual reader modes/428 exact shortcuts, OS Save/cold exact-wallet readback and unchanged owning1/1 pass.222 JVM scope and lint0errors18warnings pass;16KB debug package checks and37 unchanged x86 payload inputs retain exact pins. Failed controls and system diagnostics remain separate. Published TEST24, physical, owner signing, acoustic and whole-app gates remain open. See [F14 acceptance](evidence/f14-categories/acceptance-final27.json) and [scope](F14_CATEGORIES.md).

F02 acceptance49 completes all six feature tickets in their declared synthetic emulator scopes. Final native, reader, GUI, physical-visibility and exact recovered-checkpoint checks pass. All 61 app JVM tests and 155 unchanged core reports pass, with lint 0 errors and 15 warnings. Both unsigned consumer APKs remain below150MB and pass16KB alignment. Original failures and the legacy preference-timestamp qualification remain retained. Physical phones, owner signing, ARM/minified runtime, acoustic and independent release gates remain open. See [F02 final acceptance](evidence/f02-languages/ux-f02-acceptance49.json).

F02 functional acceptance25/36 is bounded to the dedicated synthetic API36 debug emulator. Mixed records, ISO dates, three currencies, localized months, actual TalkBack at normal/200%, persisted language choices, Arabic Android permission/picker flows, actual bilingual Gboard input and real provider PDF output pass in their recorded scopes. Production32 preserves raw date input while normalizing its display; exact financial rows and the qualified recovered checkpoint survive. UX-F02, final integration/lint and independent release/hardware gates remain pending. See [acceptance25](evidence/f02-languages/l10n02-acceptance25.json) and [acceptance36](evidence/f02-languages/l10n03-acceptance36.json).

F02 L10N-01 bounded debug acceptance: candidate07 production/fixture11 passes61 app JVM cases and reuses155 unchanged core reports. Complete normal08 has11/12 passing cases; corrected category11 passes1/1 with16 validation cells, and changed feedback/record surfaces pass5/5 at200%. Independent readback preserves all financial SQL rows, four account IDs/eight journals and the explicitly qualified recovered checkpoint. Legacy setup lost four preference timestamps; the original oracle and failed runs remain retained. At that earlier checkpoint, direction, Arabic OS, TalkBack/keyboard, final lint and full-feature/release gates were pending. See [F02 evidence](F02_LANGUAGES.md) and [acceptance11](evidence/f02-languages/l10n01-acceptance11.json).

UX-F04 has bounded development25/API36/x86_64/debug/4KB/SwiftShader first-launch
design acceptance. Language choice, individual optional access, nearby retry
guidance, actual selected/all/none/refusal Android dialogs, recreation and
originating tabs pass. Final EN/AR dark/light normal/200% layout checks and eight
actual TalkBack hardware-keyboard modes cover the changed surfaces. Two GUI
flows and independent cold readback retain one1234minorEUR opening and original
seed rows.206 JVM scope and lint0errors15warnings pass. The crash buffer retains
one classified shell uiautomator failure; app events show no ANR/crash and app
exits are USER REQUESTED. No physical installer, full current revocation/capture,
signed/minified runtime, ARM, audible speech, live Google or final release
acceptance is transferred. See [scope](UX_F04_FIRST_LAUNCH.md) and
[acceptance](evidence/ux-f04/acceptance.json).

UX-F06 has bounded development25 debug/API36 x86_64 design acceptance: amount/account-first entry, optional draft details, signed compact rows and a single detail/correction/reversal path. Final normal/200% financial cases pass110.415/115.314s across four modes; interrupted reversal recovery1/1 retains all history. Deep actual TalkBack keyboard checks pass133.889/151.534s,78/76 evdev shortcuts, with exact wallet preservation and focus return after traversing confirmation controls. Compact320dp and landscape140% pass;20 selected originals inspected.205 JVM reports pass,lint0errors24warnings;37 bundled/native inputs unchanged. Exact hashes and earlier73/8-case scopes remain recorded. Original failures and rejected focus experiments are retained. No owner-signed/minified/ARM/consumer-size/speech/liveGoogle/final acceptance is transferred. See [UX-F06](UX_F06_LEDGER_LIFECYCLE.md) and [acceptance](evidence/ux-f06-ledger/acceptance.json).

UX-E11 bounded date acceptance on BUILD120/test118: red119 fails all8 empty/impossible-date cells in56.914s,showing raw English parser text in both languages. SplitEditor now catches only DateTimeParseException and supplies a localized instruction;strict parsing,future guard,transaction and storage remain. Identical native method passes normal121 (54.967s) and200%122 (56.2s),16 useful date cells. Existing note/future method123 also passes64.862s,8 cells. Actual bilingual normal Maestro124 passes209s,rejects empty/2026-02-30,checks exact2026-01-01 correction/error clearance and cancels to965EGP.3 selected native cases and30 current originals inspected of42 retained;other12 mode frames are not claimed visually reviewed. Full native wallet/appearance guards restore.

BUILD120 passes143s:44 app JVM execute/155 unchanged core reports reused,zero failures/errors/skips;lint0errors13 reported warnings;debug/test/R8 compile. Unsigned consumer ARM137775277B/x86138959676B,37 unchanged bundled/native inputs perABI,11ELF/ABI and ZIP16KB pass. Postflight125 verifies exact installed120/test118 hashes,current sources,font1.0,all4 optional grants denied/offline and the unchanged138-byte historical keystore2 diagnostic with classified exits. This accepts date rejection/correction only;no valid split/correction Save,new keyboard geometry,whole split/UX,minified/ARM,speech/liveGoogle,owner-signed25/tag/release or final acceptance. Earlier split scopes keep their exact94/106 identities. See [acceptance126](evidence/ux01-editors/split-dates-acceptance126.json),[selected visuals126](evidence/ux01-editors/split-dates-visual126.json) and [postflight125](evidence/ux01-editors/split-dates-postflight125.json).

Bounded split-draft and focused-field acceptance on BUILD106/test104: both Arabic200% themes reproduce the hidden second amount (red104,0/1,23.392s). The existing shared Field now requests visibility after focus/keyboard changes;the unchanged method passes105/106 in25.423s,with the full field543..692 above action724 instead of876..1025. Current normal108/200%107 draft matrices pass1/1 in127.394/127.543s;shared focus passes5/5 at each size in134.075/146.486s. Actual bilingual200% Maestro114 passes170s after retained111/113 heading-target navigation failures. Total13 selected native cases,64 full actions/32 keyboard states,48dp touch and31–32px IME clearance pass. Exact native wallet/appearance guards restore;Maestro Cancel retains965EGP.66 selected current originals inspected of122 retained;other56 are not claimed visually reviewed. Large English tags-label wrapping/body-edge outlines remain a scoped observation.

Full BUILD106 passes144s:43 app JVM execute and155 unchanged core reports are reused,zero failures/errors/skips;lint0errors13 reported warnings;debug/test/R8 compile. Unsigned consumer ARM137775277B/x86138959676B,37 unchanged bundled/native inputs perABI,11ELF/ABI and ZIP16KB pass. Postflight112 binds exact installed106/test104 hashes,current sources/font1/all4denied/offline and the unchanged138-byte historical keystore2 diagnostic with individually classified exits. No valid split Save,owner-signed25/tag/release,all-field-outline,whole split/UX-01,minified/ARM,speech or live Google acceptance. Next small check:empty/malformed split dates. See [acceptance115](evidence/ux01-editors/split-draft-acceptance115.json),[selected visuals115](evidence/ux01-editors/split-draft-current-visual115.json) and [postflight112](evidence/ux01-editors/split-draft-postflight112.json).

UX-E11 guidance checkpoint BUILD94:normal/200% native1/1 each verifies16 localized missing-note/future-date cells after retained red93;actual bilingual Maestro148s and28 inspected originals pass. Full wallet/appearance guards restore;postflight exact94 hashes/source,font1/all4denied/offline and old138-byte keystore2 diagnostic remain scoped. Full build142s executes43 app JVM,reuses155 core reports;lint0errors24warnings;debug/test/R8 compile;unsigned consumers137775277/138959676B with unchanged models and ELF/ZIP16KB pass. This accepts only guidance. Split draft/keyboard/all dates,whole UX-01,minified/ARM/speech/liveGoogle/owner-update/recovery and other mandatory gates remain open. No owner-signed25/tag/release. See [acceptance98](evidence/ux01-editors/split-validation-acceptance98.json).

Current UX-E10 bounded result, unpublished development25 BUILD86:Arabic signed reconciliation balance now renders left to right using the existing field capability. Native red85 precedes4 passing current normal/200% methods,one actual bilingual200% Maestro110s and96 inspected originals.48 complete actions/24 keyboard states and8 glyph-order cells pass;all native wallet/appearance fingerprints restore. Full build150s:42 app JVM execute/155 unchanged core reports reused,lint0errors24warnings,debug/test/R8 compile. Consumer ARM137775277B/x86138959676B remain below150MB,37 bundled/native inputs perABI unchanged and ELF/ZIP16KB checks pass. Exact installed86 postflight remains denied/offline/font1.0;138-byte old keystore2 diagnostic is retained. Other UX/dialog/accessibility,older screenshot/renderer findings,minified/ARM/speech/liveGoogle/owner-update/recovery/final gates remain open. No owner-signed25/tag/release. See [UX-E10 evidence](evidence/ux01-editors/reconcile-acceptance91.json);next small scope is [UX-E11](UX01_SPLIT.md).

LED-03 bounded debug acceptance: exact68/68 native in113.679s; Maestro preflight4s, English87s and Arabic90s each1/1;12 originals inspected. Guarded readback confirms one125minor expense plus reversal/five documents, cash11377 and prior wallet rows unchanged. Current debug/JVM/lint passes; final consumer R8/signing/sub150MB qualification remains open after final guards. Legacy overwritten learning cannot be reconstructed, shared UX/localization findings stay open, and no speech/ARM/liveGoogle/final-release acceptance is claimed. See [LED03_UNDO.md](LED03_UNDO.md) and [acceptance](evidence/led03-undo/acceptance-03.json).

LED-02 accepts only bounded green03 debug25 split/refund/correction criteria:49 selected native cases, six Maestro flows and exact final wallet readback pass, with19 originals inspected. Two archive failures, hidden-error UI/JVM failures and two optional-metadata guard failures remain retained. Canonical posting identity protects archived-category history; original rows/evidence/tags and exact replacement/reversal amounts are preserved. Full build has152 reused core/33 executed app JVM results, lint0errors24warnings, and under150MB unsigned consumer APKs with unchanged speech payloads. Arabic IME clipping/refocus, technical detail text and persisted category localization remain shared UX/L10N findings. Signed25, ARM/full accessibility, speech/liveGoogle and every independent final gate remain open. See [LED02_CORRECTIONS.md](LED02_CORRECTIONS.md).

LED-01 accepts bounded debug25 exact money/FX and income/expense/transfers/repayments:184 current JVM,44 selected native, exact final wallet readback and English/Arabic Maestro1/1 each pass, with12 originals reviewed. Three FX baseline failures remain retained. Fees are explicit and transfer/repayment principal does not duplicate cashflow. Both unsigned consumer APKs stay below150MB with unchanged speech payloads. Signed25/ARM/full accessibility, shared UX/localization, large-history performance, speech/liveGoogle and final gates remain independent and open. See [LED01_LEDGER.md](LED01_LEDGER.md).

ACC-03 accepts bounded debug25 reconciliation and account history:42 current selected native cases, exact wallet readback and six passing Maestro flows. Eight physical whole-row taps span both languages/themes and three reporting currencies;18 original images are reviewed. Exact adjustment/reversal postings and all prior account balances/rows are preserved. Full build has148 reused core/32 executed app JVM results, lint0errors24warnings and both unsigned consumer APKs below150MB. Original UI/JVM failures stay retained. Signed25, ARM/full accessibility, audit-prefix localization, speech, live Google and final gates remain independent and open. See [ACC03_RECONCILIATION.md](ACC03_RECONCILIATION.md).

ACC-02 accepts bounded debug25 instrument mapping:179 JVM and40 selected native cases pass; actual English/Arabic Add/error/edit steps and two passing Maestro follow-up phases are independently read back with exactly two added methods and all other stored rows preserved. Ten originals are inspected. The failed combined journeys remain failed, and nested-editor keyboard refocus remains a shared UX item. Both unsigned consumer APKs stay below150MB with unchanged speech payloads. No signed25/ARM/full UX, live Google or final acceptance is transferred. See [ACC02_INSTRUMENTS.md](ACC02_INSTRUMENTS.md) and [DEV25_VALIDATION.md](DEV25_VALIDATION.md).

The unpublished development25 candidate adds bounded CLEAN-01J acceptance: failed current checkpoint creation cleans only its newly created payload. Native baseline0/1 becomes1/1 in1.026s; selected upload contracts30/30 in44.266s and English/Arabic Maestro1/1 in42s pass. Existing files and the owning case's full wallet fingerprint are preserved; both current original UI images are inspected. Build/JVM/lint/packaging pass within [DEV25_VALIDATION.md](DEV25_VALIDATION.md)'s scope. Signed25, process-kill/disk-full and historical orphan gates remain open; published TEST24 is unchanged.

Development24 source5666a99 qualifies only the CLEAN-01I scope: debug6/6 in72.168s, 16 dialog originals, signed23â†’24 preserved-install update and actual Arabic picker38s/return9s/recovery83s each1/1. A native safety23 export authenticates before update; current3391-byte re-export preserves64000 original PCM bytes and cold restart retains the declared wallet. Eight current signed24 visible originals are reviewed; one protected provider dialog is excluded and two preupdate23 frames remain separate. Both signed APKs use the pinned owner signer and remain below150MB; ARM is BUILD-ONLY. Private experimental TEST24 is published at qualification49ed2b8, with all four actual download hashes verified in [publication-01.json](evidence/clean01i-import-language/publication-01.json). All independent feature, security, accessibility, speech, live Google and final-release gates remain open. See [DEV24_VALIDATION.md](DEV24_VALIDATION.md). Development25 cleanup changes remain separate and unpublished.

CLEAN-01H adds bounded signed23 native import-picker process-death acceptance:27/13/48/32-second Maestro phases each1/1, explicit appearance-marker restore, authenticated3381-byte re-export, exact64000PCM bytes and cold persistence. Ten visible current originals are inspected; the protected interruption dialog is excluded from visual-content acceptance. Failed viewport and setup guards remain recorded. Production/APK unchanged; parent cleanup, localization, security and final gates stay open. See [CLEAN01H_IMPORT_PICKER.md](CLEAN01H_IMPORT_PICKER.md).

Published 24 October 2026: [development 23 private experimental TEST](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.23), qualification b53157409dff8479a0e121affc6ebdae93b23378 and code source 2d1734f. Both APKs and both metadata files were actually downloaded and match exact sizes/SHA256; author/uploader KyrellosAyman, private visibility, prerelease state and remote tag are verified. [publication-01.json](evidence/dev23-owner/publication-01.json) supersedes pending-publication fields below. ARM remains BUILD-ONLY, and final release is withheld.

Additional signed23 QA, CLEAN-01G: actual background-process death during DocumentsUI export returns clear native interruption semantics, retains the known wallet and permits an authenticated new retry.26s/14s/34s journeys each1/1;64000 original PCM bytes match and cold restart retains known records. Seven visible originals reviewed; the black interruption-dialog region is excluded from contrast acceptance. Source/APK unchanged, Englishdark/normalfont only. Parent CLEAN-01 remains open. See [CLEAN01_PROCESS_PICKER.md](CLEAN01_PROCESS_PICKER.md).

Development23 owner-signed TEST qualification passes its bounded x86 gates:22to23 preserved-install update, wallet126s, same-install recovery113s, category errors102s, fresh offline recovery95s and native audio re-export32s, each1/1. Both actual cold restarts retain the declared synthetic records; one64000-byte original PCM roundtrips exactly. Eighteen owner and five visible fresh originals are reviewed; four protected fresh frames are excluded from content review. Code source2d1734f, pinned signer, ARM137791484/x86138975195bytes,11ELF-perABI/ZIP16KB and37unchanged native/model entries perABI verified. ARM stays BUILD-ONLY; publication/download verification is recorded above. See [DEV23_OWNER_TEST.md](DEV23_OWNER_TEST.md). Earlier pending signed23 statements are historical debug checkpoints. All other mandatory gates remain independent and open.

Development23 UX-01B accepts only Add/Review layout and named native actions on the debug API36x86 emulator:12actual-font modes zero overlap/48dp, Maestro244s1/1, exact full wallet preservation after fixture-row restoration, Settings return/recreation1/1 and26 selected originals reviewed. Current app28JVM executed/core143unchangedreports reused/lint0errors24warnings/debug/test/R8 and sub150MB unsigned consumer packaging pass. Owner-signed23/minified/ARM runtime remain unverified. UX-01C/UX-01D and all broader release gates stay open. See [DEV23_VALIDATION.md](DEV23_VALIDATION.md).

Published24October2026: [development22 private experimental TEST](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.22) at qualification cae27dfff6a369181b87ed85cfb9afa176dd546e, code source20b485e. All four actual authenticated downloads match local sizes/SHA256; author/uploader KyrellosAyman, pinned tag and private visibility verified. Evidence: [publication-01.json](evidence/dev22-owner/publication-01.json). ARM remains BUILD-ONLY and final release is withheld. Pending-publication language below describes the earlier qualification checkpoint.

Development22 now has bounded pinned-owner x86 emulator update, four-mode wallet, wrong-secret/corruption and same-install restore acceptance, plus independent fresh local recovery and exact64000-byte original PCM roundtrip. Current final receipts supersede earlier pending22 fields; publication remains pending. ARM is BUILD-ONLY and actual playback, broad font/TalkBack/state/speech, CLEAN/JOB/SEC, live Google and final gates remain open. See [DEV22_OWNER_TEST.md](DEV22_OWNER_TEST.md) and [DEV22_FRESH_RECOVERY.md](DEV22_FRESH_RECOVERY.md). Earlier checkpoint statements below retain their exact historical scope.

JOB-01C2 now accepts an injected orphan schedule across an actual debug-emulator app-process stop/start: PID7506 stopped/absent, native Maestro PID7695 shows interruption/off before cleanup1/1 in20seconds, verifier PID7846 passes1/1 and restores the full wallet fingerprint with sealed ciphertext unchanged; related6/6 passes. Preparation is intentionally interrupted, not passed. Production APKs are unchanged. This does not close real Enable commit boundaries, durable generation-secret binding, pruning/reboot/powerloss, live Drive or parent JOB-01. See [JOB01_STARTUP.md](JOB01_STARTUP.md).

JOB-01C1 accepts bounded startup-reconciliation helper behavior on unpublished22: native red1/4, focused5/5, current explicit regression40/40,140% guidance1/1 and bilingual native Maestro1/1 in59s. Fourteen original images were inspected. The preceding39/40 keyboard failure is retained as open QA-09B-IME1; diagnostic replays establish no cause or correction. Build28 app JVM/142 unchanged core reports reused, lint0errors/24warnings/debug/test/R8 and sub150MB consumer packaging checks pass. Actual process-startup/pruning/reboot/powerloss and parent JOB-01 remain open. See [JOB01_RECONCILE.md](JOB01_RECONCILE.md) and [QA09B_KEYBOARD.md](QA09B_KEYBOARD.md).

Working22/code22 L10N-01A accepts the bounded stored-restore-status localization fix: unchangednative1/1 normal and1/1 at140%, selected7/7 and nativeMaestro1/1 in36s;26 originals inspected. Storedstatus/fullwalletfingerprint preserved, unknownstatus unchanged. Build28appJVM/142unchangedcore reportsreused,lint0errors24warnings/debug/test/R8; unsigned137726125/138910524bytes, fresh11ELF/ZIP16KB/package/debugcertificate/installedhashes and37unchangednative/assetsperABI checks pass. Parentlocalizationaudit andallothermandatorygates remainopen. Signed22/minifiedruntime/publication unverified. See [L10N01_STATUS.md](L10N01_STATUS.md) and [DEV22_VALIDATION.md](DEV22_VALIDATION.md).

Latest published experimental TEST is development21/code21/schema1, stablepackage com.saldovault.app: [private prerelease v0.1.0-dev.21](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.21). Immutable qualificationtag82fcd601f77fe456df2dfcbb97cb902483c52cef; allfour actualdownload sizes/hashes verified, KyrellosAyman author/uploaders, private visibility confirmed. ARM137791484bytes is BUILD-ONLY; x86138975195bytes has only the bounded signedemulator qualification below. Publication evidence: evidence/dev21-owner/publication-01.json. Development22 work is separate and unpublished; its bounded L10N-01A acceptance is recorded above. Finalrelease remains withheld.

Current signed21 TEST qualification accepts bounded x86 same-signer20to21 update, two native Maestro journeys1/1 each (50s/111s), wrong-secret/corruption refusal, valid same-install recovery and actualcoldPID5741to6027. Originalrecords/tags/975EUR and appId/first-install time survive;13 current native originals inspected. Both pinnedowner candidates pass11ELF/ZIP16KB/package checks,137791484/138975195bytes. ARM remains BUILD-ONLY;4096byte kernel is not16KB runtime. Private TEST publication/download verification now passes; see the publication receipt above. See [DEV21_OWNER_TEST.md](DEV21_OWNER_TEST.md). All mandatory gates remain independent; stored restore-status localization is open.

Prior CAT-02A green01 accepts the one-line ledger icon constraint removal: focused1/1 covers12 modes/24 fittinglayouts, selectedUI5/5 and realledgerMaestro1/1 in120s;16 originals inspected. Build2m27s app28JVM/core142 unchangedreports reused, lint0errors24warnings/debug/test/R8/currentpackage checks pass; unsigned137726125/138910524bytes. Parentcategory/fullUX and original intermittent findings remain open. See [CAT02_ICON_LAYOUT.md](CAT02_ICON_LAYOUT.md). No owner-signed21/minifiedARM or finalrelease acceptance.

Prior CLEAN-01E checkpoint (1447460) bounded callback contracts pass3/3, lifecycle7/7, shared-dialog140%1/1 and unchangedMaestro1/1 in148s;18 actual images reviewed. Build2m41s app28JVM/core142 unchangedreports reused, lint0errors24warnings/debug/test/R8 and currentpackage checks pass, unsigned137726125/138910524bytes. Realprovider/processdeath/sourceownership and parentCLEAN remain open. See [CLEAN01_EXPORT_RESULTS.md](CLEAN01_EXPORT_RESULTS.md). No signed21 or finalrelease acceptance.

The earlier development21/code21 checkpoint was unpublished. JOB-01B2 currentgreen03 accepts bounded unavailable-secret worker recovery and visible localized guidance:3/3 focused,110/110 explicit regression, unchanged native Maestro1/1 and14 current images reviewed. Original baseline/race/default-visibility failures and expanded-options green02 retain their own source scopes. Build28 app JVM/142 unchanged core reports reused, lint0errors24warnings, debug/test/R8 compile; unsignedARM137726125/x86138910524bytes, fresh11ELF/ZIP16KB/package/debugsignature/installedhashes and unchanged native/assets pass. Earlier SEC-02A/JOB-01B1/A/CLEAN/PERF results retain their scopes. [DEV21_VALIDATION.md](DEV21_VALIDATION.md) records exact identities.

JOB-01 remains active for cross-store/process/dispatch/pruning/reboot/missed occurrences. SEC-02 remains a finding for actual Keystore loss/invalidation, process/power-loss durability and historical wallet-loss cause. Test-only SEC-02B now accepts real isolatedSQLCipher reopening8/8 in6.829s, with all production APKs byte-identical to B2; it does not prove Keystore loss or process death. Remaining CLEAN-01/original UX/performance/full accessibility/liveGoogle/signed-minified-ARM/speech/hardware gates still block final release.

Historical published experimental TEST: **0.1.0-dev.20**, code **20**, schema **1**, stable package **com.saldovault.app**. This is an experimental TEST candidate. The owner requested emulator-only testing. [DEV20_VALIDATION.md](DEV20_VALIDATION.md) binds the clean debug regression and actual owner-signed x86 update/recovery separately. ARM64 remains BUILD-ONLY. Publication requires exact source/server/download verification; development19's publication remains historical in evidence/qa06-csv/publication-01.json.

QA-08 retains one localized message dismissal action and removes the redundant English-described icon. Clean normal72/72, explicit140%15/15 and bundled English smoke1/1 pass. Signed x86 native Maestro AR1/1 and EN1/1, pinned19â†’20 update and same-install encrypted recovery/cold launch preserve975EUR/two original records/tags. JVM reports core142/app27 contain no failures/errors/skips; app27 executed in the initial20 build, clean build reused both reports. Debug/test/R8 compile; lint0errors/24warnings. Original category-save and intermittent budget failures remain unresolved despite current passing cases.

Both signed APKs are below150,000,000bytes: ARM137,709,564bytes, x86_64138,893,275bytes. Certificate,11ELF libraries per ABI and ZIP16KB packaging pass. Models/native payloads match19 and remain bundled, with no additional recognition download or paid speech service. Speech quality/speed is unchanged; mixed errors remain substantial and draft review mandatory. Base uses Vulkan where supported; Arabic remains CPU. Natural held-out financial accuracy, long sessions, ARM/low-end execution, full accessibility, independent-device recovery, native OAuth/live Drive and cross-process upload/orphan cleanup remain incomplete. Historical wallet-loss/budget-stall causes remain unexplained. These checks do not authorize production.

The following experiment decisions retain their original version-specific identities and published-size statements. Historical development20 candidate validation is DEV20_VALIDATION.md.

Desktop QA-03 now accepts the bounded named-switch TalkBack keyboard check in both languages/themes, with actual evdev input and separately passing local Maestro settings navigation; full accessibility/spoken pronunciation remain open. [QA03_VALIDATION.md](QA03_VALIDATION.md) records current test identities and failures. [QA-04's Vulkan experiment](QA04_EXPERIMENT.md) was rejected: GPU device creation fails, CPU fallback runs, and the next collection method crashes. The experiment was reverted and the exact prior debug APK restored/retested. This is not an ARM crash diagnosis, but failed Vulkan initialization/reopen safety requires separate review and ARM runtime qualification. No speech improvement or new APK release is claimed.

[QA-04C1's CPU attention experiment](QA04_CPU.md) is also rejected: no mixed/read-Arabic word-error reduction, with nine-clip inference about35% slower on its one emulator run. Both native attention changes were reverted and the original APK hash/bundled inference reverified. The published APK remains97.86MB, with no added model download or paid service. No accuracy improvement or final-release gate is accepted from this experiment.

[QA-04C2's Moonshine Streaming Tiny Arabic comparison](QA04_MOONSHINE.md) finds better mixed/read-Arabic diagnostics and much faster ten-clip CPU inference, but rejects a default switch because the English control regresses0â†’20 word edits across22 words. Both offline native runners complete1/1; full raw outputs and fixed criteria are retained. The trial runtime/build changes were removed. The published97.86MB APK is unchanged, with no additional runtime downloads or paid service. Live streaming latency, natural financial accuracy, ARM and long-session gates remain open.

[QA-04C3's compact two-model routing experiment](QA04_DUAL_SPEECH.md) is rejected: Moonshine Arabic plus Whisper Tiny produces mixed86/98, read Arabic45/69 and English2/22 word edits, against current83/98,24/69 and0/22. Combined ten-clip inference123.22s exceeds the fresh76.97s baseline and fixed ceiling. Three offline native runners complete1/1; both assets are bundled in the101.21MB test harness. Latin script does not establish English/audio language, and short cuts lose context. No production change or new consumer APK is retained; the existing97.86MB owner APK stays unchanged. Other two-model approaches, financial accuracy, live partials, ARM and long-session acceptance remain unverified.

Historical development12 checkpoint: **0.1.0-dev.12**, code **12**, stable package **com.saldovault.app**. V11 fixes keyboard overlap and password editor input typing found during v10's signed recovery review; debug/test/R8 builds and151 JVM checks pass; lint0errors/17warnings and pinned-signature/15ELF+ZIP16KB checks pass. Its keyboard test passes all4modes and Android reports password/noAutoCorrect input. The remaining normal52-case run completed51passes/1budget-graph timeout; the initial timeout cause remains unestablished. All53selected unique cases subsequently have passing results across the keyboard test, normal52-run and focused repeats (budget alone and its4-case sequence). The original52-run remains51/52 and its timeout cause is unestablished; physical performance acceptance remains open. V10 passed151 JVM cases, lint0errors/17warnings, debug/test/R8 builds,9unique focused Android cases, pinned signature and15ELF/ZIP16KB checks. Its separate owner-signed API30 installation accepted the9â†’10 update and restored975EUR, custom category/tags, transcript and32000-frame original audio through the normal document picker. Three earlier UI focus-timeout attempts remain incomplete evidence. V9's completed49-case full regression and separate large-text results remain version-specific. Native Drive OAuth, physical Samsung SMS/voice/long-session/latency, minimum-supported-OS and real16KB execution remain unaccepted. The owner approved clearly labelled test APK delivery and received development11; this is not final-release authorization. Counts describe completed checks, not product-completeness percentages.

| Area | Implemented and completed evidence | Mandatory work still open |
| --- | --- | --- |
| Exact encrypted ledger | Integer money, balanced per-currency postings, assets/debt, refunds/splits/transfers/reconciliation. Audited atomic correction, tags and original evidence. V5 passed seven new encrypted-database workflow tests; v4 passed the earlier complete 31-case Android regression | Scale, owner key custody and hardware recovery. V10 concurrent-write restore guard and retained encrypted ledger/key marker pass in its7-case focused run |
| Three currencies | EGP/EUR/USD native balances; latest immutable reference rates for wealth; saved historical rates for cashflow and transfer fees; stale/missing labels; foreground and periodic refresh. Core valuation/reporting tests and earlier real provider HTTPS response pass | Live Android daily/offline/worker/day-rollover and physical-device execution; reference quotes must not be described as bank settlement rates |
| Recurring expenses/mortgage | Flexible day/week/month/year/nth-weekday calendars, pending/partial/overdue history, seven-day shortfalls, actual principal/interest/fees, bank evidence reclassification and undo | Hardware/background/notification/DST cases. Schedules prepare records; the app does not transfer money or assume a payment was made |
| English/Arabic design | Black Gold and Porcelain, RTL, bundled fonts, explicit native control/text roles, category/chart color guards. 144 normal-text contrast pairs and 16 chart accent/surface combinations pass. V6 fixed static English font weights and RTL FX equation direction; four clean v6 retakes were viewed. V7 strengthens light-mode error text | V7 normal captures were viewed; v9 large-text label/radio assertions pass all4 modes. Eight-image large-text visual completion, all-screen/TalkBack and physical display/lock review remain |
| Categories/icons/learning | Bilingual custom categories, 45 native Lucide icons, emoji/personal images, parent/notes/aliases, revisions/archive. Resolver guards and v5 archive/history tests pass; v4 complete suite included icon/audio portable restore and category studio UI | V11 category studio/history and portable icon cases pass; remaining broad real phrase understanding and accessibility. Ambiguous inputs remain in Review; no universal understanding claim |
| Read-only SMS | Allowlisted senders, card/account mapping, exact approved templates, intent/date/polarity/decline/refund and duplicate guards. Four v5 explicit Android phases pass: denied-read guard/setup, actual emulator receiver capture, duplicate Review and unchanged provider records on import | Current-build receiver rerun as needed, cold-start/locked-phone delivery, sanitized bank corpus, real installer/runtime grant and Android16 test. Play exceptions require review; Internet sideloading may be blocked in select markets |
| Long bilingual voice | Bundled local experimental recognition, encrypted overlapping windows, atomic transcript/drafts requiring review, playback/retention, interruption/resume and immutable transcript edits. Development14 completed actual offline English JNI and owner-signed R8 saved-audio transcription; its initial loading-state gap is fixed in development15 under current validation. Small-model Arabic/code-switch errors are documented in SMALL_SPEECH_REVIEW.md | Current version15 checks are independent. Natural AR/EN financial code-switch accuracy, exact amount/date/method/category, microphone, physical ARM/GPU/thermal/latency and5/30/60/120-minute sessions remain. Four-to-eight-second buffering does not meet the two-second partial-transcript stretch target. The old900-second software-emulator timeout remains historical failed evidence |
| Voice lifecycle | V6 separates recording from saved-file processing service types, no microphone permission for resume; explicit pause/background timeout state and shared native handle ownership/cancellation | V11 saved-processing permission, native VAD and native cancellation/idempotent-close checks pass. Remaining in-flight abort latency and actual Android16 timeout/revocation/background cases |
| Portable backup/Drive | Authenticated bounded framing/legacy reader, atomic validated restore, independent recovery secret, optional destination-key-sealed audio, narrow drive.file OAuth, 1MB resumable requests, download/hash verification, pagination and optional verified-copy retention/cadences. V4 complete regression included portable image/audio, corruption and transcript-only tests | V11 passed6 portable cases: image/audio recovery, damaged/wrong-secret rejection, secret wiping, concurrent-write rejection, transcript-only recovery and CSV idempotence. Earlier different-database-key restore evidence remains version-specific. Owner OAuth and live Drive/revocation/full storage/network/schedules/clean physical-phone recovery; cross-process upload-session resume and encrypted orphan cleanup remain incomplete; security/large-file review |
| Budgets/goals/reports | Scoped dated targets, reset/unused rollover, backed savings, archived plans, historical filters/tags and category drill-down, monthly income/spending zero baselines, native balance history, CSV import/export and Arabic/English PDF print path. JVM cases and v5 dated-budget integration pass | V7 workflow and cumulative-budget cases passed; v9 current49-case regression passes. Remaining: large reports, Arabic PDF/page ranges and actual providers/file pickers |
| Versioning/build/signing | Full local Git/history bundle; stable ID/schema1 and no destructive fallback. Same-debug-signer retained upgrade data/key marker passes through v10. V10 debug/test and R8 minified builds compile; its internal candidate uses the pinned owner signer. All15 native libraries and APK ZIP pass16KB packaging alignment | Owner signer is pinned and privately backed up. V10 API30 owner-signed update and portable-recovery runtime smoke pass; v11 minified same-signer update retains native wallet data. Owner custody, real16KB runtime and physical signed-release/device tests remain. Schema-change migration tests become mandatory if schema changes |

## Development12 changes under validation

Compact native typography, grouped settings/More, centered navigation, first-run access, localized Google status handling, inline backup-secret checks, app-marked Drive folder and newest-three verified-copy retention are implemented. The latest handoff build/minified/signature/alignment and162JVM cases pass; lint0errors/22warnings. Seven focused Android cases passed at d4f2002; later follow-up changes are build/JVM checked but not runtime-retested. Full current Android, visual and owner-signed upgrade acceptance remain pending. See DEV12_DESIGN.md and DEV12_VALIDATION.md. Native OAuth registration/live Drive and physical Samsung acceptance remain open.

## Prior completed build evidence

- **151 JVM tests on v11**: 137 core plus14 app tests, zero failures/errors/skips. New cases cover delayed lock-setting reads/writes and localized backup authentication failures. These cover finance, capture, dates, recurrence, backup framing/retention, rollover, balance history, tags/reversals, transfer total/fees/historical FX, text/chart contrast and foreground-type policy.
- V11 debug, Android test and R8 minified APKs compile (3m21s combined build). **Lint: zero errors, 17 warnings**. Ten concern dependency updates, one KAPT migration, three optional KTX styles and three SDK-int-policy constant warnings. The last three refer to inlined service-type integers selected by the SDK policy table; they are retained, not suppressed. Runtime compatibility still needs current Android/device evidence.
- Owner-signed internal minified v11 candidate: **37,991,556 bytes**, SHA256 `182595f58ccfd5c003a75e924805266fce8d4ead1a9a036ce4e1c10cc6f224b2`. The pinned signature, all15 native ELF alignments and ZIP16KB alignment pass. The preserved API30 owner installation accepted the 10â†’11 update without clearing data: signer/UID/firstInstallTime and975EUR native wallet/records/tags were retained. Physical runtime acceptance remains open; this is not release authorization.
- Historical results remain version-specific. V6 completed44/47 Android cases; v7 fixes its real balance-history crash and updates ambiguous UI selectors. The targeted first v7 run passed4/6 (including split correction, balance history, restore conflict and retained upgrade marker); two harness assertion failures are being repeated. Earlier passes are not automatically v7 passes. V5's seven personal-finance checks, upgrade marker and four explicit SMS phases are retained separately.
- Emulator OS failure before the first v5 install (`Lost network stack`), the host inference timeout and memory-exhausted concurrent-build attempt are retained as incomplete/environment failures. They are never counted as application passes. Heavy build and inference checks now run separately.

## Acoustic-routing diagnostic,23 October2026

QA-04C5 improves fixed public mixed/read-Arabic diagnostics without the English regression:58/98,11/69,0/22 versus83/98,24/69,0/22. Vulkan and real-refusal CPU fallback timing gates pass after preserving the normal CPU flash-attention setting during retry. Only that two-line retry correction is retained; no default-model or published APK change. Current retained debug/test/R8 compile, unchanged JVM165 reports and lint0errors/24warnings pass, plus actual bundled offline smoke1/1. Merged consumer size, exact Moonshine runtime array ownership, active cancellation/lifecycle, natural financial accuracy, long sessions and ARM execution remain adoption gates. See QA04_ACOUSTIC_ROUTING.md and its raw evidence.

QA-04C6 qualifies a research JNI ownership correction using unchanged Moonshine core/model/Java payloads and only two rebuilt wrapper entries. Candidate3/3 passes with exact ten-clip transcript equality and no timing regression. The native contract violation is corrected; short runtime heap measurements do not demonstrate leak reduction. ARM wrappers compile and retain16KB alignment but are not executed. No production recognizer/dependency changes; actual consumer integration, sub150MB packaging and lifecycle/long-session acceptance remain open. See QA04_MOONSHINE_OWNERSHIP.md.

## External prerequisites

QA-04C4 rejects one pinned fine-tuned Small Q2_K candidate after complete CPU and Vulkan ten-clip comparisons. Both regress mixed/read-Arabic/English accuracy; GPU speed does not waive that gate. Original app is restored with verified hash and bundled offline smoke1/1. No consumer change or broader checkpoint-quality claim. See QA04_FINETUNED_SMALL.md.

QA-04G1,23 October2026: a minimal Vulkan cached-device safety change survives three actual failed GPU initializations and CPU fallback transcriptions without the prior reopen crash. Emulator GPU execution is independently observed, but the measured variants fail the predeclared mixed-language accuracy gate and are reverted. Published owner APK remains unchanged. Retained safety source debug/test/R8 release builds pass; unchanged JVM task reports contain165 cases and lint has zero errors/24 warnings. Exact current evidence and scope are in QA04_GPU_RECOVERY.md. GPU availability does not close speech quality, live partials, long sessions or ARM hardware gates.

The owner must register native Google OAuth for the stable package/owned certificate and provide a signed-in test Drive account. A durable production signer has been generated once, pinned by public fingerprint, and privately backed up separately from source. Owner custody and physical-device signed-release verification remain required. Representative ARM64 hardware (including the intended Samsung Android16 phone), consented natural Egyptian Arabic/English recordings and sanitized bank messages are required to validate delivery, recognition, latency, thermal behavior, background execution and recovery. No paid/cloud speech or language-model fallback conceals these gaps.

The previous ephemeral debug signer was lost during an earlier environment reset; no production signer or released APK was ever replaced. The current debug signer is consistent across v3–v9 testing. Historical v1â†’v2 signer evidence does not establish v2â†’v3 continuity.

Bulk arbitrary bank-import mapping and receipt OCR are later approved additions. The current CSV importer has an explicit seven-column template. General local LLM inference is optional in the approved design; the rule/alias resolver must nevertheless satisfy held-out financial extraction gates before release.


FX-03A has scoped green02 acceptance: actual offline3/3, nine fixed UTC expiry/precedence assertions, current75/75 regression and four-mode cached-rate Maestro1/1 with4 originals reviewed. Build171JVM/lint0errors24warnings/debug/test/R8, unsigned137.73/138.91MB,11ELF/ZIP16KB/native asset and installed hash checks pass. FX03_CACHE.md and evidence/fx03-cache/acceptance-02.json pin the exact source/outputs. ParentFX-03 remains open for actual CONNECTED dispatch/reconnect/provider rollover/deviceclock. Original intermittent findings, owner-signed22/minified/ARM/recovery, accessibility/speech and liveGoogle gates remain independent; final release withheld.


CLEAN-01F is QA-only on the exact FX03A green02 outputs: real DocumentsUI cancellation1/1 in30s and complete fresh Downloads retry1/1 in46s. Both encrypted files authenticate with actual core and reject wrongsecret/corruption; first saved01 matches its active source, fresh02 preserves01. Five original cachefile hashes including4failed fixtures remain unchanged, with no portable staging BEFORE any newstartup. Current ordinarycallback sixcontrols1/1 in20.303s;4currentoriginals inspected. Initial extraBack cancellation failure47s and committed-output navigation failure35s remain failed. No app/test/APK change or rebuild. Independent source/evidence review no scopedP1/P2. CLEAN01_PICKER.md/acceptance-02.json pin EN/dark normalfont scope; fullactualjourney fingerprint/restore/AR/light/processdeath/storagefull/powerloss and parentCLEAN/final gates remain open.

Development23 UX-01D additionally accepts only the bounded debug normal-font Quick entry Cancel/Back/Save contracts and176s Maestro journey, with exact wallet preservation. See [UX01D_QUICK_CANCEL.md](UX01D_QUICK_CANCEL.md). UX-01C, owner-signed23 and all broader mandatory gates remain open; no final-release authorization.

Development23 UX-01C adds bounded debug navigation acceptance at actual100/140/200percent fonts:192 rows, full labels/centering/containment/48dp/selection, normal4/4 regression and55s Maestro1/1. Exact preservation and25 selected originals are separate evidence; the first SystemUI interruption stays failed. See [UX01C_NAVIGATION.md](UX01C_NAVIGATION.md). Current owner-signed/minified23, spoken accessibility, ARM and all other mandatory gates remain open.


## QA-09B-IME1A: Explicit keyboard interaction,24 October2026

Bounded debug23 test correction: controlled retained-focus clearance exercises existing failure capture1/1, physical tap recovery passes; owning/focused2/2 in50.171s, explicit context40/40 in365.050s, native bilingual Maestro1/1 in70s and guarded full-wallet verifier1/1.16 selected originals inspected, finalfont1.0. Production source/APKs unchanged; test-only build1m7s. Original39/40 cause remains unknown and parentQA-09B-IME1 remains open, separately fromUX-02. See [QA09B_IME_CONTROL.md](QA09B_IME_CONTROL.md) and exact evidence/qa09b-ime-control/acceptance-01.json. No signed23 or final-release acceptance.


## CAT-01A: Inline category validation,24 October2026

Accepted only for green04 unpublished debug23/API36x86/4KB scope. Actual error-Text baseline red08 fails0/1 with three hidden colours; corrected native normal1/1 and140percent1/1 pass all32 visibility/attribution/full-wallet cases. All32 originals plus four native Maestro originals inspected, inherited text sizes retained. Selected regression7/7 in285.566s and Maestro1/1 in157s pass; native prepare/verifier1/1 establish guarded full-wallet preservation. Build4m9s has core144reused/app29executed/lint0errors24warnings/debug/test/R8; unsigned ARM137726125/x86138910524bytes and37same native/assets each. Exact source/APK/installed pins in evidence/cat01a-validation/green-identities-04.json and acceptance-01.json. Earlier merged-node passes and prototype green03 are withheld, failed evidence retained. QA-08R1 and prototype Save-timeout causes remain unknown; CAT-01B Arabic hex direction and all independent gates stay open. No signed23 or final-release acceptance. See [CAT01A_VALIDATION.md](CAT01A_VALIDATION.md).


## CAT-01B: Arabic colour direction,24 October2026

Accepted only for green01 unpublished debug23/API36x86/4KB scope. Eight Arabic token-order failures become40/40 checks at100/140percent. Current native7/7 in324.261s includes exact plain #12AB34 storage and16 inline-error controls. Native Maestro1/1 in160s and prepare/verifier1/1 preserve the full wallet after guarded appearance restoration. All44 current originals inspected. Build3m4s: core144reused/app29executed/lint0errors24warnings/debug/test/R8; unsigned ARM137726125/x86138910524bytes and37 unchanged native/assets perABI. Source/output/installed hashes match. See [CAT01B_DIRECTION.md](CAT01B_DIRECTION.md) and evidence/cat01b-direction/acceptance-01.json. No font shrink, stored direction markers, new dependency or model change. Prior failed evidence and unrelated intermittent findings remain open; owner-signed23/minified runtime and broader final gates are independent.

## ACC-01: Accounts and exact openings,25 October2026

Accepted only for green03 unpublished debug25/API36x86/4KB, normal-font English/dark and Arabic/light scope. Baseline3/5 and failed Maestro01 remain retained. Current native19/19 in24.654s, Maestro1/1 in180s, prepare/verifier1/1 and eight inspected originals establish exact native openings, rejection/idempotency, archive/history and visible validation including delayed failure after dismissal. Current144core reports reused/30app executed, lint0errors24warnings, debug/test/R8 and under150MB unsigned packaging checks pass;37 native/model/license entries perABI stay unchanged. Installed/source hashes match. See [ACC01_ACCOUNTS.md](ACC01_ACCOUNTS.md) and evidence/acc01-accounts/acceptance-03.json. ACC-02/03 and the whole feature remain unfinished. Duplicate short-lived guidance remains a shared UX audit item; signed25, ARM, full matrix/accessibility, speech, live Google and all other mandatory gates remain open. No final-release authorization.


## LED-04 current native checkpoint,25 October2026

Ticket remains active until actual large-wallet native UI acceptance. Current frozen debug25 green04 passes188 JVM reports (154core reused/34app executed), lint0errors24warnings and exact82 native cases in221.021s. Concurrent84-attempt idempotency, guarded stale restore, final account overflow refusal and combined-boundary corrections/CSV/cancellation pass. Query comparison preserves1800exactIDs at2000 originals with median492.533â†’12.307ms; full110001-entry reports/filters and five commits preserve exact money. Large snapshot25.772s/payment14.263s/commit3.599–4.064s are findings to retain under PERF-01, not a premium responsiveness pass. Earlier interrupted81-run and failures stay retained. Exact source/build/runtime evidence: [LED04_STRESS.md](LED04_STRESS.md), evidence/led04-stress/pins-green-04.json and performance-green-04.json. No current consumer R8/size/signing qualification, ARM/low-end/16KB-kernel, speech/liveGoogle or final-release acceptance is established.


LED-04 candidate07 adds bounded functional/measurement acceptance only: unchanged app1186689f, final writer-bound stress/digest15/15, preparation/readback1/1 each, MaestroEN79s/AR61s1/1 each and12 inspected originals. Exact110001original-entry digest is unchanged, one123minor purchase yields110002/cash9877/expense90123. Evidence: [LED04_STRESS.md](LED04_STRESS.md), evidence/led04-stress/acceptance-07.json. Native82 earlier and current15 use their exact separate test APK/source selections. All failures stay preserved. The12966ms visible post-save wait remains PERF-01; generated original-note display remains L10N-01. This does not qualify current consumer R8/size/signing/update/recovery, low-end/ARM/16KB kernel, speech/liveGoogle or final production.


[CARD-01](CARD01_STATEMENTS.md) green01 accepts only statement/debt/due/unknown criteria. Three retained baseline native failures are fixed: known-zero bank metadata and portable validation, explicit localized unknown label and exact minimum-liability debt magnitude. Build164s reuses154 core reports/executes35 app JVM tests, no failure/error/skip; lint0errors24warnings; debug/test/R8 compile. Exact74 native cases65.623s, prepare/readback1/1 each, three MaestroSUCCESS1/1 (40/67/54s) and14 inspected originals across all four language/theme modes pass. Exact19 prior journals/all accounts/other documents and balances are unchanged; only1999USDminor/known-zero bank metadata are added, no money/repayment. Raw failures and host empty-log reporting refusal stay retained, no money replay.

Frozen debug0d8a0424e10f1bfad0f9c7cfaf547d7ce21a8eba76ae11707b5e2b891731a2ed/teste5ad38e09e6ce9e5d973a76fa52640f6d16bb933f7b5e49794988d8baa4c2657, seven source pins and37 unchanged native/assets identify the evidence. Unsigned consumer ARM137758893/x86138943292bytes,11ELF each/16KB ELF+ZIP pass the150000000-byte limit. This packaging result is separate from signed/minified runtime/update/recovery. UX-01 IME/Arabic-label clipping/spacing/disabled contrast and L10N-01 due-date direction remain open, alongside full accessibility/WorkManager/ARM/16KB-kernel/speech/liveGoogle and independent final gates. See evidence/card01-statements/acceptance-01.json. CARD-02 is next; published TEST24 remains unchanged. No final release authorization.


[CARD-02](CARD02_ALLOCATIONS.md) bounded green02 allocation/reversal criteria are accepted: idempotent undo preserves original timestamps and inactive allocation history is explicit. Build149s reuses154 core JVM reports/executes35 app tests, no failure/error/skip, lint0errors24warnings; exact79 current native71.814s pass. Earlier English allocation GUI30s/checkpoint1/1 on separately pinned green01 stays version-specific. After retained native history-red0/1 and three pre-money Arabic controller failures, current Arabic reversal46s/English read-only history13s eachSUCCESS1/1 pass. Twelve originals inspected; first final readback1/1 enforces19 complete originals plus one exact opposite reversal, all native account deltas, preserved allocation history/checkpoint and every other document. No money/preparation replay.

Current debug SHA256c0a7f08ac66adb28e8d3e50e7c5e867f81d909b1b3374ad5a773d479bdd91f87/testb55fd0e9943a641e7aef2895b2698b0692c750a361d2ceab72d8c7ed2018ac2c and seven source pins identify the current evidence;37 native/assets unchanged. Unsigned consumer ARM137758893/x86138943292bytes,11ELF+ZIP16KB meet150MB. This does not qualify signed/minified runtime/update/recovery, shared UX/L10N/accessibility, WorkManager/ARM/16KB kernel, speech/liveGoogle or final production. See evidence/card02-allocations/acceptance-02.json. CARD-03 is next, published TEST24 unchanged; no new signed build/tag/release.

## CARD-03 repayment matching, 25 October2026

Bounded criteria:190 executed JVM/0failure/error/skip; lint0errors24warnings; debug/test/R8 compile. Current debug24b391e5a3949ef582b5d4a663a2f32842b66bc89a58e2c5b7a79308e6e01cc6/testb9c60e71e01eb63ec0d3f455e950010dd9197842782668a807fc15cf7224276e pass exact82 native73.643s and four ordered1/1; Maestro manual30s/English-link24s/Arabic-link46s,10 inspected originals. Two filter changes permit explicit evidence links to scheduled principal credits without new money; complete20 prior journals plus one actual manual repayment and unchanged original metadata are proven. Red core/native, Java connection and host reporting refusals stay retained. See CARD03_MATCHING.md and evidence/card03-matching/acceptance-02.json.

Unsigned ARM137758893/x86138943292 bytes,11ELF/ZIP16KB and37 unchanged native/recognition inputs pass packaging only. Generated dex profile changes are separate. No owner-signed25/tag/release, same-owner update/recovery or current minified runtime qualification. Arabic action clipping, stored-note localization, intent-sensitive learning, full accessibility, real SMS installer path, background scheduling, ARM/low-end/16KB kernel, speech/liveGoogle and all independent final gates remain open. Published owner TEST24 is unchanged.

## LINK-01 source replay, 25 October2026

Test-only/lint75s passes0errors24warnings with unchanged app24b391e5a3949ef582b5d4a663a2f32842b66bc89a58e2c5b7a79308e6e01cc6/new testa5d4158b05ee1b8ce0a91187ebb79522aa526d2711c43e8c43417bec68ff7f66. Exact84 native77.458s, prepare/readback1/1, direct DueWorker4 and32 source replay callbacks, cold PID3771â†’3797, current ENdark/ARlight Maestro39s and4 inspected originals pass. All21 journals/full wallet fingerprint unchanged, with0new candidate/journal. Reviewed amount/category/tags and pending identity survive reopen/fresh-key isolated restore. Original65s compile failure remains. No production code change. See LINK01_REPLAY.md/evidence/link01-replay/acceptance-02.json.

190JVM and consumer build/packaging retain exact CARD03 scope, not rerun for these test-only changes. Direct worker bodies are separate from scheduler dispatch; synthetic ingest is separate from actual SMS/ASR; isolated DB restore is separate from independent-device encrypted recovery. Shared UX/L10N/NLU/accessibility, current signed/minified runtime/update/recovery, ARM/low-end/16KB kernel, speech/liveGoogle and all independent gates remain open. No owner-signed25/tag/release; published owner TEST24 unchanged.

## LINK-02 evidence undo, 25 October2026

Bounded acceptance in [LINK02_EVIDENCE.md](LINK02_EVIDENCE.md): linked originals and undo history are visible; association undo restores Review without reversing money, retires only its related learning and preserves originals. New review metadata is small; legacy links reopen unresolved. Candidate/learning references, matching undo flags and saved fields are validated before restore deletion. Final162s build executes35 app JVM and retains155 unchanged core results, zero failure/error/skip; lint0errors24warnings, debug/test/R8 compile. Exact89 current native83.449s and three individually ordered1/1 pass. English Maestro32s/Arabic65s and8 inspected originals prove all21 journals/accounts/sources/other documents preserved,0new journals,1retained old tombstone plus1new link/learning pair. Independent review finds no remaining scoped P1/P2. Red presentation, syntax compile and boot install refusals remain retained, with no data reset or fixture replay.

Current debug07f5f642c623369ff2f9733c59c41b7b402564e716d7a9ded74899f4f709aa6c/test2dd90e5c5936a2980dc52afa4c043882625adc5e8fdeacbc8f06d114dd7fbefd and six source pins bind [acceptance-04.json](evidence/link02-evidence/acceptance-04.json). Unsigned consumer ARM137758893/x86138943292B,11ELF/ABI plus current ZIP16KB and37 byte-exact recognition/native inputs pass packaging only. Current minified runtime/owner-signed update/independent encrypted recovery remain unqualified. Shared UX edge placement, generated labels/raw dates, NLU/PERF, all font/TalkBack/keyboard/contrast, actual SMS/ASR/WorkManager, ARM/low-end/16KB kernel, liveGoogle and independent final gates remain open. No owner-signed25/tag/release; published TEST24 unchanged. LINK-03 is next.

## LINK-03 event evidence,25 October2026

[LINK03_EVENTS.md](LINK03_EVENTS.md) records bounded acceptance: a reproduced late identical receipt double-post is fixed by keeping exact sender/text duplicates in Review beyond24hours. Current92 native89.623s, three ordered1/1, Maestro7/52/9s and6 inspected originals prove one actual3minor expense, no added money from linking and all21 originals/accounts/documents preserved. Native controls cover pending/final both orders, conflicting fields, transfer sides and recurring settlement/reuse. Build170s executes35 app JVM plus155 unchanged core reports; lint0errors24warnings, debug/test/R8 compile. Original red, disabled-child controller failure and host path guard refusal remain retained. See evidence/link03-events/acceptance-01.json for exact source/APK identities.

Unsigned ARM137758893/x86138943292B,37 unchanged bundled/native inputs and11ELF/ABI plus current ZIP16KB qualify packaging only. Current signed/minified runtime/update/recovery, full UX/accessibility/localization, PERF/NLU, actual SMS/ASR/WorkManager, ARM/low-end/16KB kernel, liveGoogle and independent release gates remain open. No owner-signed25/tag/release; owner TEST24 unchanged. PERM-01 is next.

## PERM-01 first launch,25 October2026

[PERM01_FIRST_RUN.md](PERM01_FIRST_RUN.md) records bounded flows-only acceptance on unchanged LINK03green01 APKs. Three fresh API36x86_64/debug/hostGPU synthetic AVDs pass3native invocations/10Maestro phases, actual SMS/microphone/notification grant sequencing, rotation, unfinished sheet/pending SMS process loss and explicit reopen/Continue recovery, with final cold persistence. Five accepted system originals plus the failed-run original inspected; first-sheet geometry/native reachability checked. The21s automatic-resume expectation remains failed, with original source retired from active flows; partial receipt remains unaccepted. No product code/new build/tag/release. Native JVM/lint/R8/consumer137758893/138943292B/37inputs/11ELF/ZIP16KB retain exact LINK03 scope.

App screenshot privacy remains enabled; full theme/Arabic/font/TalkBack/keyboard/contrast, API/physical installer, denial/Settings/revocation, signed/minified runtime/update/recovery, ARM/speech/liveGoogle and independent release gates remain open. Regular adb SMS grants do not establish phone distribution acceptance. PERM-02 is next; published owner TEST24 unchanged.

## PERM-02 refusal and Settings return,25 October2026

[PERM02_DENIAL.md](PERM02_DENIAL.md) records bounded acceptance on unchanged LINK03green01 APKs:two existing native methods1/1 in10.621/5.4s,five main Maestro SUCCESS29/13/10/59/32s and18s fixture restoration. Actual permanent-denial redirect,denied and granted Settings returns,all4origin tabs/recreation,Arabic/light notification guidance and offline manual200minus25=175minor are checked. Fourteen originals inspected(one expected privacy-black app image),with3ERROR34/29/17s and host boot/package/null-root/compact-array guard refusals retained. Independent review finds no remaining scoped P1/P2. Exact producer/source pins and scoped limits are evidence/perm02-denial/acceptance-01.json.

No new build,model,dependency,schema,signer,tag or release; consumer ARM137758893/x86138943292B packaging retains exact LINK03 scope. This is no whole-wallet fingerprint/cold-persistence or one-time-expiry/revocation qualification. Whole UI/font/TalkBack/keyboard/contrast,lower API/physical installer,signed/minified/update/recovery,ARM/speech/liveGoogle and independent final gates remain open. PERM-03 is current;published owner TEST24 unchanged.


## PERM-03 temporary access and revocation, 25 October 2026

[PERM03_LIFECYCLE.md](PERM03_LIFECYCLE.md) records bounded API36/x86_64/debug acceptance after afaeab9. The small stale-denial fix passes the same Ask every time journey14s after retained34s failure. Natural61.225s one-time expiry/retry22s and all9 actual permission-revocation/capture cells pass with exact ledger/audio preservation. Native first-run/Settings/origin regressions, Arabic38s/English22s actions and actual SMS14s/notification11s regrant pass. Provider recovery retains3 originals and one25000minor expense/75000minor bank balance; uninterrupted duplicate broadcast remains unqualified.

42 native cases pass with2 failures retained,45 Maestro phases pass/2ERROR including one excluded old5s baseline. Seven originals reviewed,one privacy-black; emulator host fatal and data-preserving recovery are separate. Full build173s executes35 app JVM with155 unchanged core reports,lint0errors23warnings,debug/test/R8; both consumers below150MB,37 unchanged inputs,11ELF/ABI and ZIP16KB packaging. Two later test-only builds leave production APKs byte-exact. Exact source/APK scopes are evidence/perm03-lifecycle/acceptance-01.json. Independent review finds no scoped P1/P2.

No owner-signed25/tag/release. Signed/minified runtime/update/recovery, full UX/font/TalkBack/keyboard/localization, actual installer/ARM/low-end/16KB kernel, natural mixed speech/long sessions, WorkManager scheduling and owner OAuth/liveDrive remain open. Published TEST24 unchanged; PERM-04 follows.


## PERM-04 initial setup, 25 October 2026

Bounded acceptance is recorded in [PERM04_SETUP.md](PERM04_SETUP.md) and [its receipt](evidence/perm04-setup/acceptance-01.json). Saved home timezone reaches calendar callers/import validation while old recurrence zones/budget boundaries stay fixed; new accounts default to reporting currency. Actual queued schedule instants retain their saved zone after home-zone edits. BUILD06 native46/46 plus readback1/1 and final denied-access Maestro8/15s/privacy9s pass; one1234minorEUR opening and original seed rows survive same-debug updates. Fresh setup/first-run BUILD04 evidence stays version-specific.153s build has193 JVM scope,lint0errors23warnings and consumer packaging below150MB.

Earlier incomplete/failed native,three GUI ERRORs and implicit Maestro permission grants are retained. Full UX/font/accessibility,owner-signed/minified runtime/update/independent recovery,ARM/low-end/16KB kernel,mixed speech/long sessions,complete worker lifecycle and live owner Drive remain open. No owner-signed25/tag/release;published TEST24 unchanged.

UX-01 shared focus check accepted within API36/x86 debug/4KB scope:normal and140%5/5 each,40 mode/action cells,Arabic nested-editor Maestro81s,ordered prepare/readback1/1 each and13 original screenshots inspected. Entire wallet fingerprint unchanged,all4optional permissions denied,protected MainActivity,font1.0 restored and zero crash buffer. BUILD05 183s,38app JVM executed plus155unchanged core reports,lint0errors23warnings,consumer137775277/138959676B;37bundled/native inputs perABI byte-exact,11ELF/ABI and ZIP16KB pass. Refined red0/3,unsuccessful Choice branch2/3 and two4/5 runs retained;normal04 Compose idle timeout remains unexplained. Only the measured shared focus fix is retained. Full UX-01 page/state/200%/accessibility and all independent release gates remain open;owner TEST24 unchanged. Evidence: [acceptance](evidence/ux01-focus/acceptance-01.json),[details](UX01_FOCUS.md).

UX-01 partial page checkpoint07 accepts only measured category/arc bounds within the dedicated API36/x86 debug scope. Three current native font runs1/1 each,filter/reset Maestro15s,monthly Maestro8s,193JVM scope,lint0errors23warnings and sub150MB unsigned consumer packaging pass.348 originals exist;94 historical/current references inspected. These results do not close all native page/dialog/state/contrast/accessibility requirements,owner-signed/minified execution/update/recovery,ARM/16KB-kernel,speech or liveGoogle gates. Privacy is intentionally disabled on the synthetic visual fixture. Published TEST24 unchanged. [Exact checkpoint](evidence/ux01-survey/checkpoint-07.json).


UX-01 date check accepts only localized History/details timestamps in the saved home timezone. Native normal/200% each1/1 (16mode/page cells),actual-app Maestro20s and18inspected originals pass with full native wallet fingerprints unchanged. BUILD04 163s has195JVM report scope (40app executed in green03,155core unchanged;both nowUP-TO-DATE),lint0errors23warnings,debug/test/R8 compile and unsigned consumer137775277/138959676B. All37bundled/native inputs perABI match survey07;11ELF/ABI and ZIP16KB pass. Initial JUnit setup failure and real baseline failure retained. All249distinct current main-route originals are now inspected,covering348captures by hash;293historical/current references. Full editor/state/contrast/accessibility and independent release gates remain open;48scoped verified/80unfinished/9blocked and sole active UX-01 unchanged. No owner-signed25/tag/release. [Date scope](UX01_DATES.md),[acceptance](evidence/ux01-dates/acceptance-01.json),[capture review](evidence/ux01-survey/visual-review-05.json).


UX-01 transaction amount check accepts the one-line reuse of existing Arabic guidance. Unit/native baseline failures retained;unchanged native oracle normal/200%1/1 each in15.679/19.335s,8language/theme cells,24state captures and actual bilingual Maestro64s pass. All27current originals plus one failed baseline inspected;native complete wallet fingerprints unchanged. BUILD03 158s has196JVM report scope (41app executed in green02,155core unchanged;both nowUP-TO-DATE),lint0errors23warnings,debug/test/R8 compile and unsigned consumer137775277/138959676B.37bundled/native inputs perABI unchanged,11ELF/ABI and ZIP16KB pass. At200%,shared selector word splitting is next;duplicate global/inline feedback,other editors/states and full accessibility remain open. Register128/48scoped verified/80unfinished/9blocked and sole active UX-01 unchanged. No owner-signed25/tag/release;TEST24 unchanged. [Editor scope](UX01_EDITORS.md),[acceptance](evidence/ux01-editors/acceptance-01.json).


UX-E02 shared selector accepted within its normal/200% English/Arabic dark/light scope. Category2â†’1lines at200%,â‰¥48dp targets; native selection/cancel1/1 each, later200%1/1, amount normal/200%1/1 each and shared focus200%5/5 pass. Actual-app Maestro56/52s,amount66s,report48s;45current and3failed/reference originals inspected. Full native wallet fingerprints unchanged. BUILD09 157s,196JVM report scope (41app executed in sizing08,155unchanged core),lint0errors23warnings,debug/test/R8 compile,consumer137775277/138959676B;37unchanged inputs/ABI,11ELF/ABI and ZIP16KB pass. Test11 adds explicit IME preconditions;product APKs unchanged. Original failures including unexplained Cancel09 remain. System keystore2 crash-buffer entry retained;16 available app exits are test force stops,not an empty buffer claim. UX-E03 duplicate feedback is next;UX-E04 long floating label and whole UX/accessibility/final gates remain open. Counts128/48scoped verified/80unfinished/9blocked unchanged. No owner-signed25/tag/release;TEST24 unchanged. [Details](UX01_CHOICE.md),[acceptance](evidence/ux01-editors/choice-acceptance-01.json).


UX-E03 bounded feedback acceptance:8current native cases pass (controls6/6 in186.310s;amount normal/200%1/1 in43.190/36.208s),including delayed Save after Cancel and frozen-clock pre-disposal.16category validation cells remain localized/inside-editor with unchanged data. Actual bilingual Maestro80s checks exactly one amount message,edit/Cancel and original35EGP;55current and2baseline originals inspected. Full native wallet fingerprints unchanged. BUILD19 195s executes41app JVM plus155unchanged core reports,zero failures/errors/skips,lint0errors23warnings,debug/test/R8 compile,consumer137775277/138959676B;37unchanged inputs/ABI,11ELF/ABIâ‰¥16384 and ZIP16KB pass. Rejected baseline/candidates and3host disk-full starts retained;345closed Gradle logs preserved onD,temporary junction rolled back,C still critically full. Current crash entry is keystore2;available app exits15test stops/1package update,not empty-buffer acceptance. Recreated CSV/unlink failures reviewed in source only. UX-E04 long floating labels is next after host capacity recovery;whole UX/accessibility and independent release gates remain open.128tickets/48scoped verified/80unfinished/9blocked unchanged. No owner-signed25/tag/release;TEST24 unchanged. [Details](UX01_FEEDBACK.md),[acceptance](evidence/ux01-editors/feedback-acceptance-01.json).


UX-E04 bounded amount-label acceptance: one product label shortened while preserving currency/font scaling. Normal/200% native1/1 each in44.236/34.200s across four modes; English focused label2â†’1lines/106â†’53px. Final oracle checks complete text/noellipsis/glyph extent/visible node; paragraph-space and RTL-origin false positives retained. Actual bilingual Maestro78s passes;27current and3reference originals inspected;full native wallet fingerprints unchanged. BUILD26 139s,196JVM report scope(41app executed green24,155unchanged core),zero failures/errors/skips;lint27 zero errors23warnings,debug/test/R8 compile,consumer137775277/138959676B,37unchanged inputs/ABI,11ELF/ABIâ‰¥16384 and ZIP16KB pass. Exact installed product26/test27 pinned. Old keystore2 entry retained;available app exits15test stops/1package update. Whole UX-01/accessibility and all independent final gates remain open. Next UX-E05: diary editor empty/mixed draft/keyboard/Cancel audit.128tickets/48scoped verified/80unfinished/9blocked unchanged. No owner-signed25/tag/release;TEST24 unchanged. [Details](UX01_LABELS.md),[acceptance](evidence/ux01-editors/label-acceptance-01.json).


UX-E05 bounded diary guidance/draft acceptance: one product line shortens guidance/reduces only minimum lines5â†’3;long drafts still grow. Unchanged test APK rejects old clipped caption0/1 in12.844s;current normal/200%1/1 in42.927/46.038s across four modes,full native wallet fingerprints unchanged. English200%guidance154/280â†’112/112visible pixels;focused field332â†’236px. Actual bilingual-interface Maestro86s passes typing/Cancel/original35EGP;26current+5reference originals inspected. BUILD30 148s executes41app JVM/reuses155core reports,zero failures/errors/skips,lint0errors23warnings,debug/test/R8 compile,consumer137775277/138959676B;37unchanged bundled/native inputs/ABI,11ELF/ABIâ‰¥16384,ZIP16KB pass. Initial asset guard includes2generated dexopt profiles and is retained/corrected. Postflight all4denied,font1/offline;old keystore2 entry retained,16available app exits are test stops. Large Arabic/dark Save at keyboard edge is UX-E06,not full action acceptance. All128criteria/statuses unchanged;whole UX-01/accessibility/speech/liveGoogle/final gates open. No owner-signed25/tag/release;TEST24 unchanged. [Details](UX01_DIARY.md),[acceptance](evidence/ux01-editors/diary-acceptance-01.json).


UX-E06 bounded diary action/IME acceptance needs no product change. Test33 normal/200%1/1 each in43.598/48.912s verifies16full clickable action bounds across8cells,all above keyboard and identical before/after capture;full native fingerprints unchanged. Observed gaps27–32/8–18px. Actual200% bilingual-interface Maestro95s passes;8current native keyboard+2Maestro originals inspected. Lookup31failure and32geometry/frame mismatch/source retained;native-idle and pre/post bounds resolve current captures. Test-only23s build;lintDebug51s passes unchanged0errors23warnings report;product/static/JVM identities remain BUILD30. Postflight font1/all4denied/offline,exact product30/test33 hashes;old keystore2 entry/16test stops retained. Next UX-E07 transfer editor states. All128statuses/criteria unchanged;whole UX-01/other dialogs/accessibility/speech/ARM/liveGoogle/release gates open. No owner-signed25/tag/release. [Details](UX01_ACTIONS.md),[acceptance](evidence/ux01-editors/actions-acceptance-01.json).


UX-E07 accepts only transfer label/draft readability. The large debit label improves from two lines/106px to one line/53px; all currencies and fee-in-total meaning remain explicit, with money callbacks unchanged. Product35 passes native200% test36 (1/1,55.123s) and normal test37 (1/1,244.936s),24 complete label observations and unchanged native wallet fingerprints. Actual bilingual Maestro passes normal/200% in306/263s;40 current originals and one baseline reference inspected. Normal36 absent-keyboard failure,236.546s,remains retained with source/partial captures;native idle after Done passes current controls without a product keyboard fix or established original cause. Partial lab action frames remain UX-E08. BUILD35 152s executes41 app JVM cases/reuses155 core reports,zero failures/errors/skips;lint0 errors23 warnings,debug/test/R8 compile,consumer137775277/138959676B,37 unchanged inputs/ABI,11ELF/ABIâ‰¥16384 and ZIP16KB pass. Final test37 compiles24s;exact product/test hashes and postflight font1/all4denied/offline pinned. Old keystore2 entry and15 test stops/1package update retained. All128 criteria/statuses unchanged. Whole UX-01/accessibility/ARM/speech/liveGoogle/final gates open;no owner-signed25/tag/release. [Details](UX01_TRANSFER.md),[acceptance](evidence/ux01-editors/transfer-acceptance-01.json).


UX-E08 bounded shared editor acceptance on unpublished development25: BUILD46 removes only the shared floating-dialog fitting override.15 selected native checks and two actual Maestro flows pass,with117 inspected originals and64 full actions/32 keyboard states above the IME.41 app JVM execute,155 unchanged core reports are reused;lint0errors23warnings;debug/test/R8 compile. Consumer ARM/x86 remain137775277/138959676B,with bundled/native inputs unchanged and ELF/ZIP16KB checks passing. Exact product46/test49 hashes,font1.0,all4 optional grants denied/offline and16 USER REQUESTED exits are verified. The135-byte old keystore2 buffer and host parser refusal remain classified;the earlier84.924s screenshot timeout stays unexplained/open. Other editor states,whole UX-01 and independent final gates remain open;next is UX-E09 account-editor states. No owner-signed25/tag/release. See [shared editor evidence](UX01_SHARED_ACTIONS.md) and [acceptance](evidence/ux01-editors/shared-actions-acceptance49.json).


Current70 enlarged transfer passes1/1 in91.703s through four modes with32 inspected originals,including newly settled after-Done frames;this does not explain native68. Full account200%72 passes1/1 in94.937s with28 inspected originals and useful localized errors/options/exact12.34/full actions;both full wallet fingerprints restore. English Opening amount owed now fits one readable line. Physical outside72 passes actual derived16/599 tap. Earlier outside70/71 null-root refusals occurred after successful Accounts/Add actions while dumping the new dialog,as the existing start/accounts XML prove;the prior initial-root wording was imprecise. A separate native observation confirms the dialog visible;only the later fresh acknowledged72 tree authorizes the tap. No Save occurs. BUILD71 passes146s:42fresh app JVM and155 unchanged core reports reused,0fail/errors/skips;lint0errors24warnings,the new ConfigurationScreenWidthHeight is a style recommendation. Debug/test/R8 compile;consumer ARM/x86 unsigned137775277/138959676B,37 bundled/native inputs perABI unchanged46 and11ELF/ABI plus ZIP16KB pass. Debug/test byte-exact frozen70. Shared current200%73,normal and remaining editor controls/postflight remain pending. No current owner signing/consumer runtime/ARM or whole UX-01 acceptance;published24 unchanged. See docs/evidence/ux01-editors/account-pins-build71.json and native-account-large72.json.


UX-E09 bounded acceptance on current product70/BUILD71/test70:19 selected native checks and actual bilingual account Maestro1/1 in112s pass;168 current original frames inspected.96 full native actions across48 keyboard states clear IME32–107px,with48dp touch and unchanged raw-visual/pre-post bounds guards. Account and transfer normal/200% matrices,shared focus5/5 at each scale,amount error/typed diary200% and3 account/error-ownership controls pass. Useful localized account-name validation,editing clears the error,currency/type behavior,exact12.34 and Cancel are verified without a valid account Save. Complete native wallet fingerprints restore. Postflight exact product/test70 hashes,font1.0,all4 optional permissions denied/offline;15 automation stops and one explicitly identified PACKAGE UPDATED16 are classified. Original reporter81 refused that legitimate update because its historical allowlist omitted16;it is retained and repaired from saved bytes without action replay. The138-byte old system unwind diagnostic maps saved PID275 to keystore2 and is not an empty buffer or app-crash claim. BUILD71 executes42 app JVM/reuses155 core reports,0fail/errors/skips;lint0errors24warnings;debug/test/R8 compile;unsigned consumer137775277/138959676B with37 unchanged inputs/ABI,11ELF/ABI and ZIP16KB checks pass. No owner-signed25,minified/ARM runtime,whole UX-01 or independent final release acceptance. Native68 absent-IME cause,older unexplained capture timeouts and63–65 renderer stalls remain separately scoped. See account-acceptance81.json/current-visual81.json/current-geometry80.json/postflight81.json under docs/evidence/ux01-editors. Next small check:UX-E10 reconciliation dialog;the canonical active ticket remains UX-01.


UX-E12 weekday-only acceptance on BUILD132/test130:baseline131 fails14 untranslated Arabic labels. Current133 normal43.19s and134200%45.112s pass2/2 native cases with56 exact ISO-ordered localized labels. Actual bilingual Maestro135 passes81s.20 selected current originals inspected of28 retained;8 mode frames are not visually claimed. Seven stored keys and the entire recurrence save callback remain byte-identical to the previous checkpoint. Full build150s:44 app JVM executed/155 unchanged core reports reused,lint0errors13warnings,debug/test/R8 compile;unsigned consumer ARM137775277B/x86138959676B,37 unchanged bundled inputs/ABI,11ELF/ABI and ZIP16KB pass. Postflight136 binds exact132/test130/source,font1,all4 optional grants denied,offline and scoped crash/exit review. Native full-wallet/appearance guards restore;no valid schedule Save. Whole recurring editor,keyboard/accessibility,recurrence functionality,older capture timeouts and independent final gates remain open. Next small check:recurring-form validation. No owner-signed25/tag/release. Details:docs/UX01_RECURRING.md and recurring-weekdays-acceptance137.json.


UX-E12 bounded validation acceptance on BUILD145/candidate142/test142:baseline141 fails28 cells with global generic/parser errors that do not clear on correction. Current143 normal104.339s and144200%106.081s pass56 inline/localized/correction cells;current weekday149 passes28 labels. Actual bilingual200% Maestro147 passes109s,including numeric-keyboard Cancel and exact12.34 correction. Parser refusal146 is retained.50 selected originals inspected of82 retained;an apparent missing Cancel in a reduced preview was disproved at original resolution,with no layout patch. Native whole-wallet/appearance guards restore. Candidate142 executes45 app JVM in40s;full145139s reuses45 app+155 unchanged core reports,lint0errors13warnings,debug/test/R8 compile. Consumer ARM137775277B/x86138959676B,37 unchanged inputs/ABI,11ELF/ABI and ZIP16KB pass. Postflight150 pins installed/source hashes,font1,all4denied,offline and scoped crash/exit review. PlanningService,Recurrence and repository sources are unchanged. Whole recurring editor/creation,UX-01,older capture-timeout findings and independent final gates remain open. Next:diagnose the retained enlarged screenshot timeout. No owner-signed25/tag/release. See recurring-validation-acceptance151.json and docs/UX01_RECURRING.md.


Capture investigation155:current BUILD145/test142 account path at200% passes1/1 in91.459s. All28 captures stabilize with unchanged full-frame equality/10s limit;median934ms,max1587ms. Eight selected empty/keyboard originals inspected;whole-wallet/appearance guard restores,font1/all4denied/offline and exact installed/source hashes pass. No production or harness change. Historical61 records9392ms of screenshot calls with64ms virtual progress and103442 differing pixels;the particular animation remains unproven. The separate84.924s failure45 lacks a paired diagnostic. Saved65 gfxinfo proves Vulkan;GPU Context timeout:10 is a10-second memory-policy duration,not an error count. The initial interpretation in investigation155 is superseded by gfx-timeout-policy160-correction.json,verified against Android16 hwui source. A renderer switch alone is still not a validated fix. Original45/52/63–65 causes stay open. Current gfxinfo was empty after Activity closure and does not qualify the live pipeline. Continue independent UX-E13 budget/goal form checks. Details:evidence/ux01-editors/capture-current155-investigation.json.


UX-E13 bounded acceptance on BUILD160/test158:baseline159 fails28 stale/global error cells. Native161 normal156.19s and162200%145.496s pass56 localized inline/correction cells;two separate UUID encrypted-DB regressions163 pass goal capacity/edit and budget scope/edit protections. Actual bilingual200% Maestro165 passes203s,with exact target/allocation guards andCancel. Failed164162s retains malformed0.012.35 and stops before allocation Save;only whole-value clearing changed.43 selected originals inspected of95 retained;no valid plan saved through the real UI fixture. Native full-wallet/appearance guards restore. Full150s build executes46 app JVM/reuses155 core reports,lint0errors13warnings,debug/test/R8 compile. Unsigned consumer ARM137775277B/x86138959676B;37 unchanged inputs/ABI,11ELF/ABI andZIP16KB pass. Postflight166 pins installed/product/test hashes,explicit Maestro-only source correction,font1/all4denied/offline and scoped crash/exit review. Full plan/UX,history/archive/accessibility and independent final gates remain open. Goal allocation labels wrap to two readable lines at200%;next small check UX-E14 compacts that label without reducing text size or font scaling. No owner-signed25/tag/release. See plans-validation-acceptance167.json.


UX-E14 bounded label acceptance on BUILD173/test172:all four200% labels improve2â†’1 complete lines,English106â†’53px/Arabic120â†’67px,with unchanged font sizes/scaling/currency/save logic. Native174/178 pass1/1 each in51.557/49.136s;normal175 fails48.128s with uncancelled requests present during final Arabic/light focus and remains an open intermittent finding. Actual-app Maestro176/177 normal/200% each pass1/1 in87/88s;20 selected current originals inspected. Native wallet/appearance guards restore;no valid goal Save. Full151s build executes46 app JVM/reuses155 unchanged core reports,lint0errors13warnings,debug/test/R8 compile. Consumer ARM137775277B/x86138959676B;unchanged37inputs/ABI,11ELF/ABI and ZIP16KB pass. Postflight179 pins exact installed/source hashes,font1/all4denied/offline and scoped crash/exit review. Whole UX-01 and independent gates stay open;next diagnose the intermittent focus exception. No owner-signed25/tag/release. Details:docs/UX01_PLAN_LABEL.md and goal-label-acceptance180.json.


Goal-focus investigation189:production173 unchanged,test183 adds phase diagnostics only and compiles28s. Native184/185/186 pass12 normal mode transitions;four-mode Maestro187 passes153s. All native wallet/appearance guards restore;four GUI originals inspected of40 retained. Exact installed/source/offline/denied/font guards pass188. Native175 and historical capture causes remain unresolved,no fix claimed. Continue UX-E15 category editor/icon-picker coverage. See docs/UX01_GOAL_FOCUS.md.


UX-E15 bounded category editor/icon-search acceptance:unchanged product173/test199. Native200/201 normal/200% pass1/1 each in170.033/167.102s across four modes;32 full edited fields,16 localized/corrected error cells,88 full native/visual actions in56 IME states,min48dp touch/min26px IME gap. Native whole-wallet/appearance guards restore. Actual200% Maestro204 passes337s and exact-selector control2038s. All85 selected current originals inspected of93 retained. Native194/198 and GUI195/196/202 failures remain retained;native keyboard-before-text readiness and exact case-sensitive result targeting qualify the harness without a production fix. Test199 compiles29s;product/static/JVM/lint/consumer packaging remain173. Postflight206 pins current identities,font1/all4denied/offline and scoped crash/exit review. No separate exact GUI wallet fingerprint or whole category/UX/release acceptance. Next UX-E16 parent/emoji choices;old175 and historical capture findings stay open. No owner-signed25/tag/release. See docs/UX01_CATEGORY_EDITOR.md and category-editor-acceptance207.json.


UX-E16 bounded touch/selection acceptance on BUILD222/test222:one shared Choice row minimum48dp. Same-oracle old173 baseline223 completes all modes but fails108/116 targets;current227/228 normal/200% pass232 full texts/264 complete native actions in57.063/58.614s. Transaction selector229 passes20.665s;real Maestro230/231 passes101/106s;report233 passes21s after actual scrolling,with232 ERROR29s retained. All48 selected originals inspected of102 current retained. Native wallet/appearance guards restore;GUI drafts cancelled without a separate exact fingerprint. Build159s executes46 app JVM/reuses155 unchanged core reports,lint0errors13warnings;consumer137775277/138959676B and37 inputs/ABI plus ELF/ZIP16KB pass. Incomplete224 launch and emulator lock recovery remain separate;postflight234 exact hashes,font1/all4denied/offline,zero fresh-boot crash bytes and16 USER REQUESTED exits pass. Faint light-mode plate emoji is next UX-E17;goal175,historical capture,whole UX and independent final gates stay open. No owner-signed25/tag/release. See docs/UX01_CATEGORY_OPTIONS.md and category-options-acceptance235.json.


UX-E17 named-choice acceptance on BUILD240/test240:20 emoji options gain their existing localized icon names,with45 original icon identities and20 stored emoji values preserved. Baseline239 fails17.857s on the required missing name;current241/242 normal/200% pass94.4/99.326s across four modes,160 named rows+72 parent rows/264 actions. Actual Maestro243/244 passes98/99s.20 selected originals inspected of88 retained;decorative glyph pixels are unchanged,so acceptance is identification by readable names. Build449s executes47 app JVM/reuses155 unchanged core reports (202 total),lint0errors13warnings;metadata integrity and3 existing text-contrast cases pass. Console201 literal corrected by companion;original XML/JSON already correct. Consumer137775277/138959676B,37 inputs/ABI and ELF/ZIP16KB pass. Postflight245 exact hashes/font1/denied/offline/zero fresh-boot crash buffer/16 USER REQUESTED exits pass. No exact GUI full-wallet digest or whole UX/final acceptance. Next UX-E18 chooser cancellation/draft return;goal175/historical capture/launch and independent gates stay open. No owner-signed25/tag/release. See docs/UX01_EMOJI_LABELS.md and emoji-labels-acceptance246.json.


UX-E18 bounded native chooser cancellation on unchanged240/test249:normal250/200%251 pass36.396/35.538s,8 real OpenDocument/Back round trips preserving unsaved parent and per-loop full fingerprint;native original wallet/appearance guards restore. Maestro252/253 normal/200% pass87/85s,including exact typed-name and parent checks and outer Cancel.20 selected originals reviewed of44 retained;OS chooser stays system English/light,app-return modes checked independently. No product change;test249 compiles35s and static/JVM/lint/consumer packaging retain exact240 scope. Postflight254 exact hashes/font1/all4denied/offline,zero fresh-boot crash buffer and16 USER REQUESTED exits pass. No exact GUI full-wallet fingerprint. Next UX-E19 invalid-image feedback;lock-enabled return,valid/error import,persistence,goal175/historical findings and all final gates remain open. No owner-signed25/tag/release. See docs/UX01_PHOTO_RETURN.md and photo-return-acceptance255.json.


UX-E19 bounded corrupt-image acceptance on BUILD273/test276:existing editor feedback replaces a hidden global snackbar and3 Arabic image-error mappings are added. Same dialog-scoped old240 baseline272 fails14.154s;JVM260 fails. Current native277/278 normal/200% pass54.551/54.758s across4modes,8actual corrupt-file selections/full wallet guards;200% cancellation279 passes41.803s and model execution280 passes2/2. Maestro281/282 passes92/91s;16 selected originals reviewed of64 retained. Earlier selector/injection/drawer failures and275 remain failed. Build146s executes48app JVM/reuses155core=203reports,lint0errors13warnings;consumer137775277/138959676B and37 inputs/ABI plus ELF/ZIP16KB pass. Postflight283 exact hashes,font1/all4denied/offline,unchanged synthetic file hash,zero fresh-boot crash buffer and16 USER REQUESTED exits pass. No separate exact GUI wallet fingerprint,valid-image/oversize/locked-return/wholeUX or final acceptance. Next UX-E20 valid-image preview/cancellation cleanup;historical findings stay open. No owner-signed25/tag/release. See docs/UX01_PHOTO_INVALID.md and photo-invalid-acceptance284.json.


UX-E20 retains the measured cancellation fix on BUILD298/test300: encrypted saveable image draft and atomic category/image Save. Native301/302/303/304 pass6 cases;26 selected originals reviewed of88 retained. Maestro305/306/307 assertions report SUCCESS106/149/111s, but Android records a5002ms chooser-return FocusEvent ANR during200%306. Clean GUI runtime acceptance remains OPEN;UX-E21 diagnoses it before valid UI Save/reopen.49app JVM executed297/reused298+155unchanged core=204reports;lint0errors13warnings;consumer137775277/138959676B and bundled/ELF/ZIP16KB checks pass.308d pins identities/font1/denied/offline while recording ANR. Red/failure/recovery evidence retained,including unavailable original pre290 appearance timestamps. No owner25/tag/release. See [scope](UX01_PHOTO_VALID.md).


UX-E22 accepts bounded existing-category image Save/reopen on unchanged298/test324: native normal/200% pass105.537/99.97 seconds across four modes; Maestro passes103/105 seconds with two actual Saves and independent exact-wallet restoration per flow. Seven selected native cases pass;16 selected originals inspected of52. Offscreen-target failures318/320 and cleanup red323 remain retained; cleanup green325 passes after owned restoration commits before its separate fingerprint guard. Current postflight333 records no new ANR, while original306 and historical findings remain open. Static/JVM/consumer packaging retain exact298 scope; no product/model/dependency/signing change. UX-E23 oversized-image rejection is next. See [scope](UX01_PHOTO_SAVE.md).


UX-E24 has bounded Records visual acceptance on product355/test359: native normal/200% pass32.95/32.003s across four modes; Maestro passes133/137s for bilingual period/month/search journeys.49 fresh app JVM tests,155 unchanged cached core reports,lint0errors/13warnings; unsigned ARM/x86 consumers137,775,277/138,959,676B,37 matching bundled/native inputs per ABI,11 ELF libraries and ZIP16KB checks pass. Eight before and16 selected current originals reviewed of16/32 retained. Current covered event window has no new app ANR; original306 remains open. Measurement failures352/354/356 are retained. E23 rejection has separate exact298/338 acceptance365, including full-buffer qualification after failed344. Next is UX-E25 Calendar weekday/selected-date clarity; whole UX and final release stay open. See [Records scope](UX01_RECORDS_DESIGN.md) and [oversized scope](UX01_PHOTO_OVERSIZED.md).


UX-E25 Calendar clarity has bounded374 acceptance: native200%/normal33.229/35.202s across four modes, Records regression31.686s, Maestro normal85s/200%89s.24 selected originals reviewed of36, plus12 separate regression originals retained. Missing-heading baseline371 and fragmented-Arabic373 failures remain. Native narrow Arabic weekday labels keep full accessible names/dates and unchanged font scaling.49 fresh app JVM tests,155 unchanged cached core reports,lint0errors/13warnings; unsigned ARM/x86137,791,661/138,976,060B,37 unchanged bundled/native inputs,11 ELF/ABI and ZIP16KB pass. Covered current event window has no new app ANR; original306 and full UX/final gates remain open. Next: UX-E26 Accounts visual hierarchy. See [Calendar scope](UX01_CALENDAR_DESIGN.md).


UX-E26 Accounts has bounded product387/test389 acceptance: native200%/normal44.832/47.161s across four modes, bilingual Maestro147s at each font scale, and four-tab navigation58s at200%. Balances have stronger hierarchy, actions group, partial totals identify missing currencies, and cached valuations show a localized rate date/stale warning. Synthetic fresh/stale fixtures check5965EGP while preserving100EUR, then restore the complete original wallet.24 selected current originals reviewed of40;4 before of16.49 fresh app JVM cases,155 unchanged cached core reports,lint0errors/13warnings; unsigned ARM/x86137,791,661/138,976,060B,37 unchanged bundled/native inputs,11 ELF/ABI and ZIP16KB pass. Covered event window398b has zero new app ANRs; original306 stays open. Oracle393 and parser398 failures remain retained. Whole UX/final gates remain open. Next: UX-E27 Statistics visual hierarchy. See [Accounts scope](UX01_ACCOUNTS_DESIGN.md).


UX-F05 has bounded account-detail/rename acceptance on product8f395f in the dedicated API36/x86_64/4096-byte-page SwiftShader AVD.42 native cases, normal/200% four-mode TalkBack, two actual bilingual GUI flows and full wallet readback pass;44 selected originals reviewed.205 JVM reports and lint0errors13warnings pass. Unsigned ARM/x86 consumers137792357/138976756B,26 matching assets and11 ELF/ABI plus ZIP16KB checks pass packaging only. Host-renderer framework failure, cold boot and exact original-wallet recovery remain recorded. Physical/ARM/minimum-API/16KB execution, owner signing/minified runtime/update/recovery, speech/live authorization and whole-app gates remain open. See [scope](UX_F05_ACCOUNTS.md) and [acceptance](evidence/ux-f05-accounts/acceptance.json).

UX-F07 has bounded combined-main acceptance on build52/test53, source e050de6a, after ledger c71965de and accounts 9c1ab001 integration. Native55 passes82 regression cases plus11 each at200%, compact140% and actual1200x540 landscape. Actual reader56 passes eight language/theme/font modes in184.452/148.333s with390 real shortcuts, including rename Cancel/focus return and allocation review/Cancel. Read-only bilingual Maestro57 passes71/78s; final58 verifies exact original financial rows and retained allocation history. Eight selected current originals reviewed.50 app JVM cases execute;155 unchanged core reports are reused;lint0errors13warnings. Unsigned ARM/x86 consumers137808725/138993124B, bundled hashes and ELF/ZIP16KB alignment pass packaging only. Runner54 count refusal and other historical failures remain retained. Physical/ARM/16KB-kernel, owner signing/minified runtime/update/recovery, acoustic speech/live services and whole-app gates stay open. See [credit scope](UX_F07_CREDIT.md) and [current acceptance](evidence/ux-f07-credit/acceptance-final-58.json).


UX-F08 has bounded evidence/duplicate design acceptance. Original source and multi-event excerpt, bounded match explanation, explicit link/separate consent and reversible unlink pass native normal89/89,200%7/7,compact2/2 and landscape2/2 on production20. Real TalkBack passes eight modes with612 actual requests. Integrated22 adds the real four-mode persisted-data journey, enlarged/landscape confirmation, two first-launch cases, bilingual Maestro135/156s, cold-wallet preservation and secure-window checks.51 fresh app JVM cases,155 unchanged core reports and lint0errors15warnings qualify their stated scope. Independent reviews have no actionable P1/P2 findings. Credit timeout and failed controls remain retained. Physical/ARM, acoustic/live services, signing/minified update/recovery and whole-app release remain open; published24 is unchanged. See [F08 scope](UX_F08_EVIDENCE.md) and [acceptance](evidence/ux-f08-evidence/acceptance.json).


F01 isolated-worktree checkpoint,28October2026: UX-02 has bounded navigation acceptance in `docs/evidence/compact-native/navigation-acceptance.json`; this is not final release acceptance. UX-03 implements capture control placement, initial input focus and the Arabic lunch/tomorrow word-boundary correction. Current core157/157, first-entry6.516s EN/7.593s AR, exact cold readbacks and two three-OS-tap purchases/reversals pass in their pinned debug emulator scopes. Normal/200% geometry and Back checks cover both palettes/languages. Actual reader01 passes only two English modes before a host controller failure; all wallet preimages restore exactly. Arabic reader, real-user study, UX-04, the remaining shared/design audit and final release gates remain open. Failed local-touch action counts, controller attempts, malformed screenshot exports and original failures remain unqualified. No owner release or TEST24 change. See `docs/UX03_CAPTURE_JOURNEYS.md`.

UX-03 reader03 now passes all4EN/AR dark/light modes with native Save label/button-role descendants, actual keyboard Cancel/exact origin return,92 acknowledged hardware shortcuts/392 matching EV_KEY events and authentic full-wallet restoration. Four originals independently decoded/reviewed; all source/APK pins match. Missing-file stdout/PNG validation and checked batched hardware events fix the controller evidence path, not product behavior. Original failedreader01/02 remain retained. Environment/font/shell UID restored. Automated acceptance is bound in `docs/evidence/compact-native/ux03-automated-acceptance01.json`; real-user study remains externally blocked. UX-04 is now the sole active ticket.

UX-F15 final design checkpoint13,29October2026, has bounded Development25 debug API36/x86 acceptance on product10/source11. Five layout profiles pass80 copied-state cells,820 strict full-text checks,20 busy controls,20 OS currency closes and exact original09d wallet guards;1,015 payload hashes and1,000 original PNGs are verified,32 selected originals reviewed. All20 busy visual rectangles meet48dp with exact dark/light contrast5.5443/4.7156. Selected normal10 plus enlarged12 real TalkBack/keyboard pass8 appearance/font cells and1,256 ordered hardware requests;40 reader originals reviewed. Normal remains bound to test10, enlarged/layout to reviewed test11; no normal11 run is claimed. Actual GUI13 Accounts/Rates/currency Close/system Back passes1/1 in41s with4 Maestro originals and2 native raw-wallet readbacks. All268 current pins and final installed product/test bytes match; original posting IDs,document timestamps,permission flags,font/display/rotation/reader/UID restore.66 fresh app JVM cases,168 unchanged core reports and lint0errors18warnings retain exact validation10 scope. Failed baselines/readers remain failed. Live FX/network/scheduler/persistence,attribution-link activation,physical/ARM/acoustic/user-study and signed/minified/update/recovery/final release gates remain open; TEST24 unchanged. UX-01 is selected for F03 integration next. See [Rates design scope](UX_F15_RATES_DESIGN.md) and [acceptance13](evidence/compact-native/f15-acceptance13.json).

Historical F03 checkpoint, superseded by acceptance247 below: F03 is in progress on bad057c6 plus the accessibility worktree changes, not whole-feature acceptance. Implemented: native headings/window names, stable actionable choice labels/states, named toggle/radio rows, explicit field error semantics, daily budget values and More keyboard focus. Build30/native31 pass8/8 in134.633s; actual TalkBack30 passes nested Currency/EUR and editor cancellation in153.123s, and32 passes both More source returns in78.174s, each across four language/theme modes with exact full-wallet guards. Failed pane/retention/controller experiments remain recorded. Full body traversal33 and direct Budget/emoji dialog probes are pending. Scaling/48dp, contrast/system theme, UX acceptance, fresh final JVM/lint/consumer packaging, physical/acoustic and independent final gates remain open. No schema, dependency, signing, release or Docker change. See [F03 scope](ACCESSIBILITY_THEMES_TYPOGRAPHY.md).

A11Y-01 now has bounded normal-font API36/x86 acceptance: full33 passes all15 page bodies in four modes with2052 real shortcuts; current secondary45 passes three nested/parent dialog paths with840 shortcuts; final51 More-reader52 passes121.159s. Native49 passes8/8 and48 verifies native actionable field error/polite announcement publication; all full-wallet guards match441e8bce….51 app JVM cases execute,155 unchanged core reports reused; final lint0errors15warnings and independent source review pass. Earlier46 timeout stays retained/unexplained but does not recur in48/49;14 retains its prior timestamp qualification. Scaling, theme/contrast, UX, consumer packaging and independent physical/acoustic/signing/minified/ARM/live/final-release gates remain open. See [receipt](evidence/accessibility/a11y01-acceptance.json).


F03 has bounded combined-main acceptance247. All five tickets are verified in their declared scopes. Current243 native queue passes7/7 including60 compact200 page/mode views and180 landscape real-IME editor records. More232 and populated Rates245 each pass four enlarged actual-reader modes with exact full-wallet/device restoration; source192 primary205/secondary206 retain separate all-body/nested scopes. Fresh226 JVM cases and lint0errors21warnings pass. Unsigned ARM/x86 consumers pass size/assets/ELF and ZIP16KB packaging checks. Original failures stay retained, including233 host acknowledgement timeout with unestablished cause. Physical/ARM/acoustic, signing/minified runtime and whole-app release gates remain open; published24 is unchanged. See [current F03 scope](ACCESSIBILITY_THEMES_TYPOGRAPHY.md) and [acceptance247](evidence/accessibility/acceptance247.json).


UX-F17 root integration17 closes the additional merge step on BUILD12: reviewed budget callers and root F03/Statistics/F18 behavior compile together.239 fresh JVM tests and lint0errors/28warnings pass. The guarded API36/x86_64 matrix passes20 native cases across16 invocations: five isolated encrypted-budget tests, six normal/200% copied-goal/history tests and nine full-wallet captures. All nine7165-byte original wallet packets are byte-identical; all305 local/installed bindings, original OS, three positive-main database listings and78 complete inactivity originals verify. Independent source/controller/runtime reviews pass. Historical owner budget UI/reader/Maestro evidence retains its own pinned scope; this combined minimum does not repeat those flows. Unchanged extreme200% history date/amount abutment and per-text scroll captures remain explicit; no whole-row-at-once or final-release claim. Failed04 namespace attempt and separate recovery remain retained. See [integration acceptance17](evidence/compact-native/f17-integration-acceptance17.json).


WEALTH-01 Task1 has bounded BUILD12 native More baseline acceptance on 30 October 2026: two strict read-only wallet cases, one OS-routed Records-to-More tap and three original frames pass independent review. Thirteen labels are observed; Settings remains below the initial viewport. All 305 local/installed bindings, original raw wallet rows and timestamps, captured OS, positive main DB/file set and seven naturally completed owned clients verify. The failed05 launcher-header attempt and all rejected producer controls remain retained. This accepts the baseline only; manual valuation domain/restore/editors/range handling, WEALTH-02, PLAN-01, UX-F19 changed-surface verification and final release remain unfinished. See [baseline acceptance06](evidence/compact-native/f19-baseline-acceptance06.json).


Main8ae2acf integration, 30 October 2026: both parallel historical progress records are retained. F16 acceptance keeps its original binary scope; the root BUILD12 More baseline keeps its separate scope. Shared runner reconciliation and fresh merged-source build verification remain pending. See [merge record](evidence/compact-native/f19-main08-doc-merge01.json).


30 October 2026, recurring-bills source integration: BUILD14 assembles both debug
ABIs and the native-test APK with zero lint errors,41 warnings and2 hints. The
13 additional warnings are dependency availability notices; the2 incoming editor
autoboxing hints remain recorded. All315 pinned files match. Fresh BUILD13 JVM
results cover178 core and73 app cases, with the app suite rerun successfully
in same-source BUILD14. SPEC02 and QUALITY02 approve the recurring reader
cleanup correction;17872 incoming raw-evidence Git objects remain exact.
This is source/build integration evidence, with no new emulator run or wealth
implementation acceptance. WEALTH-01 remains selected for core TDD; prior
BUILD12 More baseline and other native acceptances retain their own scopes.
See [build validation14](evidence/compact-native/f19-main08-build-validation14.json),
[lint delta14](evidence/compact-native/f19-main08-lint-delta14.json) and the
[reader adoption02](evidence/compact-native/f19-main08-reader-adoption02/adoption.json).


30 October 2026, WEALTH-01 core funding checkpoint:187 fresh core JVM cases
pass with zero failures/errors, retaining all178 prior cases and adding nine
guard/control cases. Independent SPEC and QUALITY approve the two shared
predicates and five Ledger helper guards; the prior seven assertion failures
are retained. Reporting enumeration, exact posting arithmetic and archived
ordinary reversals stay covered. Only the funding-helper portion of Task2 is
accepted. Valuation/event lifecycle, ownership/restore, app callers, oversized
totals and native editors remain unfinished. No APK or emulator qualification
follows from this source/JVM checkpoint. See
[guard acceptance02](evidence/compact-native/f19-wealth01-guard-acceptance02.json).


30 October 2026, WEALTH-01 scalar journal checkpoint:198 fresh core JVM
cases pass with zero failures/errors, preserving all187 prior cases and adding
11 exact numerical/metadata tests. Independent SPEC and QUALITY approve the
internal recognition/revaluation builder; both genuine assertion RED runs remain
retained. The builder posts exact value differences against valuation EQUITY,
returns no journal for unchanged nonnegative values and rejects negative values.
Public event lifecycle, disposal/undo, ownership/restore, real callers and native
editors remain unfinished. No APK, device or full-ticket acceptance follows.
See [scalar acceptance01](evidence/compact-native/f19-wealth01-recognition-acceptance01.json).


30 October 2026, WEALTH-01 Task2 core acceptance:224 fresh core JVM cases
pass with zero failures/errors/skips across60 unchanged source/Gradle inputs.
All198 prior case identities remain;26 lifecycle cases now exercise normalized
fields, retries/revisions, equity valuation, disposal/latest-active undo, receipt
consent/history, multi-holding ownership and per-account ranges. Fresh SPEC and
QUALITY approve the exact adopted source, with the scalar builder reused.
No unimplemented core placeholders remain. This closes only pure-core Task2.
Strict JSON and immutable stored-header checks, posting/transaction rollback,
encrypted persistence/restore, real callers, range UI and native editors/emulator
qualification remain open. There is no app, native or full-ticket acceptance.
See [core acceptance01](evidence/compact-native/f19-wealth01-core-acceptance01.json).
29 October2026, UX-F27: the existing private Development24 TEST page has verified
download sizes/checksums, descriptive keyboard links and clearer update/local
recovery guidance. Four actual authenticated assets and the metadata downloaded
through Chrome match. The downloaded owner-signed x86 APK's confirmation/picker
cancellation and separate cold empty-wallet readback pass on an owned API36
emulator, with no crash/ANR. Protected app screenshots are excluded. This changes
delivery guidance only, without a new APK, upgrade/restore qualification, ARM
runtime or final-release acceptance. See [UX-F27 scope](UX_F27_DELIVERY.md).


30 October 2026, root F27/main integration: incoming PR9 reports/local-backup/
interrupted-job/schedule/visual-index/delivery acceptances retain their owner
build scopes. Root F18 and original-wallet integrations retain their own scopes.
WEALTH-01 pure-core Task2 passes224 cases; persistence, native editors and the
whole-screen matrix remain unfinished authorized work. The real-user EN/AR
study remains an external gate. Current merged app build/native qualification
is pending; historical owner dependency lists do not supersede this selection.


30 October 2026, Root F27/main build checkpoint: BUILD15 app/test assembly,
297 fresh JVM cases (224core,73app) and lint0errors44warnings2hints pass with325
unchanged pinned inputs. Source SPEC/QUALITY pass;7132 incoming changed raw
evidence paths retain exact staged Git objects. Added lint notices are two KTX
suggestions and the guarded native accessibility-focus return, retained in its
reviewed owner scope. This verifies the combined build, without new emulator/
reader or full-ticket acceptance. WEALTH-01 Task3 next targets actual Android
JSON type coercion, strict persistence/restore and atomic posting ownership.
See [build validation15](evidence/compact-native/f19-main09-build-validation15.json)
and [lint scope](evidence/compact-native/f19-main09-lint-review15.json).


30 October 2026, WEALTH-01 JSON test build checkpoint: BUILD16 assembles12
read-only native JSON-type cases and passes lint0errors44warnings2hints. All326
pinned inputs match; both production APKs remain byte-identical to BUILD15.
The test APK is preserved with its own checksum. No JSON emulator run or
production persistence change has occurred at this checkpoint. Native RED,
strict restore/atomic ownership, callers, oversized totals and editors remain
unfinished; all ticket objects and prior scoped acceptances remain unchanged.
See [build validation16](evidence/compact-native/f19-wealth01-json-build-validation16.json).


30 October 2026, Root guarded BUILD15/16 installation: independent SPEC and
QUALITY approve the exact installer. Three native read-only wallet captures
preserve all7165 original bytes and parsed rows/timestamps. Root rehashes126
outputs; all326 source bindings, actual installed APK hashes/bytes,21 original-OS
admissions and the positive main database file set verify. All793 owned SDK
clients complete naturally. This is installation acceptance only; the12 JSON
cases remain unexecuted pending corrected historical-OS admission review.
The independent drift finding and earlier offline checker refusals remain
retained. No financial replay, OS/font write or ticket closure follows.
See [Root readback02](evidence/compact-native/f19-install16-root-readback02.json).


30 October 2026, observed native JSON RED on BUILD16: all12 cases complete,
with8 assertion failures and4 valid-value/Boolean controls passing. The failures
reproduce fractional, floating, numeric-string and oversized money/time coercion.
Two whole original7165-byte wallets, all326 source/328 paired bindings, the
positive main DB files and full original OS remain unchanged. All525 owned SDK
clients complete naturally; no extra failure protocol is present. Independent
runtime review and the minimal integer-reader fix remain pending. Oversized
negative wire bounds require GREEN. The existing onboarding preference commit
and wallet exports are within harness scope; no all-app-files equality is claimed.
No production fix, persistence acceptance or ticket closure follows.
See [native RED readback](evidence/compact-native/f19-wealth01-json-red16-root-readback01.json).


30 October 2026, journal integer-reader adoption: independent runtime review
accepts the bounded native JSON12 RED. Source SPEC and QUALITY approve only
readEntry at/minor replacements and a private Int/Long-only helper; all other325
source inputs remain unchanged. Root adopts exact candidate f1018e03 and starts
BUILD17 app JVM tests, both ABI/native-test assembly and lint against326 frozen
inputs. Build results and native GREEN remain pending; strict FX/restore types,
atomic manual-event persistence and all subsequent feature work remain open.
See [RED acceptance16](evidence/compact-native/f19-wealth01-json-red-acceptance16.json)
and [adoption](evidence/compact-native/f19-wealth01-integer-fix-adoption01/adoption.json).


30 October 2026, BUILD17 integer-reader build checkpoint:73 fresh app JVM
cases pass with zero failures/errors/skips and exactly the prior73 identities.
Both debug ABIs, the native-test APK and lint0errors44warnings2hints pass. All326
inputs match, with only the reviewed decoder delta from BUILD16. The224 core
results remain reused BUILD15 evidence with all60 inputs unchanged. All three
APKs are preserved; test bytes equal BUILD16, while production hashes change.
Guarded production-only installation and native JSON12 GREEN remain pending.
This does not close strict FX/restore, ownership, caller, range or editor work.
See [build validation17](evidence/compact-native/f19-wealth01-json-build-validation17.json).


30 October 2026, bounded journal integer-reader acceptance17: all12 actual
Android cases pass after the retained eight-failure/four-control RED. Both
oversized wire bounds and full valid Int/Long limits are covered by unchanged
tests. Fresh source SPEC/QUALITY and independent runtime review verify the
minimal decoder change,326 source/328 paired inputs, original financial wallet,
OS and positive main database set, and naturally completed SDK clients. Fresh
app73 JVM tests and lint0errors44warnings2hints pass; core224 remains reused
BUILD15 evidence with all60 inputs unchanged. Only WEALTH-01's supporting
note/evidence changes; all155 ticket and319 step statuses stay unchanged.
Strict FX/reference/restore field types, atomic owner persistence and subsequent
caller/range/editor work remain open. No full restore, ticket or release claim.
See [integer acceptance17](evidence/compact-native/f19-wealth01-json-integer-acceptance17.json)
and [runtime review17](evidence/compact-native/f19-wealth01-json-runtime-review17.json).


30 October 2026, journal checkpoint follow-up: commit736476fc7 retains the
actual12-case RED/GREEN evidence. Source inspection found two oversized-wire
tests construct JSONObject inside the expected-exception block. Their results
do not independently establish decoder-origin refusal for each bound. Move
parsing outside that block and rerun corrected12 alongside new restore11 and
FX/reference8 tests before crediting that stronger oracle. All broader WEALTH-01
work and existing ticket statuses remain open. See [oracle follow-up45](evidence/compact-native/f19-json-integer-oracle-followup45.json).


30 October 2026, next strict boundary scope: frozen v05 has33 methods
(corrected journal12, isolated restore11, FX/reference10). SPEC02 approves
source specification only, with no findings. Independent QUALITY, compilation,
actual native baseline and complete GREEN loop coverage remain pending.
Production remains the committed BUILD17 decoder; no ticket status changes.


30 October 2026, strict33 source adoption18: SPEC02 and independent QUALITY
accept the three test-only files by inspection.39 reviewed inputs are archived.
BUILD18 test compilation/lint is active with328 pinned inputs; production is
unchanged BUILD17. App73/core224 JVM evidence is reused, not freshly executed.
Guarded test-only install and actual native33 baseline remain pending.


30 October 2026, BUILD18 passed in3m22s: strict33 tests compile, test lint
analysis completed, and all328 inputs remain exact. Production APKs equal
BUILD17 byte-for-byte; only the preserved test APK changed. Lint reports stay
0errors44warnings2hints; app73/core224 JVM results remain reused. Controller
acceptance, guarded test-only installation and actual native33 remain pending.


30 October 2026, BUILD18 native baseline is PARTIAL: corrected integer12
pass; Restore11 has6pass5assertion-failure status pairs, but whole-state equality
diagnostics truncate the65534-character final stream. Strict summary parsing
refuses acceptance; FX10 was never dispatched. Final2 original full wallets,
OS,3 known main DB files and616 naturally completed clients are unchanged.
Preserve this attempt. Keep identical full-state predicates with bounded failure
messages, review/compile BUILD19 and qualify new UUID-owned fixtures. No native33
acceptance, production trust-boundary fix or ticket closure is claimed.


30 October 2026: BUILD19 compiled all 33 boundary tests and completed lint
in 2 minutes 57 seconds. All 328 inputs remain exact, with only the two-line
Restore test delta. Production APKs match BUILD17; the new test APK is retained.
Lint reports remain 0 errors, 44 warnings, 2 hints; app 73/core 224 JVM results
are reused. Controls passed SPEC; final QUALITY and full native baseline remain
pending. BUILD18 partial evidence remains retained and is not full acceptance.


30 October 2026: independent runtime review accepts the complete BUILD19 RED
baseline (33 methods: 21 pass, 12 genuine assertions). All terminal summaries,
original wallet/OS/UID/database-set guards and natural SDK closure pass. The
prior truncated BUILD18 attempt is retained. The reviewed two-file reader fix
is adopted; BUILD20 passes 73 fresh app JVM cases with exact prior identities,
both debug builds and current lint analysis (reports: 0 errors, 44 warnings,
2 hints). Core 224 remains reused with all 60 inputs unchanged; the test APK
is exactly BUILD19. Production-only installation and native 33 GREEN remain
pending. Only supporting evidence links change for WEALTH-01; all ticket and
step statuses, the original note and all other ticket objects remain intact.


30 October 2026, strict reader acceptance20: all33 unchanged Android cases
pass on BUILD20 after complete RED19 (21pass/12 genuine assertions).
Independent runtime review and Root rehash745 bindings; only two main
reader files differ. Production-only install and native execution preserve
full original wallet/OS/UID and known DB set, with natural client closure.
App73 JVM cases are fresh; core224 is reused with all60 inputs unchanged.
Lint analysis ran; report bytes remain0errors44warnings2hints. This accepts
strict journal/reference/FX/raw restore decoding only. Atomic manual-event
ownership, caller guards, range presentation and native editors remain
unfinished. All ticket and execution-step statuses remain unchanged.
See [acceptance20](evidence/compact-native/f19-wealth01-strict-acceptance20.json).
