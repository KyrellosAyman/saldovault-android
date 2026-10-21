# Android validation runbook

Use JDK 17, Gradle 8.13, Android platform 36, NDK 27.0.12077973 and CMake 3.22.1. Set ANDROID_SDK_ROOT to the installed SDK. The build script adds the pinned CMake/Ninja directory to PATH for the Vulkan shader host-tool build. The wrapper distribution hash is pinned.

```
./scripts/build_android.sh :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
./scripts/build_android.sh :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.notClass=com.saldovault.app.UpgradeAndSpeechTest,com.saldovault.app.SmsDeviceFlowTest,com.saldovault.app.LargeTextScreensTest,com.saldovault.app.SecondDeviceRecoveryPhase,com.saldovault.app.PermissionFlowPhase,com.saldovault.app.NativeScreenSurveyPhase
```

Never run the complete UpgradeAndSpeechTest class blindly: its installation phases must be selected explicitly. On version 1 install the current test APK and run seedUpgradeMarker. Install version 2 with the same debug certificate and without clearing data, then run verifyUpgradeMarker. The fixture uses synthetic data only. A debug signer upgrade does not establish production-signature custody or a schema migration.

The native Whisper test uses the public whisper.cpp JFK fixture and the multilingual base model only to test Android JNI/inference. Stage ggml-base.bin and jfk.wav inside the test application's files directory using adb run-as. These are test assets, not the production default. Accurate/Turbo and ARM Vulkan remain separate hardware acceptance tests.

PaymentEvidenceTest covers independent source linking, separate-payment confirmation, mortgage reclassification/undo, bank messages arriving after settlement, goal capacity, budget scopes and relative dates. PersistenceTest covers encrypted restart, idempotence, portable restore, validation rollback, SQLCipher plaintext checks, immutable FX and recovery-secret cleanup. IntegrationFlowTest navigates both language/theme selectors and saves synthetic-data screenshots for all four theme/language combinations.

## Required physical-phone acceptance

- Test the minimum supported Android version and a current target-SDK device; include a representative ARM64 Samsung phone. Test 16 KB page-size execution, not just ELF/ZIP alignment.
- Review every screen/dialog in English and Arabic, dark/light, normal and large text. Verify Cairo daylight-saving transitions against current device time-zone data. Check TalkBack, touch targets, system bars, keyboard/rotation, denied/revoked permissions and lock/task previews.
- Use a held-out, consented financial speech corpus with Egyptian Arabic, English and natural within-sentence code switches. Measure transcript word errors separately from exact amount/currency/method/category/date errors. Never commit private recordings or financial messages.
- Run 5/30/60/120-minute sessions with screen lock, calls, microphone competition, backgrounding, storage pressure and process interruption. Record backlog, p50/p95 transcript/extraction latency, peak memory, thermal state and battery use. Host/emulator timing is not phone performance evidence.
- Test trusted SMS reception/history on a telephony-capable device with sanitized fixtures: purchases, refunds, credit-card repayments, own transfers, reversals, declined/pending items, duplicate multipart/delayed messages, balances, reference numbers, dates and unknown merchants.
- Register the owner's Google Android OAuth client for the stable package and owned signing certificate. Verify Drive upload/download/hash, cancellation/revocation, full-storage/offline/rate-limit cases, scheduled background execution and clean-phone restore with a different device key.
- Verify the owned release certificate, same-signer upgrade, signed/minified release build, future non-destructive schema migrations and recovery-key loss behavior. Keep signer/recovery secrets outside Git.

No final APK release is approved while mandatory gates in RELEASE_GATES.md remain open. The owner has separately approved clearly labelled test APKs.

## Current phased emulator checks

scripts/android_qa.py keeps the emulator and adb in the same host session, writes command output live to separate evidence files, and supports an async flag so a long instrumentation run does not block diagnostic commands. Use stable SDK emulator packages. A stopped emulator can leave a stale AVD lock; only remove that lock after confirming the owned emulator has exited. Never erase userdata to conceal an upgrade failure.

Run UpgradeAndSpeechTest seed and verify methods on opposite sides of the same-signer upgrade. Current development evidence also tests v3→v4. SpeechBoundaryTest validates the bundled VAD through Android JNI. The separate full Whisper fixture test needs the verified public base model and JFK WAV staged into targetContext.filesDir.

SmsDeviceFlowTest is another explicit phase class. Start with READ_SMS denied and run deniedHistoryDoesNotReadOrPost. Grant only the requested read/receive permissions for the synthetic emulator fixture, run prepareReceiverFixture, inject the documented local-console message, verifyFirstPlatformMessageWasCaptured, inject the same message again, then verifyDuplicateAndReadOnlyProviderImport. The emulator command is local synthetic delivery; never send a real message to a person. Do not run this class blindly in a full suite. Emulated provider/receiver evidence does not replace a phone's installer/permission/telephony acceptance.

Exclude both phased classes from automatic connected runs unless their prerequisites are prepared. Current normal regression classes: PersistenceTest, PaymentEvidenceTest, PortableFeaturesTest, IntegrationFlowTest, NewScreensTest and SpeechBoundaryTest.

## Development 5 financial workflows

Run `PersonalFinanceIntegrationTest` against isolated encrypted test databases. It checks atomic correction and rollback on invalid tags, idempotence and original evidence, archive history, statement allocation without new money, no double allocation, reversed repayments reopening statement balances, dated budget targets, and unposted versus posted diary revisions. `PersonalScreensTest` drives correction/tags and balance history through the actual app navigation. Run these with the existing 31 regression cases; phase-driven upgrade/SMS/speech methods must be invoked explicitly, rather than indiscriminately running every method.

Budget rollover is opt-in `UNUSED`: only positive remaining allowance carries; overspending does not create next-month debt. Unknown historical conversion makes a carry chain incomplete until a `RESET` rule. Edits are dated to this or next calendar month; earlier months retain their rule. Currency/account/category scope is fixed for the life of the budget. Native account balances and card statement allocations never change because a budget rule or statement metadata is edited.

For actual emulator SMS delivery, start the polling verification instrumentation before injecting the synthetic SMS. Launching a fresh instrumentation command can force-stop/restart the target, racing an in-flight cold-start receiver; this is a test harness race, not evidence of reliable cold-start processing. Keep first-delivery, duplicate and provider-import evidence distinct. Use only the documented fake sender/body and the emulator-local `emu sms send` command; never a real recipient. Provider checks use bound selection arguments inside the Android test.

## Speech processing permission and native cancellation checks

Run `SpeechServicePermissionTest` on a dedicated QA installation with microphone denied and no Balanced production model. It starts saved-audio processing from the foreground, verifies the declared processing service type, and expects an explicit missing-model interrupted state without changing the ledger. This checks permission separation; it is not a successful transcription or Android16 timeout test.

After staging and hashing the public base model, run `UpgradeAndSpeechTest#nativeSpeechCancelAndConcurrentCloseAreSafeAndIdempotent` explicitly. It verifies cancellation before inference and concurrent/idempotent close of a valid native context. Full in-flight abort latency and physical GPU cancellation require separate device tests. The full transcription smoke is a distinct method and must not be counted as passing when its host listener times out.

Do not run heavy Gradle/R8/lint jobs alongside emulator speech inference in this 8GiB environment. Keep the emulator session responsive with short diagnostic commands, stop it before expensive builds, and preserve userdata for upgrades rather than wiping it to bypass failures.

Development7 adds the actual concurrent-restore guard test `PortableFeaturesTest#newerLedgerWriteDuringValidatedRestoreIsNeverLost` and a cumulative scoped-budget graph UI case. Before running screenshot cases after an emulator boot, inspect the system UI tree and dismiss any actual emulator System UI ANR using its tree-derived Wait/Close control. Do not hide system error dialogs or count obstructed images as visual acceptance. The screenshot case now checks active-window ownership.

For a separate release-certificate installation without changing the existing upgrade-test userdata, run the QA host with `SALDOVAULT_QA_AVD=release36` and `SALDOVAULT_QA_API=36` after provisioning the official Google APIs API36 x86_64 image. Stop the current emulator cleanly first. Default variables keep the existing API30 upgrade installation. Images and host software emulation do not establish ARM64/GPU, physical telephony or real16KB-page acceptance. The native release signer must remain the pinned one; never clear/uninstall the upgrade installation just to bypass a certificate mismatch.

`scripts/summarize_android.py` reads normal runner summaries and per-case status codes. It deliberately refuses to interpret adb exit0 or an incomplete log as a passing run; preserve failed/incomplete logs alongside targeted repeats.

Development8 large text: set system `font_scale=1.4`, let configuration changes settle, then explicitly run `LargeTextScreensTest`. It fails if the font scale prerequisite is missing; this is not part of the normal suite. Use the Development9 host-capture protocol below for all eight large-text images, then restore system font scale. Run the target-process currency screenshot method only at normal scale on this affected API30 software emulator. Preserve any ANR/incomplete attempt rather than overwriting it.

SecondDeviceRecoveryPhase exports an isolated synthetic portable fixture into target files/qa-second-device/second-device.svbackup. It uses a synthetic recovery password and64000 bytes of synthetic PCM solely for clean-install recovery QA. It must never export an owner wallet or run as part of a default regression suite. The expected fixture is a Recovery Euro account with975EUR, a custom bilingual books category/emoji, VIP/رحلة tags, a saved transcript and original audio. Copy the archive through the system file picker into a separate release-signed installation with a different Keystore; verify native balance, original records, categories, tags and decrypted playback. This supplements, rather than proves, live Drive or physical-phone recovery.

For long visual-only instrumentation runs on the dedicated emulator, wake/unlock the Android screen and use the QA power stay-on setting while plugged in. This avoids confusing an asleep display with inaccessible app windows. It is not evidence for screen-lock/background recording behavior; those tests require the ordinary device power state.

Development9 layout assertions run without capture by default. Add `-e hostCapture true` only for the explicit concurrent capture phase. Large-text captures require `scripts/watch_large_text_captures.sh` running from adb shell concurrently with the explicit LargeTextScreensTest class. Run its `--self-test` first. The dedicated synthetic-data phase writes a unique request in app-private files; the shell watcher checks the actual first UI-root owner, captures into `/sdcard/saldovault-qa-large-text`, validates PNG header and acknowledges. Pull and view all8 home/currency images afterward. Do not initialize target-process screenshot EGL in the affected API30 software-emulation large-text phase; its prior focus-ANR results remain retained. Normal-font screenshot instrumentation remains a separate test. Never run this capture phase on a real owner wallet without explicit separate authorization.

For an owned software-only API36 emulator that exhausts its small guest allocation during Google system setup, the QA host accepts bounded optional `SALDOVAULT_QA_CORES=4` and `SALDOVAULT_QA_MEMORY=3072`. Defaults remain2cores with1536MiB on API30 or2048MiB on API36. Stop the current owned emulator cleanly before changing resources, preserve userdata, inspect host memory and do not overlap heavy builds/inference. More host resources are not phone-performance evidence or grounds to ignore platform/app errors.

Development10 adds `ExternalActivityStateTest` (unlocked external-return page/input retention, enabled-lock privacy) and a sixth `PortableFeaturesTest` case for an incorrect recovery secret preserving native balances and original audio. Select these classes plus `UpgradeAndSpeechTest#verifyUpgradeMarker` for the focused9-case upgrade/recovery regression. The new full normal regression is52cases when the other prerequisites above are prepared. Do not count v9's49-case completed run as v10 acceptance. The pure JVM lock policy additionally checks stale asynchronous snapshots, pending disable protection, rollback and obsolete callbacks.

Development11 adds one keyboard regression to ExternalActivityStateTest. It requires a visible software IME and tests its actual root insets, scrolled action/navigation bounds and Done dismissal in all4theme/language modes. Current focused UI+retention selection is the3-case ExternalActivityStateTest class plus UpgradeAndSpeechTest#verifyUpgradeMarker. The complete normal regression would now be53cases when all prerequisites are prepared. Native password editor flags must also be inspected; a visual bullet mask alone is insufficient evidence that Android received a password input type.

For the owner phone (Samsung S25 Ultra SM-S938B, Android16), use DEVICE_ACCEPTANCE.md to record outstanding acceptance without treating emulator or host results as device evidence. Native authorization registration details remain in OAUTH_SETUP.md.

## Development12 runner and focused checks

The instrumentation component is now com.saldovault.app.test/com.saldovault.app.VaultTestRunner. It marks access setup completed for ordinary regression fixtures; FirstRunAccessTest explicitly resets and tests it. Select DriveFolderContractTest, CompactDesignTest and FirstRunAccessTest for the seven new focused cases. The d4f2002 run passed7/7; latest handoff follow-up changes need a new run. Test Allow/deny/revoke paths separately on appropriate API/installer/device targets; the skip test does not establish native grant behavior. Preserve all phase restrictions above.

## Development13 explicit Desktop phases

`PermissionFlowPhase` and `NativeScreenSurveyPhase` are explicit synthetic-emulator phases, excluded from normal runs. Never add them blindly to `connectedDebugAndroidTest`. Before EACH permission method, stop only the dedicated QA app, revoke READ_SMS/RECEIVE_SMS/RECORD_AUDIO/POST_NOTIFICATIONS and clear `user-set user-fixed` permission flags with the emulator's explicit adb serial. The phase asserts API33+ emulator and denied initial permissions. It drives actual native decisions, including one-time microphone and repeated denial/settings redirect. It does not establish phone installer acceptance. Afterward revoke microphone before `SpeechServicePermissionTest`.

Run the native survey separately at font scales1.0 and1.4. It creates synthetic bilingual accounts/expense and saves actual native top/lower-page and currency-dialog images under target files/qa-dev13. Pull and visually inspect them outside Git. A completed survey establishes only its exercised pages and dialog states, not every editor, TalkBack, physical screen or lock privacy. Existing phased upgrade/SMS/large-text/second-device prerequisites still apply.
