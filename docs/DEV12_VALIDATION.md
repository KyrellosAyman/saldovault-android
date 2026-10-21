# Development 12 — Desktop handoff validation

Package com.saldovault.app, versionCode12/versionName0.1.0-dev.12, schema1 and the pinned owner signing certificate are preserved. This is an unfinished handoff checkpoint. Owner-approved test delivery is distinct from a final release.

## Latest source build

The final handoff code passed :core:test, :app:testDebugUnitTest, :app:lintDebug, :app:assembleDebug, :app:assembleDebugAndroidTest and :app:assembleRelease using cached pinned dependencies. See evidence/dev12-handoff-build.log: BUILD SUCCESSFUL in3m,153tasks,43executed/110up-to-date. All162JVM cases pass (142core+20app; zero failures/errors/skips). Current lint XML has zero errors and22warnings:10dependency,1KAPT,7optionalKTXstyle and4inlinedAPIpolicy constants. Earlier21-warning evidence is retained for its earlier build, not overwritten as current.

The final minified owner-signed candidate is38,089,860bytes, SHA256 f857eb2accd2f56d4c2669f8bd0266bcd8ebfbbe781b94e6fd6457bfea91ba0c. Pinned certificate, all15ELF alignments and APK ZIP16KB packaging pass. See evidence/dev12-handoff-identities.json and dev12-handoff-owner-apk-inspection.json. This is labelled BUILD-ONLY in the handoff; signing/packaging do not establish runtime or real16KB execution.

## Completed earlier runtime subset

At d4f2002 the preserved API30 debug installation accepted11→12 without uninstall/data clearing (Success; firstInstallTime and package evidence retained). Seven focused cases passed: four Drive folder/retention fake-HTTP contracts, two compact-layout/inline-secret UI tests, one first-run skip/recreation-persistence test. Runner284.71s, host304.48s. Evidence: dev12-focused-new-seven.txt/json. Emulator/SystemUI ANR observations and boot/install logs are retained separately; they are not app passes.

After those passes, review changes fixed return-tab navigation, first-run full-height presentation, one-time/denied notification retry handling, useful Google code10 copy, folder ensure-on-list and unknown-format retention guards. These compile and pass the latest JVM/lint/build checks but have NOT been runtime-retested. The seven earlier passes must not be relabelled as acceptance of the final handoff commit. No final handoff owner-signed runtime/upgrade, full current normal Android regression or full native screenshot review has completed.

## Failures and remaining gates

An initial instrumentation compile attempt chained a Unit-returning text-input action; this was fixed with a separate node action. A network-dependent Gradle attempt was interrupted by blocked Maven access; the offline cached build subsequently passed. Original logs remain. Full Android Whisper transcription exceeded900s on a prior software-emulator attempt and remains unverified, not passed. Native Google Cloud OAuth registration, live Drive and physical Samsung SMS/voice/long-session acceptance are not completed. See RELEASE_GATES.md for all open requirements. The previous owner-delivered dev11 APK is included only as a baseline; the rebuilt dev12 candidate is not a completed release.
