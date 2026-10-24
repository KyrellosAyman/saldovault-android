# QA-09C3b2d: Preserve context through cloud callbacks

Status: accepted for the bounded debug scope below. Reviewed restore remains a separate open stage.

Acceptance: carry the original checked account/wallet/audio context through consumer callbacks. Folder lookup must stop before creation if selection changes during its response. Enabling a schedule from a stale callback must preserve current settings, jobs and the sealed recovery secret, and wipe its supplied password. Explicit Connect, Find copies, manual upload and schedule enabling must use the captured context rather than silently reading a newer selection.

The baseline exposes the existing folder operation with a reviewed-context parameter and adds the same optional parameter to schedule enable, without applying either guard yet. This keeps the old operation behavior available to the owning native regressions. The schedule fixture uses only delayed synthetic work on the dedicated debug emulator, cancels its owned future jobs and restores exact previous account/settings/secret bytes.

Reuse the existing folder guard, consumer authorization handler and schedule mutex/Room transaction. Do not add another service or network dependency. Live Google, durable scheduling reconciliation, orphan cleanup and the account/ledger context attached to a reviewed restore remain open.

Evidence is in [qa09-callback-context](evidence/qa09-callback-context). No consumer APK is delivered from the unverified baseline.

The baseline compiles in1m48s and both owning emulator cases complete0/2 in1.032s. A stale folder callback continues and stale schedule enable succeeds. The candidate reuses request guards and checks the reviewed context inside the schedule transaction. A77-case current regression is selected; corrected results are pending.

## Current acceptance,24 October2026

Accepted only for source-green-01 debug emulator scope. Baseline stale-folder and stale-schedule failures0/2 become77/77 selected native cases in198.372s. Folder lookup stops before creation after an account change. Stale schedule enable preserves settings, jobs and the existing sealed recovery secret, and wipes the supplied password. Consumer callbacks carry their checked context through folder/upload/list/schedule work; connected status is guarded in Room and account/privacy errors keep their localized class. Native Maestro Connect guidance passes1/1 in58s. All30 current relevant images are inspected, including four-mode pending/confirmation, running/stopping, schedule-off and guidance states. Build2m57s executes27 app JVM cases, lint0errors/24warnings; debug application/test compile and installed hashes match. R8/core/signing/large-text/TalkBack are not rerun at this substage. Listed-copy confirmation, pre-download ledger fingerprint and atomic restore context still require the next stage. CLEAN-01, JOB-01 and live Google remain open. No model, dependency, schema, signer or published consumer identity changes.
