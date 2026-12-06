# Development 36 — voice reliability and interface

6 December 2026 (Cairo). Owner reported force closing during live recording on the installed Dev.35 APK. No physical-device crash trace has been collected; the precise native or OS cause is unconfirmed.

## Implemented
- Private, non-exported secondary speech decoder process; the microphone and encrypted wallet stay outside native inference. Only one bounded PCM window crosses the private IPC.
- Compact local live preview, bounded worker threads and timeouts; native failures stop preview without stopping capture. No paid or online speech service.
- Final review re-decodes original encrypted audio. Available-memory gate avoids heavy model allocation under pressure, and failure of the full worker triggers a single compact fallback. Compact results are explicitly marked for review.
- Capture recovery includes committed samples, safe wake-lock/foreground teardown, and saved audio after interruption. Startup jobs/database are not opened by the decoder process.
- Compact timer, elapsed progress, waveform, clear recording/saving states, private preview, history prioritized over model controls, and draft review prominent on the home dashboard.
- Existing package, data schema, offline models and V2 signing identity retained.

## Evidence and remaining gates
- Local compiled core JUnit run: 337 tests passed, zero failures. New tests cover bounds, memory policy and progress.
- Added Android instrumentation checks (separate private process, invalid audio, cancellation, reconnect and silent PCM).
- Android compile, Gradle test, lint, packaging, V2 signature, and hardware tests require their actual outputs. Physical Samsung microphone, abrupt decoder death, two-minute recording, Arabic–English held-out accuracy, Google Drive sign-in, and update-in-place remain unverified; no final production claim.

## Verified owner-test release

6 December 2026. Dev.36 is published as a private V2-signed owner-test prerelease (https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.36), from exact source 83bfb0a3a10163d322bd70a037b538a9a3988afa. Voice decoding is isolated from the microphone/wallet process; compact live preview, memory-gated final decoding, encrypted audio recovery, and streamlined recorder/home review UI are implemented. The initial build passed 410 JVM and 31 release/feature/APK-policy tests, zero lint errors after correcting one new Compose lint finding, and both ABI, native pin and signing checks. Its Android instrumentation APK was compiled. A workspace reset erased temporary signed files before upload; the durable exact-source rebuild succeeded again (BUILD SUCCESSFUL in 16m 23s), with 337 core and 73 app JVM tests and release lint {'Warning': 56, 'Hint': 2}. The original V2 signer and signed payloads are verified. Runtime execution was blocked by inaccessible KVM in both tried emulator modes (ADB had no device). Actual Samsung recording, physical UI and in-place upgrade, held-out bilingual accuracy and Google OAuth remain open. See docs/DEV36_VOICE_RELIABILITY.md, docs/evidence/dev36-initial-build.json, and docs/evidence/dev36-v2-signed-release.json.
