# QA-09B: Native backup recovery controls

B1 and B2 are accepted for their separately recorded bounded development21 debug emulator scopes. B3 superseded schedules and QA-09C account/privacy/snapshot retention remain unfinished. No development21 delivery or live Google acceptance is established.

The manual upload and retention now run in an owned ViewModel job. Its localized Cancel remains available after navigating away/back and activity recreation. Stopping stays visible and Cancel disabled until blocked work actually exits. Completion updates run on Main and check job identity. Shared retention checks cancellation before every DELETE and after the loop; the manual caller rethrows cancellation. The job uses application context during upload. No dependency, model, schema or signer changes.

| Check | Current evidence |
|---|---|
| Owning missing Cancel | red-01 completes0/1; old unowned behavior has no action |
| Recreation harness failure | green-01 completes0/1 before the new tree is ready; a new-tree wait makes the exact navigation/recreation action pass without another production change |
| Owning retention cancellation | retention-red-01 completes1/2; cancellation after the first DELETE permits a second, expected1/actual2 |
| Corrected build | build-green-02 succeeds2m12s;27 app JVM tests execute,142 unchanged core reports reused, zero failures/errors/skips; lint0errors/24warnings; debug/test compile |
| Current normal regression | normal-01 completes89/89 in174.659s: original72, new retention guard,14 checkpoint contracts and2 native controls methods |
| Enlarged controls | large-01 completes1/1 in6.709s, four modes at140%; font1.0 restored/read back |
| Native images |16 Cancel/Stopping images across both languages/themes at100%/140%, all inspected; touch bounds48dp+, actual touch cancellation, unchanged entries and blocked-work completion asserted |
| Maestro | Local qa03-settings.yaml passes1/1 in29s, all four native images inspected. It tests settings/navigation, separately from native Cancel behavior |
| Identity/review | Installed app/test hashes match artifacts-green-02.json; bounded final source review finds no remaining B1 P1/P2 |

Raw logs, source/artifact/installed pins, failures, native images and visual review are under evidence/qa09-backup-controls. The preceding A-stage minified pass retains its own source scope; current minified and owner-signed qualification remain required before delivery. The B1 tests use synthetic cancellable/blocked tasks and fake Drive contracts, without live OAuth or remote deletion.

B2 must also fix the existing blank Last backup caption when its stored value is empty, observed in the actual current images. Keep a pending copy's original date/audio choice visible and require explicit Resume or confirmed local replacement. B3 must invalidate/cancel superseded schedules before success or retention. Whole B stays open until all three checks pass.

B2 bounded acceptance is recorded in [QA09_PENDING_COPY.md](QA09_PENDING_COPY.md):94/94 normal,140% controls1/1, native Maestro1/1 and18 inspected images. The empty Last backup caption is corrected. B3/C/CLEAN and live acceptance remain open.

B3a queued-work disable is accepted only for current bounded debug scope: controls4/4, four-mode140%1/1 and eight inspected Off images. It awaits real queued cancellation and rotates the generation. B3b in-flight guards and rescheduling order remain open. See QA09_SCHEDULE_STOP.md.
