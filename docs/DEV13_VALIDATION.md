# Development 13 work and validation

This is an owner-authorized test update, not a final release. Current work is in progress. No previous test result is promoted to this build.

## Restored history and desktop custody

Restored from the outer Desktop handoff history bundle into a separate `SaldoVault-Git` clone. Bundle verification and `git fsck --full` succeeded. Initial clean main and peeled v0.1.0-dev.12 both resolve to `64c3e23cc425de550d159622eef1055c0cec398d`. The source snapshot and original archives are preserved.

Authenticated GitHub CLI login and Git identity are KyrellosAyman / keroa123@gmail.com. Created https://github.com/KyrellosAyman/saldovault-android as PRIVATE after confirming it was absent. Pushed main and all eight existing tags; remote refs and private visibility were read back. No force/mirror push. Signing recovery was extracted outside the repository into a directory restricted to the owner and SYSTEM; credentials were never printed or committed.

Windows toolchain: SHA256-verified Eclipse Temurin JDK17.0.20.1+1 ZIP, Gradle8.13 checked-in wrapper, SDK36, NDK27.0.12077973 and CMake3.22.1. Toolchains and signing files remain outside Git. Dedicated `SaldoVault_QA_API35` AVD created from the installed official Google APIs x86_64 image. No owner device was connected at initial inspection.

## Concrete gaps from inspection

| Priority | Finding | Status / evidence needed |
| --- | --- | --- |
| UI/permissions | Settings return/recreation, first-run action reachability/skip, native Allow/denial/one-time decisions and repeated-denial Settings redirect have current API35/API36 emulator evidence | Full permission expiry/revocation, active-prompt rotation, every editor/dialog, TalkBack and keyboard traversal remain open |
| Windows build/signing | Signing script requests extensionless apksigner; reproduced WinError2 after pinned certificate validation | Fixed `.bat`/`.exe` resolution in signing/inspection scripts. A dev12 helper probe signed with the pinned owner key and passed all15ELF/ZIP16KB checks. This is not a new published dev12 build or runtime result |
| Windows native build | Gradle supplies Ninja with backslashes, which were written unescaped into a generated CMake toolchain; the initial build fails on an invalid escape. Existing host GCC6.3 also lacks `<filesystem>` | Normalize the generated Ninja path with CMake's standard path conversion. Retained initial build and separate compiler failures. Added SHA256-verified portable GCC14.2 outside Git. Keep pinned CMake before WinLibs' bundled CMake on PATH; the first helper probe accidentally used bundled3.31 and is not pinned-toolchain evidence |
| Speech setup | `ModelInstaller.install` verifies final count/hash but starts at byte0, deletes partial data in finally, has no progress/cancel callback or storage precheck. VoicePage initially enables recording from file existence | Incomplete implementation. Needs recoverable download states/consent and real native inference validation; do not describe current setup as resumable or inference-ready |
| Native OAuth/Drive | Source requests only drive.file via AuthorizationClient; owner package/SHA1 configuration cannot be established from source | Owner Cloud Console setup and real Google Play services Connect/status, account switch, upload/hash, newest3 and independent-device restore remain blocked on account/device |
| Drive interruption | `DriveFiles.upload` recovers offsets within its coroutine, but location/file state is local to the invocation and deleted in finally | Cross-process session recovery and encrypted orphan cleanup remain incomplete. Fake HTTP contracts do not close live acceptance |
| Localization | Eight MainActivity backup/picker/lock messages now select the current language. Worker notices, several service errors and some enum schedule choices still need localization | Full localization acceptance remains open; existing bilingual copies elsewhere do not establish every flow |
| Hardware/security/finance | No current physical SMS/install-path, ARM64 Whisper/GPU, long diary, TalkBack, minimumOS/16KB runtime, large reports, daily/offline workers or owner upgrade/recovery proof | Use DEVICE_ACCEPTANCE.md and QA_RUNBOOK.md independently for each gate. Never run synthetic/destructive instrumentation on the owner's wallet |

## Current run evidence

Later UI work gives Settings switch rows a single labelled toggle action covering the full row. `settings-accessibility-before` reproduced the missing toggle semantics; `settings-accessibility-after` passed4/4 compact checks after the fix. Disabled voice controls now use opaque, measured high-contrast colors, and audio retention controls sit in existing expandable help. Full current normal/large/survey reruns remain required. The earlier61-case normal suite becomes62 with the added semantic test.

TalkBack keyboard attempts01–08 remain failed evidence. An Accessibility Suite first-use notification prompt obstructed initial attempts; native window inspection and an actual refusal with TalkBack disabled confirmed its removal. Further failures identified test assumptions about Android's exposed tree: Settings' named icon is below its clickable button, and a checkable row contains its separate text child. The verifier now follows the observed parent/child structure and waits for actual accessibility-focus events between keyboard actions. Attempt08 timed out receiving the next focus event; the installed keyboard configuration/input path still needs investigation. Compose switch semantics do not establish full TalkBack/Arabic spoken acceptance.

- `evidence/dev13/toolchain.txt`: actual JDK17 and wrapper identity.
- `evidence/dev13/signing-windows-before.txt`: retained Windows executable lookup failure.
- `evidence/dev13/signing-windows-after.txt` and `signing-platform-probe.json`: pinned helper probe only, not runtime acceptance or a new version delivery.
- `evidence/dev13/build-01.txt`: successful153-task pinned Windows build (12m44s), core142/app20 JVM cases, zero failures/errors/skips, lint0errors/24warnings, debug/test/minified APKs. Warnings:4inlinedAPI,11dependency,1newerversion,1KAPT,7KTX.
- `evidence/dev13/apk-internal-01.json`: internal owner-signed dev13 candidate; all15ELF and ZIP16KB checks pass. This is not a published identity or runtime acceptance.
- `evidence/dev13/focused-01.txt/json`:10/10 current Android cases passed in13.235s on dedicated API35 x86_64 emulator (five fake Drive contracts, three compact UI checks, two first-run skip/recreation checks).
- Native denial attempts01 and02 failed and remain retained. Attempt01 matched a stale common button before notifications appeared; prompt-qualified actions fixed that race. Attempt02 completed initial native decisions but expected the wrong second-denial resource; a separate actual UI dump identifies `permission_deny_and_dont_ask_again_button`. Neither failed whole-method run is counted as passing.
- Windows excludes5554–5853 from TCP binding. The first emulator boot completed but its ADB/console ports were unavailable. Preserved that log and AVD data, terminated only its verified task-owned processes (before any app installation), then used available ports18554/18555 and verified AVD identity before each action. No OS exclusions were changed. Emulator serial is `emulator-18554`.

The owner subsequently requested emulator-only testing for this run. Do not request/connect/update their S25; physical-device gates remain unverified.

## Current emulator results

- API35 x86_64, dedicated synthetic AVD: native permission Allow sequence1/1 and denial/one-time microphone/repeated-denial Settings redirect1/1 passed. See `permission-allow-01` and `permission-denial-03`. This does not establish one-time expiry after process death or a phone installer's restricted-SMS behavior.
- `normal-01` completed60/61, retaining the keyboard geometry failure. The diagnostic repeat also failed. Native IME inset animation was sampled separately from Compose geometry; the verifier now waits for stable native insets at the original timeout and keeps the original strict action/navigation bounds assertions. `keyboard-settled-01` passed1/1. The fresh complete `normal-02` passed61/61 in123.231s. No production keyboard-layout change is claimed for this synchronization correction.
- `large-text-01` completed1/2 and `large-text-diagnostic-01` failed1/1 at system font1.4. The retained diagnostic reports label size73px with line bounds19..93px. Giving the navigation label its full item width resolves that inconsistent centered layout without shrinking fonts or disabling scaling. `large-text-02` passed5/5 in18.897s (the two large-text checks and three compact checks), all four language/theme modes. Selected icon/label colors now share the primary gold accent.
- `speech-native-01` passed2/2 in30.141s: actual native base-model transcription of the public English JFK fixture plus cancellation/concurrent close/idempotence. Pinned model and WAV provenance are in `speech-fixture-provenance.json`. This is not a shipped Accurate/Balanced profile, Arabic/mixed-language, microphone, ARM64/GPU, latency percentile or long-session result.
- `recovery-export-01` passed1/1, exporting only the explicit synthetic fixture for a separate release-certificate installation. Restore/update verification remains a separate gate.
- Native screen surveys captured108 top/lower-page and currency-dialog PNGs per scale. The first normal survey used a root swipe that did not scroll the content; it is retained as survey-normal-01. The corrected content-area swipe is survey-normal-02. Native dialog animation continued after Compose idle in those early captures; subsequent capture waits for matching native frames. `survey-large-01` completed1/1 at1.4 with108images. Images are outside Git; a survey pass alone is not visual acceptance. Selected base pages were reviewed in both languages/themes, and remaining editor/dialog, TalkBack and keyboard traversal coverage stays open.

`api36-focused-01` passed13/13 in130.425s. Native API36 permission denial1/1 in10.639s and Allow1/1 passed separately, each with freshly prepared permission flags. `api36-large-01` passed5/5 in29.941s. API36 native large-font survey completed1/1; capture does not imply visual acceptance. These preceded the final two voice presentation/state changes; the final source/binary rerun is recorded separately below. The emulator's first boot also produced Wallpaper/Google app crashes; `api36-platform-crash.txt` retains their process identities and platform ART timeout. They are not SaldoVault application crashes or application passes.

## Intermediate build identity, before later UI and speech-size work

Source commit: `14700a08c7f43ad99a05d465e491308fd2b54fba`. `build-02.txt` completed153tasks in3m30s, core142/app20 JVM cases with zero failures/errors/skips, lint0errors/24warnings and debug/test/R8 outputs. `final-build-checks.json` records the exact compiled source tree identities so later evidence-only commits cannot imply a different executable.

Owner-signed TEST APK: `SaldoVault-0.1.0-dev.13-test.apk`, package `com.saldovault.app`, versionName `0.1.0-dev.13`, versionCode13, schema1,38,089,860bytes. SHA256 `98e6030c75485ee724ac673e395c4191b46effbc307c9904a53d3d2bc1d74a2f`. `apk-final.json` verifies the pinned owner certificate and all15ELF/ZIP16KB packaging checks. These are packaging checks, not real16KB runtime acceptance.

Subsequent source changes mean this APK is now intermediate. The new owner requirement is a roughly100 MB APK with recognition bundled and no later model download. `SMALL_SPEECH_REVIEW.md` records actual small-model native tests and their accuracy limitations. The current production download flow has not yet been replaced, and this earlier APK must not be delivered as satisfying the new requirement. Latest-source API36 reruns, native screenshots and owner-signed emulator upgrade/recovery remain in progress. Final release remains withheld.

## Current UI build and runtime checkpoint

`build-03.txt` completed153 tasks in3m17s. All20 app JVM tests executed with zero failures/errors/skips; the unchanged142-case core task was UP-TO-DATE, rather than a new execution. Lint ran with0 errors and24 warnings. Debug, test and R8 release builds succeeded. `build-03-checks.json` binds the actual output hashes and execution distinction.

The fresh API36 `api36-current-normal-03` run passed62/62 in85.184s. `api36-current-large-03` passed8/8 at system font1.4, covering the two large-text, two first-run and four compact cases. Current native surveys are recorded separately; screenshots still require actual review and do not imply every dialog/editor is accepted.

Current survey runs at1.0 and1.4 each completed1/1 and produced108 native PNGs per scale. The216 images are archived outside Git under `artifacts/api36-surveys-ui-qa-02`; the changed Voice and Settings top pages were viewed in all eight mode/scale combinations. This does not establish complete editor/dialog/error-state visual acceptance. Subsequent TalkBack Settings exploration encountered an Android `system_server` SIGABRT, with `PowerStatsService`/ART thread-suspension timeout, followed by UIAutomator failure (`api36-accessibility-suite-crash.txt`). It is retained separately from the completed app regressions; neither a SaldoVault crash nor an accessibility pass is inferred.

The signing helper now refuses an existing output before accessing signing credentials. `signing-existing-output-guard.json` records the expected refusal and unchanged candidate hash. The actual owner certificate was also compared directly to the APK verifier report.

`SaldoVault-0.1.0-dev.13-ui-qa-02.apk` is a separate, owner-signed internal UI/update candidate:38,089,860 bytes, SHA256 `3b75b19a792298c6e7c93dbc692d80ce9aff197c13814c05d776e165b8236832`, package/version13 unchanged from the provisional development identity. The actual certificate matches the pinned owner certificate; all15 native ELF and ZIP16KB checks pass (`apk-ui-qa-02.json`). It is not published or delivered, and does not meet the later bundled-speech requirement. No existing APK/tag was overwritten.

## Owner-signed emulator update and encrypted recovery

On the isolated API36 owner-certificate AVD, version11 restored the synthetic fixture through the native document picker, then exported a supported encrypted safety copy with original audio explicitly selected. The completed export was observed and hashed before update:3375 bytes, SHA256 `b8a55d836b24c7ae29efb55f742c1d6850db24a5aff27a2352f0d6b9ed61a5d1`. No real owner wallet was used.

The pinned owner-signed UI candidate updated11 to13 with `install -r`. UID10216 and firstInstallTime were preserved. Before any subsequent restore, the native UI retained975 EUR, income1000/expense25 EUR, the custom Recovery books category and Arabic alias, tags VIP/رحلة, and the seeded bilingual transcript. Original-audio controls remained available; an app AudioTrack at16000 Hz was observed, but neither audible playback nor all32000 frames were established on this headless emulator.

A wrong-secret restore displayed the localized unlock failure and left975 EUR intact. The correct-secret safety-copy restore was repeated after deliberately changing appearance to Porcelain. The native Settings page returned to the archived Black Gold value; records/tags and the seeded transcript/audio controls remained visible. This distinguishes an actual archive load from merely observing an unchanged wallet. See `owner-v13-pre-restore-marker.txt`, `owner-v13-restored-marker.txt`, and the corresponding wrong-secret/account/record/voice trees. The earlier pending checkpoint JSON files are retained as chronological evidence. No uninstall, data clear, debug APK, signer reset or phone action was used.

Final release remains withheld. Physical-device, full playback and other acceptance gates remain open under the owner's emulator-only instruction.
