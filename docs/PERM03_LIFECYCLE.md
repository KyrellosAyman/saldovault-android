# PERM-03: temporary access and permission revocation

Bounded criteria pass on development25, schema1, API36/x86_64/debug/4KB, using retained synthetic permission AVDs with host GPU rendering. The consumer APKs are 137,758,893 bytes ARM64 and 138,943,292 bytes x86_64, both below 150 MB. Debug 179,772,862 bytes is a lab artifact. No owner-signed25, tag or release is produced. [Acceptance](evidence/perm03-lifecycle/acceptance-01.json) binds the exact source, APKs, native methods and Maestro phases.

The reproduced defect was a stale stored denial routing Android's later Ask every time choice to App info instead of a fresh microphone prompt. The original 34s Maestro failure remains failed. The small MainActivity fix lets Android decide explicit permission requests and offers a localized Android settings action after refusal. It removes obsolete denial preferences without changing first-run sequencing, schema, models or dependencies. The same journey passes 14s. A real one-time grant expires naturally after 61.225s with the app backgrounded and no foreground service; the app process disappears, and 22s retry preserves its 2 financial entries and opens the actual permission prompt. Android's timers were not changed.

## Actual revocation matrix

Each case starts real virtual-microphone capture, requires an actual foreground service and encrypted audio, then revokes the named permission. Background checks require another resumed activity. Locked checks require Android showing=true, secure=true and deviceLocked=1 with the synthetic PIN held outside Git. On this image every revocation stops the app process/service. Real UI reopening shows Interrupted and retained audio, then Resume completes without recording new audio or money. Ordered native readback checks the full original account/journal/posting fingerprint, prior voice rows, exact old chunk identities/metadata/ciphertexts and authenticated decryption of the new capture. Both original ledger entries remain unchanged throughout.

| Revoked access | Foreground | Background | Secure lock |
|---|---|---|---|
| Microphone | Pass | Pass | Pass, clean mic-locked-02 |
| Read/receive SMS | Pass | Pass | Pass |
| Notifications | Pass | Pass | Pass |

These are lifecycle tests using virtual microphone silence, not transcription accuracy or long-session performance measurements. Saved audio is processed without microphone access. The host log observes ggml Vulkan device creation, but this establishes neither speed nor support on ARM/low-end phones.

## Regrant, regression and failures

Actual native SMS regrant passes 14s; notification regrant passes 11s, both independently checked against Android grants. Existing SMS phases prove one 25,000 minor-unit expense and a 75,000 minor-unit bank balance after 3 synthetic receipts, including one received while access was revoked. Provider originals remain present and import is read-only. This qualifies receiver first delivery and provider recovery after an intentional instrumentation interruption, not uninterrupted duplicate-broadcast completion. Emulator date_sent is about 1 hour after provider date; physical SMS/date/timezone acceptance remains open.

Current native Allow, permanent refusal/Settings, two first-run skip/recreation cases, all 4 origin tabs/recreation and saved processing without microphone pass. Arabic/light 38s and English/dark 22s show readable localized refusal actions, open real Android Settings and return to the originating screen. Screenshot protection is restored through the UI. Seven selected original screenshots were inspected, including one expected privacy-black English image and its later readable replacement. This is not the full theme/font/accessibility matrix.

The register retains 42 passing native cases, 2 failed cases and 0 skips ; 45 Maestro phases pass and 2 remain ERROR. One 5s baseline precedes the product fix, so 44 passing Maestro phases qualify the current production APK. The native 4.077s failure is an asynchronous callback/Compose-readiness race; waiting for the actual action passes 4.549s. The 90s SMS failure is retained: ActivityManager proves instrumentation killed the receiver 116ms after starting it. The corrected test imports retained originals before requiring Review, and verifies no second expense and unchanged provider contents. No original receipt or money fixture was replayed to repair reporting.

The first locked attempt hit an emulator 36.4.9 SDK-controller fatal assertion. Its host failure stays failed. The exact owned process was retired; same-AVD cold startup, actual PIN unlock, ciphertext preservation, native interrupted readback and saved-audio resume pass separately. A clean locked case then passes. The host root cause is unknown. Startup/path, early lock/audio readiness, launcher continuation and temporary adb connection refusals remain recorded in [controller evidence](evidence/perm03-lifecycle/controller-refusals-05.json); no data clear, lock-file deletion, snapshot reset, global adb kill or GPU downgrade was used.

## Build scope and remaining gates

The 173s production build executes 35 app JVM tests and retains 155 unchanged core reports, all 190 without failures/errors/skips. Lint has 0 errors and 23 warnings; debug, test and R8 compile. All 37 consumer bundled/native inputs remain byte-exact against LINK03, with 11 aligned ELF libraries per ABI and 16 KB ZIP packaging. Test-only 54s/55s builds change only the two harness checks; all 3 production APKs remain byte-exact. [Production pins](evidence/perm03-lifecycle/pins-green-04.json), [test05](evidence/perm03-lifecycle/test-pins-05.json) and [test06](evidence/perm03-lifecycle/test-pins-06.json) distinguish each runtime scope. Independent review finds no scoped P1/P2.

Current owner-signed/minified runtime/update/independent encrypted recovery, ARM/low-end/16KB kernel, physical SMS installer access, natural mixed speech/long sessions, full UX/localization/accessibility, WorkManager lifecycle and owner OAuth/liveDrive remain open. Packaging is not runtime acceptance. Published owner TEST24 is unchanged. PERM-04 follows in the existing queue.
