# Feature tracking

12 December 2026, Cairo. Dev.45 groups active gold by exact weight and purity while retaining piece-level sales. Offline Egyptian Arabic and English use a quantized bilingual model and local vocabulary scoring. The signed ARM64 owner-test prerelease passed 452 JVM tests, the Android API 35 emulator workflow including an in-place Dev.24 upgrade, and validation of three delta patches. Physical microphone accuracy is unverified. [Scope and reproduction](DEV45_GOLD_VOICE.md)

Dev.42 implements grouped monetary amounts, automatic gold spot valuation, confirmed holdings transaction deletion, opt-in keyless Drive backups with Android picker fallback, and one-minute foreground update checks with reliable pending-update reminders. Live OAuth, provider-specific folder grants and Android runtime acceptance remain unverified; see docs/DEV42_GOLD_AND_BACKUP.md.

11 December 2026, Cairo. Dev.41 implements signed GitHub delta updates, periodic detection, in-app progress, exact-base SHA-256 matching, V2 signer validation and full APK fallback. Release asset generation is designed for free public standard runners. Runtime update/installation and encrypted-wallet preservation acceptance remain separate; see docs/DEV41_GITHUB_UPDATES.md.

11 December 2026, Cairo. Dev.40 ledger UX candidate adds account grouping and archives, asset/liability/net summaries, gold quantity and credit-statement information, income categories and dual-direction statistics, financial-period navigation and persistent ledger preferences. 426 JVM tests passed (353 core + 73 app); debug/release and Android-test APKs compiled; lint: 0 errors, 42 warnings, 2 hints. Both unsigned packages passed identity/16 KB alignment checks. The ARM64 owner-test APK was signed with pinned V2 and verified (666 identical payload entries). Real Android runtime acceptance and previous speech/OAuth gates remain open. See docs/DEV40_LEDGER_EXPERIENCE.md.

11 December 2026. Dev.39 source 6fc9426 passed 421 JVM and 151 emulator checks, including the upgrade rerun. Seven saved-audio tests passed on each of two physical Galaxy devices. V2-signed ARM64 owner test verified and archived as an unpublished GitHub draft release. Bundled mixed word accuracy was 33.96% on three clips; optional Sawt reached 85.14% on 18 host replays. The 95% goal and microphone evaluation remain open. See docs/DEV39_VOICE_REVIEW.md.

11 December 2026, Cairo. Dev.39 candidate builds on Dev.38. Voice review shows one payment excerpt at a time. Completed diary and chunk transcripts clear after the final decision. Original audio follows the independent retention setting. Ledger evidence and the edit audit remain encrypted. Longer pause-aware windows, mixed-script checks, language selection, Egyptian price parsing and a shared interface refresh are implemented. Local Kotlin core suite passed 345 tests. Android tests and release verification are separate. The new 95% per-group recognition target is unverified. No signed Dev.39 release.

8 December 2026, Cairo. Owner reproduced the Dev.37 transcription stall at 0%. Dev.38 candidate changes isolated decoder timeout/recovery, durable transcript commit and accurate phase/progress states. Real-speech Android regression tests are implemented for English, Arabic and code-switching, but not executed. GitHub-hosted Android testing was rejected before execution by the Actions budget; the active Codespace has no accessible KVM or connected Android device. No reviewed or signed Dev.38 APK is released. Existing V2, offline speech and encrypted wallet remain unchanged. See docs/DEV38_VOICE_STALL.md.

7 December 2026. Dev.37 candidate implements one durable ordered live/final voice decoder, automatic completion on stop/timeout, unique-sample progress and foreground background processing. Prior Dev.36 evidence remains scoped. Build, runtime, speed, signing and physical-device gates are pending; see docs/DEV37_CONTINUOUS_VOICE.md.

6 December 2026. Dev.36 is published as a private V2-signed owner-test prerelease (https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.36), from exact source 83bfb0a3a10163d322bd70a037b538a9a3988afa. Voice decoding is isolated from the microphone/wallet process; compact live preview, memory-gated final decoding, encrypted audio recovery, and streamlined recorder/home review UI are implemented. The initial build passed 410 JVM and 31 release/feature/APK-policy tests, zero lint errors after correcting one new Compose lint finding, and both ABI, native pin and signing checks. Its Android instrumentation APK was compiled. A workspace reset erased temporary signed files before upload; the durable exact-source rebuild succeeded again (BUILD SUCCESSFUL in 16m 23s), with 337 core and 73 app JVM tests and release lint {'Warning': 56, 'Hint': 2}. The original V2 signer and signed payloads are verified. Runtime execution was blocked by inaccessible KVM in both tried emulator modes (ADB had no device). Actual Samsung recording, physical UI and in-place upgrade, held-out bilingual accuracy and Google OAuth remain open. See docs/DEV36_VOICE_RELIABILITY.md, docs/evidence/dev36-initial-build.json, and docs/evidence/dev36-v2-signed-release.json.

6 December 2026, 09:38 Cairo. Development 35 is published as a private V2-signed owner-test prerelease [v0.1.0-dev.35](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.35). The exact corrected source is `8a3603f7e5f62d46fa17b350a81f6a396ae6c950`. The final Gradle build succeeded in 11 minutes (145 tasks; 72 executed, 73 up-to-date), with 334 core and 73 app JVM tests passing (407 total), zero failures/errors/skips, release lint zero errors (56 warnings, two hints), minified release packages for both ABIs, debug packages, and a compiled Android instrumentation APK. The duplicate Sawt recipe packaging failure was corrected by verifying the committed and runtime bytes match and packaging one copy. Both unsigned packages passed all pinned native-library/recipe, package/version and 16 KB alignment checks. Both signed APKs use the existing V2 certificate, retain the payload, and match GitHub's remote checksums; the publisher reported `DEV35_OWNER_RELEASE_VERIFIED`. ARM64 signed size 141,830,400 bytes, x86_64 151,668,956 bytes. [Exact build and release evidence](evidence/dev35-v2-signed-release.json). This is an owner-test build only; actual Samsung upgrade/install, Android instrumentation execution, 90% per-language held-out speech accuracy, live preview latency, and live Drive/OAuth acceptance remain open. Google Cloud Console returned HTTP 403; no new signing key was generated. A V2 Dev.34 installation can update in place; a V1 installation requires the previously authorized one-time clean install after preserving any needed data.

6 December 2026. Dev.35 source `f7ca225dd0dc29d61784017f36ad6c973aaf2ad9` adds an explicit review-only measured grocery hint, e.g. `كيلو لحمة`, `one kilo of meat` or `2 kg chicken`. The new regression first failed because no draft was returned. The corrected source passed 334/334 Kotlin core JVM tests (44 classes). Quantity is not recognized as money, payment intent stays unresolved, and unrelated conversation is not converted to a draft. The first Android build stopped because AGP requested absent Build Tools 35; commit `a1742ff7951555bd1ae43b616b728c8f3eb15fc3` pins installed 36.0.0, and the retry reached core Kotlin/Java compilation. That intermediate build was deliberately superseded by the grocery fix; the final exact-revision Android build is running. Google Cloud Console access returned HTTP 403, so V2 OAuth registration remains unverified. [Regression evidence](evidence/dev35-grocery-regression.json)

6 December 2026. The Dev.35 source candidate at `e68f771b08099ac530256610db5fb0884b954499` passed all 333 Kotlin core JVM tests in 44 compiled test classes (zero failures). The workflow's stale version-code 33 validation now derives the unique numeric source version, retains package/certificate/native integrity checks and limits artifact retention. The hosted build still failed before executing steps. An isolated Codespace build uses checksum-verified Dev.34 native inputs and official SDK 36; Android compilation, lint, APK verification, signed publication and hardware acceptance are not asserted by this checkpoint. Actual code-switch accuracy, live-recording latency, physical phone checks and V2 Drive OAuth remain open. [Core regression evidence](evidence/dev35-core-regression.json)

6 December 2026. The owner-authorized fresh V2 RSA-4096 signing identity was created in encrypted SaldoVault GitHub Codespaces secrets and successfully restored after applying the secret to a reloaded Codespace. Its public certificate was committed. All nine cloud signer tests and ten release-process tests passed. Official Android Build Tools 36 verified both exact reviewed unsigned inputs; both signed APKs matched the pinned V2 certificate, package identity, payload bytes, native/model assets and 16 KB alignment. Six final release assets were uploaded and verified. The published private owner-test `v0.1.0-dev.34` points to c6b972f3ac431fe793371315c1aeb6697be543ba. A one-time clean install is needed because the owner authorized changing the signing identity. Future updates must preserve V2 and increase version codes. GitHub Actions secrets are not configured; the Codespaces route works within the zero-dollar spending cap. Physical phone acceptance and Google OAuth registration for the new SHA-1 remain open. [Signed release evidence](evidence/dev34-v2-signed-release.json)

6 December 2026. The actual owner Codespace successfully ran all 18 previous release-process tests. Its authenticated owner identity and private repository were verified. GitHub returned HTTP 403 for Actions-secret metadata while Codespaces-secret metadata was accessible and showed no V2 secret. Signing initialization stopped before creating a key. Codespaces-secret provisioning is now the default, with Actions provisioning an explicit optional owner-authenticated step. The narrower route passed nine signer tests and ten publisher tests. No Actions credential permission was expanded.

6 December 2026. Private GitHub draft `qa-unsigned-c6b972f3ac43` now contains the complete exact reviewed Dev.34 archive in thirteen 16 MiB-or-smaller parts, a transport SHA-256 inventory and the original input manifest. All 15 remote asset sizes and digests matched their original bytes; the actual reconstructed archive reproduced both APK hashes. Eight cloud signer tests and ten release-process tests passed, including rejection of corrupt archive parts. Live V2 owner key initialization and signed publication still require the owner-authorized cloud setup. [Staging verification evidence](evidence/dev34-staged-release.json)

6 December 2026. GitHub's web release composer selects branches or recent commits. A dedicated `qa/dev34-reviewed-inputs` branch points to the exact reviewed Dev.34 commit c6b972f3ac431fe793371315c1aeb6697be543ba. The cloud signer resolves any such pinned staging branch and rejects a changed SHA before downloading files. Seven cloud signer tests and ten release-process tests passed. The authenticated GitHub browser is available, Codespaces has included allowance and a zero-dollar budget, and the new owner signing identity and release upload are still pending.

5 December 2026. The owner authorized a one-time signing identity reset for Dev.34, accepting a clean installation because no wallet data needs to be retained. The new cloud signer bootstrap and release publisher are saved in GitHub. Six signer tests (including a real disposable RSA key round-trip) and ten release-process tests passed. V1 remains pinned for historical releases through Dev.33, Dev.34+ requires the new committed V2 public certificate after secret provisioning. Live V2 initialization requires an authenticated owner Codespace, and APK staging/publication, certificate-bound Google OAuth and phone acceptance remain pending. [Cloud signer setup](OWNER_RELEASE_ARCHIVE.md)

5 December 2026. The release archive now targets an entirely cloud-based GitHub workflow. The key-free publisher validates already-signed APKs against the exact reviewed inputs and pinned owner certificate before archival. All ten release-process tests passed, and both unsigned Dev.34 input packages passed revalidation. The optional PC runner workflow has been removed from the current development branch. Live owner signing in an isolated owner-controlled cloud environment and authenticated GitHub binary uploads remain pending. [Cloud-only owner release archive](OWNER_RELEASE_ARCHIVE.md)

5 December 2026. Durable owner release publishing was added for the private GitHub repository. The publisher verifies both reviewed Dev.34 input APK hashes, package metadata, original signing certificate and signed payloads, then verifies remote release bytes before making the owner-test prerelease available. All nine publisher tests passed; both real unsigned Dev.34 APKs passed APK validation, a disposable QA signature was correctly rejected, and the recovered Dev.33 owner APK passed the full signed validator. The original signer remains on the owner's machine. Live Windows signing, GitHub release publication and phone acceptance are pending one-time owner setup. [Owner release archive](OWNER_RELEASE_ARCHIVE.md)

5 December 2026. The final Dev.34 transaction-review candidate passed 332 core and 73 app JVM tests (405 total) and all 17 selected Android 9 x86_64 instrumentation cases, including the previously failing Cairo-date regression, four new encrypted ledger tests, full Review inbox UI creation journey, all nine transfer-confirmation methods and the two selected category-learning/evidence-linking regressions. The final device run completed all six invocations with zero failures. Minified release packaging and lint passed with zero errors (44 warnings, two hints), package identity and 16 KB alignment passed, and each ABI matched all ten expected native hashes. The ARM64 unsigned candidate SHA-256 is 9a7ca2033f5f74275ecdf5b0d01b0c5ad56fc04f1a57530ea9fb5da583db27de (141,748,069 bytes). Earlier unfiltered legacy ledger and payment-evidence runs were bounded/incomplete; the observed date failure was corrected and its exact Android regression passed on the final candidate. Owner signing is approved, but the original signing material has not been supplied to this workspace. Physical acceptance and the prior formal 90% recognition gate remain open. [Development 34 evidence](DEV34_DIARY_REVIEW.md)

5 December 2026. The earlier Android PaymentEvidenceTest run exposed a mixed-language leading-date problem: an Arabic yesterday prefix was separated from the English payment clause. The parser now retains leading date evidence and splits explicit conjunction-plus-date payment boundaries so multiple payments retain their respective dates. The complete 332-test core inventory passed against this corrected source. The previous date-imperfect device build is superseded; the final candidate includes both this date correction and legacy transfer compatibility and will be rebuilt and retested. The earlier unfiltered payment-evidence invocation was incomplete with the one observed date assertion failure. Owner signing approval is recorded; signer availability and physical acceptance remain open. [Development 34 evidence](DEV34_DIARY_REVIEW.md)

5 December 2026. Final compatibility refinement for Development 34 preserves the established confirmation path for imported transfer drafts without evidence and continues to require a source for current Review confirmations. A focused Android regression checks both branches. The preceding candidate passed 404 JVM tests, three Android database tests and the full Review inbox journey, release lint and packaging. The unfiltered legacy ledger run reached its seven-minute execution limit after 14 progress markers and reported no assertion failures before timeout; the payment evidence class is running. The newer candidate is rebuilding and will be verified before signing. Owner signing is approved, but the signer is absent from the current workspace. The previous unsigned APK is superseded. [Development 34 evidence](DEV34_DIARY_REVIEW.md)

5 December 2026. Development 34 improves finalized offline diary transaction review. Named active accounts, explicit currencies, bilingual amounts, individual payments and explicit own-account transfers are resolved locally. Missing payment accounts and categories have editable creation suggestions; unknown fields require review. All 331 core tests and 73 app JVM tests passed. All four new Android 9 x86_64 instrumentation tests passed, including the actual Review inbox workflow and encrypted-ledger creation, idempotency, confirmation and FX checks. The minified unsigned ARM64 package and release lint passed with zero errors. Existing ledger and evidence regressions are running. Owner-certificate signing has been approved by the owner; the private signer is not present in the current workspace. Physical phone acceptance and the prior formal 90% recognition gate remain open. [Development 34 evidence](DEV34_DIARY_REVIEW.md)

2 December 2026. Dev.33 moves offline speech setup into the app. The owner-test APK was built locally from commit 873ee18 with the verified Dev.32 native speech binaries. Release lint and 392 JVM tests passed. APK identity, original signer, 16 KB alignment, and the bundled model recipe were verified. The full Android model install, physical Samsung acceptance, live Drive backup and restore, and the 90% per-group accuracy gate remain open. [APK and source verification](RELEASE_GATES.md)

2 December 2026. Sawt with two beams and an 8-bit encoder qualifies above 85% in all six language groups on the 76-recording Linux benchmark. Its Android model file is 2,552,059,904 bytes. The branch adds checksum-verified model import and native routing for both Android ABIs. The signed 0.1.0-dev.32 ARM64 owner test passed package identity, 16 KB alignment and original signer verification. The Android API 35 emulator passed all six fixture transcriptions and cancellation. The independent 56-recording check scored 85.7% Egyptian mixed and 81.9% Saudi mixed. Physical Samsung verification and the production accuracy gate remain open. [Native scores](evidence/voice-larger/native-sawt-85.json)

2 December 2026. [Larger offline voice candidates](VOICE_LARGER_BENCHMARK.md). The owner approved larger speech APKs for improved recognition. Offline operation and at least 90% word accuracy in every tested group are still required. The paired Sawt benchmark reduced model tensor storage by 40.0% using an 8-bit encoder. At four beams, word accuracy was 89.2% on the added Egyptian mixed set and 85.0% on Saudi mixed speech. The release accuracy gate remains open for fresh audio and Android.

1 December 2026. [Voice accuracy benchmark](VOICE_90_BENCHMARK.md) sets the current minimum at 90% word accuracy for every tested group. The Dev.31 Android build and four offline models completed the 76-clip comparison. Mixed Egyptian and Saudi Arabic–English are below target. The broader dialect, payment-field and Samsung release checks remain open.

1 December 2026. [Development 31 voice recognition](DEV31_VOICE_ACCURACY.md) records the per-note spoken language controls, Arabic number parsing, paired native word error rates and the financial and physical gates still open.

1 December 2026. [Development 30 phone feedback](DEV30_PHONE_FEEDBACK.md) records Settings access to Drive and encrypted backup in amount privacy mode, the two-minute voice note, the private owner package and the production closure plan. [Google Drive setup](OAUTH_SETUP.md) records the verified test registration. Live Drive consent and backup, physical sound quality and installer qualification remain open.

1 December 2026. [Development 29 verification](DEV29_VERIFICATION.md) records the new recovery format, large-wallet timings, offline mocks and exact signed test APKs. The release ticket tracks owner delivery. Physical phone, live Drive and the full accessibility and performance gates remain open.

30 November 2026. [Development 26 integration](DEV26_INTEGRATION.md) records source reconciliation, tested core behavior, APK controls and the pending native and external gates. Historical acceptance continues to apply to its recorded builds.

29 October 2026, UX-F18 acceptance28: all three design steps have scoped
debug-emulator verification. Reader05 completes both fonts and all four
language/theme modes; independent review binds 1,958 hardware requests,
16,560 kernel lines, 84 native originals and exact focus/role/content proofs.
Root postflight11 verifies full original-wallet and OS restoration, all 302
local/installed inputs and inactivity. Presentation, actual metadata/history
and natural process-cold checks keep their separate accepted build scopes.
Shared UX01 typography/editor integration, the earlier intermittent focus
finding, real-user study and release gates remain open. The next selected
work is integrating the reviewed UX-F17 budget acceptance from main.
See [acceptance and limits](UX01_GOALS_HISTORY_DESIGN.md).

Earlier checkpoint:

29 October 2026, UX-F18 checkpoint23: reader04 reaches the real goal editor,
then fails strict opener identity after Cancel. The same logical control receives
focus with a different native identity. Independent keyboard/failure review and
root recovery verify exact owned metadata cleanup, original wallet/OS, 302
bindings and inactivity. Native Button proxies are present; the parent-only role
observer also needs correction. Minimal existing-code candidates are under
preparation. Step 2 stays verified; step 3 and all reader acceptance stay open.
See [current evidence](UX01_GOALS_HISTORY_DESIGN.md).

Earlier checkpoint:

29 October 2026, UX-F18 checkpoint18: step 2 is verified in its bounded design
scope. BUILD08 green and independent review qualify 72 ordinary and eight
aggregate copied cases, with 968 original PNGs, 888 paint rows, six complete
unchanged wallets and exact source/installed/OS bindings. History controls and
extreme copied values retain their separate accepted scopes. Step 3 stays active
for the reader correction and real reader matrix; test-only build09 is running.
The whole ticket and independent gates remain open. See
[current evidence](UX01_GOALS_HISTORY_DESIGN.md).

Earlier checkpoint:

29 October 2026, UX-F18 host checkpoint14: both extreme-history native methods
pass, while host02 remains rejected pending review of four calibrated Arabic
wrap-boundary rectangles. Reader01 stops before input at the official product
TalkBack path guard; exact wallet/OS restoration and all 302 bindings pass root
postflight. Reviewed successor hosts must qualify those results before acceptance.
Reservation green and overall UX-F18 remain open. See
[current evidence](UX01_GOALS_HISTORY_DESIGN.md).

Earlier checkpoint:

29 October 2026, UX-F18 cold checkpoint07: two native stages verify exact saved
goal metadata after natural process exit, then restore only the owned UUID.
Independent runtime review and root postflight bind all 302 source/artifact
inputs, two complete original wallets, device settings and the setup entry.
Actual GUI Save retains its separate retry02 scope. History paint and reader
matrices remain pending; the aggregate-reservation fix is externally prepared
and source-approved. The selected ticket stays active. See
[current evidence](UX01_GOALS_HISTORY_DESIGN.md).

Earlier checkpoint:

29 October 2026, UX-F18 actual retry02: four native methods pass goal Save,
edit/cancel, Activity relaunch, archive/restore and original-bank history with
missing-rate gaps across both fonts and four appearance modes. Independent
review and root postflight06 verify the retained inputs, six complete original
wallet readbacks and exact device restoration. UX-F18 stays active for the
newly identified aggregate-reservation overflow, process-cold persistence,
copied extreme-history paint and actual reader checks. Reviewed reservation
and cold tests are adopted for build06; their native results remain pending.
See [the current scope](UX01_GOALS_HISTORY_DESIGN.md).

Earlier checkpoint:

29 October 2026, UX-F18: goal-card presentation checkpoint04 passes both font
sizes across 72 copied cases, with independent pixel review and exact original
wallet/device restoration. Eleven focused capacity/history JVM tests pass.
UX-F18 remains selected and active for real persisted journeys, history and
reader qualification. See [the bounded scope](UX01_GOALS_HISTORY_DESIGN.md).

29 October 2026, Compact integration: the register preserves the Statistics
owner's acceptance53, inventory54 and shared review55 in their original scopes.
This run continues the17 remaining design passes, so UX-01.4 stays active.
The combined original-wallet Statistics adapters now pass native14 and
reader14 at both font sizes, with independent reviews and exact wallet/OS
restoration. See [checkpoint15](evidence/compact-native/f03-statistics-integration-acceptance15.json).
The real-user study remains an external gate.

Parallel budget checkpoint from incoming main:
30 October UX-01 continuation: UX-F25 has bounded schedule acceptance22 and UX-F26 has [visual artifact acceptance03](evidence/ux-f26/acceptance03.json). The [contact sheet](visual_coverage.html) lists27 feature inventories,155 cards/79 exact originals and explicit missing coverage. Main8ae2acf recurrence/FX records are preserved exactly; combined production97 passes239 fresh JVM cases and four enlarged reader modes. Final integrated compact200/local-validation/backup-stop checks and exact wallet/APK/OS/current-boot runtime pass. [Final delivery acceptance](evidence/ux-integration/delivery-acceptance01.json) preserves exact original wallet/APKs/runtime, current source snapshots and scoped test binaries. The owned emulator/AVD/private ADB and9072 unused generated files are retired; current APKs, proof and the active preview/log remain useful and retained. [Design PR #9](https://github.com/KyrellosAyman/saldovault-android/pull/9) contains these verified updates. Nine registered design owners and the whole-screen matrix remain open; the active peer owns the shared design passes and has an unmerged F18 acceptance. Google and independent release gates remain separate.

UX-F25 has [bounded schedule acceptance22](evidence/ux-f25/acceptance22.json):227 fresh JVM cases, zero lint errors/31warnings,12 design profile modes,8 actual TalkBack modes/473 shortcuts and36s actual typing/touch. Final wallet/APK/OS/current-boot checks pass; the earlier renderer ANR remains retained separately. [Schedule design](UX_F25_BACKUP_SCHEDULE_DESIGN.md). UX-F26 follows; UX-01 and independent gates remain unfinished.

29 October interrupted-backup checkpoint: UX-F23 has [bounded candidate95/native96 acceptance](evidence/ux-f23/acceptance96.json), alongside F17 and the F20/F21/F27 design checkpoints. Fourteen of26 other feature-design owners now have scoped verification;12 remain: UX-F16, UX-F18, UX-F19, UX-F13, UX-F09, UX-F11, UX-F12, UX-F10, UX-F24, UX-F25, UX-F22, UX-F26. UX-01 closure remains blocked on those owner acceptances and the whole-screen matrix. Next inspect the unowned backup schedule surface for UX-F25, preserving active recurrence/navigation work. Independent functional, physical, acoustic, live Google and final-release gates stay open.

29 October local backup checkpoint: UX-F21 has bounded candidate68 acceptance, alongside UX-F20 and UX-F27. Its12 ordinary-input/profile cases,8 actual TalkBack modes/454 exact shortcuts,6 native contracts, saved-state restoration and exact wallet/runtime recovery pass.226 fresh JVM tests pass; lint has no errors and24warnings. [Backup scope](UX_F21_BACKUP_DESIGN.md) and [sealed evidence](evidence/ux-f21/acceptance89.json) retain failed controls and historical build limits. UX-01 remains unfinished with its blocked closure step; remaining design dependencies require a fresh ownership check. Independent functional, physical, acoustic, signing and live Google gates remain open.

29 October continuation: UX-F27 delivery and UX-F20 report/CSV design have bounded
acceptance. UX-F20 adds ten scoped CSV appearance cases, two actual saved PDFs,
eight Statistics modes, eight TalkBack modes with488 hardware shortcuts, and
staged financial imports with exact original-row and cold-wallet checks.
Candidate14 has226 fresh JVM tests; native-tests39 reuses unchanged production
with fresh test APK/lint, zero errors and21 warnings. The register selects UX-F21
local backup design next, avoiding the active navigation, recurrence and budget
work. UX-01 remains review with its blocked closure step and15 incoming design
owners. [Report evidence](UX_F20_REPORTS_DESIGN.md),
[delivery evidence](UX_F27_DELIVERY.md). Independent functional/release gates remain.

29 October 2026: all six F16 recurring-bills, loans and mortgages tickets are
verified in their declared API36 debug emulator scopes. Final evidence covers
239 JVM cases, 77 selected native regressions, an actual reboot, eight financial
OS modes, eight actual TalkBack modes and four Maestro flows. Exact wallet and
captured OS restoration pass; final lint has zero errors, 28 warnings and two
hints. Historical binary scopes and failed attempts remain explicit. The register
returns UX-01 to the incoming main selection and preserves the other feature
objects, including the FX-02 evidence union. Physical, audible speech, signing and
independent release gates remain open. See [F16 acceptance](F16_RECURRING.md).

29 October2026: all four F17 budgets and historical rollover tickets and11 steps
are verified in their declared API36 debug emulator scope. Current normal/200% UI,
140% and compact layouts, encrypted persistence, eight actual TalkBack modes
(1038 shortcuts), read-only Maestro and the unchanged historical30s oracle pass.
Original financial rows are exact; the historical replay adds its explicit fixture.
The register preserves every non-F17 feature from current main and returns UX-01
to the incoming selection. See [F17 acceptance](F17_BUDGETS.md) and its
[final evidence packet](evidence/f17-budgets/acceptance-final69.json).
Physical/acoustic, owner signing and independent release gates remain open.

29 October 2026: UX-01.1–.3 have scoped verification through Statistics
acceptance53, native inventory54 and shared review55. UX-01.4 is blocked on17
unverified feature-design owners and the whole-screen matrix. UX-01 stays
selected and unfinished; all other ticket objects and historical scopes remain
unchanged. See [the closure assessment](UX01_CLOSURE_GATES.md). Current Statistics
passes normal/enlarged native and OS-input cases, four actual reader modes/268
shortcuts, exact wallet/device restoration and independent runtime postflight.


28 October2026: all seven F15 tickets are verified in their declared scopes;
the historical FX-03A object is unchanged. The register has67 verified and88
unfinished tickets across the same27 features,155 ticket IDs and318 steps.
Every non-F15 feature object is preserved, and UX-01 returns as the selected
unfinished ticket. See [F15 scope](F15_MULTI_CURRENCY.md). Feature completion
does not close the independent final-release gates.

28 October2026: F14 has six scoped verified tickets; QA-08R1 is blocked by its unavailable original failing window/state. UX-F14 current native matrices, eight actual TalkBack modes, OS Save/cold readback and exact wallet preservation pass. The register has61 verified and94 unfinished tickets; every non-F14 feature and historical CAT-01A/B object is preserved from main, andUX-01 retains the prior selection. Whole F14 completion and independent release gates remain open. See [F14 acceptance](F14_CATEGORIES.md).

28 October2026: all six F02 tickets have scoped verification, including UX-F02 acceptance49. The register has 57 verified and 98 unfinished tickets. Every non-F02 feature object is preserved; UX-01 returns as the selected unfinished ticket. Published/release identities remain unchanged and the working build remains Development25. See [F02 evidence](F02_LANGUAGES.md).

27 October 2026: UX-F04 has bounded first-launch and permission design acceptance,
recorded in [its owning note](UX_F04_FIRST_LAUNCH.md) and
[receipt](evidence/ux-f04/acceptance.json). The register has 52 scoped verified and
103 unfinished tickets; UX-01 retains its prior selection. All155 identities and
criteria, prior51 verified objects and nine blockers are preserved. Current
EN/AR/dark/light/100–200% layouts, selected/all/none/refusal Android dialogs,
recreation and originating tabs pass. Eight final real TalkBack keyboard modes
reach every new Settings explanation. Two actual GUI flows and independent cold
readback preserve exactly one1234minorEUR opening and original seed rows.
206 JVM scope and lint0errors15warnings pass. A shell UI-dump teardown crash,
failed oracles and earlier scopes remain separate; physical/signed/full lifecycle
and independent final gates remain open. The older counts below retain their
dated scopes.

27 October2026: UX-F06 has bounded ledger design acceptance, recorded in [the owning note](UX_F06_LEDGER_LIFECYCLE.md). The register now has49 scoped verified and106 unfinished tickets. Historical LED-01–04 evidence is unchanged; UX-01 returns as the selected unfinished ticket. The older review counts below retain their dated scope.

Roadmap update,27October2026: four stages and six lanes now map all27 features to exact integration prerequisites, independent parallel work and downstream consumers. The existing155 ticket objects/statuses and318 steps are unchanged. See the HTML roadmap and [execution rules](IMPLEMENTATION_ORDER.md). Parallel preparation is not a claim that jobs are running or that feature acceptance passed.


Review checkpoint: [26 October feature/design coverage](FEATURE_REVIEW_20261026.md). All27 features now have a design owner.128 original tickets and48 scoped verified objects are unchanged;26 unverified design tickets and REL-NEXT bring the register to155 tickets,107 unfinished, with318 numbered execution steps. New design requirements mean no whole feature is fully verified yet; this does not invalidate its older functional passes. The selected active ticket stays first, then feature order, with blockers last. Each new step needs evidence before verification; shared delivery/design criteria apply without duplicating boilerplate. The historical entries below retain their original counts and build scopes.


Open [features_progress.html](../features_progress.html) in the Codex browser panel. It contains the complete required product scope, small tickets, acceptance criteria, dependencies and evidence links. Search and filters are local viewing preferences; they do not change acceptance status.

The single source of dashboard data is the JSON block named `feature-data` inside that HTML file. After a ticket result or blocker changes, update its status, exact build scope, evidence references and `updatedAt` timestamp. Preserve canonical ticket IDs and failed evidence. A scoped historical pass does not establish acceptance on the working build. Keep implementation, verification and external blockers distinct; never mark a ticket verified without evidence satisfying its stated acceptance.

Run `python scripts/check_feature_progress.py` after editing. Browser verification should cover search, filters, expansion, theme, narrow layout and saved-update refresh. The local HTTP preview checks the saved register every 15 seconds while visible; opening the file directly remains usable offline but requires a reload for updates. The preview does not write acceptance changes or upload data.

The whole-feature summary distinguishes “Working now”, “Completely done” and “Not done”. A feature is completely done only when every ticket is verified. Findings, queued work, verification, blockers and rejected experiments prevent that label. `currentTicket` names the one selected active ticket; broader active parents remain unfinished. Run `node scripts/check_feature_progress.mjs` to check the actual renderer rule. Its eight controls cover complete, selected and every unfinished ticket state; the Python validator also rejects a missing or inactive selected ticket.

The dashboard is a tracking companion. Detailed QA tickets, validation notes and release gates remain the canonical test evidence and release requirements. A final release is withheld until all mandatory gates pass.

## One-ticket execution order

[IMPLEMENTATION_ORDER.md](IMPLEMENTATION_ORDER.md) records the feature sequence and per-ticket workflow. The order of feature objects and tickets in the register is the execution order. The visible Ticket order list excludes verified tickets and closed experiments and moves external blockers to the end. Feature IDs remain stable when their position changes. Clicking an ordered ticket opens its acceptance details using the existing filters and expansion state.

Exactly one ticket may be active, it must be `currentTicket`, it must lead eligible work, and its explicit prerequisites must be verified. Other unfinished parents remain needs verification, findings or queued. Finishing a small ticket does not complete its feature. Keep working through the ordered list; never replace unfinished work with a completion claim or silently skip a blocker.

The 25 October rearrangement preserves all27 features/128 ticket IDs, acceptance criteria, scoped results and evidence. At that checkpoint ACC-01 was the sole active ticket, with31 scoped verified/97 unfinished. Eight whole-feature and six queue controls pass, and four invalid active/order/prerequisite proposals are refused. Its browser checks verify97 ordered links,27 feature rows, blockers last, filter persistence, ticket navigation, dark/light originals and all13 existing panes. Keyboard theme activation passes; an initial pointer action during navigation changed no theme and is not counted as a pass. See [browser result](evidence/ticket-order/browser-result-01.json) and [validation](evidence/ticket-order/validation-01.json). The rearrangement itself changed no APK.

Following [ACC-01 green03 acceptance](ACC01_ACCOUNTS.md), the register has32 scoped verified/96 unfinished tickets; ACC-02 is the sole active ticket, followed by ACC-03 and the ledger feature. Whole Accounts acceptance remains open. Current Android evidence and the retained failed baseline/Maestro run are separate from the tracker/browser checks.

Following [ACC-02 bounded acceptance](ACC02_INSTRUMENTS.md), the register has33 scoped verified/95 unfinished tickets; ACC-03 is the sole active ticket, followed by LED-01/LED-02. The independent mapping receipt binds179 JVM,40 selected native and two passing GUI phases to exact development25 debug/consumer build identities. Failed monolithic GUI attempts remain failed, keyboard refocus remains UX-01 scope, and whole Accounts acceptance stays open until its remaining ticket is verified.

## Initial validation, 23 October 2026

The register contains 27 features and 107 tickets. The standard-library check validates unique identities, statuses, acceptance text, dependency references, verified-ticket scope/evidence and 50 existing local source/evidence files. The Chromium browser check passes 26 checks covering rendering, exact totals, search, filters, expansion, saved theme/filter preferences, empty state, sidebar navigation, local evidence links, saved-data refresh and filter preservation. No JavaScript errors or remote asset/API requests occurred. Layout checks cover 390/760/1024/1440px widths and 200% text, with dark, light and narrow screenshots inspected.

The first browser attempt found 200% text overflow in the filter row and long links. That failure is retained; wrapping controls and breakable long text fix it without shrinking text. The second attempt passes. These are dashboard checks, not Android feature acceptance. The dashboard was also opened and visually inspected in Codex's in-app browser and marked to remain open.

Evidence: [browser result](evidence/feature-dashboard/browser-result-02.json), [first failure](evidence/feature-dashboard/browser-result-01.json), [browser check](evidence/feature-dashboard/browser-check-02.cjs), [dark](evidence/feature-dashboard/desktop-dark-02.png), [light](evidence/feature-dashboard/desktop-light-02.png), [narrow](evidence/feature-dashboard/narrow-02.png).

Current refresh,23 October2026: QA-08 is verified only for its bounded development20 scope. The register has27features/107tickets,7scoped verified and100unfinished, with54existing local references. Browser check03 passes all26checks against the updated counts, links and saved-data refresh; no remote requests or JavaScript errors. Current images are desktop-dark-03.png,desktop-light-03.png andnarrow-03.png. Signed20 update/recovery and both native Maestro journeys are separately recorded in qa08-snackbar/owner-result-01.json. The preview is a local loopback-only server; it is not an externally hosted service.

Current refresh,23October2026: development20 TEST publication and bounded QA-09A checkpoint acceptance bring the register to9verified/98unfinished, still27features/107tickets. Browser05 passes27checks, including the actual published20 identity/link, search/filters/refresh, all layouts and local references; three current screenshots inspected. Browser04 failed because its new test used a nonexistent identity selector; that harness failure and source are retained. No dashboard product correction was needed. Current HTML hash and exact scope are in browser-result-05.json.

Following [ACC-03 bounded acceptance](ACC03_RECONCILIATION.md), all three Accounts ticket criteria are verified within their recorded development25 emulator scopes. The register has34 scoped verified/94 unfinished tickets; LED-01 is the sole active ticket, followed by LED-02/LED-03. Whole-feature controls now show one feature with all ticket criteria verified and one working feature. Shared UX/accessibility/localization and independent final gates remain open. Exact42 native, final readback, six Maestro flows and18 inspected originals are bound in evidence/acc03-reconciliation/acceptance-01.json.

Following [LED-01 bounded acceptance](LED01_LEDGER.md), the register has35 scoped verified/93 unfinished tickets, with LED-02 sole active followed by LED-03/LED-04. Existing128 identities/criteria and all historical verified objects stay intact. Current184 JVM/44 native, exact wallet readback, two passing Maestro flows and12 reviewed originals are bound in evidence/led01-ledger/acceptance-01.json. Shared record-subtitle/localization findings remain in UX-01/L10N-01 and all independent final gates stay open.

Following [LED-02 bounded acceptance](LED02_CORRECTIONS.md), the register has36 scoped verified/92 unfinished tickets, with LED-03 sole active followed by LED-04/CARD-01. All128 identities/criteria and prior verified objects are preserved. Exact49 current native cases, six passing Maestro flows,19 reviewed originals and the guarded7-entry/7-document readback are bound in evidence/led02-corrections/acceptance-03.json. Fresh Arabic clipping/refocus/technical text observations remain UX-01, and persisted expense-account names remain L10N-01. All independent final gates stay open; published TEST24 is unchanged.

Following [LED-03 bounded acceptance](LED03_UNDO.md), the register has37 scoped verified/91 unfinished tickets. LED-04 is sole active, followed by CARD-01/CARD-02. All128 identities/criteria, previous36 verified objects and9 external blockers are preserved. Current68 native, two Maestro journeys plus read-only selector preflight,12 inspected originals and exact2-entry/5-document readback are bound in evidence/led03-undo/acceptance-03.json. Shared UX/localization and independent final gates remain open. Published TEST24 is unchanged.


Following [LED-04 bounded acceptance](LED04_STRESS.md), the register has38 scoped verified/90 unfinished tickets. CARD-01 is sole active, followed by CARD-02/CARD-03. All128identities/criteria, previous37verified objects and9external blockers are preserved. Exact82native, final writer-bound15stress/digest, two passing Maestro journeys,12inspected originals and canonical110001original-entry preservation are bound in evidence/led04-stress/acceptance-07.json. Post-save visibility12966ms remains PERF-01; generated original-note presentation stays L10N-01. Current consumer minified/sub150MB/signing/update/recovery and independent final gates remain open. Published TEST24 is unchanged.


Following [CARD-01 bounded acceptance](CARD01_STATEMENTS.md), the register has39 scoped verified/89 unfinished tickets; CARD-02 is sole active, followed by CARD-03/LINK-01. All128 identities/criteria, prior38 verified objects and9 external blockers are preserved. Current189 JVM/74 native, three Maestro flows/14 reviewed originals and exact19-journal/whole-wallet preservation are bound in evidence/card01-statements/acceptance-01.json. Shared UX clipping/refocus/contrast and L10N due-date direction remain open. Unsigned current consumer packaging is below150MB with16KB ELF/ZIP checks; signed/minified runtime/update/recovery and all independent final gates remain open. Published TEST24 is unchanged.

Following [CARD-02 bounded acceptance](CARD02_ALLOCATIONS.md), the register has40 scoped verified/88 unfinished tickets; CARD-03 is sole active, followed by LINK-01/LINK-02. All128 identities/criteria, prior39 verified objects and9 external blockers are preserved. Current79 native/189 JVM, phased Maestro acceptance,12 inspected originals and exact19-original-plus-one-reversal preservation are bound in evidence/card02-allocations/acceptance-02.json. Three failed Arabic flows and real red cases remain failed. Shared UX/L10N and independent final gates stay open; published TEST24 is unchanged.

Following [CARD-03 bounded acceptance](CARD03_MATCHING.md), the register has41 scoped verified/87 unfinished tickets; LINK-01 is sole active, followed by LINK-02/LINK-03. All128 identities/criteria, prior40 verified objects and9 blockers are preserved. Current190 JVM/82 native, four ordered readbacks, three Maestro30/24/46s and10 inspected originals prove20 immutable journals plus one manual repayment and no new money from two evidence links. Red baselines and pre-action Java/host refusals remain. Shared UX/L10N/NLU and all independent final gates stay open; owner TEST24 is unchanged.

Following [LINK-01 bounded acceptance](LINK01_REPLAY.md), the register has42 scoped verified/86 unfinished tickets; LINK-02 is sole active, followed by LINK-03/PERM-01. All128 identities/criteria, prior41 verified objects and9 blockers are preserved. Exact84 native77.458s, ordered1/1,4 direct worker executions/32 callbacks, cold PID3771→3797 and bilingual Maestro39s/4 originals prove all21 journals/full fingerprint unchanged. No production change;190JVM/consumer evidence reused exact CARD03 scope. Original compile failure is retained; every independent gate stays open and published TEST24 is unchanged.

Following [LINK-02 bounded acceptance](LINK02_EVIDENCE.md), the register has43 scoped verified/85 unfinished tickets; LINK-03 is sole active, followed by PERM-01/PERM-02. All128 identities/criteria, prior42 verified objects and9 blockers are preserved. Final89 native83.449s, three ordered1/1, English Maestro32s/Arabic65s and8 inspected originals prove all21 journals/accounts/sources/other documents preserved through undo/relink, with0new journals. Final162s build executes35 app JVM and retains155 unchanged core results; lint0errors24warnings. Consumer packaging stays below150MB; no owner-signed25/tag/release. Red/compile/boot refusals remain retained; shared UX/L10N/NLU/PERF and independent gates stay open.

Following [LINK-03 bounded acceptance](LINK03_EVENTS.md), the register has44 scoped verified/84 unfinished tickets; PERM-01 is sole active, followed by PERM-02/PERM-03. All128 identities/criteria, prior43 verified objects and9 blockers preserved. Current92native89.623s,three ordered1/1,Maestro7/52/9s and6 inspected originals prove all21 originals plus one3minor actual expense and zero money from linking. Duplicate red and controller/host refusals remain;170s build executes35 app JVM with155 unchanged core reports,lint0errors24warnings. Consumer packaging below150MB; signed/minified/update/recovery and all independent gates open. Published owner TEST24 unchanged.

Following [PERM-01 bounded acceptance](PERM01_FIRST_RUN.md), the register has45 scoped verified/83 unfinished tickets; PERM-02 is sole active, followed by PERM-03/PERM-04. All128 identities/criteria, prior44 verified objects and9 blockers preserved. Three fresh API36 synthetic AVDs pass3native invocations/10Maestro phases, actual ordered grants,48dp actions/rotation/cold persistence and explicit reopen/Continue process recovery. Five accepted system originals plus one failed original inspected; automatic-resume21s ERROR and host refusals retained. No production/new APK change: exact LINK03 binary/consumer scope remains. Full UI/physical installer and independent gates stay open; owner TEST24 unchanged.

Following [PERM-02 bounded acceptance](PERM02_DENIAL.md), the register has46 scoped verified/82 unfinished tickets; PERM-03 is sole active, then PERM-04. All128 identities/criteria,prior45 verified objects and9 blockers preserved. Two exact native1/1 and five main Maestro29/13/10/59/32s plus18s fixture restoration pass. Fourteen originals inspected,one privacy-black; three GUI errors and host refusals stay failed. Actual Settings denied/grant return,all4origin tabs/recreation,Arabic/light refusal and offline manual175minor balance checked. Whole-wallet/cold persistence/revocation,full UI/accessibility and independent gates remain open. No production/APK change; consumer packaging retains exact LINK03 scope;owner TEST24 unchanged.


Following [PERM-03 bounded acceptance](PERM03_LIFECYCLE.md), the register has47 scoped verified/81unfinished tickets;PERM-04 is sole active,then UX-01. All128 identities/criteria,prior46 verified objects and9 external blockers remain intact. Actual one-time expiry/retry,all9 capture revocation cells,current first-run/refusal/origin regressions and native SMS/provider regrant recovery pass.42native cases pass/2failures retained;45Maestro phases pass/2ERROR,including one excluded baseline5s. Seven originals inspected,one privacy-black. Production build173s has190JVM scope/0errors23warnings;two later test-only builds leave all3 production APKs byte-exact. Consumer packaging remains below150MB. Emulator fatal/data recovery and host refusals remain separate;owner-signed25/final gates remain open,TEST24 unchanged.


Following [PERM-04 bounded acceptance](PERM04_SETUP.md),the register has48 scoped verified/80 unfinished tickets;UX-01 is sole active. All128 identities/criteria,prior47 verified objects and9 blockers remain intact. Five whole features have every ticket verified within their stated scopes;22 remain not done. BUILD06 native46/46 plus readback1/1,final denied-access Maestro8/15s and privacy9s preserve one1234minorEUR opening,Arabic/UTC and exact seed rows. BUILD04 fresh setup/first-run remains separately scoped.193 JVM scope,lint0errors23warnings and consumer packaging below150MB;incomplete25/45,readback0/1,three MaestroERRORs and host refusals retained. UX01 begins with shared Done/nested-dialog IME refocus;all independent final gates stay open,TEST24 unchanged.

UX-01 shared focus check accepted within API36/x86 debug/4KB scope:normal and140%5/5 each,40 mode/action cells,Arabic nested-editor Maestro81s,ordered prepare/readback1/1 each and13 original screenshots inspected. Entire wallet fingerprint unchanged,all4optional permissions denied,protected MainActivity,font1.0 restored and zero crash buffer. BUILD05 183s,38app JVM executed plus155unchanged core reports,lint0errors23warnings,consumer137775277/138959676B;37bundled/native inputs perABI byte-exact,11ELF/ABI and ZIP16KB pass. Refined red0/3,unsuccessful Choice branch2/3 and two4/5 runs retained;normal04 Compose idle timeout remains unexplained. Only the measured shared focus fix is retained. Full UX-01 page/state/200%/accessibility and all independent release gates remain open;owner TEST24 unchanged. Evidence: [acceptance](evidence/ux01-focus/acceptance-01.json),[details](UX01_FOCUS.md).

UX-01 page checkpoint07 keeps the same128criteria,48scoped verified/80unfinished/9blocked and sole active UX-01. The next work is remaining native captures,then required dialogs/states;UX-02/03/04 follow in the existing ordered register. Shorter Category and both chart bounds have bounded measured evidence,not whole-ticket acceptance. Current348 originals and94 inspected historical/current references are bound in [checkpoint07](evidence/ux01-survey/checkpoint-07.json);all other ticket objects and verified scopes remain unchanged. No tag,owner-signed25 or release is created.


UX-01 date check accepts only localized History/details timestamps in the saved home timezone. Native normal/200% each1/1 (16mode/page cells),actual-app Maestro20s and18inspected originals pass with full native wallet fingerprints unchanged. BUILD04 163s has195JVM report scope (40app executed in green03,155core unchanged;both nowUP-TO-DATE),lint0errors23warnings,debug/test/R8 compile and unsigned consumer137775277/138959676B. All37bundled/native inputs perABI match survey07;11ELF/ABI and ZIP16KB pass. Initial JUnit setup failure and real baseline failure retained. All249distinct current main-route originals are now inspected,covering348captures by hash;293historical/current references. Full editor/state/contrast/accessibility and independent release gates remain open;48scoped verified/80unfinished/9blocked and sole active UX-01 unchanged. No owner-signed25/tag/release. [Date scope](UX01_DATES.md),[acceptance](evidence/ux01-dates/acceptance-01.json),[capture review](evidence/ux01-survey/visual-review-05.json).


UX-01 transaction amount check accepts the one-line reuse of existing Arabic guidance. Unit/native baseline failures retained;unchanged native oracle normal/200%1/1 each in15.679/19.335s,8language/theme cells,24state captures and actual bilingual Maestro64s pass. All27current originals plus one failed baseline inspected;native complete wallet fingerprints unchanged. BUILD03 158s has196JVM report scope (41app executed in green02,155core unchanged;both nowUP-TO-DATE),lint0errors23warnings,debug/test/R8 compile and unsigned consumer137775277/138959676B.37bundled/native inputs perABI unchanged,11ELF/ABI and ZIP16KB pass. At200%,shared selector word splitting is next;duplicate global/inline feedback,other editors/states and full accessibility remain open. Register128/48scoped verified/80unfinished/9blocked and sole active UX-01 unchanged. No owner-signed25/tag/release;TEST24 unchanged. [Editor scope](UX01_EDITORS.md),[acceptance](evidence/ux01-editors/acceptance-01.json).


UX-E02 shared selector accepted within its normal/200% English/Arabic dark/light scope. Category2→1lines at200%,≥48dp targets; native selection/cancel1/1 each, later200%1/1, amount normal/200%1/1 each and shared focus200%5/5 pass. Actual-app Maestro56/52s,amount66s,report48s;45current and3failed/reference originals inspected. Full native wallet fingerprints unchanged. BUILD09 157s,196JVM report scope (41app executed in sizing08,155unchanged core),lint0errors23warnings,debug/test/R8 compile,consumer137775277/138959676B;37unchanged inputs/ABI,11ELF/ABI and ZIP16KB pass. Test11 adds explicit IME preconditions;product APKs unchanged. Original failures including unexplained Cancel09 remain. System keystore2 crash-buffer entry retained;16 available app exits are test force stops,not an empty buffer claim. UX-E03 duplicate feedback is next;UX-E04 long floating label and whole UX/accessibility/final gates remain open. Counts128/48scoped verified/80unfinished/9blocked unchanged. No owner-signed25/tag/release;TEST24 unchanged. [Details](UX01_CHOICE.md),[acceptance](evidence/ux01-editors/choice-acceptance-01.json).


UX-E03 bounded feedback acceptance:8current native cases pass (controls6/6 in186.310s;amount normal/200%1/1 in43.190/36.208s),including delayed Save after Cancel and frozen-clock pre-disposal.16category validation cells remain localized/inside-editor with unchanged data. Actual bilingual Maestro80s checks exactly one amount message,edit/Cancel and original35EGP;55current and2baseline originals inspected. Full native wallet fingerprints unchanged. BUILD19 195s executes41app JVM plus155unchanged core reports,zero failures/errors/skips,lint0errors23warnings,debug/test/R8 compile,consumer137775277/138959676B;37unchanged inputs/ABI,11ELF/ABI≥16384 and ZIP16KB pass. Rejected baseline/candidates and3host disk-full starts retained;345closed Gradle logs preserved onD,temporary junction rolled back,C still critically full. Current crash entry is keystore2;available app exits15test stops/1package update,not empty-buffer acceptance. Recreated CSV/unlink failures reviewed in source only. UX-E04 long floating labels is next after host capacity recovery;whole UX/accessibility and independent release gates remain open.128tickets/48scoped verified/80unfinished/9blocked unchanged. No owner-signed25/tag/release;TEST24 unchanged. [Details](UX01_FEEDBACK.md),[acceptance](evidence/ux01-editors/feedback-acceptance-01.json).


Host capacity recovery after UX-E03 preserves the stopped SaldoVault_QA_API35 AVD onD:all24files/4399546821logical bytes hash-match,and Android avdmanager recognizes its updated absolute index. C recovers4326395904bytes;running UX18576 stays at its existingDpath. Original index/complete manifest remain outside Git;the committed hash manifest and [receipt](evidence/host-capacity/avd-relocation-01.json) preserve verification. Old AVD was not booted and no runtime acceptance transfers. No app data reset,signing change or APK change. UX-E04 is eligible to continue;128criteria/statuses unchanged.


UX-E04 bounded amount-label acceptance: one product label shortened while preserving currency/font scaling. Normal/200% native1/1 each in44.236/34.200s across four modes; English focused label2→1lines/106→53px. Final oracle checks complete text/noellipsis/glyph extent/visible node; paragraph-space and RTL-origin false positives retained. Actual bilingual Maestro78s passes;27current and3reference originals inspected;full native wallet fingerprints unchanged. BUILD26 139s,196JVM report scope(41app executed green24,155unchanged core),zero failures/errors/skips;lint27 zero errors23warnings,debug/test/R8 compile,consumer137775277/138959676B,37unchanged inputs/ABI,11ELF/ABI≥16384 and ZIP16KB pass. Exact installed product26/test27 pinned. Old keystore2 entry retained;available app exits15test stops/1package update. Whole UX-01/accessibility and all independent final gates remain open. Next UX-E05: diary editor empty/mixed draft/keyboard/Cancel audit.128tickets/48scoped verified/80unfinished/9blocked unchanged. No owner-signed25/tag/release;TEST24 unchanged. [Details](UX01_LABELS.md),[acceptance](evidence/ux01-editors/label-acceptance-01.json).


UX-E05 bounded diary guidance/draft acceptance: one product line shortens guidance/reduces only minimum lines5→3;long drafts still grow. Unchanged test APK rejects old clipped caption0/1 in12.844s;current normal/200%1/1 in42.927/46.038s across four modes,full native wallet fingerprints unchanged. English200%guidance154/280→112/112visible pixels;focused field332→236px. Actual bilingual-interface Maestro86s passes typing/Cancel/original35EGP;26current+5reference originals inspected. BUILD30 148s executes41app JVM/reuses155core reports,zero failures/errors/skips,lint0errors23warnings,debug/test/R8 compile,consumer137775277/138959676B;37unchanged bundled/native inputs/ABI,11ELF/ABI≥16384,ZIP16KB pass. Initial asset guard includes2generated dexopt profiles and is retained/corrected. Postflight all4denied,font1/offline;old keystore2 entry retained,16available app exits are test stops. Large Arabic/dark Save at keyboard edge is UX-E06,not full action acceptance. All128criteria/statuses unchanged;whole UX-01/accessibility/speech/liveGoogle/final gates open. No owner-signed25/tag/release;TEST24 unchanged. [Details](UX01_DIARY.md),[acceptance](evidence/ux01-editors/diary-acceptance-01.json).


UX-E06 bounded diary action/IME acceptance needs no product change. Test33 normal/200%1/1 each in43.598/48.912s verifies16full clickable action bounds across8cells,all above keyboard and identical before/after capture;full native fingerprints unchanged. Observed gaps27–32/8–18px. Actual200% bilingual-interface Maestro95s passes;8current native keyboard+2Maestro originals inspected. Lookup31failure and32geometry/frame mismatch/source retained;native-idle and pre/post bounds resolve current captures. Test-only23s build;lintDebug51s passes unchanged0errors23warnings report;product/static/JVM identities remain BUILD30. Postflight font1/all4denied/offline,exact product30/test33 hashes;old keystore2 entry/16test stops retained. Next UX-E07 transfer editor states. All128statuses/criteria unchanged;whole UX-01/other dialogs/accessibility/speech/ARM/liveGoogle/release gates open. No owner-signed25/tag/release. [Details](UX01_ACTIONS.md),[acceptance](evidence/ux01-editors/actions-acceptance-01.json).


UX-E07 accepts only transfer label/draft readability. The large debit label improves from two lines/106px to one line/53px; all currencies and fee-in-total meaning remain explicit, with money callbacks unchanged. Product35 passes native200% test36 (1/1,55.123s) and normal test37 (1/1,244.936s),24 complete label observations and unchanged native wallet fingerprints. Actual bilingual Maestro passes normal/200% in306/263s;40 current originals and one baseline reference inspected. Normal36 absent-keyboard failure,236.546s,remains retained with source/partial captures;native idle after Done passes current controls without a product keyboard fix or established original cause. Partial lab action frames remain UX-E08. BUILD35 152s executes41 app JVM cases/reuses155 core reports,zero failures/errors/skips;lint0 errors23 warnings,debug/test/R8 compile,consumer137775277/138959676B,37 unchanged inputs/ABI,11ELF/ABI≥16384 and ZIP16KB pass. Final test37 compiles24s;exact product/test hashes and postflight font1/all4denied/offline pinned. Old keystore2 entry and15 test stops/1package update retained. All128 criteria/statuses unchanged. Whole UX-01/accessibility/ARM/speech/liveGoogle/final gates open;no signed25/tag/release. [Details](UX01_TRANSFER.md),[acceptance](evidence/ux01-editors/transfer-acceptance-01.json).


UX-E08 bounded shared editor acceptance on unpublished development25: BUILD46 removes only the shared floating-dialog fitting override.15 selected native checks and two actual Maestro flows pass,with117 inspected originals and64 full actions/32 keyboard states above the IME.41 app JVM execute,155 unchanged core reports are reused;lint0errors23warnings;debug/test/R8 compile. Consumer ARM/x86 remain137775277/138959676B,with bundled/native inputs unchanged and ELF/ZIP16KB checks passing. Exact product46/test49 hashes,font1.0,all4 optional grants denied/offline and16 USER REQUESTED exits are verified. The135-byte old keystore2 buffer and host parser refusal remain classified;the earlier84.924s screenshot timeout stays unexplained/open. Other editor states,whole UX-01 and independent final gates remain open;next is UX-E09 account-editor states. No owner-signed25/tag/release. See [shared editor evidence](UX01_SHARED_ACTIONS.md) and [acceptance](evidence/ux01-editors/shared-actions-acceptance49.json).


UX-E19 has bounded corrupt-image feedback acceptance on273/276;see [evidence](UX01_PHOTO_INVALID.md). UX-01 remains the only active canonical ticket,and UX-E20 valid-image preview/cancellation cleanup is the selected next small check. All128 ticket identities/criteria/order/statuses and9 blockers remain unchanged;48 scoped verified/80 unfinished.


UX-E20 retains the measured cancellation fix on BUILD298/test300: encrypted saveable image draft and atomic category/image Save. Native301/302/303/304 pass6 cases;26 selected originals reviewed of88 retained. Maestro305/306/307 assertions report SUCCESS106/149/111s, but Android records a5002ms chooser-return FocusEvent ANR during200%306. Clean GUI runtime acceptance remains OPEN;UX-E21 diagnoses it before valid UI Save/reopen.49app JVM executed297/reused298+155unchanged core=204reports;lint0errors13warnings;consumer137775277/138959676B and bundled/ELF/ZIP16KB checks pass.308d pins identities/font1/denied/offline while recording ANR. Red/failure/recovery evidence retained,including unavailable original pre290 appearance timestamps. No owner25/tag/release. See [scope](UX01_PHOTO_VALID.md).


UX-E21 investigation313 retains the real 5002ms chooser-return ANR from306. The main thread waits on HardwareRenderer and RenderThread on emulator EGL surface creation. Same unchanged298/300 and same bilingual200% Maestro flow312 pass126s with zero new am_anr events;the original event remains retained. Two preview originals inspected of8. Host sample shows about16GiB free RAM and1.55GiB/16GiB GPU use;it is not a measurement of the original failure. Exact companion inventory identifies the headless emulator with -gpu host;the initial non-headless-name probe returned null. Official graphics docs and installed help do not support reviving deprecated ANGLE modes. Historical Vulkan65 remains incomplete. No rendering/app/dependency/model change or improvement claim. Root cause and clean long-run acceptance remain OPEN. UX-E22 valid Save/reopen is the next eligible small check within the same canonical UX-01;graphics diagnosis remains on its gap list. See evidence/ux01-editors/photo-return-anr-investigation313.json.


UX-E22 accepts bounded existing-category image Save/reopen on unchanged298/test324: native normal/200% pass105.537/99.97 seconds across four modes; Maestro passes103/105 seconds with two actual Saves and independent exact-wallet restoration per flow. Seven selected native cases pass;16 selected originals inspected of52. Offscreen-target failures318/320 and cleanup red323 remain retained; cleanup green325 passes after owned restoration commits before its separate fingerprint guard. Current postflight333 records no new ANR, while original306 and historical findings remain open. Static/JVM/consumer packaging retain exact298 scope; no product/model/dependency/signing change. UX-E23 oversized-image rejection is next. See [scope](UX01_PHOTO_SAVE.md).


UX-E24 has bounded Records visual acceptance on product355/test359: native normal/200% pass32.95/32.003s across four modes; Maestro passes133/137s for bilingual period/month/search journeys.49 fresh app JVM tests,155 unchanged cached core reports,lint0errors/13warnings; unsigned ARM/x86 consumers137,775,277/138,959,676B,37 matching bundled/native inputs per ABI,11 ELF libraries and ZIP16KB checks pass. Eight before and16 selected current originals reviewed of16/32 retained. Current covered event window has no new app ANR; original306 remains open. Measurement failures352/354/356 are retained. E23 rejection has separate exact298/338 acceptance365, including full-buffer qualification after failed344. Next is UX-E25 Calendar weekday/selected-date clarity; whole UX and final release stay open. See [Records scope](UX01_RECORDS_DESIGN.md) and [oversized scope](UX01_PHOTO_OVERSIZED.md).


UX-E25 Calendar clarity has bounded374 acceptance: native200%/normal33.229/35.202s across four modes, Records regression31.686s, Maestro normal85s/200%89s.24 selected originals reviewed of36, plus12 separate regression originals retained. Missing-heading baseline371 and fragmented-Arabic373 failures remain. Native narrow Arabic weekday labels keep full accessible names/dates and unchanged font scaling.49 fresh app JVM tests,155 unchanged cached core reports,lint0errors/13warnings; unsigned ARM/x86137,791,661/138,976,060B,37 unchanged bundled/native inputs,11 ELF/ABI and ZIP16KB pass. Covered current event window has no new app ANR; original306 and full UX/final gates remain open. Next: UX-E26 Accounts visual hierarchy. See [Calendar scope](UX01_CALENDAR_DESIGN.md).


UX-E26 Accounts has bounded product387/test389 acceptance: native200%/normal44.832/47.161s across four modes, bilingual Maestro147s at each font scale, and four-tab navigation58s at200%. Balances have stronger hierarchy, actions group, partial totals identify missing currencies, and cached valuations show a localized rate date/stale warning. Synthetic fresh/stale fixtures check5965EGP while preserving100EUR, then restore the complete original wallet.24 selected current originals reviewed of40;4 before of16.49 fresh app JVM cases,155 unchanged cached core reports,lint0errors/13warnings; unsigned ARM/x86137,791,661/138,976,060B,37 unchanged bundled/native inputs,11 ELF/ABI and ZIP16KB pass. Covered event window398b has zero new app ANRs; original306 stays open. Oracle393 and parser398 failures remain retained. Whole UX/final gates remain open. Next: UX-E27 Statistics visual hierarchy. See [Accounts scope](UX01_ACCOUNTS_DESIGN.md).


UX-F05 accepts the account-detail and focused rename changes within development25 API36/x86_64/4KB SwiftShader scope.42 native cases, both four-mode TalkBack scales, bilingual GUI126/130s and exact prepare/readback guards pass;44 selected originals reviewed.205 JVM reports,lint0errors13warnings and unsigned consumer packaging pass. The original framework/default-display crash and failed geometry candidates remain retained; same-AVD cold boot preserves the original wallet. ACC-01–03 and sole active UX-01 remain unchanged; independent release gates stay open. See [scope](UX_F05_ACCOUNTS.md) and [acceptance](evidence/ux-f05-accounts/acceptance.json).

UX-F07 has bounded combined-main acceptance on build52/test53, source e050de6a, after ledger c71965de and accounts 9c1ab001 integration. Native55 passes82 regression cases plus11 each at200%, compact140% and actual1200x540 landscape. Actual reader56 passes eight language/theme/font modes in184.452/148.333s with390 real shortcuts, including rename Cancel/focus return and allocation review/Cancel. Read-only bilingual Maestro57 passes71/78s; final58 verifies exact original financial rows and retained allocation history. Eight selected current originals reviewed.50 app JVM cases execute;155 unchanged core reports are reused;lint0errors13warnings. Unsigned ARM/x86 consumers137808725/138993124B, bundled hashes and ELF/ZIP16KB alignment pass packaging only. Runner54 count refusal and other historical failures remain retained. Physical/ARM/16KB-kernel, owner signing/minified runtime/update/recovery, acoustic speech/live services and whole-app gates stay open. See [credit scope](UX_F07_CREDIT.md) and [current acceptance](evidence/ux-f07-credit/acceptance-final-58.json).


UX-F08 has bounded evidence/duplicate design acceptance. Original source and multi-event excerpt, bounded match explanation, explicit link/separate consent and reversible unlink pass native normal89/89,200%7/7,compact2/2 and landscape2/2 on production20. Real TalkBack passes eight modes with612 actual requests. Integrated22 adds the real four-mode persisted-data journey, enlarged/landscape confirmation, two first-launch cases, bilingual Maestro135/156s, cold-wallet preservation and secure-window checks.51 fresh app JVM cases,155 unchanged core reports and lint0errors15warnings qualify their stated scope. Independent reviews have no actionable P1/P2 findings. Credit timeout and failed controls remain retained. Physical/ARM, acoustic/live services, signing/minified update/recovery and whole-app release remain open; published24 is unchanged. See [F08 scope](UX_F08_EVIDENCE.md) and [acceptance](evidence/ux-f08-evidence/acceptance.json).


UX-F17 root integration17 closes the additional merge step on BUILD12: reviewed budget callers and root F03/Statistics/F18 behavior compile together.239 fresh JVM tests and lint0errors/28warnings pass. The guarded API36/x86_64 matrix passes20 native cases across16 invocations: five isolated encrypted-budget tests, six normal/200% copied-goal/history tests and nine full-wallet captures. All nine7165-byte original wallet packets are byte-identical; all305 local/installed bindings, original OS, three positive-main database listings and78 complete inactivity originals verify. Independent source/controller/runtime reviews pass. Historical owner budget UI/reader/Maestro evidence retains its own pinned scope; this combined minimum does not repeat those flows. Unchanged extreme200% history date/amount abutment and per-text scroll captures remain explicit; no whole-row-at-once or final-release claim. Failed04 namespace attempt and separate recovery remain retained. See [integration acceptance17](evidence/compact-native/f17-integration-acceptance17.json).


WEALTH-01 Task1 has bounded BUILD12 native More baseline acceptance on 30 October 2026: two strict read-only wallet cases, one OS-routed Records-to-More tap and three original frames pass independent review. Thirteen labels are observed; Settings remains below the initial viewport. All 305 local/installed bindings, original raw wallet rows and timestamps, captured OS, positive main DB/file set and seven naturally completed owned clients verify. The failed05 launcher-header attempt and all rejected producer controls remain retained. This accepts the baseline only; manual valuation domain/restore/editors/range handling, WEALTH-02, PLAN-01, UX-F19 changed-surface verification and final release remain unfinished. See [baseline acceptance06](evidence/compact-native/f19-baseline-acceptance06.json).


Main8ae2acf integration, 30 October 2026: both parallel historical progress records are retained. F16 acceptance keeps its original binary scope; the root BUILD12 More baseline keeps its separate scope. Shared runner reconciliation and fresh merged-source build verification remain pending. See [merge record](evidence/compact-native/f19-main08-doc-merge01.json).


30 October 2026, recurring-bills source integration: BUILD14 assembles both debug
ABIs and the native-test APK with zero lint errors,41 warnings and2 hints. The
13 additional warnings are dependency availability notices; the2 incoming editor
autoboxing hints remain recorded. All315 pinned files match. Fresh BUILD13 JVM
results cover178 core and73 app cases, with the app suite rerun successfully
in same-source BUILD14. SPEC02 and QUALITY02 approve the recurring reader
cleanup correction;17872 incoming raw-evidence Git objects remain exact.
This is source/build integration evidence, with no new emulator run or wealth
implementation acceptance. WEALTH-01 remains selected for core TDD; prior
BUILD12 More baseline and other native acceptances retain their own scopes.
See [build validation14](evidence/compact-native/f19-main08-build-validation14.json),
[lint delta14](evidence/compact-native/f19-main08-lint-delta14.json) and the
[reader adoption02](evidence/compact-native/f19-main08-reader-adoption02/adoption.json).


30 October 2026, WEALTH-01 core funding checkpoint:187 fresh core JVM cases
pass with zero failures/errors, retaining all178 prior cases and adding nine
guard/control cases. Independent SPEC and QUALITY approve the two shared
predicates and five Ledger helper guards; the prior seven assertion failures
are retained. Reporting enumeration, exact posting arithmetic and archived
ordinary reversals stay covered. Only the funding-helper portion of Task2 is
accepted. Valuation/event lifecycle, ownership/restore, app callers, oversized
totals and native editors remain unfinished. No APK or emulator qualification
follows from this source/JVM checkpoint. See
[guard acceptance02](evidence/compact-native/f19-wealth01-guard-acceptance02.json).


30 October 2026, WEALTH-01 scalar journal checkpoint:198 fresh core JVM
cases pass with zero failures/errors, preserving all187 prior cases and adding
11 exact numerical/metadata tests. Independent SPEC and QUALITY approve the
internal recognition/revaluation builder; both genuine assertion RED runs remain
retained. The builder posts exact value differences against valuation EQUITY,
returns no journal for unchanged nonnegative values and rejects negative values.
Public event lifecycle, disposal/undo, ownership/restore, real callers and native
editors remain unfinished. No APK, device or full-ticket acceptance follows.
See [scalar acceptance01](evidence/compact-native/f19-wealth01-recognition-acceptance01.json).


30 October 2026, WEALTH-01 Task2 core acceptance:224 fresh core JVM cases
pass with zero failures/errors/skips across60 unchanged source/Gradle inputs.
All198 prior case identities remain;26 lifecycle cases now exercise normalized
fields, retries/revisions, equity valuation, disposal/latest-active undo, receipt
consent/history, multi-holding ownership and per-account ranges. Fresh SPEC and
QUALITY approve the exact adopted source, with the scalar builder reused.
No unimplemented core placeholders remain. This closes only pure-core Task2.
Strict JSON and immutable stored-header checks, posting/transaction rollback,
encrypted persistence/restore, real callers, range UI and native editors/emulator
qualification remain open. There is no app, native or full-ticket acceptance.
See [core acceptance01](evidence/compact-native/f19-wealth01-core-acceptance01.json).


30 October 2026, root F27/main integration: incoming PR9 reports/local-backup/
interrupted-job/schedule/visual-index/delivery acceptances retain their owner
build scopes. Root F18 and original-wallet integrations retain their own scopes.
WEALTH-01 pure-core Task2 passes224 cases; persistence, native editors and the
whole-screen matrix remain unfinished authorized work. The real-user EN/AR
study remains an external gate. Current merged app build/native qualification
is pending; historical owner dependency lists do not supersede this selection.


30 October 2026, Root F27/main build checkpoint: BUILD15 app/test assembly,
297 fresh JVM cases (224core,73app) and lint0errors44warnings2hints pass with325
unchanged pinned inputs. Source SPEC/QUALITY pass;7132 incoming changed raw
evidence paths retain exact staged Git objects. Added lint notices are two KTX
suggestions and the guarded native accessibility-focus return, retained in its
reviewed owner scope. This verifies the combined build, without new emulator/
reader or full-ticket acceptance. WEALTH-01 Task3 next targets actual Android
JSON type coercion, strict persistence/restore and atomic posting ownership.
See [build validation15](evidence/compact-native/f19-main09-build-validation15.json)
and [lint scope](evidence/compact-native/f19-main09-lint-review15.json).


30 October 2026, WEALTH-01 JSON test build checkpoint: BUILD16 assembles12
read-only native JSON-type cases and passes lint0errors44warnings2hints. All326
pinned inputs match; both production APKs remain byte-identical to BUILD15.
The test APK is preserved with its own checksum. No JSON emulator run or
production persistence change has occurred at this checkpoint. Native RED,
strict restore/atomic ownership, callers, oversized totals and editors remain
unfinished; all ticket objects and prior scoped acceptances remain unchanged.
See [build validation16](evidence/compact-native/f19-wealth01-json-build-validation16.json).


30 October 2026, Root guarded BUILD15/16 installation: independent SPEC and
QUALITY approve the exact installer. Three native read-only wallet captures
preserve all7165 original bytes and parsed rows/timestamps. Root rehashes126
outputs; all326 source bindings, actual installed APK hashes/bytes,21 original-OS
admissions and the positive main database file set verify. All793 owned SDK
clients complete naturally. This is installation acceptance only; the12 JSON
cases remain unexecuted pending corrected historical-OS admission review.
The independent drift finding and earlier offline checker refusals remain
retained. No financial replay, OS/font write or ticket closure follows.
See [Root readback02](evidence/compact-native/f19-install16-root-readback02.json).


30 October 2026, observed native JSON RED on BUILD16: all12 cases complete,
with8 assertion failures and4 valid-value/Boolean controls passing. The failures
reproduce fractional, floating, numeric-string and oversized money/time coercion.
Two whole original7165-byte wallets, all326 source/328 paired bindings, the
positive main DB files and full original OS remain unchanged. All525 owned SDK
clients complete naturally; no extra failure protocol is present. Independent
runtime review and the minimal integer-reader fix remain pending. Oversized
negative wire bounds require GREEN. The existing onboarding preference commit
and wallet exports are within harness scope; no all-app-files equality is claimed.
No production fix, persistence acceptance or ticket closure follows.
See [native RED readback](evidence/compact-native/f19-wealth01-json-red16-root-readback01.json).


30 October 2026, journal integer-reader adoption: independent runtime review
accepts the bounded native JSON12 RED. Source SPEC and QUALITY approve only
readEntry at/minor replacements and a private Int/Long-only helper; all other325
source inputs remain unchanged. Root adopts exact candidate f1018e03 and starts
BUILD17 app JVM tests, both ABI/native-test assembly and lint against326 frozen
inputs. Build results and native GREEN remain pending; strict FX/restore types,
atomic manual-event persistence and all subsequent feature work remain open.
See [RED acceptance16](evidence/compact-native/f19-wealth01-json-red-acceptance16.json)
and [adoption](evidence/compact-native/f19-wealth01-integer-fix-adoption01/adoption.json).


30 October 2026, BUILD17 integer-reader build checkpoint:73 fresh app JVM
cases pass with zero failures/errors/skips and exactly the prior73 identities.
Both debug ABIs, the native-test APK and lint0errors44warnings2hints pass. All326
inputs match, with only the reviewed decoder delta from BUILD16. The224 core
results remain reused BUILD15 evidence with all60 inputs unchanged. All three
APKs are preserved; test bytes equal BUILD16, while production hashes change.
Guarded production-only installation and native JSON12 GREEN remain pending.
This does not close strict FX/restore, ownership, caller, range or editor work.
See [build validation17](evidence/compact-native/f19-wealth01-json-build-validation17.json).


30 October 2026, bounded journal integer-reader acceptance17: all12 actual
Android cases pass after the retained eight-failure/four-control RED. Both
oversized wire bounds and full valid Int/Long limits are covered by unchanged
tests. Fresh source SPEC/QUALITY and independent runtime review verify the
minimal decoder change,326 source/328 paired inputs, original financial wallet,
OS and positive main database set, and naturally completed SDK clients. Fresh
app73 JVM tests and lint0errors44warnings2hints pass; core224 remains reused
BUILD15 evidence with all60 inputs unchanged. Only WEALTH-01's supporting
note/evidence changes; all155 ticket and319 step statuses stay unchanged.
Strict FX/reference/restore field types, atomic owner persistence and subsequent
caller/range/editor work remain open. No full restore, ticket or release claim.
See [integer acceptance17](evidence/compact-native/f19-wealth01-json-integer-acceptance17.json)
and [runtime review17](evidence/compact-native/f19-wealth01-json-runtime-review17.json).


30 October 2026, journal checkpoint follow-up: commit736476fc7 retains the
actual12-case RED/GREEN evidence. Source inspection found two oversized-wire
tests construct JSONObject inside the expected-exception block. Their results
do not independently establish decoder-origin refusal for each bound. Move
parsing outside that block and rerun corrected12 alongside new restore11 and
FX/reference8 tests before crediting that stronger oracle. All broader WEALTH-01
work and existing ticket statuses remain open. See [oracle follow-up45](evidence/compact-native/f19-json-integer-oracle-followup45.json).


30 October 2026, next strict boundary scope: frozen v05 has33 methods
(corrected journal12, isolated restore11, FX/reference10). SPEC02 approves
source specification only, with no findings. Independent QUALITY, compilation,
actual native baseline and complete GREEN loop coverage remain pending.
Production remains the committed BUILD17 decoder; no ticket status changes.


30 October 2026, strict33 source adoption18: SPEC02 and independent QUALITY
accept the three test-only files by inspection.39 reviewed inputs are archived.
BUILD18 test compilation/lint is active with328 pinned inputs; production is
unchanged BUILD17. App73/core224 JVM evidence is reused, not freshly executed.
Guarded test-only install and actual native33 baseline remain pending.


30 October 2026, BUILD18 passed in3m22s: strict33 tests compile, test lint
analysis completed, and all328 inputs remain exact. Production APKs equal
BUILD17 byte-for-byte; only the preserved test APK changed. Lint reports stay
0errors44warnings2hints; app73/core224 JVM results remain reused. Controller
acceptance, guarded test-only installation and actual native33 remain pending.


30 October 2026, BUILD18 native baseline is PARTIAL: corrected integer12
pass; Restore11 has6pass5assertion-failure status pairs, but whole-state equality
diagnostics truncate the65534-character final stream. Strict summary parsing
refuses acceptance; FX10 was never dispatched. Final2 original full wallets,
OS,3 known main DB files and616 naturally completed clients are unchanged.
Preserve this attempt. Keep identical full-state predicates with bounded failure
messages, review/compile BUILD19 and qualify new UUID-owned fixtures. No native33
acceptance, production trust-boundary fix or ticket closure is claimed.


30 October 2026: both source reviews accepted the exact two-line restore
diagnostic correction. Full comparisons and all 33 identities remain intact.
Only the Restore test changed; BUILD19 compilation/lint is active. Production
remains BUILD17. The partial BUILD18 evidence and native acceptance limits stay.


30 October 2026: BUILD19 compiled all 33 boundary tests and completed lint
in 2 minutes 57 seconds. All 328 inputs remain exact, with only the two-line
Restore test delta. Production APKs match BUILD17; the new test APK is retained.
Lint reports remain 0 errors, 44 warnings, 2 hints; app 73/core 224 JVM results
are reused. Controls passed SPEC; final QUALITY and full native baseline remain
pending. BUILD18 partial evidence remains retained and is not full acceptance.


30 October 2026: independent runtime review accepts the complete BUILD19 RED
baseline (33 methods: 21 pass, 12 genuine assertions). All terminal summaries,
original wallet/OS/UID/database-set guards and natural SDK closure pass. The
prior truncated BUILD18 attempt is retained. The reviewed two-file reader fix
is adopted; BUILD20 passes 73 fresh app JVM cases with exact prior identities,
both debug builds and current lint analysis (reports: 0 errors, 44 warnings,
2 hints). Core 224 remains reused with all 60 inputs unchanged; the test APK
is exactly BUILD19. Production-only installation and native 33 GREEN remain
pending. Only supporting evidence links change for WEALTH-01; all ticket and
step statuses, the original note and all other ticket objects remain intact.


30 October 2026, strict reader acceptance20: all33 unchanged Android cases
pass on BUILD20 after complete RED19 (21pass/12 genuine assertions).
Independent runtime review and Root rehash745 bindings; only two main
reader files differ. Production-only install and native execution preserve
full original wallet/OS/UID and known DB set, with natural client closure.
App73 JVM cases are fresh; core224 is reused with all60 inputs unchanged.
Lint analysis ran; report bytes remain0errors44warnings2hints. This accepts
strict journal/reference/FX/raw restore decoding only. Atomic manual-event
ownership, caller guards, range presentation and native editors remain
unfinished. All ticket and execution-step statuses remain unchanged.
See [acceptance20](evidence/compact-native/f19-wealth01-strict-acceptance20.json).


30 October 2026, persistence draft03: strict reader GREEN33 is committed as
d9d313af0. Root retained26 exact source-only members and verified17 current
preimages. The18 isolated tests and exact owning API/payload contract are in
SPEC review; QUALITY, compilation and native persistence remain pending.
No production owner or ticket status changes. See [retained draft03](evidence/compact-native/f19-wealth01-persistence-tdd03-source01/archive.json).


30 October 2026, persistence SPEC03 requests revision: add wrap-to-valid Long
range vectors, explicit-null/omitted/nested unknown-field cases, and narrow
portable equality to exclude only the exact new restoreEpoch row. Candidate03
and the review are retained; a new candidate is being prepared. No source
adoption, compilation, native persistence or status promotion. See [SPEC03](evidence/compact-native/f19-wealth01-persistence-tdd03-spec01/archive.json).
