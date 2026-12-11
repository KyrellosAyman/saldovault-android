# SaldoVault developer handoff

Use GitHub's private saldovault-android repository. Its main branch is the integrated baseline. The compact-navigation handoff branch preserves the newer development 25 work and its pending Wealth persistence review. The statistics handoff branch preserves a separate working copy based on the October 27 checkpoint. Some of that work overlaps later Statistics changes already on main. Compare before merging.

## Build and test

Clone with your own GitHub account and check out the branch you plan to work on. Use JDK 17, Android SDK platform 36, NDK 27.0.12077973, CMake 3.22.1, and the checked-in Gradle wrapper. Keep machine-local SDK paths in Android Studio's generated local.properties or configure ANDROID_HOME. See the Windows host compiler requirements in [README.md](../README.md). On Windows, clone into a short physical path such as `C:\src\saldovault`. Long paths can break CMake's nested Vulkan shader compiler check.

From the repository root on Windows, run:

```powershell
.\gradlew.bat :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

On Linux or macOS, use the executable ./gradlew wrapper with the same tasks. The first build needs network access for pinned dependencies and speech assets. Gradle checks model bytes and hashes as they are downloaded. Debug development needs no production token, wallet, or signing key. Use a fresh emulator and synthetic test data. Follow [QA_RUNBOOK.md](QA_RUNBOOK.md) before running the phase-driven device suites.

## Continue the work

- Start with the [approved product design](requirements/Money_Management_Product_and_System_Design.pdf), [feature register](../features_progress.html), [progress notes](FEATURE_PROGRESS.md), and [release gates](RELEASE_GATES.md).
- The compact-navigation work includes the strict backup and FX decoder changes. Its current [Wealth persistence candidate and review](evidence/compact-native/handoff-persistence/) include the frozen candidate 05 and its predecessors. Candidate 05 is a source-only test proposal. Review and compile it against the owning API before claiming native persistence behavior. The frozen verifier scripts include original machine paths and write new receipts, so inspect them before running them on another machine.
- GitHub Releases carries the previously published test builds and their validation records. Development 24 is the latest published experimental test at the time of this handoff. Development 25 and the working-copy changes are still in progress.

## Access and custody

- GitHub access is granted to the developer's own account. Use their own GitHub CLI login or SSH key.
- Drive backup uses the Android authorization flow. Follow [OAUTH_SETUP.md](OAUTH_SETUP.md) for the package, public certificate fingerprint, Drive scope and owner-controlled Google Cloud setup. The app does not embed a client secret. Use a dedicated test account for integration QA.
- To update an existing owner-signed installation, the owner must sign with the existing key or arrange a separate secure custody transfer. See [SIGNING_CUSTODY.md](SIGNING_CUSTODY.md). Preserve the owner installation and encrypted wallet. A debug APK needs its own test installation.
- Use synthetic wallets for development. The owner controls private backups and recovery credentials separately from the repository.
