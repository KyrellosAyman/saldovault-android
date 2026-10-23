# QA-09C1: Keep the newest financial snapshots

Status: accepted only for the bounded development21 debug emulator scope below. This is the snapshot-ordering part of QA-09C; active-account binding and the remaining privacy checks are separate work.

A resumed upload can have a recent Drive creation time while containing older financial data. Retention previously ranked that copy by its upload time, so the next fresh backup could delete a newer snapshot. Three owning emulator tests complete 0/3 on the unchanged production baseline: wrong deletion set, an old resumed copy authorizing pruning, and supplied malformed snapshot metadata silently falling back to upload time. Original failures and source pins are retained in [evidence/qa09-snapshot-retention](evidence/qa09-snapshot-retention/).

Reuse the snapshotAt property already written by the resumable uploader. DriveCopy carries that optional value into the existing newest-three policy. Supported older copies without the property keep their creation-time fallback. A supplied invalid, empty or null value aborts the entire deletion plan before any remote mutation. This deliberately preserves extra copies when metadata is uncertain. Unknown formats, unverified copies and legacy root copies remain ineligible for deletion.

The change reaches the shared Drive list/retain path used by manual fresh uploads and scheduled backups. Explicit Resume still skips immediate pruning. Core retention, backup format, schema, signer, model weights and native layout are unchanged. The tests use a synthetic transport on the dedicated Android emulator; they do not establish real Google authorization or Drive service behavior.

Source-green-01 builds in 4 minutes 49 seconds, executing 27 app JVM tests and reusing 142 unchanged core reports, with no failures/errors/skips. Lint reports zero errors/24 warnings; debug/test/R8 release compile. Unsigned ARM/x86 release sizes remain 137,693,357/138,877,756 bytes, below 150,000,000. Neither is an owner-signed delivery candidate. Installed app/test hashes match artifacts-green-01.json.

All three owning tests now pass 3/3 in 0.059 seconds. The current selected backup/restore regression completes 47/47 in 129.161 seconds, including the unchanged supported-format/legacy fallback, cancellation and schedule guards, ordinary upload recovery, portable restoration and native controls. The explicit process-restart phases are excluded from this selection and retain their earlier separate source scope. No current large-font survey or speech benchmark is claimed.

Independent source review finds no P1/P2 in this bounded change. Signed/minified execution, active-account changes, remaining privacy checks, staging cleanup, JOB-01 durability and live Google acceptance remain unverified here.

The current native Maestro backup journey passes 1/1 in 49 seconds. Both English and Arabic dark-theme validation screenshots are inspected: localized inline guidance appears before Google, actions remain readable, RTL/mixed Drive text is arranged correctly and bottom labels remain beneath their icons. The flow returns to English Home; font1.0 is read back. This does not establish a light-theme/enlarged survey on this source or live Drive behavior. See maestro-backup-01.xml and visual-review-01.json for exact image hashes and scope.
