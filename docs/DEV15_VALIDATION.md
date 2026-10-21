# Development15 loading-state fix and bundled speech test

Owner-authorized experimental TEST build, not a final release. Package `com.saldovault.app`, versionCode15, versionName `0.1.0-dev.15`, schema1 and the pinned owner signer. Recognition remains the bundled59,707,625-byte multilingual Base Q5_1 asset introduced in the internal development14 checkpoint. No runtime model download, paid service or cloud fallback. Every voice draft requires explicit review.

Development14's actual owner-signed offline Resume flow completed the public11-second English fixture, but retained the Interrupted UI state through the first40.94 seconds observed. Processing appeared only with the first transcript. The complete Ready-for-review transcript was observed at113.55 seconds after the action, including repeated native UI dump overhead and host contention. This is not isolated native inference time or a low-end performance measurement. Evidence remains unchanged under evidence/dev14/release-inference-01.json and its11 native state trees.

Development15 marks the existing diary recording/processing state transactionally before model loading. The ordinary saved-audio service regression now requires Processing before Ready, while microphone is denied and the legacy model preference is preserved. The internal version14 APK and its evidence are retained; no published identity or existing APK is overwritten.

## Exact build identity

Application source commit `a6f93f0baa1d77a0cda7e923d4d91e66ba877274`. Build01 completed154 tasks in7m6s, with64 executed and90 UP-TO-DATE. The20 app JVM cases executed with zero failures/errors/skips;142 unchanged core cases were reused from their passing task. Lint has0 errors and24 warnings. Debug, Android test and R8 release APKs compile for ARM64 and x86_64. No new runtime dependency was added.

Owner-signed APK: `SaldoVault-0.1.0-dev.15-experimental-test.apk`,97,846,555 bytes (97.85 MB). SHA256 `2200efc187764f5f950895d4bdb9a34f6f7f7f9228225565f73a8178187e92ab`. Version/package and non-debuggable release packaging were inspected. The certificate matches the pinned owner SHA256; all15 ELF and APK ZIP16KB alignment checks pass. This is packaging evidence, not physical16KB execution. The embedded uncompressed model matches the pinned SHA256. Later evidence-only commits have the same compiled application trees; no historical pass is assigned to changed code.

APK size describes the download package. Android installation overhead, wallet/audio data and any retained legacy model files use additional storage. Old model preferences/files are preserved but unused; no automatic legacy-file cleanup was performed. The app never requests a new recognition download.

## Current emulator checks

Dedicated API36 x86_64 AVDs,1536 MB guest RAM, two CPU cores; builds and inference ran sequentially. Host memory pressure varied substantially. These are functional emulator checks, not calibrated low-end ARM performance results.

- Normal suite64/64 in144.787s, including the new initial-processing assertion, explicit voice-review protection, compact navigation, first-run skip/recreation and existing ledger/backup contracts.
- Enlarged-font selection9/9 in33.448s at system font1.4, including both large-text, both first-run and five compact cases.
- Native permission denial/one-time microphone/repeated-denial Settings redirect1/1 and sequential Allow1/1, each with separately prepared revoked permissions and flags. One-time expiry after process death and physical installer restrictions remain unverified.
- Bundled offline JNI1/1 with no active default network and no recognition file outside the APK. The public11-second English fixture produced the expected markers. Native load plus inference was20,887.12 ms on this run; this does not meet a real-time or low-end speed claim. Missing-asset rejection, cancellation/idempotent close and no model extraction passed.

Version14's216 native captures and eight reviewed Voice-page language/theme/font combinations remain version-specific. Version15's current UI regressions passed; the actual owner-signed completed-transcript page was also viewed in English/dark/normal font. Full editor/dialog/error-state, TalkBack and keyboard traversal acceptance remains open.

## Owner-certificate update, release inference and recovery

On the separate synthetic owner-signed AVD, restored the supported encrypted975 EUR fixture before update, then applied14 to15 using `install -r`. UID10216 and firstInstallTime2026-10-21 20:44:20 remained unchanged. Before any post-update restore, native views retained975 EUR, income1000/expense25 EUR, tags VIP/رحلة, the seeded bilingual transcript and original-audio controls. No debug APK, uninstall, data clear, destructive migration or physical phone action was used.

Restored the separately exported encrypted public JFK fixture through the normal document picker. The transcript was initially empty. With networking disabled and microphone denied, Resume used the minified APK's bundled model. The initial native snapshot showed Processing while still Waiting for transcript, Start disabled and Stop enabled. It later reached Ready for review with the actual English transcript. `release-initial-busy.xml/json` and `release-inference-01.json` retain the evidence. This establishes saved-audio inference and loading controls, not natural bilingual financial accuracy.

The first native inspector incorrectly required `android.widget.Button`; the retained tree exposes clickable `android.view.View` containers. The corrected analysis follows the observed clickable ancestors and preserves the original enabled-state assertions. Transient empty UIAutomator roots during picker/restore transitions were rejected before dependent actions; fresh reads established the real state. No stale XML or installer exit code was counted as a pass. Those inspection failures are distinct from application failures.

Finally restored the original encrypted safety copy and observed975 EUR again, then stopped the emulator. This remains a synthetic emulator recovery, not physical-device acceptance. Full original-audio playback/audibility and real owner recovery remain separate gates.

## Test delivery

Published the owner-authorized [private development15 prerelease](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.15), authored by KyrellosAyman. GitHub reports the APK as 97,846,555 bytes with the same SHA256 as the inspected local file; the checksum sidecar's server digest matches too. The tag remains immutable at validation commit 3eda8ed, whose application trees match the compiled source. Publication receipts are added on main without rebuilding or changing the APK/tag. The first API lookup during the still-running upload returned404; after upload completed, the release and both asset digests were read back successfully. No duplicate release was created.

The exact R8 mapping is preserved outside source Git as `artifacts/SaldoVault-0.1.0-dev.15-mapping.txt`, with its identity in evidence/dev15/mapping-archive.json. SDKs, recognition weights, APKs, signing custody and private recovery material are outside source Git. Only the labelled test APK and checksum were uploaded as release assets.

English/Arabic voice recognition remains experimental, with substantial measured errors in the small diagnostic set. Full bilingual financial-field accuracy, low-end ARM/Vulkan/CPU and long-session performance, native OAuth/live Drive, cross-process upload recovery/orphan cleanup, TalkBack and other mandatory RELEASE_GATES remain open. The owner requested emulator-only testing; no physical phone action is performed.
