Current private update: [Development 23 experimental TEST](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.23). Both owner-signed APKs and both metadata files were actually downloaded and their hashes match. The signed x86 update, selected native UI and fresh offline local recovery are qualified in [DEV23_OWNER_TEST.md](docs/DEV23_OWNER_TEST.md); ARM is BUILD-ONLY. Bundled speech remains experimental, and final release is withheld.
Development 23 keeps Add clear of ledger actions, preserves Quick entry dismissal, improves enlarged navigation labels and makes category guidance and Arabic colour codes readable. Debug/font/Maestro evidence retains its exact scope in [DEV23_VALIDATION.md](docs/DEV23_VALIDATION.md). The dashboard tracks the remaining feature and release gates.

# SaldoVault Android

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
