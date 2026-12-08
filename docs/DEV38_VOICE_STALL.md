# Dev.38 voice-stall candidate (8 December 2026, Cairo)

Owner reproduced a persistent zero-percent transcription in Dev.37. Dev.37 was released without Android runtime execution. This branch is **not a release**.

## Changes
- Bounded private decoder calls (25s while live, 45s compact, 60s full after recording; 5s bind). On failure, retire stale binding; private decoder watchdog can terminate only the separate speech process, not wallet or recording.
- Recover once using compact bundled speech after a failed full or compact request. Retry uncommitted work once after recording finishes, with no reset of durable progress. The optional high-accuracy engine and fallback remain available.
- Persist successful encrypted-window text and unique sample coverage independently of provisional financial parsing. Draft failures do not erase decoded text; financial posting still requires explicit approval.
- Show preparation/retry/finalization stages and an indeterminate bar until real progress exists. Never invent percent.
- Add Android instrumentation using public checksum-verified Arabic, English and Egyptian-English speech through the actual foreground service and private JNI worker, with activity destruction and no network. Include worker-isolation tests and full existing feature and upgrade regression scripts.

## Delivery gate
No APK is authorized from this branch until build, Android runtime (real speech, foreground/background, stop and 120-second limit, resume, crash/reconnect, all regression tests), held-out accuracy for both languages and code-switching, release-mode and ARM64 acceptance, and same-signer in-place upgrade pass with recorded evidence. No paid ASR, new signing key, or wallet schema change. No real-device observation yet; the exact cause of the owner's runtime stall remains to be confirmed by Android logs and reproduction.

Initial local checks only: Python fixture staging script compiled; shell gate parsed; workflow YAML parsed. Android SDK, ADB and KVM unavailable in current local environment. Do not label this a tested or signed release.

## 8 December validation checkpoint

- Candidate code and fixture-aware instrumentation source: `c02a58fe3764810b1836f6c27456f442eb05a741`.
- GitHub Actions run 47688291601 reports: the job was not started because an Actions budget is preventing further use. No hosted Android runtime pass.
- Existing owner Codespace checked out the exact candidate. `node scripts/check_feature_progress.mjs` passed (27 feature scopes; 8 rule controls; 7 queue controls). The first validation attempt stopped before Gradle because FFmpeg was not installed; the retry was stopped rather than claim success or increase spending. The SDK platform-tools ADB reported an empty device list and KVM was inaccessible to the current Codespace user.
- Prior free Firebase Test Lab project is recorded in RELEASE_GATES.md. The Firebase session is at Google sign-in and no Dev.38 matrix has been submitted. No production account data, signing secrets or real wallet recordings were transmitted.
- Android/Kotlin compilation, instrumentation execution, actual recognition latency/accuracy, in-place upgrade, signed APK and final delivery remain open. Do not deliver Dev.38 until real Android acceptance has passed, per the owner's December 8 instruction.
