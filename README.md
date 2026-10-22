# SaldoVault Android

Native implementation of the approved Black Gold / Porcelain money manager.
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

Development16 retains the bundled 59.7 MB multilingual Base Q5_1 model, read directly from the APK, and removes a redundant initial speech encoder pass. It also fixes recording cleanup, compact account actions, keyboard-safe editors and localized speech guidance. Gradle fetches and verifies the pinned recognition weights as a build input; users do not download them separately. The owner chose experimental compact speech with mandatory draft review. Current identities, emulator results, failed attempts and remaining gates are in [DEV16_VALIDATION.md](docs/DEV16_VALIDATION.md); diagnostic Arabic/code-switch errors and licenses are in [the speech review](docs/SMALL_SPEECH_REVIEW.md). No perfect-recognition or low-end speed claim is made.

Latest private test APK: [development16](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.16),97.86MB with recognition bundled. Its exact emulator checks and remaining limitations are in DEV16_VALIDATION.md. Sequential acceptance tickets are in [QA_TICKETS.md](docs/QA_TICKETS.md).

## Version and release policy

SemVer version names and monotonically increasing Android version codes. Development builds are not final releases; the owner has approved clearly labelled test APK delivery. Release requires all mandatory requirements and checks in `docs/RELEASE_GATES.md` to pass. Keep the same application ID and signing key for upgrades; never use destructive Room migrations. Signing keys are outside Git.

Detailed evidence and device procedures: `docs/RELEASE_GATES.md`, `docs/QA_RUNBOOK.md` and `docs/API_AND_COST_REVIEW.md`. The source-only archive includes a complete local Git history bundle; it contains no APK, credentials or large ASR recognition weights. The separate Desktop handoff ZIP includes baseline/test candidates and its history bundle under git/. Read docs/DESKTOP_HANDOFF.md and docs/CODEX_DESKTOP_PROMPT.md to continue. A small licensed Silero boundary model is bundled with source and notices.
