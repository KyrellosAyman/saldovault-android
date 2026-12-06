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
