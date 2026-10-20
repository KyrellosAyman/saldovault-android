# SaldoVault Android

Native implementation of the approved Black Gold / Porcelain money manager.
Package identity: `com.saldovault.app`. Minimum Android 9; target Android 16.

## Project structure

- `core`: Android-independent, integer-money ledger, exact FX conversions, recurrence, capture validation and portable backup cryptography.
- `app`: Compose UI, encrypted Room database, Android permissions, workers, SMS/audio and Drive adapters.
- `docs`: requirements, release evidence and blocker register.

## Development

Use JDK 17, Android SDK platform 36 and the checked-in Gradle wrapper.
`./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`
Run `./gradlew :app:connectedDebugAndroidTest` with a connected Android device or emulator.

No cloud inference, telemetry or paid runtime endpoint is permitted. Google authorization requires an Android OAuth registration for this package and its distribution signing certificate. No payment initiation is implemented or promised.

## Version and release policy

SemVer version names and monotonically increasing Android version codes. Development builds are not user releases. Release requires all mandatory requirements and checks in `docs/RELEASE_GATES.md` to pass. Keep the same application ID and signing key for upgrades; never use destructive Room migrations. Signing keys are outside Git.
