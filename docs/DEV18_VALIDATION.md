# Development18 validation

Status: [privately published experimental TEST update](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.18), final release withheld. Package com.saldovault.app, versionCode18, versionName0.1.0-dev.18, schema1. The owner requested emulator-only testing. Source/build pins and exact results are under evidence/qa04-process-recovery/. Development17 remains an immutable historical publication.

## Change

QA-04C8 repairs the application-startup classification of interrupted speech. Interrupted transcription uses processingError and can reach Ready after its saved queue completes. Genuine capture warnings survive and keep the result Partial. Existing already-interrupted legacy evidence is not rewritten. The only other production change is the version identity; recognizers, bundled weights, speech routing, database schema, archive format and dependencies are unchanged.

## Owner-signed candidate01

| ABI | Bytes | SHA256 |
| --- | ---: | --- |
| ARM64, BUILD-ONLY |137,709,564|fcccde8b15e0aef030e40f16ed0fc596e4c8d80f1f838221da949b05d44a83e6|
| x86_64, emulator-tested |138,893,275|6295872bdd368bc2f01f57d69e9e790670618c0f36802dfe31ab2d069d282ed4|

Both are below150,000,000bytes. Pinned owner signature,11 ELF LOAD alignments, APK ZIP16KB alignment, stable package/version and all nine unchanged recognition payload hashes pass independently. Each APK contains only its named ABI. Private signing material and synthetic encrypted safety archives stay outside Git. Internal debug APKs are separate from this delivery size gate.

## Current checks

Build GREEN01 succeeds in4m23s:142 unchanged core JVM results reused and23 app tests executed, zero failures/errors/skips; lint0errors/24warnings. Debug, Android-test and minified release compile for both ABIs. Source pins are rooted at655944b722968bafc416f0476d1d248fde01f95c; Git text normalization is checked separately against the built files before tagging. Native Git metadata can retain that pre-commit base; the release provenance binds the final source commit without claiming it was embedded in native libraries.

The two-phase SpeechRestartPhase keeps original failed RED01/02. Strengthened RED02 prepares1/1 then fails in a new process because processing receives a false capture error; both prior capture warnings are also overwritten. The unchanged strengthened test passes on development18: prepare1/1, verify1/1 in9.486s across four status/warning fixtures. A second fresh-label run, including manual native EN/AR inspection between phases, passes prepare1/1 and verify1/1 in9.009s. It verifies actual new process IDs, original encrypted file hashes, an already completed chunk's exact payload and transcript prefix, both completed chunks, exact existing ledger/accounts and final source/candidate state. Transcription-only interruption reaches Ready; genuine capture failures remain Partial. No automatic financial record is created. This prepared-queue boundary is not a live-microphone process-death test.

Current normal GREEN01 completes71/71 in126.073s. This is the explicit normal selection plus the actual production writer-durability test, not blind full instrumentation. Maestro preparation1/1 and four-mode settings1/1 pass; all four images were inspected. Four additional native dark-theme EN/AR restart-warning images were inspected, including paused-processing guidance beside a retained capture warning and the saved English prefix. This is bounded screen coverage, not every app screen or full accessibility acceptance. native-green-01.txt is empty because the first collector used incorrect tags; native-green-02.txt contains actual SaldoVaultSpeech GPU graph receipts. No logs were cleared between those collectors.

On the isolated owner-signed AVD, a new native encrypted safety export is3376bytes, SHA256b50f952b9ba65032e78137e1669159c2d65333a3f181b02cded4b9f8d6518376. Install-r updates17→18 while retaining UID10216 and firstInstallTime2026-10-21 20:44:20. Native screens preserve975EUR,1000EUR salary,25EUR purchase and VIP/Arabic tags. Installed APK readback equals the x86 hash above. After restoring the pinned public mixed fixture, Resume reaches Ready with the same known imperfect mixed transcript, microphone denied, Wi-Fi/mobile data disabled and no default network. Fresh native logs contain an accepted Vulkan graph; the Arabic provider remains CPU. The empty fixture wallet still has zero entries. The new safety archive then restores both records/tags and975EUR, retained after actual app force-stop/cold launch. All named native images were inspected. This is same-install encrypted recovery, not independent-key or physical-phone acceptance.

## Unresolved gates

The budget-loading failure remains unexplained. Before the production change, its unchanged focused suite passed5/5 three times and the full context passed71/71; current18 normal also passes. No budget fix or root-cause claim follows. Original budget failures remain in the prior evidence; QA04_BUDGET_LOADING.md records the bounded non-reproduction.

No new accuracy or speed improvement is claimed: the models/routing are unchanged from development17. The small public diagnostics historically measured58/98 mixed word edits,11/69 read-Arabic edits and0/22 English edits, not held-out natural financial accuracy. Draft review remains mandatory. Live capture/process death, realistic5/30/60/120-minute recordings, partial-transcript targets, thermal/battery/low-end/ARM execution, full accessibility/screen/font acceptance, native OAuth/live Drive and cross-process upload/orphan cleanup remain open. No billing or paid service was enabled. The previous candidate's original wallet-loss mechanism remains unproven. See RELEASE_GATES.md for the complete unfinished product scope.

Publication: immutable source tag61f0f576d41ef41ee747c396ebf6df5ab23873a3. Private repository, intended release author/uploader, published prerelease state, remote source/tag, all four server asset sizes/digests and all four actual authenticated download hashes are verified in evidence/qa04-process-recovery/publication-01.json. This is TEST publication only, not final-release acceptance.
