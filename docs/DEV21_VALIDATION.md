# Development21 checkpoint validation

Unpublished development source, package com.saldovault.app, version0.1.0-dev.21/code21, schema1. No development21 APK is approved or distributed. Latest published experimental TEST is development20; its immutable artifacts and validation remain separate.

QA-09A preserves recovery-encrypted upload bytes and a device-sealed account-bound journal outside portable exports. Resume authenticates the supplied recovery secret, validates ciphertext and server offsets, retains a received completion ID through cancellation/verification failure and records the original snapshot date only after verification. Restore changes the nonportable device binding. Explicit Resume requires an existing checkpoint, including under concurrent calls. Recovery-secret cleanup surrounds cancellable dispatch.

Current build-secret-green-01 succeeds in4m36s:27 app JVM tests executed,142 unchanged core reports reused, no failures/errors/skips; lint0errors/24warnings. Debug, test and R8 release compile. Both unsigned release APKs remain below150,000,000bytes; these are not signed delivery candidates. Source and artifact pins are artifacts-secret-green-01.json.

The current focused selection completes14/14 in23.414s. Explicit process-03 prepare/resume each complete1/1: PID5446 changes to5494, one server session, same ciphertext SHA25657124cf0e4213a55c52797f17aa3f47e93f579df28fbdca29e301fdc072c2f4f, unchanged ledger and original snapshot2026-10-23T18:36:19.804398Z. Installed application/test SHA256 match the pinned outputs. These are synthetic local service contracts with actual Android Keystore, encrypted filesystem and Room; they do not establish OAuth/live Drive.

Current normal regression completes72/72 in169.765s on the exact corrected build. QA-09A is accepted only within this bounded emulator checkpoint scope. The preceding producer revision passes72/72 in142.458s and13/13 focused contracts, but those passes retain that revision's scope. Owning failures for new-session retry, dropped completion ID, unreadable oversize journal, duplicate Resume and pre-dispatch secret cleanup are preserved. Independent source review found no remaining P1/P2 in the bounded checkpoint/test changes.

QA-09B native Resume/Cancel/confirmed Restart, in-flight account/schedule guards, snapshot-aware retention and separate staging cleanup remain unfinished and block delivery. Speech models, dependencies, recognition behavior, ledger schema and owner signer are unchanged. Substantial mixed-speech errors, held-out accuracy/long sessions, low-end/ARM execution, independent-device recovery, full accessibility and live Google acceptance remain open. No production readiness, paid service, extra runtime recognition download or physical-phone test is claimed.

Evidence: evidence/qa09-upload-recovery; detailed acceptance and stage design: QA09_UPLOAD_RECOVERY.md.


## QA-09B1 manual cancellation

Accepted only for bounded debug emulator job/control scope. Current build-green-02 succeeds2m12s,27 app JVM tests execute/142 core reports reused, lint0errors/24warnings and debug/test compile. Current normal89/89 in174.659s includes the original72, one retention cancellation guard,14 checkpoint contracts and two native control methods. Explicit140% controls1/1 in6.709s, sixteen native control images reviewed; local Maestro settings1/1 in29s with four more reviewed images. Installed hashes match artifacts-green-02.json. Both owning failures and the recreation harness failure are retained. See QA09_BACKUP_CONTROLS.md. The preceding A-stage R8 result remains scoped to its source; B2/B3/C and next minified/signed qualification still block delivery. No speech improvement or full feature acceptance follows.

## QA-09B2 pending-copy controls

Accepted only in bounded development21 debug emulator scope. Green04 succeeds3m50s with27 app JVM tests executed/142 core reports reused, lint0errors/24warnings and debug/test/R8 compile. Unsigned ARM/x86 release outputs are137676973/138861372bytes; no signed21 qualification follows. Current normal94/94 in257.405s, dedicated four-mode controls1/1 in20.095s, four-mode140%1/1 in27.274s and native Maestro backup validation1/1 in44s. Both installed hashes match artifacts-green-04.json. All18 current native images inspected. Owning missing-review/cancelled-discard and IME harness failures are retained. B3/C/CLEAN and live Google still block delivery; speech/ARM/full accessibility gates remain open. See QA09_PENDING_COPY.md and evidence/qa09-pending-copy for exact source/artifact/installed identities.

## QA-09B3a queued-work disable

Accepted only for bounded development21 debug emulator scope. Owning red01 completes0/1 because Disable retains the old generation. Green02 succeeds2m38s:27 app JVM tests execute/142 core reports reused, lint0errors/24warnings, debug/test compile. Current native controls4/4 in48.211s and four-mode140%1/1 in12.476s pass, with eight native Off images inspected and installed hashes verified. Disable rotates generation+sets enabledfalse transactionally, awaits Android queued cancellation and shows a readable localized Off state. Source review closes the ignored Operation finding. B3b running-worker finalization/rescheduling, C/CLEAN, next minified/signed qualification and live Google remain unfinished; no consumer delivery follows. See QA09_SCHEDULE_STOP.md and evidence/qa09-schedule-stop.

## QA-09B3b running-work guards

Accepted only for bounded development21 debug emulator scope. The owning baseline fails all three focused methods; corrected focused green01 passes 3/3 in 4.933 seconds and complete normal03 passes 98/98 in 554.364 seconds. Build-green01 succeeds with 27 app JVM tests executed, 142 unchanged core reports reused, lint zero errors/24 warnings, and debug/test compilation. Installed hashes match artifacts-green-01.json. A controller timeout and Android graphics-watchdog abort are retained; recovered-guest health passes 2/2 before the complete retry. Source review finds no bounded P1/P2. B3c enqueue/configuration ordering, C account/snapshot retention, CLEAN-01, current minified/signed qualification and live Google remain open. See QA09_SCHEDULE_GUARDS.md and evidence/qa09-schedule-guards.

## QA-09B3c schedule ordering

Accepted only for bounded development21 debug emulator scope. Source-green-02 builds in 4 minutes 40 seconds: 27 app JVM tests executed, 142 unchanged core reports reused, lint zero errors/24 warnings, and debug/test/R8 compilation. Unsigned ARM/x86 sizes are 137,693,357/138,877,756 bytes, both below 150,000,000.

Current focused tests pass 7/7 in 2.510 seconds; the backup/restore selection passes 44/44 in 127.038 seconds. Four-mode 140% controls pass 1/1 in 18.474 seconds, Maestro settings 1/1 in 37 seconds, and backup validation 1/1 in 48 seconds. All 14 current native images are inspected. Installed app/test hashes match artifacts-green-02.json. The stale-enqueue 0/1 and postcommit/validation 0/2 failures are retained; review02 closes both P2 findings.

QA-09B native controls are accepted within this scope. C account/snapshot retention, CLEAN-01, JOB-01 durability/idempotence, signed execution and live Google remain open. See QA09_SCHEDULE_ORDER.md and evidence/qa09-schedule-order.


## QA-09C1 snapshot retention,24 October2026

QA-09C1 is accepted only for source-green-01 debug scope: owning snapshot-order/malformed-date failures0/3 become3/3; current backup/restore47/47 in129.161s, native Maestro backup validation1/1 in49s and both EN/AR dark images inspected. Build4m49s executes27 app JVM tests, reuses142 core reports, lint0errors/24warnings and debug/test/R8 compile. Unsigned ARM/x86 sizes137,693,357/138,877,756bytes remain below150MB; installed hashes match. Original snapshot time now ranks resumed copies; malformed supplied dates abort all pruning. Remaining privacy/account guards, CLEAN-01, JOB-01, signed execution and live Google remain open. See QA09_SNAPSHOT_RETENTION.md and evidence/qa09-snapshot-retention.


## QA-09C2 wallet/audio guards,24 October2026

QA-09C2 is accepted only for source-green-02 debug scope: owning retention privacy0/2 and corrected-fixture worker0/1 failures become7/7 focused; current backup regression55/55 in149.320s; four-mode140% guidance1/1 in19.097s; native Maestro backup validation1/1 in54s. All10 current native images are inspected. Build4m7s executes27 app JVM tests and reuses142 unchanged core reports; lint0errors/24warnings; debug/test/R8 compile. Unsigned ARM/x86 sizes137,693,357/138,877,756bytes remain below150MB. Installed hashes match. Wallet/audio privacy is carried through upload/retention/discard and rechecked after blocking work; failed-request privacy routing preserves following scheduled work without stale status. Red02/03 context-fixture failures remain separate from the owning red04. C3 account binding, CLEAN-01, JOB-01, signed execution and live Google remain open. See QA09_PRIVACY_GUARDS.md and evidence/qa09-privacy-guards.


## QA-09C3a selected-account binding,24 October2026

Accepted only for source-green-02 debug emulator scope. Owning account-switch failures0/3 become7/7 focused on the first producer, but its broader61/62 run exposes an IO-thread UI emission. A standalone native thread contract reproduces0/1. The corrected source passes8/8 focused in6.741s,124/124 explicitly selected normal native cases in555.711s and four-mode140% guidance1/1 in16.436s. Native Maestro settings1/1 in41s and backup validation1/1 in51s pass; all14 current relevant images are inspected. Build4m51s executes27 app JVM cases and reuses142 unchanged core reports, lint0errors/24warnings; debug/test/R8 compile. Unsigned ARM/x86 sizes137,693,357/138,877,756bytes remain below150MB. Installed hashes match. Account-selection revisions invalidate stale A-to-B-to-A work and old schedules; authenticated identity is checked before ciphertext upload. UI publication returns to main while work stays on IO. C3b explicit Connect and bound list/restore, CLEAN-01, JOB-01, signed execution and live Google remain open. Category/budget cases pass here, but their original unexplained findings remain open. See QA09_ACCOUNT_BINDING.md and evidence/qa09-account-binding.


## QA-09C3b1 explicit Connect gate,24 October2026

Accepted only for source-green-02 debug emulator scope, with production APKs identical to full green01. Owning missing/malformed account worker failures0/2 become focused5/5 in54.970s; selected native backup66/66 in204.645s; four-mode140% cloud actions1/1 in51.316s; native Maestro Connect-required1/1 in58s. All10 current relevant images are inspected. Five cloud actions are touched in each mode, with rotation, valid masked recovery secret, misleading legacy connected flag and unchanged ledger. Workers make zero fake authorization calls without a valid selection, invalidate their generation and create no following work/status corruption. Existing audio-change following work remains covered. Full build4m56s executes27 app JVM cases and reuses142 core reports, lint0errors/24warnings; debug/test/R8 compile. Test-only fixture build56s preserves all three production APK hashes. Unsigned ARM/x86 sizes137,709,741/138,894,140bytes remain below150MB. Installed hashes match. C3b2 authenticated identity before folder calls and account-bound listing/restore, CLEAN-01, JOB-01, signed execution and live Google remain open. See QA09_CONNECT_GATE.md and evidence/qa09-connect-gate.


## QA-09C3b2a folder request guard,24 October2026

Accepted only for source-green-01 debug emulator scope. Owning stale folder-creation failure0/1 becomes focused1/1 in1.001s and explicit folder/retention/upload regression42/42 in45.528s. Native Maestro Connect guidance passes1/1 in53s; both English/Arabic dark images are inspected. Build5m11s executes27 app JVM cases and reuses142 unchanged core reports, lint0errors/24warnings; debug/test/R8 compile. Unsigned ARM/x86 sizes137,709,741/138,894,140bytes remain below150MB. Installed hashes match. The upload rechecks its existing schedule/account/wallet/audio guard around folder requests; account changes during lookup cannot trigger folder creation or ciphertext upload. Already sent requests cannot be recalled; uncertain remote objects are preserved. Authenticated identity before other folder calls, bound listing/restore, CLEAN-01, JOB-01, signed execution and live Google remain open. See QA09_FOLDER_ACCOUNT.md and evidence/qa09-folder-account.


## QA-09C3b2b copy listing context,24 October2026

Accepted only for source-green-01 debug emulator scope. Three owning stale-result failures0/3 become45/45 explicit folder/retention/upload cases in44.598s, including all three new listing cases. The account context is captured once and checked across folder lookup, each page and final return; retention passes its original context through. Build2m58s executes27 app JVM cases, lint0errors/24warnings; debug application and test APK compile. Installed hashes match. Core tests, R8, signing, Maestro and visual checks are not rerun at this substage; their previous results retain their exact source scopes. This change adds no assets or dependencies. Current consumer size/signature/runtime qualification remains open alongside authenticated identity before other folder calls, bound restore, CLEAN-01, JOB-01 and live Google. See QA09_LIST_ACCOUNT.md and evidence/qa09-list-account.


## QA-09C3b2c returned account verification,24 October2026

Accepted only for source-green-01 debug emulator scope. The baseline extracts the existing post-SDK local guard without authenticated identity verification; its three owning returned-account failures0/3 are preserved. The corrected source passes51/51 selected native cases in93.993s, including five identity contracts and all five cloud buttons in four language/theme modes. Wrong, missing, changed and already-stale account contexts stop before folder lookup; a matching authenticated account proceeds. Native Maestro Connect guidance passes1/1 in53s. All6 current relevant images are inspected. Build2m54s executes27 app JVM cases, lint0errors/24warnings; debug application/test compile and installed hashes match. R8/core/signing/large-text/TalkBack are not rerun at this substage. Carrying the original context through folder/schedule callbacks and attaching it to listed restore remains open, alongside CLEAN-01, JOB-01 and live Google. No model, dependency, schema, signer or published consumer identity changes. See QA09_RETURNED_ACCOUNT.md and evidence/qa09-returned-account.


## QA-09C3b2d callback context,24 October2026

Accepted only for source-green-01 debug emulator scope. Baseline stale-folder and stale-schedule failures0/2 become77/77 selected native cases in198.372s. Folder lookup stops before creation after an account change. Stale schedule enable preserves settings, jobs and the existing sealed recovery secret, and wipes the supplied password. Consumer callbacks carry their checked context through folder/upload/list/schedule work; connected status is guarded in Room and account/privacy errors keep their localized class. Native Maestro Connect guidance passes1/1 in58s. All30 current relevant images are inspected, including four-mode pending/confirmation, running/stopping, schedule-off and guidance states. Build2m57s executes27 app JVM cases, lint0errors/24warnings; debug application/test compile and installed hashes match. R8/core/signing/large-text/TalkBack are not rerun at this substage. Listed-copy confirmation, pre-download ledger fingerprint and atomic restore context still require the next stage. CLEAN-01, JOB-01 and live Google remain open. No model, dependency, schema, signer or published consumer identity changes. See QA09_CALLBACK_CONTEXT.md and evidence/qa09-callback-context.


## QA-09C3b2e reviewed restore,24 October2026

Accepted only for bounded development21 debug emulator/fake Drive scope. Owning reviewed-restore0/6, SQLCipher postcommit audio-cancellation0/1 and Arabic concurrency-message JVM failure are preserved. Corrected focused11/11 in21.694s, backup88/88 in417.319s and compact10/10 in289.989s pass. The complete financial phase is50/51 in775.579s: a120s software-keyboard visibility timeout remains UX-02. The complete149-case cohort is148pass/1fail, not a clean pass. The prior watchdog-aborted149-case run is preserved separately; one same-AVD reboot retained data. All17 portable methods are covered.

Four-mode140% checks pass2/2 in212.045s; Maestro settings1/1 in69s and Connect guidance1/1 in80s. All54 current native images inspected,46 accepted:4 premature running originals rejected and4 stopping originals superseded. Test-only stable-frame capture preserves actual Cancel assertions/actions and passes1/1 in48.079s; three production APKs are byte-identical. No production contrast fix or historical preceding-stage erratum is claimed. Source review has no bounded P1/P2; both installed hashes match capture04.

Full green02 build4m45s executes28 app JVM tests, reuses142 unchanged core reports, lint0errors/24warnings and debug/test/R8 compile. Unsigned ARM/x86137709741/138894140bytes,11 ELF libraries per ABI and16KB ZIP packaging pass; debug signature inspection passes. Reviewed copies now retain original account/privacy and pre-download ledger context through atomic restore; committed original audio survives cancellation, and secrets wipe before early cancellation. Final commit may finish despite cancellation after its entry check. Process/power-loss cleanup remains separate. CLEAN-01, JOB-01, full UX/accessibility, live Google, current owner-signed/minified update/recovery and speech/hardware gates remain open. See QA09_REVIEWED_RESTORE.md and evidence/qa09-reviewed-restore. No production release or new published identity.


## UX-02 intermittent keyboard follow-up,24 October2026

The original120second keyboard timeout in reviewed-restore financial03 remains an open finding. On unchanged production APKs the original standalone method passes1/1 in53.673s. A diagnostic-only test build succeeds38s, retains all four pinned source files and both installed hashes, and changes none of the three production APK hashes. Original actions/assertions/timeout remain intact; source review no P1/P2. Compact preceding context10/10 in252.515s, all external-return/keyboard methods3/3 in108.148s and140% four-mode keyboard1/1 in65.161s pass. Normal font is restored/read back.

New bilingual native Maestro typing/scroll/dismiss flow passes1/1 in143s; all6 original images inspected and show keyboard, reachable navigation/restore and dismissal. A combined preview was misread; raw originals/lower-region inspection and an independent settled capture confirm Arabic keyboard pixels without any app/test correction. Setting hardware-keyboard preference0 did not hide the keyboard: native1/1 in50.781s is retained as an ineffective negative control, with original1 restored/read back. No timeout capture branch execution or product cause/fix is claimed. No app, speech, model, schema, signing or published identity change; JVM/lint/R8 are not rerun for this test-only stage. See UX02_KEYBOARD.md and evidence/ux02-keyboard.


## CLEAN-01A cancelled Drive downloads,24 October2026

Accepted only for bounded synthetic debug/fake Drive scope. Both owning baseline cases reproduce an encrypted Drive temporary-file leak0/2 in5.422s after preserving ledger/account/secret checks. Corrected focused2/2 in2.723s, selected backup90/90 in429.242s including all19 portable methods, native preparation/Connect Maestro1/1 in120s and30 inspected current native images pass. Source review has no P1/P2; two source pins and both installed APK hashes match. The shared download now owns deletion across the IO dispatcher return and stops before another read after cancellation. Successful restore and post-upload hash verification retain their caller-owned cleanup; no other files or remote objects are removed.

Full quoted nonincremental Kotlin build-green03 succeeds2m34s:28 app JVM tests execute,142 unchanged core reports reused, lint0errors/24warnings, debug/test/R8 compile. The59second release incremental compiler failure and7second unquoted PowerShell property refusal are retained; no source workaround or cache removal. Internal compiler-cache cause remains unproved. Unsigned ARM/x86 sizes137709741/138894140bytes,11 ELF libraries per ABI and16KB ZIP packaging pass; debug signature/packaging passes. Current owner signing, minified runtime/update/recovery, ARM execution and publication remain unqualified. Large-text/full financial/TalkBack checks are not repeated for this narrow non-layout cleanup; earlier results keep their own source scopes.

CLEAN-01 startup/process-death staging and committed-audio protection, JOB-01 durability, live Google, original category/budget/keyboard findings and full speech/accessibility/hardware gates remain open. A blocked network read can still wait for its existing60second timeout; cancellation is checked between chunks. No speech model, dependency, schema, signer or published consumer identity changes. See CLEAN01_DOWNLOAD.md and evidence/clean01-download.


## CLEAN-01B restore staging,24 October2026

Accepted only for bounded synthetic development21 debug emulator scope. Baseline2/4 in2.329s reproduces both abandoned-directory disposal failures. Focused5/5 in3.794s protects committed audio/unknown files/links and proves cleanup waits for an active restore. Explicit real SQLCipher before/after-commit force-stop verifications pass1/1 each with distinct PIDs and byte-exact original PCM. Stopped prepare logs are deliberately incomplete, not passing tests. Separate actual VaultApp startup removes only the recognized top-level fixture and preserves an unknown sentinel hash. Test review corrected unconditional failed-fixture deletion before verification.

Backup95/95 in465.25s covers all24 portable methods; all30 named normal-font native images inspected. Unchanged Maestro retry03 passes1/1 in124s. Original02 fails0/1 at27s with Opening your ledger; sampled cold Home readiness14.453/15.454/18.015s remains a PERF-01 finding, without root-cause or regression attribution. No selector/assertion/timeout relaxation.

Build-green01 succeeds2m42s:28 app JVM execute,142 unchanged core reports reused, lint0errors/24warnings, debug/test/R8 compile. Test02 rebuild1m11s changes no production APK hash. Unsigned ARM/x86 remain137709741/138894140bytes, with11 ELF libraries each and16KB ZIP checks; debug signature and installed hashes match. Exact current hashes/source scopes are in evidence/clean01-restore-staging/artifacts-test-02.json and source-test-02.json. Source/evidence review has no remaining P1/P2.

CLEAN-01 cache/SAF ownership, power-loss durability, PERF-01, JOB-01, original category/budget/keyboard findings, live Google, owner signing/minified runtime/update/recovery and full UX/accessibility/speech/hardware gates remain open. No remote, pending payload, secret or external destination deletion; no model/dependency/schema/published identity changes. See CLEAN01_RESTORE_STAGING.md and acceptance-03.json.


## PERF-01A activity startup,24 October2026

Keep exactly the one-line onStart metadata query filtered to setting documents; it still reads accounts. On the same synthetic API36 debug installation, three complete cold starts per build improve sampled Home-readiness median16.516→12.657s,23.365percent, and worst16.922→14.687s. Both preregistered gates pass; six native launches report COLD and source/controller/installed hashes match. This coarse three-sample comparison includes native query overhead and is not precise TTFD, p95 or ARM/low-end evidence. Original PERF-01 finding and its cause remain open.

Focused native13/13 in226.345s covers lifecycle/lock/external return, keyboard, navigation/settings, first-run and five restore-staging methods. Unchanged standalone Maestro settings02 passes1/1 in73s; all four EN/AR dark/light images inspected. Wrapper01 fails0/1 in79s at Settings despite its hierarchy containing the matching label/clickable parent; cause unproved.02 omits wrapper preparation/redundant launch, retaining child selectors/assertions/timeouts. Original failure remains retained, without product UI/selector fix or broad clean regression claim.

Full nonincremental build2m28s executes28 app JVM tests, reuses142 unchanged core reports, lint0errors/24warnings, debug/test/R8 compile. Unsigned ARM137709741bytes SHA25688aa674353e25c1fec4bdfbd335ba59b6c9cd09982f62043b9b627af6d5fac61; x86138894140bytes SHA2564353d187eea8c88471da99433c4aadb763fbdb5d564c5dadceb5674a8cdcebf5. Package/ZIP16KB/debug signature and installed identities pass;11 native libraries per ABI and non-dexopt assets match B baseline byte-for-byte, so native ELF alignment derives from its identical validated payload. Owner signing/minified runtime/ARM/update/recovery remain unqualified.

See PERF01_STARTUP.md and evidence/perf01-startup/acceptance-02.json. B95 retains its previous source scope. Cache/SAF/power-loss staging, JOB-01, original category/budget/keyboard/cold-loading findings, live Google and full UX/accessibility/speech/hardware gates remain open. No model/dependency/schema/signer/published identity change or production release.


## CLEAN-01C cancelled archive creation,24 October2026

Accepted only for bounded development21 synthetic debug emulator scope. Owning baseline0/2 in2.784s proves pre-dispatch secret retention and encrypted-cache file leakage on dispatcher return. Shared PortableBackup.create now wraps the complete suspend operation with owned-file cleanup and secret wiping, preserving successful caller ownership. Focused2/2 in2.17s and backup97/97 in434.703s pass, including all26 portable methods. Review tightens a test timeout catch without production changes: test-only rebuild41s, all three production hashes unchanged, focused02 passes2/2 in2.27s.97 retains its green01 test-producer scope.

Standalone unchanged native Maestro Connect guidance passes1/1 in83s; all30 named current native images inspected. Source/evidence review has no P1/P2. Fresh null-root UI observation refused stale data and was followed by a successful fresh read, without repeating launch/input. Original owning failures and read-only packaging schema refusal remain retained. No broad UI/timeout root cause is claimed.

Build-green01 succeeds2m40s:28 app JVM execute/142 unchanged core reports reused, lint0errors/24warnings, debug/test/R8 compile. Unsigned ARM137709741bytes SHA256567be86c964d95243fb9b7faf65b4869ca287715cf26eaf949d656114ed5b4ce; x86138894140bytes SHA256f03604c69088056ea82e0d66be2a5b6c331f62acb9ee63cee32dd6cd18112a12. Fresh11-ELF per ABI/ZIP16KB/package checks, debug signature and installed hashes pass. Models/non-dexopt assets unchanged. See CLEAN01_CREATE.md and evidence/clean01-create/acceptance-02.json.

Startup cache/SAF process-death ownership, power-loss durability, JOB-01, original category/budget/keyboard/performance findings, full UX/accessibility, live Google and owner-signed/minified/update/recovery/speech/hardware gates remain open. No dependency/model/schema/signer/published identity change. Final release withheld.


## CLEAN-01D startup cache ownership,24 October2026

Accepted only for bounded synthetic development21 debug emulator scope. Corrected baseline1/4 reproduces three disposal/serialization gaps; original0/4 also retains the denied hard-link fixture setup. Focused4/4 in5.748s passes. Actual automatic VaultApp startup verification changes PID13938→14117, preserves the exact isolated ledger and unknown sentinel hash, then removes only the owned synthetic fixtures. The old-app verification times out0/1 and retains those fixtures; stopped preparation is incomplete, not a pass. Source review finds no remaining scoped P1/P2; hard-link runtime remains unverified.

Current explicit normal109/109 in680.103s includes all29 portable methods plus upload, backup controls, lifecycle/lock/external return, keyboard, navigation/settings and first-run checks. Unchanged standalone Maestro Connect guidance1/1 in77s and all30 named native images inspected. No selectors/assertions/timeouts relaxed; original intermittent findings remain open. Test-only complete NonCancellable fixture restoration rebuild40s changes no production APK hash. Exact six source pins and final installed hashes match.

Build-green01 succeeds2m35s:28 app JVM execute/142 unchanged core reports reused, lint0errors/24warnings, debug/test/R8 compile. Unsigned ARM137709741bytes SHA2560c73b657b18bcb94b8421e7317f3e974af63c268d159e051409e668a47f4fdbf; x86138894140bytes SHA256e97cfdee6ba0d6365665cfccc62d784bd313b908e312ca91af16b18b9e8aaf42. Fresh11-ELF per ABI/16KB ZIP/package/debug signature checks pass. Models and native/non-dexopt assets are unchanged. See CLEAN01_CACHE.md and evidence/clean01-cache/acceptance-03.json.

Parent CLEAN-01 remains active for SAF callbacks, uncertain noBackup upload orphans and power-loss durability. JOB-01, original category/budget/keyboard/performance findings, full UX/accessibility, live Google and owner-signed/minified/update/recovery/speech/hardware gates remain open. No dependency/model/schema/signer/published identity change or production release.


## JOB-01A following-run retries,24 October2026

Accepted only for bounded synthetic development21 debug emulator scope. Owning baseline0/2 in3.102s reproduces duplicate following requests from sequential/concurrent retries. Focused2/2 in2.468s passes, including distinct source occurrence and replacement-generation controls. A stable generation/source-occurrence WorkManager tag is checked under the existing scheduling mutex before append; no dependency/schema/model change. Source review finds no scoped P1/P2.

Original broad attempt remains68/70 in92.258s: annotation discovery accidentally selected the paired restart phases, both of which refuse in phaseRoot before fixture creation without qa09Run. Corrected explicit selection reuses accepted ordinary cases plus the two new tests and completes68/68 in93.079s on unchanged source. No timeout/assertion/selector relaxation. Standalone native Maestro backup validation1/1 in77s and10 named current images inspected. Both final installed hashes and source/artifact pins match.

Build-green01 succeeds2m48s:28 app JVM executed/142 unchanged core reports reused, lint0errors/24warnings, debug/test/R8 compile. Unsigned ARM137726125bytes SHA256047cebc5482714be6c91332fbba978ae33b6a20e38e865f39f840b4959a1619a; x86138910524bytes SHA2569408bc2afd5419f0835631e4a9ad395a1396f22a8d04dd27c17528cfeae8108b. Fresh11-ELF perABI/16KB ZIP/package/debug signature checks pass;37 native/non-dexopt assets perABI unchanged. Internal debug harness exceeds150MB; no consumer APK delivered. See JOB01_FOLLOWING.md and evidence/job01-following/acceptance-02.json.

JOB-01 remains active for actual process/startup/cross-store reconciliation, cancelled/pruned work, reboot/restore and missed occurrences. Remaining CLEAN-01 staging, original category/budget/keyboard/performance findings, full UX/accessibility, live Google and owner-signed/minified/update/recovery/speech/hardware gates remain open. No new published identity or production release.


## JOB-01B1 sealed-secret recovery,24 October2026

Bounded helper recovery is accepted on the synthetic debug emulator. The initial2/4 and prior4/4 plus101/101 retain their own source. An added corrupt-backup negative0/1 in0.64s reproduces destructive rollback before authentication. Current source-green-04 authenticates backup under keyLock before promotion, wipes validation plaintext and refuses incomplete promotion. Focused5/5 in2.01s and explicit102/102 in156.376s pass, including exact ciphertext preservation and normal/missing/corrupt controls. Concurrent helper smoke does not establish process or power-loss durability.

Unchanged native Maestro EN/AR backup validation1/1 in82s; six current images inspected. Build2m26s executes28 app JVM/reuses142 unchanged core reports, lint0errors24warnings, debug/test/R8 compile. Unsigned ARM137726125bytes SHA256bd345303097b591f62ccf91946dae110cd7beac73381af3804a24e27682c5847; x86138910524bytes SHA256803cf96ea367e7d3963faeb24584861d58500dd093745a7ab707a7ad885c5a8d. Fresh package/11ELF-perABI/16KB ZIP/debug signature/installed hashes pass;37 native/non-dexopt assets perABI unchanged. Internal debug exceeds150MB; no consumer delivery. Source/evidence review has no scoped P1/P2.

See JOB01_SECRET.md and evidence/job01-secret/acceptance-04.json. Original failed import build, corrupt negative, prior source passes, controller refusal and UI-root diagnostics are preserved. SEC-02 database-key rollback source finding, JOB-01B2 worker corruption handling, cross-store/process/reboot/restore/pruning and original UX/performance/full accessibility/speech/hardware/live Google/signed-minified-update-recovery gates remain open. No new published identity or final release.


## SEC-02A database-key rollback,24 October2026

Bounded helper recovery is accepted on the synthetic debug emulator. Original2/4 in2.515s and extended2/5 in1.423s reproduce destructive corrupt-backup promotion and authenticated31-byte base/backup acceptance. Current source-green-01 validates authentication/32-byte format before promotion, wipes preflight/invalid plaintext, rejects incomplete promotion and applies the same local validator to ordinary reads. Focused5/5 in1.932s and explicit107/107 in145.198s pass. Isolated noBackup/database paths retain the application ledger; missing-key-over-wallet refusal remains intact. No full key-loss or process/power-loss acceptance follows.

Unchanged native Maestro EN/AR backup validation1/1 in79s; all six current images inspected. Build2m52s executes28 app JVM/reuses142 unchanged core reports, lint0errors24warnings, debug/test/R8 compile. Unsigned ARM137726125bytes SHA256bd2983c070236ba7590a6ba6d2a640c262e735d757c47bbf337e003149b1c8ab; x86138910524bytes SHA25687a3ad8c2d2f98a25daf0a04ed48394f16c4998270aaa022f698994ece574ec5. Fresh package/11ELF-perABI/16KB ZIP/debug signature/installed hashes pass,37 native/non-dexopt assets perABI unchanged. Internal debug exceeds150MB; no consumer delivery. Independent source/evidence review finds no scoped P1/P2.

See SEC02_KEY_ROLLBACK.md and evidence/sec02-key/acceptance-01.json. Parent SEC-02 remains a finding for actual Keystore loss/invalidation, encrypted-database reopening after recovery, process/power-loss durability and historical wallet-loss cause. JOB-01B2 worker status/cross-store scheduling, remaining CLEAN-01/original UX/performance/full accessibility/speech/hardware/live Google/signed-minified-update-recovery gates remain open. No new published identity or final release.


## JOB-01B2 unavailable scheduled-backup secret,24 October2026

Bounded direct-worker/default-page guidance acceptance passes3/3 in87.046s and explicit110/110 in232.717s on source-green-03. Missing/corrupt reads stop before Google, invalidate/disable unchanged schedule, retain binding/ciphertext/history/ledger and display localized guidance with options closed inEnglish/Arabic dark/light. Changed-audio interleaving retains existing privacy recovery. Original missing/corrupt0/2, race0/1 and visibility0/2 remain failed on their own sources; earlier green02 passes cover expanded options only.

Unchanged native Maestro1/1 in71s;14 current originals inspected. Build2m27s executes28 app JVM/reuses142 unchanged core reports, lint0errors24warnings, debug/test/R8 compile. UnsignedARM137726125bytes SHA2560e428d458f4dcc6a052a8bb479e04a057edb1c346839df53d38861222fdd844a; x86138910524bytes SHA2567c4cffe52be3fdf11d941f303bce29bc309cef16e33d40fa969dc8c6080bd4f9. Fresh11ELF-perABI/16KB ZIP/package/debugcertificate/installedhashes pass;37 native/non-dexopt assets perABI unchanged. Internal debug exceeds150MB. Nonzero test-install response retained, followed by exact installed-hash verification without reinstall/reset. Independent source/evidence review finds no scoped P1/P2.

See JOB01_WORKER_SECRET.md and evidence/job01-worker-secret/acceptance-03.json. ParentJOB-01 remains active for cross-store/process/dispatch/pruning/reboot/missed occurrences. SEC-02B encrypted-database reopening, actual Keystore loss/invalidation, remaining CLEAN/original UX/performance/full accessibility/speech/hardware/liveGoogle/owner-signed-minified-update-recovery gates remain open. No new published identity or final release.


## SEC-02B real encrypted-database reopening,24 October2026

Test-only acceptance completes8/8 in6.829s:3 new realSQLCipher reopening cases plus5 unchanged helper cases. Production VaultDatabase.open uses an isolatedUUIDroot and its actual writable path is checked before repository writes. Normal and recovered-key reopening over missing/damaged bases preserve exact fingerprint/two records/87500 minorEGP balance/keyciphertext without reseeding. Corruptbackup/missingkey refusal preserves all closedDB/keyfiles; owned fault removal allows unchanged reopening. App fingerprint and scoped success cleanup pass; postflight finds no remaining real-reopen roots.

Test APK compile47s,5042514bytes SHA256cc8d965077c8fd2ddb3fa27f443077c612ba0277ec062a15c4b570bd111e92ba. All3 production APKs remain byte-identical to acceptedJOB-01B2; its production build/package/Maestro evidence retains its scope. Current installed app/newtest hashes match. Independent source/evidence review finds no scopedP1/P2. No broad/UI rerun required for this test-only change. See SEC02_DATABASE_REOPEN.md and evidence/sec02-reopen/acceptance-01.json. ParentSEC-02 remains a finding for actualKeystoreloss/invalidation/process/powerloss/historicalwalletloss; other UX/integration/speech/liveGoogle/signed-minified-ARM/recovery gates remain open. No new published identity or final release.


## UX-02 current keyboard replay,24 October2026

On unchangedB2 production/SEC02B testAPK, exact compact context10/10 in261.693s then external-return3/3 in104.674s. Same four-mode keyboard method at140%1/1 in67.683s, font1.0 restored/readback. Unchanged native Maestro1/1 in149s;14 current originals inspected. All4 APKfiles remain byte-identical; no build/source/assertion/timeout changes. Independent evidence review finds no scopedP1/P2 mismatch. No new failure-only diagnostic files, so original120second timeout remains unexplained and capturebranch unexercised. See UX02_KEYBOARD.md and evidence/ux02-keyboard/result-current-02.json. No newdelivery/final-release/full font-screen/TalkBack/ARM acceptance.


## CLEAN-01E interrupted export results,24 October2026

Bounded native callback acceptance passes3/3 in313.035s, selected lifecycle7/7 in203.916s and shared-dialog140%1/1 in124.398s, then font1.0 restored. Both launchers use real Activity recreation/restored resultregistry with a blockedpicker and synthetic encrypted ownedfileURIs. English/Arabic dark/light guidance persists through a further recreation, clears on dismissal and never opens a lost-payload destination. Ordinarycopy/deletion/wiping/cancel controls and exact restored appfingerprint pass. All4 retained failureUUIDroots/pathhashes preserved; no successfulroots remain. Original1/3 and corrected0/2 missing-guidance failures remain failed. This does not establish actual DocumentsUI/provider/processdeath behavior or orphanedsource recovery.

Unchanged native Maestro keyboard1/1 in148s; all18 actual originals inspected, including12 normal/140% dialogs and6 Maestro images. Build2m41s executes28 app JVM/reuses142 unchangedcore reports, lint0errors24warnings, debug/test/R8compile. UnsignedARM137726125bytes SHA2568d5e6e088d75a03917429f83fe840d1225b2f60a93e9a4efc6711cc0fe5da531; x86138910524bytes SHA25621dd2341a92a8f665831f5cdcb333527a4dba2f9e4efbf8f5eb1c2304209b84f. Fresh11ELF-perABI/16KBZIP/package/debugsignature/installedhashes pass;37native/non-dexoptassets perABI unchanged. Internaldebug exceeds150MB. Independent source/evidence review no scopedP1/P2. See CLEAN01_EXPORT_RESULTS.md and evidence/clean01-export/acceptance-01.json. ParentCLEAN/JOB/SEC, originalUX/performance, fullaccessibility/speech/hardware/liveGoogle/owner-signed-minified-ARM/update/recovery gates remain open. No newpublishedidentity/finalrelease.


## CAT-02A ledger emoji clipping,24 October2026

The one-line fix removes EntryCard's fixed24dp category icon constraint. Emoji keeps its existing font and Android scaling; vectors/images use the shared28dp size. Corrected baseline0/1 in51.830s identifies12 clipped ledger modes and12 fitting references. Current focused1/1 in51.213s passes all24 actual-line checks at100/140/200% in EN/AR dark/light and preserves the full application fingerprint. Selected realUI5/5 in233.172s passes category save, correction/tags, centered navigation, account rows and four-mode keyboard checks. Those passes do not explain or close historical intermittent failures. Original setup/readiness/paragraph-width verifier failures remain retained.

The new real ledger Maestro journey passes1/1 in120s. It explicitly selects English/dark before the first capture and ends in the same appearance, at verified normal systemfont/TalkBackoff. All16 current originals inspected:12 component fixtures and4 actualledger images. Component density fixtures are not a full Android system-font/screen matrix; actualnormaltheme bars are checked in Maestro images. Warm preflight/nullrootread refusal retained; no data reset.

Fullbuild2m27s executes28 app JVM/reuses142 unchangedcore reports; lint0errors24warnings, debug/test/R8compile. UnsignedARM137726125bytes SHA2560083ba214751e8084209143698672d7fd16614c3f26c4e120a554826e6e7c759; x86138910524bytes SHA256ebe9be8bc93a68f2b882fede92b9f583867dea3e91d21d55683a003c4b3b2f19. Freshpackage/11ELF-perABI/ZIP16KB/debugcertificate/installedhashes pass;37native/non-dexoptassets perABI unchanged. Internaldebug exceeds150MB. Independent source review no scopedP1/P2. See CAT02_ICON_LAYOUT.md and evidence/cat02-icons/acceptance-01.json. ParentCAT-02 remains review for customimage/import/recovery/fullmatrix; other original UX/performance, CLEAN/JOB/SEC, speech/hardware/liveGoogle/owner-signed21/minifiedARM/update/recovery gates remain open. No newpublishedidentity/finalrelease.


## Owner-signed development21 TEST qualification,24 October2026

Production code is pinned atdcf51c04b509cf02d8b711540ce520fcc86cc3b0. Both signed candidates pass the pinned certificate/11ELF/ZIP16KB/package checks and remain below150MB: ARM137791484bytes (BUILD-ONLY), x86_64138975195bytes. Fresh native20 safety export stays outsideGit. Pinned20to21 install-r retains appId/first-install time, original1000/-25EUR records, tags/bookemoji and975EUR. SignedR8 walletMaestro1/1 in50s, native wrongsecretEN/corruptAR/validrestoreMaestro1/1 in111s and actualcoldPID5741to6027 pass. All13 current signed originals inspected. Hostactualcore confirms1originalaudio/3archiveentries and negativecontrols, without plaintext output; nativePCMplayback comparison remains unverified.

See DEV21_OWNER_TEST.md and evidence/dev21-owner/acceptance-01.json. This supersedes only earlier signed21/update/same-install-recovery-pending statements; each prior cohort retains its original source. A storedEnglish restore-completion status onArabic page is an open L10N-01 finding. ARM/16KB runtime, independent-device/fullmatrix/longspeech/liveGoogle/crossstore/process/powerloss and originalintermittent causes remain open. Private TEST publication/download verification is pending. Finalrelease withheld.


## Private TEST publication,24 October2026

[v0.1.0-dev.21](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.21) is published privately as a prerelease. Author and all asset uploaders are KyrellosAyman. Immutable qualification tag82fcd601f77fe456df2dfcbb97cb902483c52cef includes code sourced fromdcf51c04b509cf02d8b711540ce520fcc86cc3b0 plus QA flows/docs/evidence. All four actual authenticated downloads match their exact sizes/SHA256: both APKs, SHA256SUMS.txt and build-identity.json. Release notes match committed text after normalizing only CRLF/LF; the initial text-comparison refusal and raw hashes remain preserved. No APK/asset bytes were changed. Publication evidence is evidence/dev21-owner/publication-01.json. Later development22 work is excluded. All listed unverified gates and the TEST limits remain in force.
