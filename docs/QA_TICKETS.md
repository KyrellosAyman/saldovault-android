# Emulator QA tickets

Work one ticket at a time. Finish its stated acceptance checks before starting the next. Record new unrelated findings here rather than expanding the active fix. Data-loss/security failures block delivery. No physical-phone action or paid service is authorized.

The working source is development25/code25, schema1, pinned owner signer. Latest published TEST is development24, with all four actual download hashes verified. CLEAN-01I has bounded debug and signed24 emulator acceptance in DEV24_VALIDATION.md. CLEAN-01J has bounded debug25 failed-checkpoint cleanup acceptance, including30/30 upload contracts and native Maestro1/1; see DEV25_VALIDATION.md. All earlier results retain their exact version/source scope; final release is withheld.

## QA-01: Readable disabled controls

Status: accepted on candidate07/test14. Scope is disabled colors only, using the existing Material components. Enabled appearance, validation and action conditions stay unchanged.

Acceptance:
- Debug/test/minified build and relevant JVM/contrast checks succeed.
- Actual disabled Review confirmation is visible in English/Arabic, dark/light, at normal and140% fonts. Inspect eight targeted native images, without repeating the entire screen survey.
- Physical taps cannot post a provisional entry: entry count, account balance and provisional draft remain unchanged.
- Review the updated button callers and record the current application/test APK hashes.

Result: focused normal02 and enlarged01 each complete1/1 across four modes. All eight native images inspected; physical disabled taps preserve entry count, account balance and provisional state. Application/test hashes, build, caller review and original failed setup are recorded under evidence/dev16.

## QA-02: Signed APK smoke and test delivery

Status: accepted. Private TEST prerelease v0.1.0-dev.16 published and asset sizes/server SHA256 verified. Source tag8c19bc4dda67a9edaafc54a63066747ed6390a06; source and original failed evidence preserved.

Acceptance:
- Inspect package/version, pinned owner signer, bundled model hashes and native/ZIP alignment on the exact delivery APK.
- Run the selected current regression and visible financial journeys, checking exact balances and retained evidence. Keep failed/incomplete logs.
- On an isolated owner-signed emulator, update without uninstalling/clearing data, verify the synthetic975EUR wallet, and exercise supported encrypted restore. State same-install versus independent-key recovery separately.
- Exercise bundled offline speech on the current APK; do not treat English transcription as bilingual accuracy acceptance.
- Deliver the labelled TEST APK, SHA256, concise changes and exact test scope through the private repository/release. No final-release claim and no unrelated fixes added mid-ticket.

## QA-03: TalkBack keyboard input

Status: accepted for named-switch keyboard scope. Actual qwerty2 kernel input qualified; TalkBack03/04 each pass1/1 with eight genuine app-owned focus moves per mode and keyboard on/off in English/Arabic, dark/light. Maestro local settings journey passes1/1; four native images inspected. Production app unchanged. Exact identities, failures and limits: QA03_VALIDATION.md and evidence/qa03. Spoken pronunciation and full accessibility remain open.

Acceptance:
- Qualify actual emulator kernel input and its keylayout before using it.
- Observe genuine accessibility-focus movement to a named control, then keyboard on/off activation in both languages/themes.
- Preserve failures and distinguish keyboard behavior from spoken pronunciation/full accessibility acceptance.

## QA-04: One measured mixed-speech improvement

Status: bounded experiment completed and rejected; no improvement accepted. Current CPU six-clip baseline and byte-identical restoration each complete2/2 methods. Vulkan compiles but fails device creation with ErrorExtensionNotPresent, uses CPU fallback, then crashes before the second method completes. Experimental source reverted; published owner APK unchanged. Restored bundled English1/1 and Maestro four-mode settings1/1 pass. Exact evidence and limitations: QA04_EXPERIMENT.md and evidence/qa04. Recognition remains bundled, with no runtime download/paid service and published APK97.86MB. ARM64 Vulkan runtime remains unverified. GPU VRAM does not replace the Gradle JVM heap or Windows kernel RAM.

CPU ticket QA-04C1 is also complete and rejected: disabling flash attention leaves mixed word edits83/98 and read-Arabic24/69 unchanged, while nine-clip inference is1.349 times baseline. Both configurations collect nine outputs3/3 methods and bundled English1/1; original APK is restored and separately verified with another bundled English1/1. No production change retained. Fixed acceptance criteria, exact measurements and limitations: QA04_CPU.md and evidence/qa04-cpu. Overall mixed accuracy improvement remains open.

QA-04C2 compares the official MIT streaming Arabic32.35MB package with the current recognizer, using the same ten pinned offline emulator clips. Both runners complete1/1. Moonshine improves mixed word edits83→58/98 and read Arabic24→11/69, with total inference74.46→2.38s, but English regresses0→20/22. Reject it as the default replacement under the criteria fixed before inference. Trial dependency/test source removed; reproducible source/patch, raw results and build failures remain in QA04_MOONSHINE.md and evidence/qa04-moonshine. The existing97.86MB owner APK remains unchanged. No live streaming, financial-field or ARM acceptance is claimed.

QA-04C3 tests Moonshine Arabic plus32.15MB Whisper Tiny as an English recognizer/script-routing hint, on quiet-cut segments around2s. All three native runners complete1/1 with ten outputs each. Reject this fixed variant: mixed edits86/98 versus current83/98 and Moonshine58/98; read Arabic45/69 versus24/69 and11/69; English2/22 versus current0/22. Combined inference123.22s versus current76.97s also fails the ceiling. The101.21MB test harness bundles both models and runs offline, but no consumer size or accuracy acceptance follows. Trial build/test changes removed; current97.86MB owner APK unchanged. Exact results and limits: QA04_DUAL_SPEECH.md and evidence/qa04-dual. This does not rule out other measured two-model approaches.

Acceptance:
- Select pinned Arabic/English within-sentence samples before the experiment and preserve raw outputs.
- Compare one bounded change against the same baseline; report word errors, financial-field accuracy where references exist, and timing separately.
- Promote only a measured improvement without regressions; retain the current default if the experiment fails. Draft review stays mandatory. No100% or low-end-hardware performance promise.
- Natural financial accuracy and long-session/hardware gates remain open until their own evidence exists.

QA-04G1 is complete for initializer safety: the actual extension-refusal path now survives three CPU fallback/reopen cycles. Vulkan speech executes, but two repeated GPU comparisons increase mixed edits83→84/98; disabling flash attention increases them to87/98. Both variants are rejected despite faster execution. Only cached-device initialization/destruction safety is retained. Original debug APK restored with exact hash and three completed reopen cycles. Retained source debug/test/R8 release builds pass; unchanged JVM task reports total165 cases and lint has zero errors/24 warnings. See QA04_GPU_RECOVERY.md; no ARM, natural financial accuracy or production acceptance follows.

QA-04C4 completes and rejects the pinned Egyptian Arabic/English fine-tuned Small Q2_K variant. Both ten-clip collectors complete1/1. GPU mixed edits87/98, Arabic107/69 and English1/22 all regress versus current83/98,24/69,0/22; CPU also regresses and takes584.38s. GPU takes35.57s with actual graph receipts but fails quality. Original app/normal test package restored and bundled offline smoke passes1/1. No default model or consumer identity changes. Exact conversion, failures, results and limits: QA04_FINETUNED_SMALL.md.

QA-04C5 qualifies one whole-clip acoustic selector diagnostically: Base language detection routes Arabic to Moonshine and English to Base. Mixed edits83→58/98, read Arabic24→11/69 and English stays0/22. Final Vulkan trial takes2.591s versus fresh Base CPU81.266s; revised real-refusal CPU fallback repeats67.646/66.608s with identical outputs. Both file/asset reopen paths pass six cycles each on GPU and fallback. Retain only two CPU retry lines preserving the existing flash-attention setting; archive/remove the routing prototype pending a merged sub150MB consumer, exact-runtime array ownership correction and lifecycle tests. Retained debug/test/R8 build passes, unchanged JVM reports165 cases, lint0errors/24warnings, current bundled offline smoke1/1. See QA04_ACOUSTIC_ROUTING.md. No new owner APK or broader accuracy acceptance.

QA-04C6 confirms the actual0.1.5 JNI borrowed-PCM ownership defect on both packaged ABIs, and qualifies a narrow scoped-copy wrapper correction. Original common harness2/2 and candidate3/3 pass; all ten transcripts match exactly,2.855s versus2.893s, null/empty boundaries pass and128 measured invalid-handle calls stay below the fixed native-growth ceiling. Measured leak reduction is inconclusive because the original does not exhibit the predeclared growth. No production dependency/model change. Normal test restored, current bundled offline smoke1/1. See QA04_MOONSHINE_OWNERSHIP.md. Merged consumer size, lifecycle and long-session gates remain open.

QA-04C7 accepts the bounded bundled hybrid integration. Candidate02 is137.71MB ARM64/build-only and138.89MB x86/emulator-tested, with nine verified recognition payloads and no runtime download/paid service. Fixed ten-clip diagnostics improve mixed83→58/98 and read Arabic24→11/69 edits while preserving English0/22; actual GPU detection/inference2.618s and actual no-GPU CPU66.796s retain identical outputs. Native cancellation/reopen/shared-instance checks pass, with encrypted service pause/resume and exact ledger invariants. Current build14/test15 has165 JVM reports, lint0errors/24warnings, normal71/71, service/offline JNI3/3 and Maestro settings1/1 with four inspected modes. Native owner-signed x86 update/SAF mixed+English Resume and safety restore/abrupt QEMU restart preserve the975EUR wallet/records/tags. A real WAL/NORMAL durability gap is corrected and writer-transaction RED/GREEN proves FULL on existing/fresh production opens. The earlier candidate's empty-wallet restart observation remains causally unexplained; its evidence is retained. Earlier intermittent budget loading remains unresolved despite the latest passing case. See QA04_HYBRID_BUNDLED.md and DEV17_VALIDATION.md. This accepts the small integration ticket and test-delivery checks, not natural financial accuracy, process-death recovery, long sessions, ARM execution or production readiness.

## QA-05: Live Google Drive acceptance

Status: queued; owner-controlled OAuth registration/account access is an external prerequisite. No billing activation is authorized.

Acceptance:
- Register the stable Android package and pinned owner SHA1, with Drive API/consent configured and drive.file scope.
- Native Connect/account switch works, with useful localized failures.
- Create/reuse the app-marked SaldoVault folder; upload, download/hash-verify and restore the encrypted portable format.
- Keep only the newest three verified supported app backups after verification. Never delete unrelated, unknown-format, unverified or legacy-root files.
- Test interruption/revocation/failure paths; cross-process upload recovery and encrypted orphan cleanup remain blocked until implemented and tested.

## Other findings and release gates

The full product backlog remains in RELEASE_GATES.md and DEVICE_ACCEPTANCE.md. These tickets do not waive any mandatory final-release gate or claim every screen/state works. QA-06 below addresses the previously identified English-only CSV feedback. Arabic OS permission dialogs, print providers/large reports, realistic long recordings and physical ARM behavior are not closed by the current emulator surveys.

QA-04 found a separate Vulkan failure/reopen safety issue: the experimental x86 GPU initialization fails, CPU fallback completes one group, then a later model open/inference crashes. Diagnose the exact native cause and require unsupported-GPU refusal, repeated CPU inference and safe close without process death before promoting that path. ARM impact is unknown and must be tested independently. No unsupported GPU change was retained. Mixed financial recognition accuracy remains open.

## QA-04C8: Preserve speech interruption meaning across process restart

Status: accepted for the bounded startup classification fix. New-process RED/GREEN across four recording/processing and capture-warning fixtures preserves completed chunks, original encrypted audio, transcript prefix and exact ledger. Current18 normal71/71, Maestro/native UI and signed x86 update/offline diagnostic/safety restore pass independently. See QA04_PROCESS_RECOVERY.md and DEV18_VALIDATION.md. Models and recognition quality are unchanged; live-microphone process death, long sessions and ARM acceptance remain open.

## QA-06: Localized CSV feedback and reachable consent

Status: accepted for the bounded debug-emulator ticket. Final19 Arabic/light and English/dark native Maestro journeys pass1/1 each, with exact six-entry/balanced-account/source-key verifiers1/1. Both140% dialog checks pass; native labelled checked-state/bounds and English Tab/Space actions pass. Current normal71/71 and app JVM27/27 pass. Retained core142 reports are unchanged; lint0errors/24warnings, debug/test/R8 compile, owner certificate/model/native-payload and16KB checks pass independently. All owning/intermediate failures remain in evidence. See QA06_CSV.md and DEV19_VALIDATION.md. Owner-signed R8 execution is a separate QA-07 ticket; no natural speech-quality, full accessibility, live Drive or final-release acceptance follows.

## QA-07: Signed emulator update and recovery

Status: accepted for the bounded signed x86 emulator check. Fresh native encrypted safety archive, verified pinned18→19 install-r with UID10216/first-install retention and exact installed APK hash, native EN/AR header rejection, supported recovery and cold-launch975EUR/two original records/tags pass independently. No uninstall, data clear, real phone, billing or live-account action. ARM64 remains BUILD-ONLY. See QA07_SIGNED_UPDATE.md and DEV19_VALIDATION.md. This does not close independent-device recovery or the full production gates.

## QA-08: Keep one localized message dismissal action

Status: accepted for its bounded development20 emulator scope. Remove the redundant English-described icon and retain one localized48dp touch action with actual clearing. Clean normal72/72, explicit140%15/15 and offline bundled-English smoke1/1 pass. Both signed Maestro journeys and same-install recovery pass separately; ARM64 is BUILD-ONLY. Original category-save and intermittent budget failures remain findings. See QA08_SNACKBAR.md and DEV20_VALIDATION.md.

## QA-09: Recover interrupted Drive uploads

Status: QA-09A accepted for bounded development21 emulator checkpoint scope:14/14 focused, both deliberate restart phases1/1 and72/72 normal pass. JVM/lint/debug/test/R8 checks pass; DEV21_VALIDATION.md records exact identities. QA-09B1 manual cancellation is accepted for its bounded debug emulator scope:89/89 normal,140% controls1/1 and local Maestro1/1; QA09_BACKUP_CONTROLS.md records exact scope. B2 pending-copy controls are accepted only for bounded debug emulator scope:94/94 normal,140%1/1, native Maestro1/1; see QA09_PENDING_COPY.md. B3a queued disable passes controls4/4 and140%1/1; see QA09_SCHEDULE_STOP.md. B3b running-work guards pass focused 3/3 and normal 98/98; see QA09_SCHEDULE_GUARDS.md. B3c is accepted in bounded debug scope:7/7 focused,44/44 selected backup/restore,140%1/1, both native Maestro journeys1/1 and14 images inspected; see QA09_SCHEDULE_ORDER.md. C, CLEAN and JOB-01 remain unfinished. Small stages and acceptance are in QA09_UPLOAD_RECOVERY.md. Preserve encrypted upload bytes and sealed account-bound checkpoint across process restarts, validate the recovery secret before resume, use server-confirmed offsets and hash verification, and provide localized cancellation/restart controls. Test the actual restart/failure/privacy guards on synthetic emulators. This does not establish live OAuth/Drive acceptance.


## QA-09C1 snapshot retention,24 October2026

QA-09C1 is accepted only for source-green-01 debug scope: owning snapshot-order/malformed-date failures0/3 become3/3; current backup/restore47/47 in129.161s, native Maestro backup validation1/1 in49s and both EN/AR dark images inspected. Build4m49s executes27 app JVM tests, reuses142 core reports, lint0errors/24warnings and debug/test/R8 compile. Unsigned ARM/x86 sizes137,693,357/138,877,756bytes remain below150MB; installed hashes match. Original snapshot time now ranks resumed copies; malformed supplied dates abort all pruning. Remaining privacy/account guards, CLEAN-01, JOB-01, signed execution and live Google remain open. See QA09_SNAPSHOT_RETENTION.md and evidence/qa09-snapshot-retention.


## QA-09C2 wallet/audio guards,24 October2026

QA-09C2 is accepted only for source-green-02 debug scope: owning retention privacy0/2 and corrected-fixture worker0/1 failures become7/7 focused; current backup regression55/55 in149.320s; four-mode140% guidance1/1 in19.097s; native Maestro backup validation1/1 in54s. All10 current native images are inspected. Build4m7s executes27 app JVM tests and reuses142 unchanged core reports; lint0errors/24warnings; debug/test/R8 compile. Unsigned ARM/x86 sizes137,693,357/138,877,756bytes remain below150MB. Installed hashes match. Wallet/audio privacy is carried through upload/retention/discard and rechecked after blocking work; failed-request privacy routing preserves following scheduled work without stale status. Red02/03 context-fixture failures remain separate from the owning red04. C3 account binding, CLEAN-01, JOB-01, signed execution and live Google remain open. See QA09_PRIVACY_GUARDS.md and evidence/qa09-privacy-guards.


## QA-09C3a selected-account binding,24 October2026

Accepted only for source-green-02 debug emulator scope. Owning account-switch failures0/3 become7/7 focused on the first producer, but its broader61/62 run exposes an IO-thread UI emission. A standalone native thread contract reproduces0/1. The corrected source passes8/8 focused in6.741s,124/124 explicitly selected normal native cases in555.711s and four-mode140% guidance1/1 in16.436s. Native Maestro settings1/1 in41s and backup validation1/1 in51s pass; all14 current relevant images are inspected. Build4m51s executes27 app JVM cases and reuses142 unchanged core reports, lint0errors/24warnings; debug/test/R8 compile. Unsigned ARM/x86 sizes137,693,357/138,877,756bytes remain below150MB. Installed hashes match. Account-selection revisions invalidate stale A-to-B-to-A work and old schedules; authenticated identity is checked before ciphertext upload. UI publication returns to main while work stays on IO. C3b explicit Connect and bound list/restore, CLEAN-01, JOB-01, signed execution and live Google remain open. Category/budget cases pass here, but their original unexplained findings remain open. See QA09_ACCOUNT_BINDING.md and evidence/qa09-account-binding.


## QA-09C3b1 explicit Connect gate,24 October2026

Accepted only for source-green-02 debug emulator scope, with production APKs identical to full green01. Owning missing/malformed account worker failures0/2 become focused5/5 in54.970s; selected native backup66/66 in204.645s; four-mode140% cloud actions1/1 in51.316s; native Maestro Connect-required1/1 in58s. All10 current relevant images are inspected. Five cloud actions are touched in each mode, with rotation, valid masked recovery secret, misleading legacy connected flag and unchanged ledger. Workers make zero fake authorization calls without a valid selection, invalidate their generation and create no following work/status corruption. Existing audio-change following work remains covered. Full build4m56s executes27 app JVM cases and reuses142 core reports, lint0errors/24warnings; debug/test/R8 compile. Test-only fixture build56s preserves all three production APK hashes. Unsigned ARM/x86 sizes137,709,741/138,894,140bytes remain below150MB. Installed hashes match. C3b2 authenticated identity before folder calls and account-bound listing/restore, CLEAN-01, JOB-01, signed execution and live Google remain open. See QA09_CONNECT_GATE.md and evidence/qa09-connect-gate.


FX-03A, daily fallback cache: bounded verified on unpublished22 green02. Old worker2/3 becomes same native3/3; nine fixed UTC assertions, current75/75 and native Maestro1/1/four reviewed images pass. See FX03_CACHE.md and evidence/fx03-cache/acceptance-02.json. ParentFX-03 and all independent gates remain open; no liveprovider/reconnect claim.


CLEAN-01F is QA-only on the exact FX03A green02 outputs: real DocumentsUI cancellation1/1 in30s and complete fresh Downloads retry1/1 in46s. Both encrypted files authenticate with actual core and reject wrongsecret/corruption; first saved01 matches its active source, fresh02 preserves01. Five original cachefile hashes including4failed fixtures remain unchanged, with no portable staging BEFORE any newstartup. Current ordinarycallback sixcontrols1/1 in20.303s;4currentoriginals inspected. Initial extraBack cancellation failure47s and committed-output navigation failure35s remain failed. No app/test/APK change or rebuild. Independent source/evidence review no scopedP1/P2. CLEAN01_PICKER.md/acceptance-02.json pin EN/dark normalfont scope; fullactualjourney fingerprint/restore/AR/light/processdeath/storagefull/powerloss and parentCLEAN/final gates remain open.


## BKP-03A: Fresh local recovery and original PCM roundtrip

Accepted only for signed22 x86/API36/4KB English/dark/normal-font scope. A genuinely fresh offline AVD has no prior package; only APK and encrypted archives are transferred. Wrong secret/corruption preserve the empty destination; native restore recovers the known records/tags/icon/balance. Native re-export and actual core comparison require identical audio names/sizes/SHA256, one64000-byte PCM entry. Maestro103s/39s and actual cold restart pass. Three protected frames are excluded from content review. Parent BKP-03 remains open for Drive reauthorization, meaningful lock/schedule reset and broader image metadata. Actual playback and full ledger fingerprint are unverified. See DEV22_FRESH_RECOVERY.md.


## UX-01B: Separate Add from ledger actions

Accepted only for current debug23 scope. The existing toolbar Add replaces its floating overlay, preserving callback/localization/touch target. Same owning baseline0/1 in9.237s becomes1/1 at each actual100/140/200percent Android font:12mode rows zero overlap and48dp targets. Native action Maestro1/1 in244s covers English/dark and Arabic/light, with prepare/verifier1/1 and full wallet fingerprint preserved after exact owned appearance-row restoration. Settings-return after recreation passes1/1 across four tabs. All26 selected originals inspected. Source/APK hashes unchanged. Both initial Maestro/preservation fixture failures remain failed and source retained. See UX01B_LEDGER_ACTIONS.md. No signed23/ARM/full-accessibility acceptance.

## UX-01D: Return Quick entry Cancel to its original screen

Accepted only for debug23 bounded scope. Corrected owning baseline31.041s1/2 isolates eight failing recreated dismissals from four passing Save/source/minor-unit/no-entry controls. The same test bytes pass2/2 in33.364s after distinct callbacks. Maestro1/1 in176s, native prepare/verifier1/1 and full wallet fingerprint preserved after owned appearance-row restoration. Twenty selected originals inspected. Red01 fixture failures and both invalid initial evidence readbacks remain excluded; exact recovery1/1 and validated readback03 documented. See UX01D_QUICK_CANCEL.md. Owner-signed23/large-font/TalkBack/ARM and broader gates remain open.

## UX-01C: Keep large-font navigation labels readable

Accepted for bounded debug23 navigation scope. Same owning baseline0/1 with24 isolated-letter failures becomes1/1 at200% and1/1 at140%, plus normal4/4 regression. All192 full-label rows fit one line, centered and contained,48dp and selected correctly. Maestro fresh02 passes1/1 in55s at200%, all four tabs via ENdark/ARlight, with native prepare/verifier1/1 and exact full wallet preservation. Failed119s SystemUI ANR run retained; supported reboot preserves the wallet, underlying system cause unestablished.25 selected originals inspected, finalfont1.0. See UX01C_NAVIGATION.md. Spoken TalkBack/keyboard, owner-signed23/ARM and broader gates remain open.


## QA-09B-IME1A: Explicit keyboard interaction,24 October2026

Bounded debug23 test correction: controlled retained-focus clearance exercises existing failure capture1/1, physical tap recovery passes; owning/focused2/2 in50.171s, explicit context40/40 in365.050s, native bilingual Maestro1/1 in70s and guarded full-wallet verifier1/1.16 selected originals inspected, finalfont1.0. Production source/APKs unchanged; test-only build1m7s. Original39/40 cause remains unknown and parentQA-09B-IME1 remains open, separately fromUX-02. See [QA09B_IME_CONTROL.md](QA09B_IME_CONTROL.md) and exact evidence/qa09b-ime-control/acceptance-01.json. No signed23 or final-release acceptance.


## CAT-01A: Inline category validation,24 October2026

Accepted only for green04 unpublished debug23/API36x86/4KB scope. Actual error-Text baseline red08 fails0/1 with three hidden colours; corrected native normal1/1 and140percent1/1 pass all32 visibility/attribution/full-wallet cases. All32 originals plus four native Maestro originals inspected, inherited text sizes retained. Selected regression7/7 in285.566s and Maestro1/1 in157s pass; native prepare/verifier1/1 establish guarded full-wallet preservation. Build4m9s has core144reused/app29executed/lint0errors24warnings/debug/test/R8; unsigned ARM137726125/x86138910524bytes and37same native/assets each. Exact source/APK/installed pins in evidence/cat01a-validation/green-identities-04.json and acceptance-01.json. Earlier merged-node passes and prototype green03 are withheld, failed evidence retained. QA-08R1 and prototype Save-timeout causes remain unknown; CAT-01B Arabic hex direction and all independent gates stay open. No signed23 or final-release acceptance. See [CAT01A_VALIDATION.md](CAT01A_VALIDATION.md).


## CAT-01B: Arabic colour direction,24 October2026

Accepted only for green01 unpublished debug23/API36x86/4KB scope. Eight Arabic token-order failures become40/40 checks at100/140percent. Current native7/7 in324.261s includes exact plain #12AB34 storage and16 inline-error controls. Native Maestro1/1 in160s and prepare/verifier1/1 preserve the full wallet after guarded appearance restoration. All44 current originals inspected. Build3m4s: core144reused/app29executed/lint0errors24warnings/debug/test/R8; unsigned ARM137726125/x86138910524bytes and37 unchanged native/assets perABI. Source/output/installed hashes match. See [CAT01B_DIRECTION.md](CAT01B_DIRECTION.md) and evidence/cat01b-direction/acceptance-01.json. No font shrink, stored direction markers, new dependency or model change. Prior failed evidence and unrelated intermittent findings remain open; owner-signed23/minified runtime and broader final gates are independent.
