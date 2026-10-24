# JOB-01A: Idempotent following-run scheduling

Status: accepted only for bounded synthetic development21 debug emulator retry scope. Parent JOB-01 remains active.

Before this change, BackupSchedule.following appended work each time it was called. Retrying a worker after the platform accepted its following request could therefore append the same next backup twice. This ticket is limited to one following request per generation and source occurrence, using the existing scheduling mutex and WorkManager storage. It adds no scheduler, dependency or database schema.

Acceptance before the change:

1. Repeated sequential and concurrent following calls for the same generation/source occurrence leave the exact same queued work IDs. Preserve the original scheduled request and ledger.
2. A different source occurrence and a replacement generation still create their own request. Retain current cadence, network constraints, stale-generation and Disable ordering checks.
3. Preserve native owning baseline failures, then require current focused scheduling/worker regressions and native Maestro backup controls, JVM/lint/debug/test/R8 and unsigned release size/package checks. Record exact source and installed identities. Do not broaden a scoped result to live Google or owner-signed execution.

The installed WorkManager2.10.5 provides durable [work tags](https://developer.android.com/reference/androidx/work/WorkRequest.Builder#addTag(java.lang.String)) and [tag queries](https://developer.android.com/reference/androidx/work/WorkManager#getWorkInfosByTagFlow(java.lang.String)). Querying an accepted request must precede another append while holding the existing mutex. A source-occurrence identity must remain stable if a retry happens after day rollover; the newly computed future date alone is insufficient.

Separate JOB-01B work still needs actual interrupted-process/startup reconciliation between Room, sealed recovery secret and WorkManager, reboot/restore, cancelled/pruned work and missed occurrences. Completed-work pruning is not a permanent receipt. There is no atomic transaction across the existing Room and WorkManager databases. Do not claim cross-process or power-loss acceptance from the in-process tests in this ticket.

Owning baseline completes0/2 in3.102s: sequential and concurrent retries append a third request instead of retaining two. Focused candidate passes2/2 in2.468s, including distinct-occurrence and replacement-generation controls. The shared enqueue path checks a stable generation/source-occurrence tag in WorkManager before appending, under the existing mutex. Enable retains replacement behavior; cadence and constraints remain unchanged. No dependency, schema or recognition change.

The first broader selection completes68/70 in92.258s. Annotation discovery wrongly included two paired restart phases; both refuse in phaseRoot before fixture creation because qa09Run is absent. Preserve the whole failed attempt. The corrected selection reuses the previously accepted explicit ordinary-case list plus the two new methods and passes68/68 in93.079s on unchanged source. No assertion/timeout relaxation or product change separates those attempts. The runbook now explicitly rejects annotation discovery for this mixed class.

Current standalone unchanged native Maestro backup validation passes1/1 in77s, with both English/Arabic light images inspected. Eight four-mode native Disable images from both same-source broader attempts are inspected; the named Disable case passes in each, while the first whole attempt remains failed. These ten images cover named normal-font states, not the full UI/accessibility matrix. Source review finds no remaining scoped P1/P2.

Build-green01 succeeds2m48s:28 app JVM tests execute,142 unchanged core reports are reused, lint0errors/24warnings and debug/test/R8 compile. Unsigned ARM137726125bytes SHA256047cebc5482714be6c91332fbba978ae33b6a20e38e865f39f840b4959a1619a; x86138910524bytes SHA2569408bc2afd5419f0835631e4a9ad395a1396f22a8d04dd27c17528cfeae8108b. Both are below150000000bytes. Fresh11-ELF per ABI,16KB ZIP/package/debug signature and installed identity checks pass;37 native/non-dexopt asset payloads per ABI match the preceding validated baseline. Debug is an internal178MB harness, not a consumer delivery.

Evidence and exact source/artifact pins: [evidence/job01-following](evidence/job01-following/). JOB-01B cross-store/startup reconciliation, cancelled/pruned work, reboot/restore and missed occurrences remain open. CLEAN-01 remaining staging, original UX/performance findings, owner-signed/minified/update/recovery, full accessibility/speech/hardware and live Google are independent gates. No new published identity or production release.
