# Development 6 validation

Status: internal development; APK distribution remains withheld.

Changes from the v5 checkpoint:

- Explicit static 400/500/600/700 Manrope/Noto Arabic weights fix the variable font's extra-light default. Pure foreign-exchange equations use left-to-right text direction inside RTL layouts.
- Main UI observation excludes full source evidence, audio-window metadata, personal-image data and immutable revision payloads. Evidence loads on demand; long transcript/evidence text lays out only a 2,000-character page at a time. Full historical voice documents still need scale testing.
- Split purchases support multiple category parts and atomic correction. A generic single-category correction cannot silently collapse a split. Tagged financial reports include the original's reversal. Foreign transfer fees retain their saved historical FX snapshot.
- Saved-audio processing uses mediaProcessing on API35+, dataSync on API29–34, and no microphone permission. Recording uses the microphone type where supported. Background timeout/notification pause retains interrupted state. Actual Android16 timeout behavior still needs device verification.
- Native ASR handles use shared ownership and serialized inference; close/cancel can request abort without freeing a context still in use. Invalid/closed handles and non-finite/unbounded input are rejected. A dedicated native cancellation/concurrent-close check is pending.
- Font/model/native license notices are included in app assets and accessible in Settings. This is not a completed resolved third-party legal/security audit.

Completed predecessor evidence: v5 passed seven new financial workflow integration tests plus the v4→v5 key/data preservation marker. Four SMS phase tests passed, including actual emulator receiver capture, duplicate review and read-only provider import. These do not establish real bank delivery or the current v6 build's complete regression status.

The v5 Android Whisper base/JFK smoke exceeded its 900-second host limit. The process remained CPU-active in two software-emulated cores. A partial meminfo snapshot and top outputs are retained; no leak diagnosis, mobile latency figure, transcription pass or Android accuracy claim follows from them. The test process was stopped explicitly after collecting incomplete evidence. Concurrent minified-build/lint work exhausted the host's 8GiB memory quota; the build was cancelled and is being retried with the emulator stopped. Do not rerun heavy build and emulator inference concurrently.

Remaining gates include complete current-build regression and visual review; full Android ASR inference, AR/EN code-switch corpus, exact financial extraction, long recordings and phone GPU/thermal/latency; native Drive owner OAuth/live schedule/failure/recovery; owner signing custody and signed-release/device checks. No percentage-complete claim is made.
