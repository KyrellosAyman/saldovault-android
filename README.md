# SaldoVault Android

The current [Dev.35 V2-signed owner-test release](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.35) is published and verified. Both APKs use the existing V2 certificate, package identity and increasing version code. If already using Dev.34 (V2), install Dev.35 over it; the one-time clean installation applies only when switching from V1 (Dev.33 or earlier). See the [cloud release process](docs/OWNER_RELEASE_ARCHIVE.md) and [Dev.35 verification record](docs/evidence/dev35-v2-signed-release.json). All 407 JVM tests pass; release lint has zero errors. Physical-device, per-cohort speech accuracy and Google OAuth acceptance remain pending.

The available private test artifacts are the owner-signed [v25-fix01 ARM64 test](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.25-fix01) and the [v24 emulator test](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.24). Development 26 work and acceptance are tracked in [the integration record](docs/DEV26_INTEGRATION.md).

Native implementation of the approved Black Gold / Porcelain money manager.
Feature scope and acceptance tickets: [progress dashboard](features_progress.html), with [maintenance notes](docs/FEATURE_PROGRESS.md).
Package identity: `com.saldovault.app`. Minimum Android 9; target Android 16. ARM64 and x86_64 binaries compile; ARM64 phone acceptance remains pending.

## Project structure

- `core`: Android-independent, integer-money ledger, exact FX conversions, recurrence, capture validation and portable backup cryptography.
- `app`: Compose UI, encrypted Room database, Android permissions, workers, SMS/audio and Drive adapters.
- `docs`: requirements, release evidence and blocker register.

## Development

Use JDK 17, Android SDK platform 36 and the checked-in Gradle wrapper.
`./scripts/build_android.sh :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`
Use the selected suites and explicit phases in `docs/QA_RUNBOOK.md` on a connected device/emulator. Do not run the phase-driven upgrade, SMS, large-text or second-device export classes blindly.

On Windows use JDK17 and `gradlew.bat`. Put the SDK's pinned `cmake/3.22.1/bin` before other CMake/Ninja installations on PATH, then a host GCC/G++ supporting C++17 `<filesystem>` (GCC6.3 is insufficient). NDK27.0.12077973 supplies the Android compiler; the host compiler builds only the Vulkan shader generator. Local SDK configuration belongs in ignored `local.properties`. See `docs/DEV13_VALIDATION.md` for the restored Desktop checkout and current evidence.

No cloud inference, telemetry or paid runtime endpoint is permitted. Google authorization requires an Android OAuth registration for this package and its distribution signing certificate. No payment initiation is implemented or promised.

Development17 bundles Base Q5_1 plus Streaming Tiny Arabic, selecting a recognizer from the audio language. The measured mixed/Arabic diagnostic improves while preserving the English control; errors remain substantial and draft review is mandatory. Base uses Vulkan where supported; Arabic uses its supported CPU runtime and Base retains tested CPU fallback. The ledger now requests durable transaction syncing. Gradle verifies weights as build inputs; users have no additional recognition download or paid speech service. Exact identities, emulator results, failed attempts and remaining gates are in [DEV17_VALIDATION.md](docs/DEV17_VALIDATION.md) and [the hybrid ticket](docs/QA04_HYBRID_BUNDLED.md). No perfect-recognition or low-end speed claim is made.

Latest private test update: [development 23](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.23), qualification commit b53157409dff8479a0e121affc6ebdae93b23378, APK code source2d1734f. ARM137.79MB/x86138.98MB stay below150MB; all four actual download hashes are verified. Exact signed runtime scopes and remaining gates are in [DEV23_OWNER_TEST.md](docs/DEV23_OWNER_TEST.md). Sequential tickets are in the [feature register](features_progress.html).

## Version and release policy

SemVer version names and monotonically increasing Android version codes. Development builds are not final releases; the owner has approved clearly labelled test APK delivery. Release requires all mandatory requirements and checks in `docs/RELEASE_GATES.md` to pass. Keep the same application ID and signing key for upgrades; never use destructive Room migrations. Signing keys are outside Git.

Detailed evidence and device procedures: `docs/RELEASE_GATES.md`, `docs/QA_RUNBOOK.md` and `docs/API_AND_COST_REVIEW.md`. The source-only archive includes a complete local Git history bundle; it contains no APK, credentials or large ASR recognition weights. The separate Desktop handoff ZIP includes baseline/test candidates and its history bundle under git/. Read docs/DESKTOP_HANDOFF.md and docs/CODEX_DESKTOP_PROMPT.md to continue. A small licensed Silero boundary model is bundled with source and notices.
