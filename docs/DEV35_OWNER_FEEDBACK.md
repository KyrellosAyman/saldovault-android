# Development 35 candidate

- Automatic voice recognition first evaluates the multilingual decoder, preserving mixed Arabic/Latin output when present. Explicit language modes retain their dedicated recognition path. Actual code-switch accuracy needs the held-out audio benchmark and Samsung acceptance.
- Grocery vocabulary respects existing categories and Food child categories, with a Food creation suggestion when no suitable category exists. Drafts still require confirmation.
- The microphone saves encrypted windows and a separate worker previews completed windows while recording. Automatic saved-audio review reuses completed preview decoding. Forced-language review decodes original audio.
- Native C++ recognition remains in place. The dashboard caches valuation, and transaction rows cache account and category lookup while presenting category, account, date and amount in a calmer layout.
- Version code 35 retains the existing app package and V2 signing identity. A signed release requires successful build, test and certificate checks. No test or release result is asserted by this design note.

- The Sawt Arabic language token is used for code-switching when the multilingual output shows both scripts. When Sawt preserves both scripts, its output is preferred. The model card documents possible transliteration of English in Arabic-dominant audio. Speech accuracy must be measured separately.
- Cloud build option: run `python scripts/reuse_verified_speech.py INPUTS RUNTIME` against the pinned unsigned Dev.34 inputs, then pass `-PsaldovaultPrebuiltNative=true -PsaldovaultSawtRuntime=RUNTIME` to Gradle. Native binaries and recipe are individually checked against the committed manifest; compilation of application code is still required.

## 6 December validation checkpoint

6 December 2026. The Dev.35 source candidate at `e68f771b08099ac530256610db5fb0884b954499` passed all 333 Kotlin core JVM tests in 44 compiled test classes (zero failures). The workflow's stale version-code 33 validation now derives the unique numeric source version, retains package/certificate/native integrity checks and limits artifact retention. The hosted build still failed before executing steps. An isolated Codespace build uses checksum-verified Dev.34 native inputs and official SDK 36; Android compilation, lint, APK verification, signed publication and hardware acceptance are not asserted by this checkpoint. Actual code-switch accuracy, live-recording latency, physical phone checks and V2 Drive OAuth remain open. [Core regression evidence](evidence/dev35-core-regression.json)

