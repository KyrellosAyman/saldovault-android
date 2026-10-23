# QA-09C3b2a: Stop stale folder requests

Status: accepted for the bounded debug scope below. This small stage does not close the remaining account-bound listing and restore work in QA-09C3b2.

Acceptance: if the selected account changes while a folder lookup is blocked, the old operation must make zero folder-creation and backup-stream requests. Preserve the ledger, wipe the supplied recovery-secret buffer and leave no upload checkpoint. Existing folder reuse, marked-folder creation, cancellation, retention and upload recovery must continue to pass on the current debug emulator build.

The owning native regression completes with one failure on the original production code: the fake folder lookup changes the selected account before returning an empty result, and the application still sends one folder-creation request. The expected count is zero. This is synthetic HTTP and a real encrypted local repository, with no Google access. The fixture restores the previous device account binding and touches no owner device.

Reuse the upload's existing schedule/privacy guard inside folder lookup and creation. Recheck cancellation and context before and after each blocking request, including after acquiring the existing folder mutex. Other folder callers retain their signatures through the default guard. Their authenticated identity and listed-copy context are a separate, still-open stage. A request already sent before an account changes cannot be recalled; the application must stop subsequent work and preserve uncertain remote data.

Evidence is in [qa09-folder-account](evidence/qa09-folder-account). `red-01.json` records the completed owning failure. `source-green-01.json` identifies the candidate source; build and current native results will be recorded after they complete. No schema, dependency, speech model, signing identity or consumer build identity is changed.

## Current acceptance,24 October2026

Accepted only for source-green-01 debug emulator scope. Owning stale folder-creation failure0/1 becomes focused1/1 in1.001s and explicit folder/retention/upload regression42/42 in45.528s. Native Maestro Connect guidance passes1/1 in53s; both English/Arabic dark images are inspected. Build5m11s executes27 app JVM cases and reuses142 unchanged core reports, lint0errors/24warnings; debug/test/R8 compile. Unsigned ARM/x86 sizes137,709,741/138,894,140bytes remain below150MB. Installed hashes match. The upload rechecks its existing schedule/account/wallet/audio guard around folder requests; account changes during lookup cannot trigger folder creation or ciphertext upload. Already sent requests cannot be recalled; uncertain remote objects are preserved. Authenticated identity before other folder calls, bound listing/restore, CLEAN-01, JOB-01, signed execution and live Google remain open.

Artifacts and source hashes are in artifacts-green-01.json and source-green-01.json. Native results, raw build/log failures and source review are retained. No consumer APK is published from this checkpoint.
